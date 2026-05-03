package com.citycomplaints.service;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.citycomplaints.config.AppConfigProperties;
import com.citycomplaints.service.WebhookService.GroupingResult;

/**
 * 2-layer duplicate-detection and grouping pipeline.
 *
 * Layer 1 — PostGIS geo filter    (ST_DWithin, GIST index)
 *   Restricts to complaints within geo_radius_meters.
 *
 * Layer 2 — pgvector cosine sim   (ORDER BY embedding <=> vector, HNSW index)
 *   Approximate nearest-neighbour ordered closest-first.
 *
 * Decision:
 *   similarity >= cosineThresholdAuto   → "grouped"         (clear duplicate)
 *   similarity >= cosineThresholdReview → "pending_review"  (possible duplicate)
 *   otherwise                           → "standalone"      (new unique issue)
 *
 * All DB writes happen inside the same RLS-scoped transaction opened by
 * RlsJdbcTemplate.withRls(), so the INSERT in ComplaintService and all
 * grouping writes are atomic — either all succeed or all roll back.
 *
 * COORDINATE ORDER REMINDER
 *   PostGIS: ST_MakePoint(longitude, latitude) — lng first
 */
@Service
public class GroupingService {

    private static final Logger log = LoggerFactory.getLogger(GroupingService.class);

    // MATERIALIZED forces PostgreSQL to fully execute the CTE before the outer query runs.
    // All needed columns are fetched inside the CTE so complaints is never touched again.
    private static final String GEO_CANDIDATES_SQL = """
        WITH geo_candidates AS MATERIALIZED (
            SELECT id, group_id, status, embedding, category, created_at
            FROM complaints
            WHERE ST_DWithin(
                location::geography,
                ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography,
                ?
            )
        )
        SELECT
            id,
            group_id,
            status,
            1 - (embedding <=> ?::vector) AS similarity
        FROM geo_candidates
        WHERE category = ?
          AND created_at > NOW() - (? * INTERVAL '1 day')
          AND status != 'resolved'
        ORDER BY embedding <=> ?::vector
        LIMIT 20
        """;

    private static final String INSERT_GROUP_SQL = """
        INSERT INTO complaint_groups (
            city_id, department_id, category,
            representative_id, complaint_count, centroid, status,
            first_reported_at, last_reported_at
        ) VALUES (
            ?, ?, ?, ?, 1,
            ST_SetSRID(ST_MakePoint(?, ?), 4326),
            'open', NOW(), NOW()
        ) RETURNING id
        """;

    private static final String INSERT_MEMBER_SQL = """
        INSERT INTO complaint_group_members (complaint_id, group_id, similarity_score)
        VALUES (?, ?, ?)
        ON CONFLICT DO NOTHING
        """;

    private static final String UPDATE_COMPLAINT_GROUP_SQL = """
        UPDATE complaints SET group_id = ?, status = ?, updated_at = NOW() WHERE id = ?
        """;

    private static final String UPDATE_GROUP_MERGE_SQL = """
        UPDATE complaint_groups
        SET complaint_count = complaint_count + 1,
            last_reported_at = NOW(),
            centroid = ST_Centroid(ST_Collect(centroid, ST_SetSRID(ST_MakePoint(?, ?), 4326)))
        WHERE id = ?
        """;

    private static final String UPDATE_COMPLAINT_STANDALONE_SQL = """
        UPDATE complaints SET group_id = ?, status = 'standalone', updated_at = NOW() WHERE id = ?
        """;

    private final AppConfigProperties config;

    public GroupingService(AppConfigProperties config) {
        this.config = config;
    }

    /**
     * Run the grouping pipeline inside an existing RLS transaction.
     * Called from ComplaintService.submitComplaint() which already opened the
     * RLS-scoped transaction — we use the JdbcTemplate directly (no new tx).
     */
    public GroupingResult runGrouping(
            JdbcTemplate jdbc,
            UUID complaintId,
            UUID tenantId,
            String category,
            String embeddingStr,
            double lat,
            double lng) {

        long t0 = System.currentTimeMillis();
        var cfg = config.getGrouping();

        log.info("grouping_start complaint_id={} tenant_id={} category={} lat={} lng={}",
            complaintId, tenantId, category, lat, lng);

        // ── Layers 1+2: PostGIS geo + pgvector similarity ─────────────────────
        List<CandidateRow> candidates = findGeoCandidates(jdbc, embeddingStr, category, lat, lng);

        // Remove the just-inserted complaint from its own results
        candidates.removeIf(c -> c.id().equals(complaintId));

        if (!candidates.isEmpty()) {
            log.debug("grouping_similarities complaint_id={} candidates={} top_sim={}",
                complaintId, candidates.size(), candidates.get(0).similarity());
        }

        CandidateRow best = candidates.stream()
            .max(java.util.Comparator.comparingDouble(CandidateRow::similarity))
            .orElse(null);
        double bestSimilarity = best != null ? best.similarity() : 0.0;

        // ── Decision ──────────────────────────────────────────────────────────
        if (best != null && best.groupId() != null && bestSimilarity >= cfg.getCosineThresholdReview()) {
            String newStatus = bestSimilarity >= cfg.getCosineThresholdAuto() ? "grouped" : "pending_review";
            UUID groupId = best.groupId();

            addToGroup(jdbc, complaintId, groupId, bestSimilarity, lat, lng, newStatus);

            log.info("grouping_done complaint_id={} outcome={} group_id={} similarity={} ms={}",
                complaintId, newStatus, groupId, Math.round(bestSimilarity * 10000) / 10000.0,
                System.currentTimeMillis() - t0);
            return new GroupingResult(groupId, newStatus, bestSimilarity);
        }

        // No sufficient match — create a new group (standalone)
        UUID newGroupId = createGroup(jdbc, tenantId, category, complaintId, lat, lng);
        jdbc.update(UPDATE_COMPLAINT_STANDALONE_SQL, newGroupId, complaintId);

        log.info("grouping_done complaint_id={} outcome=standalone group_id={} ms={}",
            complaintId, newGroupId, System.currentTimeMillis() - t0);
        return new GroupingResult(newGroupId, "standalone", null);
    }

    private List<CandidateRow> findGeoCandidates(
            JdbcTemplate jdbc,
            String embeddingStr,
            String category,
            double lat,
            double lng) {

        var cfg = config.getGrouping();
        var geo = config.getGeo();

        return jdbc.execute((java.sql.Connection conn) -> {
            try (PreparedStatement ps = conn.prepareStatement(GEO_CANDIDATES_SQL)) {
                ps.setDouble(1, lng);                  // CTE: ST_MakePoint(lng, lat)
                ps.setDouble(2, lat);
                ps.setDouble(3, geo.getRadiusMeters()); // CTE: ST_DWithin radius
                ps.setString(4, embeddingStr);         // SELECT similarity
                ps.setString(5, category);
                ps.setInt(6, cfg.getWindowDays());
                ps.setString(7, embeddingStr);         // ORDER BY embedding <=> ?::vector

                List<CandidateRow> rows = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        UUID id = (UUID) rs.getObject("id");
                        UUID groupId = (UUID) rs.getObject("group_id");
                        String status = rs.getString("status");
                        double similarity = rs.getDouble("similarity");
                        rows.add(new CandidateRow(id, groupId, status, similarity));
                    }
                }
                return rows;
            }
        });
    }

    private UUID createGroup(JdbcTemplate jdbc, UUID tenantId, String category,
                             UUID complaintId, double lat, double lng) {
        return jdbc.queryForObject(INSERT_GROUP_SQL, (rs, rn) -> (UUID) rs.getObject("id"),
            tenantId, tenantId, category, complaintId, lng, lat);
    }

    private void addToGroup(JdbcTemplate jdbc, UUID complaintId, UUID groupId,
                            double similarity, double lat, double lng, String newStatus) {
        jdbc.update(INSERT_MEMBER_SQL, complaintId, groupId, similarity);
        jdbc.update(UPDATE_COMPLAINT_GROUP_SQL, groupId, newStatus, complaintId);
        jdbc.update(UPDATE_GROUP_MERGE_SQL, lng, lat, groupId);
    }

    private record CandidateRow(UUID id, UUID groupId, String status, double similarity) {}
}
