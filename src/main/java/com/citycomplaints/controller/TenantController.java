package com.citycomplaints.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.citycomplaints.config.AppConfigProperties;
import com.citycomplaints.dto.TenantCreateRequest;
import com.citycomplaints.dto.TenantResponse;
import com.citycomplaints.dto.TokenResponse;
import com.citycomplaints.service.TenantService;
import com.citycomplaints.util.ConstantTimeComparison;

import jakarta.validation.Valid;

/**
 * Tenant onboarding and JWT issuance — mirrors Python's app/routers/tenants.py.
 *
 * POST /tenants     — admin-only (X-Admin-Secret header), creates city+department
 * POST /auth/token  — issues a JWT for an existing tenant (city + department params)
 */
@RestController
@Validated
public class TenantController {

    private static final Logger log = LoggerFactory.getLogger(TenantController.class);

    private final TenantService tenantService;
    private final AppConfigProperties config;

    public TenantController(TenantService tenantService, AppConfigProperties config) {
        this.tenantService = tenantService;
        this.config = config;
    }

    @PostMapping("/tenants")
    public ResponseEntity<?> createTenant(
            @Valid @RequestBody TenantCreateRequest body,
            @RequestHeader(value = "X-Admin-Secret", required = false) String adminSecret) {

        // Verify admin secret using constant-time comparison (timing-attack safe)
        if (adminSecret == null || !ConstantTimeComparison.equals(adminSecret, config.getAdmin().getSecret())) {
            log.warn("admin_auth_failed");
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body("{\"error\":\"Invalid admin secret\"}");
        }

        try {
            TenantResponse tenant = tenantService.createTenant(body);
            return ResponseEntity.status(HttpStatus.CREATED).body(tenant);
        } catch (DataIntegrityViolationException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                .body("{\"error\":\"Tenant '" + body.getCity() + "/" + body.getDepartment() + "' already exists\"}");
        }
    }

    @PostMapping("/auth/token")
    public ResponseEntity<?> generateToken(
            @RequestParam String city,
            @RequestParam String department) {

        TokenResponse token = tenantService.generateToken(city, department);
        if (token == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body("{\"error\":\"Tenant '" + city + "/" + department + "' not found\"}");
        }
        return ResponseEntity.ok(token);
    }
}
