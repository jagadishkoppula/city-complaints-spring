package com.citycomplaints.controller;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.citycomplaints.domain.TenantContext;
import com.citycomplaints.dto.ComplaintCreateRequest;
import com.citycomplaints.dto.ComplaintResponse;
import com.citycomplaints.security.TenantContextHolder;
import com.citycomplaints.service.ComplaintService;

import jakarta.validation.Valid;

/**
 * Complaint submission and retrieval — mirrors Python's app/routers/complaints.py.
 *
 * POST /complaints              Submit a complaint, run 3-layer grouping pipeline
 * GET  /complaints/{id}         Retrieve a single complaint (RLS-scoped to tenant)
 */
@RestController
@RequestMapping("/complaints")
public class ComplaintController {

    private final ComplaintService complaintService;

    public ComplaintController(ComplaintService complaintService) {
        this.complaintService = complaintService;
    }

    @PostMapping
    public ResponseEntity<?> submitComplaint(@Valid @RequestBody ComplaintCreateRequest body) {
        TenantContext tenant = TenantContextHolder.get();
        ComplaintResponse result = complaintService.submitComplaint(body, tenant.getCityId());
        return ResponseEntity.status(HttpStatus.CREATED).body(result);
    }

    @GetMapping("/{complaintId}")
    public ResponseEntity<?> getComplaint(@PathVariable UUID complaintId) {
        TenantContext tenant = TenantContextHolder.get();
        ComplaintResponse result = complaintService.getComplaint(complaintId, tenant.getCityId());
        if (result == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body("{\"error\":\"Complaint not found\"}");
        }
        return ResponseEntity.ok(result);
    }
}
