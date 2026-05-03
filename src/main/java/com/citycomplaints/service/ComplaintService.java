package com.citycomplaints.service;

import java.sql.Array;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.citycomplaints.config.AppConfigProperties;
import com.citycomplaints.config.RlsJdbcTemplate;
import com.citycomplaints.dto.ComplaintCreateRequest;
import com.citycomplaints.dto.ComplaintResponse;
import com.citycomplaints.service.WebhookService.GroupingResult;
import com.uber.h3core.H3Core;

import jakarta.annotation.PostConstruct;

/**
 * Complaint submission and retrieval — mirrors Python's app/routers/complaints.py.
 *
 * POST /complaints flow (all inside one RLS-scoped transaction):
 *   1. Encode description → 384-dim embedding (ONNX, virtual thread)
 *   2. Compute H3 cell from lat/lng
 *   3. INSERT complaint row (status='open')
 *   4. Run 3-layer grouping pipeline (updates status + group_id in same tx)
 *   5. Re-SELECT final state
 *   6. Fire-and-forget webhook (async, after tx commit)
 */
@Service
public class ComplaintService {

    private static final Logger log = LoggerFactory.getLogger(ComplaintService.class);

    // INSERT then immediately re-fetch final state (grouping updates status in same tx)
    private static final String INSERT_SQL = """
        INSERT INTO complaints (
            city_id, department_id, category, title, description,
            location, h3_cell, address, photo_urls,
            submitter_email, embedding, status
        ) VALUES (
            ?, ?, ?, ?, ?,
            ST_SetSRID(ST_MakePoint(?, ?), 4326),
            ?, ?, ?::text[], ?, ?::vector, 'open'
        ) RETURNING id
        """;

    private static final String SELECT_SQL = """
        SELECT
            id, city_id, department_id, category, title, description,
            ST_Y(location) AS latitude, ST_X(location) AS longitude,
            address, photo_urls, group_id, status,
            submitter_email, created_at, updated_at
        FROM complaints
        WHERE id = ?
        """;

    private static final String WEBHOOK_URL_SQL =
        "SELECT webhook_url FROM tenants WHERE id = ?";

    private final RlsJdbcTemplate rlsTemplate;
    private final EmbeddingService embeddingService;
    private final GroupingService groupingService;
    private final WebhookService webhookService;
    private final AppConfigProperties config;

    private H3Core h3;

    public ComplaintService(RlsJdbcTemplate rlsTemplate, EmbeddingService embeddingService,
                            GroupingService groupingService, WebhookService webhookService,
                            AppConfigProperties config) {
        this.rlsTemplate = rlsTemplate;
        this.embeddingService = embeddingService;
        this.groupingService = groupingService;
        this.webhookService = webhookService;
        this.config = config;
    }

    @PostConstruct
    public void init() throws Exception {
        h3 = H3Core.newInstance();
    }

    public ComplaintResponse submitComplaint(ComplaintCreateRequest req, UUID tenantId) {
        long t0 = System.currentTimeMillis();
        log.info("complaint_submit_start tenant_id={} category={} lat={} lng={}",
            tenantId, req.getCategory(), req.getLatitude(), req.getLongitude());

        // ── Step 1: Generate embedding (may run on virtual thread internally) ──
        float[] embedding = embeddingService.encodeText(req.getDescription());
        String embeddingStr = EmbeddingService.formatVector(embedding);
        log.debug("complaint_embedding_done dims={}", embedding.length);

        // ── Step 2: Compute H3 cell (lat-first API, opposite of ST_MakePoint) ─
        long h3Cell = h3.latLngToCell(req.getLatitude(), req.getLongitude(),
            config.getGeo().getH3Resolution());
        log.debug("complaint_h3_computed h3_cell={} resolution={}",
            h3Cell, config.getGeo().getH3Resolution());

        // ── Steps 3-5: All in one RLS-scoped transaction ──────────────────────
        ComplaintResponse result = rlsTemplate.withRls(tenantId, tenantId, jdbc -> {
            UUID complaintId = insertComplaint(jdbc, req, tenantId, embeddingStr, h3Cell);
            log.info("complaint_inserted complaint_id={} tenant_id={}", complaintId, tenantId);

            GroupingResult grouping = groupingService.runGrouping(
                jdbc, complaintId, tenantId, req.getCategory(),
                embeddingStr, req.getLatitude(), req.getLongitude());
            log.info("complaint_grouping_result complaint_id={} outcome={} group_id={}",
                complaintId, grouping.status(), grouping.groupId());

            // Re-fetch to get the status/group_id written by grouping
            ComplaintResponse finalState = jdbc.queryForObject(SELECT_SQL,
                ComplaintResponse.ROW_MAPPER, complaintId);
            return finalState;
        });

        log.info("complaint_submit_done complaint_id={} status={} ms={}",
            result.getId(), result.getStatus(), System.currentTimeMillis() - t0);

        // ── Step 6: Fire-and-forget webhook (outside tx, after commit) ────────
        String webhookUrl = rlsTemplate.getJdbc().query(
            WEBHOOK_URL_SQL, rs -> rs.next() ? rs.getString("webhook_url") : null, tenantId);
        if (webhookUrl != null) {
            GroupingResult gr = new GroupingResult(result.getGroupId(), result.getStatus(), null);
            webhookService.dispatchGroupingWebhook(webhookUrl, result.getId(), gr,
                config.getWebhook().getTimeoutSeconds());
        }

        return result;
    }

    public ComplaintResponse getComplaint(UUID complaintId, UUID tenantId) {
        log.debug("complaint_fetch complaint_id={}", complaintId);
        return rlsTemplate.withRls(tenantId, tenantId, jdbc ->
            jdbc.query(SELECT_SQL, ComplaintResponse.ROW_MAPPER, complaintId)
                .stream().findFirst().orElse(null)
        );
    }

    private UUID insertComplaint(JdbcTemplate jdbc, ComplaintCreateRequest req,
                                  UUID tenantId, String embeddingStr, long h3Cell) {
        return jdbc.execute((java.sql.Connection conn) -> {
            try (PreparedStatement ps = conn.prepareStatement(INSERT_SQL,
                    Statement.RETURN_GENERATED_KEYS)) {
                Array photoArray = conn.createArrayOf("text",
                    req.getPhotoUrls() != null ? req.getPhotoUrls().toArray() : new String[0]);

                ps.setObject(1, tenantId);
                ps.setObject(2, tenantId);
                ps.setString(3, req.getCategory());
                ps.setString(4, req.getTitle());
                ps.setString(5, req.getDescription());
                ps.setDouble(6, req.getLongitude()); // ST_MakePoint(lng, lat) — lng first
                ps.setDouble(7, req.getLatitude());
                ps.setLong(8, h3Cell);
                ps.setString(9, req.getAddress());
                ps.setArray(10, photoArray);
                ps.setString(11, req.getSubmitterEmail());
                ps.setString(12, embeddingStr);

                try (java.sql.ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    return (UUID) rs.getObject("id");
                }
            }
        });
    }
}
