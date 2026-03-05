package com.collabflow.user.controller;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.collabflow.common.dto.ProfileUpdateRequest;
import com.collabflow.common.dto.UserMeResponse;
import com.collabflow.common.web.security.AuthContext;
import com.collabflow.user.service.UserProfileService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/users/me")
public class UserMeController {

    private final UserProfileService userProfileService;

    @GetMapping
    public ResponseEntity<UserMeResponse> me() {
        UUID userId = AuthContext.currentUserId();
        return ResponseEntity.ok(userProfileService.getMe(userId));
    }

    @PatchMapping
    public ResponseEntity<UserMeResponse> update(@Valid @RequestBody ProfileUpdateRequest req) {
        UUID userId = AuthContext.currentUserId();
        return ResponseEntity.ok(userProfileService.updateMe(userId, req));
    }
}
