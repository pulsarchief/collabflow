package com.collabflow.task.service;

import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.collabflow.common.dto.InternalMembershipResponse;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@RequiredArgsConstructor
@Slf4j
public class WorkspaceProjectionClient {

    private final RestClient userServiceRestClient;

    public Optional<InternalMembershipResponse> fetch(UUID workspaceId, UUID userId, String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        try {
            InternalMembershipResponse body = userServiceRestClient.get()
                    .uri("/internal/workspaces/{workspaceId}/members/{userId}", workspaceId, userId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .retrieve()
                    .body(InternalMembershipResponse.class);
            return Optional.ofNullable(body);
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        } catch (RestClientException e) {
            log.warn("Workspace projection fallback failed for workspace {} user {}: {}",
                    workspaceId, userId, e.toString());
            return Optional.empty();
        }
    }
}
