package com.citycomplaints.service;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.citycomplaints.dto.TenantCreateRequest;
import com.citycomplaints.dto.TenantResponse;
import com.citycomplaints.dto.TokenResponse;
import com.citycomplaints.security.JwtService;

/**
 * Tenant management — mirrors Python's app/routers/tenants.py logic.
 *
 * Tenant operations use the raw pool (no RLS) because:
 *  - POST /tenants: no tenant context exists yet during onboarding
 *  - POST /auth/token: looking up by city+department name to issue a JWT
 */
@Service
public class TenantService {

    private static final Logger log = LoggerFactory.getLogger(TenantService.class);

    private static final String INSERT_SQL =
        "INSERT INTO tenants (city, department, webhook_url) " +
        "VALUES (?, ?, ?) " +
        "RETURNING id, city, department, webhook_url, created_at";

    private static final String FIND_SQL =
        "SELECT id FROM tenants WHERE city = ? AND department = ?";

    private final JdbcTemplate jdbc;
    private final JwtService jwtService;

    public TenantService(JdbcTemplate jdbc, JwtService jwtService) {
        this.jdbc = jdbc;
        this.jwtService = jwtService;
    }

    /**
     * Create a new city+department tenant. Throws DataIntegrityViolationException
     * when the (city, department) unique constraint is violated — callers map to 409.
     */
    public TenantResponse createTenant(TenantCreateRequest req) {
        log.info("tenant_create_attempt city={} department={}", req.getCity(), req.getDepartment());
        try {
            return jdbc.queryForObject(INSERT_SQL, (rs, rn) -> {
                UUID id = (UUID) rs.getObject("id");
                OffsetDateTime createdAt = rs.getObject("created_at", OffsetDateTime.class);
                return new TenantResponse(id, rs.getString("city"), rs.getString("department"),
                                         rs.getString("webhook_url"), createdAt);
            }, req.getCity(), req.getDepartment(), req.getWebhookUrl());
        } catch (DataIntegrityViolationException e) {
            log.warn("tenant_create_conflict city={} department={}", req.getCity(), req.getDepartment());
            throw e;
        }
    }

    /**
     * Look up a tenant by city+department name and issue a JWT.
     * Returns null if no such tenant exists (callers return 404).
     */
    public TokenResponse generateToken(String city, String department) {
        log.info("token_request city={} department={}", city, department);
        UUID tenantId = jdbc.query(FIND_SQL,
            rs -> rs.next() ? (UUID) rs.getObject("id") : null,
            city, department);

        if (tenantId == null) {
            log.warn("token_tenant_not_found city={} department={}", city, department);
            return null;
        }

        String sub = city + "/" + department;
        String token = jwtService.generateToken(sub, tenantId);
        log.info("token_issued tenant_id={} city={} department={}", tenantId, city, department);
        return new TokenResponse(token);
    }
}
