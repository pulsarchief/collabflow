package com.collabflow.user.service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.collabflow.common.dto.InternalMembershipResponse;
import com.collabflow.common.dto.WorkspaceMemberResponse;
import com.collabflow.common.dto.WorkspaceResponse;
import com.collabflow.common.enums.WorkspaceRole;
import com.collabflow.common.enums.WorkspaceStatus;
import com.collabflow.common.exception.BadRequestException;
import com.collabflow.common.exception.ForbiddenException;
import com.collabflow.common.exception.ResourceNotFoundException;
import com.collabflow.common.messaging.WorkspaceDeleted;
import com.collabflow.common.messaging.WorkspaceMemberRemoved;
import com.collabflow.common.messaging.WorkspaceMemberUpserted;
import com.collabflow.user.model.User;
import com.collabflow.user.model.Workspace;
import com.collabflow.user.model.WorkspaceMember;
import com.collabflow.user.model.WorkspaceMemberId;
import com.collabflow.user.repo.UserRepository;
import com.collabflow.user.repo.WorkspaceMemberRepository;
import com.collabflow.user.repo.WorkspaceRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WorkspaceService {

    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository memberRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public WorkspaceResponse createWorkspace(UUID userId, String name) {
        Workspace workspace = new Workspace();
        workspace.setName(name.trim());
        workspace.setStatus(WorkspaceStatus.ACTIVE);
        workspace.setCreatedBy(userId);
        workspace.setCreatedAt(Instant.now());
        Workspace saved = workspaceRepository.save(workspace);

        WorkspaceMember member = new WorkspaceMember(
                new WorkspaceMemberId(saved.getId(), userId), WorkspaceRole.WORKSPACE_OWNER, Instant.now());
        memberRepository.save(member);

        publishUpserted(saved, member);
        return toFullResponse(saved, WorkspaceRole.WORKSPACE_OWNER, 1L);
    }

    public List<WorkspaceResponse> listWorkspaces(UUID userId) {
        List<WorkspaceMember> memberships = memberRepository.findByIdUserIdOrderByCreatedAtAsc(userId);
        if (memberships.isEmpty()) {
            return List.of();
        }
        Map<UUID, Workspace> workspacesById = workspaceRepository
                .findAllById(memberships.stream().map(m -> m.getId().getWorkspaceId()).toList())
                .stream().collect(Collectors.toMap(Workspace::getId, Function.identity()));
        Map<UUID, Long> counts = memberCounts(workspacesById.keySet());
        return memberships.stream()
                .filter(m -> workspacesById.containsKey(m.getId().getWorkspaceId()))
                .map(m -> toFullResponse(workspacesById.get(m.getId().getWorkspaceId()), m.getRole(),
                        counts.getOrDefault(m.getId().getWorkspaceId(), 0L)))
                .toList();
    }

    public WorkspaceResponse getWorkspace(UUID workspaceId, UUID userId) {
        Workspace workspace = requireWorkspace(workspaceId);
        WorkspaceMember member = requireMembership(workspaceId, userId);
        if (member.getRole() == WorkspaceRole.WORKSPACE_GUEST) {
            return WorkspaceResponse.builder()
                    .id(workspace.getId())
                    .name(workspace.getName())
                    .status(workspace.getStatus())
                    .role(member.getRole())
                    .build();
        }
        return toFullResponse(workspace, member.getRole(), memberRepository.countByIdWorkspaceId(workspaceId));
    }

    @Transactional
    public WorkspaceResponse renameWorkspace(UUID workspaceId, UUID userId, String name) {
        Workspace workspace = requireWorkspace(workspaceId);
        WorkspaceMember member = requireMembership(workspaceId, userId);
        requireRoleAtLeast(member, WorkspaceRole.WORKSPACE_ADMIN);
        workspace.setName(name.trim());
        Workspace saved = workspaceRepository.save(workspace);
        return toFullResponse(saved, member.getRole(), memberRepository.countByIdWorkspaceId(workspaceId));
    }

    @Transactional
    public void deleteWorkspace(UUID workspaceId, UUID userId) {
        Workspace workspace = requireWorkspace(workspaceId);
        WorkspaceMember member = requireMembership(workspaceId, userId);
        if (member.getRole() != WorkspaceRole.WORKSPACE_OWNER) {
            throw new ForbiddenException("Only the workspace owner can delete the workspace");
        }
        workspaceRepository.delete(workspace);
        eventPublisher.publishEvent(new WorkspaceDeleted(workspaceId));
    }

    public List<WorkspaceMemberResponse> listMembers(UUID workspaceId, UUID userId) {
        requireWorkspace(workspaceId);
        WorkspaceMember actor = requireMembership(workspaceId, userId);
        requireRoleAtLeast(actor, WorkspaceRole.WORKSPACE_MEMBER);
        List<WorkspaceMember> members = memberRepository.findByIdWorkspaceIdOrderByCreatedAtAsc(workspaceId);
        Map<UUID, User> usersById = loadUsers(members);
        return members.stream().map(m -> toMemberResponse(m, usersById)).toList();
    }

    @Transactional
    public WorkspaceMemberResponse changeMemberRole(UUID workspaceId, UUID actorId, UUID targetUserId,
            WorkspaceRole desiredRole) {
        Workspace workspace = requireWorkspace(workspaceId);
        WorkspaceMember actor = requireMembership(workspaceId, actorId);
        requireRoleAtLeast(actor, WorkspaceRole.WORKSPACE_ADMIN);
        WorkspaceMember target = requireMembership(workspaceId, targetUserId);

        if (desiredRole == WorkspaceRole.WORKSPACE_OWNER) {
            return transferOwnership(workspace, actor, target);
        }
        if (target.getRole() == WorkspaceRole.WORKSPACE_OWNER) {
            throw new BadRequestException("Cannot demote the workspace owner");
        }
        if (target.getRole() == desiredRole) {
            return toMemberResponse(target, loadUsers(List.of(target)));
        }
        target.setRole(desiredRole);
        WorkspaceMember saved = memberRepository.save(target);
        publishUpserted(workspace, saved);
        return toMemberResponse(saved, loadUsers(List.of(saved)));
    }

    private WorkspaceMemberResponse transferOwnership(Workspace workspace, WorkspaceMember actor,
            WorkspaceMember target) {
        if (actor.getRole() != WorkspaceRole.WORKSPACE_OWNER) {
            throw new ForbiddenException("Only the workspace owner can transfer ownership");
        }
        if (target.getRole() == WorkspaceRole.WORKSPACE_OWNER) {
            return toMemberResponse(target, loadUsers(List.of(target)));
        }
        WorkspaceMember currentOwner = memberRepository
                .findByIdWorkspaceIdAndRole(workspace.getId(), WorkspaceRole.WORKSPACE_OWNER)
                .orElseThrow(() -> new BadRequestException("Workspace has no owner"));
        currentOwner.setRole(WorkspaceRole.WORKSPACE_ADMIN);
        WorkspaceMember demoted = memberRepository.saveAndFlush(currentOwner);
        target.setRole(WorkspaceRole.WORKSPACE_OWNER);
        WorkspaceMember promoted = memberRepository.saveAndFlush(target);
        publishUpserted(workspace, demoted);
        publishUpserted(workspace, promoted);
        return toMemberResponse(promoted, loadUsers(List.of(promoted)));
    }

    @Transactional
    public void removeMember(UUID workspaceId, UUID actorId, UUID targetUserId) {
        Workspace workspace = requireWorkspace(workspaceId);
        WorkspaceMember actor = requireMembership(workspaceId, actorId);
        requireRoleAtLeast(actor, WorkspaceRole.WORKSPACE_ADMIN);
        WorkspaceMember target = requireMembership(workspaceId, targetUserId);
        if (target.getRole() == WorkspaceRole.WORKSPACE_OWNER) {
            throw new BadRequestException("Cannot remove the workspace owner");
        }
        memberRepository.delete(target);
        eventPublisher.publishEvent(new WorkspaceMemberRemoved(workspaceId, targetUserId));
    }

    public InternalMembershipResponse getInternalMembership(UUID workspaceId, UUID userId) {
        Workspace workspace = requireWorkspace(workspaceId);
        WorkspaceMember member = requireMembership(workspaceId, userId);
        return InternalMembershipResponse.builder()
                .workspaceId(workspace.getId())
                .userId(userId)
                .workspaceRole(member.getRole())
                .workspaceStatus(workspace.getStatus())
                .build();
    }

    public Workspace requireWorkspace(UUID workspaceId) {
        return workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found"));
    }

    public WorkspaceMember requireMembership(UUID workspaceId, UUID userId) {
        return memberRepository.findById(new WorkspaceMemberId(workspaceId, userId))
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found"));
    }

    static void requireRoleAtLeast(WorkspaceMember member, WorkspaceRole minimum) {
        if (!member.getRole().isAtLeast(minimum)) {
            throw new ForbiddenException("Insufficient workspace role");
        }
    }

    private void publishUpserted(Workspace workspace, WorkspaceMember member) {
        eventPublisher.publishEvent(new WorkspaceMemberUpserted(
                workspace.getId(), member.getId().getUserId(), member.getRole(), workspace.getStatus()));
    }

    private Map<UUID, Long> memberCounts(java.util.Collection<UUID> workspaceIds) {
        if (workspaceIds.isEmpty()) {
            return Map.of();
        }
        return memberRepository.countByWorkspaceIds(new java.util.ArrayList<>(workspaceIds)).stream()
                .collect(Collectors.toMap(WorkspaceMemberRepository.WorkspaceCount::getWorkspaceId,
                        WorkspaceMemberRepository.WorkspaceCount::getCount));
    }

    private Map<UUID, User> loadUsers(List<WorkspaceMember> members) {
        if (members.isEmpty()) {
            return Map.of();
        }
        List<UUID> userIds = members.stream().map(m -> m.getId().getUserId()).toList();
        return userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
    }

    private WorkspaceMemberResponse toMemberResponse(WorkspaceMember member, Map<UUID, User> usersById) {
        User user = usersById.get(member.getId().getUserId());
        return WorkspaceMemberResponse.builder()
                .userId(member.getId().getUserId())
                .email(user == null ? null : user.getEmail())
                .name(user == null ? null : user.getName())
                .role(member.getRole())
                .createdAt(member.getCreatedAt())
                .build();
    }

    private WorkspaceResponse toFullResponse(Workspace workspace, WorkspaceRole role, Long memberCount) {
        return WorkspaceResponse.builder()
                .id(workspace.getId())
                .name(workspace.getName())
                .status(workspace.getStatus())
                .createdBy(workspace.getCreatedBy())
                .createdAt(workspace.getCreatedAt())
                .role(role)
                .memberCount(memberCount)
                .build();
    }
}
