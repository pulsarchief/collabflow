package com.collabflow.user.service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.collabflow.common.dto.AdminStatusResponse;
import com.collabflow.common.dto.AdminUserResponse;
import com.collabflow.common.dto.AdminWorkspaceDetailResponse;
import com.collabflow.common.dto.AdminWorkspaceSummaryResponse;
import com.collabflow.common.dto.AuditLogResponse;
import com.collabflow.common.dto.PageResponse;
import com.collabflow.common.dto.WorkspaceMemberResponse;
import com.collabflow.common.enums.PlatformRole;
import com.collabflow.common.enums.WorkspaceStatus;
import com.collabflow.common.exception.BadRequestException;
import com.collabflow.common.exception.ForbiddenException;
import com.collabflow.common.exception.ResourceNotFoundException;
import com.collabflow.common.messaging.WorkspaceStatusChanged;
import com.collabflow.common.web.security.AuthContext;
import com.collabflow.user.model.PlatformAuditLog;
import com.collabflow.user.model.User;
import com.collabflow.user.model.Workspace;
import com.collabflow.user.model.WorkspaceMember;
import com.collabflow.user.repo.PlatformAuditLogRepository;
import com.collabflow.user.repo.UserRepository;
import com.collabflow.user.repo.WorkspaceMemberRepository;
import com.collabflow.user.repo.WorkspaceRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminService {

    private static final String TARGET_WORKSPACE = "WORKSPACE";
    private static final String TARGET_USER = "USER";

    private final UserRepository userRepository;
    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository memberRepository;
    private final PlatformAuditLogRepository auditLogRepository;
    private final ApplicationEventPublisher eventPublisher;

    public AdminStatusResponse status() {
        requireSupportOrAdmin();
        return AdminStatusResponse.builder()
                .userCount(userRepository.count())
                .lockedUserCount(userRepository.countByLockedTrue())
                .workspaceCount(workspaceRepository.count())
                .activeWorkspaceCount(workspaceRepository.countByStatus(WorkspaceStatus.ACTIVE))
                .suspendedWorkspaceCount(workspaceRepository.countByStatus(WorkspaceStatus.SUSPENDED))
                .build();
    }

    public PageResponse<AdminWorkspaceSummaryResponse> listWorkspaces(WorkspaceStatus status, Pageable pageable) {
        requireSupportOrAdmin();
        Page<Workspace> page = status == null
                ? workspaceRepository.findAllByOrderByCreatedAtDesc(pageable)
                : workspaceRepository.findAllByStatus(status, pageable);
        Map<UUID, Long> counts = memberCounts(page.getContent().stream().map(Workspace::getId).toList());
        return toPage(page.map(ws -> toSummary(ws, counts.getOrDefault(ws.getId(), 0L))), pageable);
    }

    public AdminWorkspaceDetailResponse workspaceDetail(UUID workspaceId) {
        PlatformRole callerRole = requireSupportOrAdmin();
        Workspace workspace = requireWorkspace(workspaceId);
        List<WorkspaceMember> members = memberRepository.findByIdWorkspaceIdOrderByCreatedAtAsc(workspaceId);
        Map<UUID, User> usersById = loadUsers(members);
        boolean redactEmail = callerRole == PlatformRole.PLATFORM_SUPPORT;
        List<WorkspaceMemberResponse> memberResponses = members.stream()
                .map(m -> {
                    User user = usersById.get(m.getId().getUserId());
                    return WorkspaceMemberResponse.builder()
                            .userId(m.getId().getUserId())
                            .email(redactEmail || user == null ? null : user.getEmail())
                            .name(user == null ? null : user.getName())
                            .role(m.getRole())
                            .createdAt(m.getCreatedAt())
                            .build();
                })
                .toList();
        return AdminWorkspaceDetailResponse.builder()
                .id(workspace.getId())
                .name(workspace.getName())
                .status(workspace.getStatus())
                .createdBy(workspace.getCreatedBy())
                .createdAt(workspace.getCreatedAt())
                .members(memberResponses)
                .build();
    }

    @Transactional
    public AdminWorkspaceSummaryResponse patchWorkspaceStatus(UUID workspaceId, WorkspaceStatus status, String reason) {
        requireAdmin();
        Workspace workspace = requireWorkspace(workspaceId);
        if (workspace.getStatus() != status) {
            workspace.setStatus(status);
            Workspace saved = workspaceRepository.save(workspace);
            saveAudit(status == WorkspaceStatus.SUSPENDED ? "WORKSPACE_SUSPENDED" : "WORKSPACE_UNSUSPENDED",
                    TARGET_WORKSPACE, workspaceId, reason);
            eventPublisher.publishEvent(new WorkspaceStatusChanged(workspaceId, status));
            return toSummary(saved, memberRepository.countByIdWorkspaceId(workspaceId));
        }
        return toSummary(workspace, memberRepository.countByIdWorkspaceId(workspaceId));
    }

    public PageResponse<AdminUserResponse> listUsers(String query, Pageable pageable) {
        requireSupportOrAdmin();
        Page<User> page = (query == null || query.isBlank())
                ? userRepository.findAll(pageable)
                : userRepository.findByEmailContainingIgnoreCaseOrNameContainingIgnoreCase(
                        query.trim(), query.trim(), pageable);
        return toPage(page.map(this::toUserResponse), pageable);
    }

    @Transactional
    public AdminUserResponse patchUserStatus(UUID userId, boolean locked, String reason) {
        UUID actorId = requireAdmin();
        if (actorId.equals(userId)) {
            throw new BadRequestException("Cannot change your own account status");
        }
        User user = requireUser(userId);
        if (user.isLocked() != locked) {
            user.setLocked(locked);
            User saved = userRepository.save(user);
            saveAudit(locked ? "USER_LOCKED" : "USER_UNLOCKED", TARGET_USER, userId, reason);
            return toUserResponse(saved);
        }
        return toUserResponse(user);
    }

    @Transactional
    public AdminUserResponse patchPlatformRole(UUID userId, PlatformRole platformRole, String reason) {
        UUID actorId = requireAdmin();
        if (actorId.equals(userId)) {
            throw new BadRequestException("Cannot change your own platform role");
        }
        User user = requireUser(userId);
        if (user.getPlatformRole() != platformRole) {
            user.setPlatformRole(platformRole);
            User saved = userRepository.save(user);
            saveAudit("USER_PLATFORM_ROLE_CHANGED", TARGET_USER, userId, reason);
            return toUserResponse(saved);
        }
        return toUserResponse(user);
    }

    public PageResponse<AuditLogResponse> listAuditLogs(UUID actorId, String targetType, UUID targetId,
            Pageable pageable) {
        requireSupportOrAdmin();
        Page<PlatformAuditLog> page;
        if (actorId != null) {
            page = auditLogRepository.findByActorIdOrderByCreatedAtDesc(actorId, pageable);
        } else if (targetType != null && targetId != null) {
            page = auditLogRepository.findByTargetTypeAndTargetIdOrderByCreatedAtDesc(targetType, targetId, pageable);
        } else if (targetType != null) {
            page = auditLogRepository.findByTargetTypeOrderByCreatedAtDesc(targetType, pageable);
        } else {
            page = auditLogRepository.findAllByOrderByCreatedAtDesc(pageable);
        }
        return toPage(page.map(this::toAuditResponse), pageable);
    }

    private PlatformRole requireSupportOrAdmin() {
        PlatformRole role = AuthContext.currentPlatformRole();
        if (role == PlatformRole.USER) {
            throw new ForbiddenException("Platform operator role required");
        }
        return role;
    }

    private UUID requireAdmin() {
        UUID actorId = AuthContext.currentUserId();
        if (AuthContext.currentPlatformRole() != PlatformRole.PLATFORM_ADMIN) {
            throw new ForbiddenException("Platform admin role required");
        }
        return actorId;
    }

    private void saveAudit(String action, String targetType, UUID targetId, String reason) {
        PlatformAuditLog log = new PlatformAuditLog();
        log.setActorId(AuthContext.currentUserId());
        log.setAction(action);
        log.setTargetType(targetType);
        log.setTargetId(targetId);
        log.setReason(reason.trim());
        log.setCreatedAt(Instant.now());
        auditLogRepository.save(log);
    }

    private Workspace requireWorkspace(UUID workspaceId) {
        return workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found"));
    }

    private User requireUser(UUID userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private Map<UUID, Long> memberCounts(List<UUID> workspaceIds) {
        if (workspaceIds.isEmpty()) {
            return Map.of();
        }
        return memberRepository.countByWorkspaceIds(workspaceIds).stream()
                .collect(Collectors.toMap(WorkspaceMemberRepository.WorkspaceCount::getWorkspaceId,
                        WorkspaceMemberRepository.WorkspaceCount::getCount));
    }

    private Map<UUID, User> loadUsers(List<WorkspaceMember> members) {
        if (members.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllById(members.stream().map(m -> m.getId().getUserId()).toList())
                .stream().collect(Collectors.toMap(User::getId, Function.identity()));
    }

    private AdminWorkspaceSummaryResponse toSummary(Workspace workspace, long memberCount) {
        return AdminWorkspaceSummaryResponse.builder()
                .id(workspace.getId())
                .name(workspace.getName())
                .status(workspace.getStatus())
                .createdBy(workspace.getCreatedBy())
                .createdAt(workspace.getCreatedAt())
                .memberCount(memberCount)
                .build();
    }

    private AdminUserResponse toUserResponse(User user) {
        return AdminUserResponse.builder()
                .id(user.getId())
                .email(user.getEmail())
                .name(user.getName())
                .platformRole(user.getPlatformRole() == null ? PlatformRole.USER : user.getPlatformRole())
                .locked(user.isLocked())
                .build();
    }

    private AuditLogResponse toAuditResponse(PlatformAuditLog log) {
        return AuditLogResponse.builder()
                .id(log.getId())
                .actorId(log.getActorId())
                .action(log.getAction())
                .targetType(log.getTargetType())
                .targetId(log.getTargetId())
                .reason(log.getReason())
                .createdAt(log.getCreatedAt())
                .build();
    }

    private <T> PageResponse<T> toPage(Page<T> page, Pageable pageable) {
        return PageResponse.<T>builder()
                .content(page.getContent())
                .page(pageable.getPageNumber())
                .size(pageable.getPageSize())
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .build();
    }
}
