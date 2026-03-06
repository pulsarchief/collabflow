package com.collabflow.common.dto;

import java.util.UUID;

import com.collabflow.common.enums.PlatformRole;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminUserResponse {

    private UUID id;
    private String email;
    private String name;
    private PlatformRole platformRole;
    private boolean locked;
}
