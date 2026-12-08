package com.claims.backend.dto.request;

import jakarta.validation.constraints.Size;

public record WithdrawalRequest(@Size(max = 2000) String reason) {
}
