package com.citycomplaints.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.citycomplaints.domain.TenantContext;
import com.citycomplaints.dto.GroupResponse;
import com.citycomplaints.dto.GroupStatusUpdateRequest;
import com.citycomplaints.security.TenantContextHolder;
import com.citycomplaints.service.ComplaintGroupService;

import jakarta.validation.Valid;

/**
 * Group management endpoints — mirrors Python's app/routers/groups.py.
 *
 * GET   /complaint-groups              Paginated list with optional status filter
 * GET   /complaint-groups/{id}         Single group with all member complaints
 * PATCH /complaint-groups/{id}/status  Update status (cascades to member complaints)
 */
@RestController
@RequestMapping("/complaint-groups")
public class ComplaintGroupController {

    private final ComplaintGroupService groupService;

    public ComplaintGroupController(ComplaintGroupService groupService) {
        this.groupService = groupService;
    }

    @GetMapping
    public ResponseEntity<List<GroupResponse>> listGroups(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int limit,
            @RequestParam(required = false) String status) {

        if (page < 1) page = 1;
        if (limit < 1 || limit > 100) limit = 20;

        TenantContext tenant = TenantContextHolder.get();
        List<GroupResponse> groups = groupService.listGroups(tenant.getCityId(), page, limit, status);
        return ResponseEntity.ok(groups);
    }

    @GetMapping("/{groupId}")
    public ResponseEntity<?> getGroup(@PathVariable UUID groupId) {
        TenantContext tenant = TenantContextHolder.get();
        GroupResponse group = groupService.getGroup(groupId, tenant.getCityId());
        if (group == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body("{\"error\":\"Group not found\"}");
        }
        return ResponseEntity.ok(group);
    }

    @PatchMapping("/{groupId}/status")
    public ResponseEntity<?> updateStatus(
            @PathVariable UUID groupId,
            @Valid @RequestBody GroupStatusUpdateRequest body) {

        TenantContext tenant = TenantContextHolder.get();
        GroupResponse group = groupService.updateStatus(groupId, body.getStatus(), tenant.getCityId());
        if (group == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body("{\"error\":\"Group not found\"}");
        }
        return ResponseEntity.ok(group);
    }
}
