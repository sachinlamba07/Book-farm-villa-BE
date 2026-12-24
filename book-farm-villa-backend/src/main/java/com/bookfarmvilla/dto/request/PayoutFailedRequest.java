package com.bookfarmvilla.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Admin marks a payout FAILED. Remark is compulsory: the partner sees it. */
public record PayoutFailedRequest(
        @NotBlank(message = "Remark is required when a payout fails")
        @Size(max = 1000, message = "Remark must be at most 1000 characters")
        String remark
) {
}
