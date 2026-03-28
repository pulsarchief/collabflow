package com.collabflow.common.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ProfileUpdateRequest {

    @Size(max = 100, message = "name must be at most 100 characters")
    private String name;

    private String currentPassword;

    @Size(min = 8, max = 100, message = "password must be between 8 and 100 characters")
    private String newPassword;
}
