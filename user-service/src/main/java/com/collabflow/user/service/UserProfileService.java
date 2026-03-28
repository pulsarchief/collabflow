package com.collabflow.user.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.collabflow.common.dto.ProfileUpdateRequest;
import com.collabflow.common.dto.UserMeResponse;
import com.collabflow.common.enums.PlatformRole;
import com.collabflow.common.exception.BadRequestException;
import com.collabflow.common.exception.ResourceNotFoundException;
import com.collabflow.user.model.User;
import com.collabflow.user.model.Workspace;
import com.collabflow.user.model.WorkspaceMember;
import com.collabflow.user.repo.UserRepository;
import com.collabflow.user.repo.WorkspaceMemberRepository;
import com.collabflow.user.repo.WorkspaceRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserProfileService {

    private final UserRepository userRepository;
    private final WorkspaceMemberRepository memberRepository;
    private final WorkspaceRepository workspaceRepository;
    private final PasswordEncoder passwordEncoder;

    public UserMeResponse getMe(UUID userId) {
        User user = requireUser(userId);
        return toResponse(user);
    }

    @Transactional
    public UserMeResponse updateMe(UUID userId, ProfileUpdateRequest req) {
        User user = requireUser(userId);
        if (req.getName() != null) {
            String name = req.getName().trim();
            if (name.isBlank()) {
                throw new BadRequestException("name must not be blank");
            }
            user.setName(name);
        }
        if (req.getNewPassword() != null) {
            if (req.getCurrentPassword() == null
                    || !passwordEncoder.matches(req.getCurrentPassword(), user.getPasswordHash())) {
                throw new BadRequestException("Current password is incorrect");
            }
            user.setPasswordHash(passwordEncoder.encode(req.getNewPassword()));
        }
        User saved = userRepository.save(user);
        return toResponse(saved);
    }

    private UserMeResponse toResponse(User user) {
        List<WorkspaceMember> memberships = memberRepository.findByIdUserIdOrderByCreatedAtAsc(user.getId());
        Map<UUID, Workspace> workspacesById = (memberships.isEmpty())
                ? Map.of()
                : workspaceRepository.findAllById(memberships.stream()
                                .map(m -> m.getId().getWorkspaceId()).toList())
                        .stream().collect(Collectors.toMap(Workspace::getId, Function.identity()));
        List<UserMeResponse.WorkspaceSummary> summaries = memberships.stream()
                .filter(m -> workspacesById.containsKey(m.getId().getWorkspaceId()))
                .map(m -> {
                    Workspace ws = workspacesById.get(m.getId().getWorkspaceId());
                    return UserMeResponse.WorkspaceSummary.builder()
                            .id(ws.getId())
                            .name(ws.getName())
                            .status(ws.getStatus())
                            .role(m.getRole())
                            .build();
                })
                .toList();
        return UserMeResponse.builder()
                .userId(user.getId())
                .email(user.getEmail())
                .name(user.getName())
                .platformRole(user.getPlatformRole() == null ? PlatformRole.USER : user.getPlatformRole())
                .workspaces(summaries)
                .build();
    }

    private User requireUser(UUID userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }
}
