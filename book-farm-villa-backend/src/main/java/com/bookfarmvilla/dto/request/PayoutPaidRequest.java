package com.bookfarmvilla.dto.request;

import jakarta.validation.constraints.Size;

/** Admin marks a payout PAID. Remark is optional (e.g. bank reference). */
public record PayoutPaidRequest(
        @Size(max = 1000, message = "Remark must be at most 1000 characters")
        String remark
) {
}
