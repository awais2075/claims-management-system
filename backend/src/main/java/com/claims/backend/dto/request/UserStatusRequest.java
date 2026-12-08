package com.claims.backend.dto.request;

import com.claims.backend.model.enums.UserStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UserStatusRequest(@NotNull UserStatus status, @NotBlank @Size(max = 2000) String reason) {
}
