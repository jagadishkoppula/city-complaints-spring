package com.citycomplaints.security;

import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.citycomplaints.config.AppConfigProperties;
import com.citycomplaints.domain.TenantContext;

/**
 * JWT encode/decode using Auth0 java-jwt, mirroring Python's jose.jwt usage.
 *
 * Payload claims match the Python implementation:
 *   sub          — "{city}/{department}" for logging
 *   city_id      — tenant UUID (used for RLS)
 *   department_id — same tenant UUID (schema design: both columns same value)
 *   exp          — expiry timestamp
 */
@Service
public class JwtService {

    private static final Logger log = LoggerFactory.getLogger(JwtService.class);

    private final AppConfigProperties config;

    public JwtService(AppConfigProperties config) {
        this.config = config;
    }

    public String generateToken(String sub, UUID tenantId) {
        Algorithm alg = Algorithm.HMAC256(config.getJwt().getSecret());
        Instant expiry = Instant.now().plusSeconds(config.getJwt().getExpireMinutes() * 60L);
        return JWT.create()
            .withSubject(sub)
            .withClaim("city_id", tenantId.toString())
            .withClaim("department_id", tenantId.toString())
            .withExpiresAt(Date.from(expiry))
            .sign(alg);
    }

    /**
     * Validate and decode a Bearer token into a TenantContext.
     * Returns null on any validation failure (expired, bad signature, missing claims).
     */
    public TenantContext decode(String token) {
        try {
            Algorithm alg = Algorithm.HMAC256(config.getJwt().getSecret());
            DecodedJWT jwt = JWT.require(alg).build().verify(token);

            String cityIdStr = jwt.getClaim("city_id").asString();
            String deptIdStr = jwt.getClaim("department_id").asString();
            String sub = jwt.getSubject();

            if (cityIdStr == null || deptIdStr == null) {
                log.warn("auth_missing_claims sub={}", sub);
                return null;
            }

            UUID cityId = UUID.fromString(cityIdStr);
            UUID deptId = UUID.fromString(deptIdStr);
            long expMs = jwt.getExpiresAt().getTime();

            log.debug("auth_tenant_resolved sub={} tenant_id={}", sub, cityId);
            return new TenantContext(cityId, deptId, sub, expMs);

        } catch (JWTVerificationException e) {
            log.warn("auth_jwt_invalid error={}", e.getMessage());
            return null;
        }
    }
}
