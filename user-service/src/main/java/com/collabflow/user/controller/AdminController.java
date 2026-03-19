package com.collabflow.user.controller;

import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.collabflow.common.dto.AdminPlatformRoleRequest;
import com.collabflow.common.dto.AdminStatusResponse;
import com.collabflow.common.dto.AdminUserResponse;
import com.collabflow.common.dto.AdminUserStatusRequest;
import com.collabflow.common.dto.AdminWorkspaceDetailResponse;
import com.collabflow.common.dto.AdminWorkspaceStatusRequest;
import com.collabflow.common.dto.AdminWorkspaceSummaryResponse;
import com.collabflow.common.dto.AuditLogResponse;
import com.collabflow.common.dto.PageResponse;
import com.collabflow.common.enums.WorkspaceStatus;
import com.collabflow.common.exception.BadRequestException;
import com.collabflow.user.service.AdminService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/admin")
public class AdminController {

    private static final int MAX_PAGE_SIZE = 100;

    private final AdminService adminService;

    @GetMapping("/status")
    public ResponseEntity<AdminStatusResponse> status() {
        return ResponseEntity.ok(adminService.status());
    }

    @GetMapping("/workspaces")
    public ResponseEntity<PageResponse<AdminWorkspaceSummaryResponse>> workspaces(
            @RequestParam(required = false) WorkspaceStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(adminService.listWorkspaces(status, pageable(page, size)));
    }

    @GetMapping("/workspaces/{workspaceId}")
    public ResponseEntity<AdminWorkspaceDetailResponse> workspace(@PathVariable UUID workspaceId) {
        return ResponseEntity.ok(adminService.workspaceDetail(workspaceId));
    }

    @PatchMapping("/workspaces/{workspaceId}/status")
    public ResponseEntity<AdminWorkspaceSummaryResponse> patchWorkspaceStatus(@PathVariable UUID workspaceId,
            @Valid @RequestBody AdminWorkspaceStatusRequest req) {
        return ResponseEntity.ok(adminService.patchWorkspaceStatus(workspaceId, req.getStatus(), req.getReason()));
    }

    @GetMapping("/users")
    public ResponseEntity<PageResponse<AdminUserResponse>> users(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(adminService.listUsers(q, pageable(page, size)));
    }

    @PatchMapping("/users/{userId}/status")
    public ResponseEntity<AdminUserResponse> patchUserStatus(@PathVariable UUID userId,
            @Valid @RequestBody AdminUserStatusRequest req) {
        return ResponseEntity.ok(adminService.patchUserStatus(userId, req.getLocked(), req.getReason()));
    }

    @PatchMapping("/users/{userId}/platform-role")
    public ResponseEntity<AdminUserResponse> patchPlatformRole(@PathVariable UUID userId,
            @Valid @RequestBody AdminPlatformRoleRequest req) {
        return ResponseEntity.ok(adminService.patchPlatformRole(userId, req.getPlatformRole(), req.getReason()));
    }

    @GetMapping("/audit-logs")
    public ResponseEntity<PageResponse<AuditLogResponse>> auditLogs(
            @RequestParam(required = false) UUID actorId,
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) UUID targetId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(adminService.listAuditLogs(actorId, targetType, targetId, pageable(page, size)));
    }

    private Pageable pageable(int page, int size) {
        if (page < 0 || size < 1) {
            throw new BadRequestException("Invalid pagination parameters");
        }
        return PageRequest.of(page, Math.min(size, MAX_PAGE_SIZE));
    }
}
