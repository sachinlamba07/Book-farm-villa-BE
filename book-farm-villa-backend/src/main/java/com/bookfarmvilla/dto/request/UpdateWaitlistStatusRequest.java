package com.bookfarmvilla.dto.request;

import com.bookfarmvilla.entity.enums.WaitlistStatus;
import jakarta.validation.constraints.NotNull;

/** Admin status change: WAITING, NOTIFIED or CLOSED. */
public record UpdateWaitlistStatusRequest(
        @NotNull(message = "Status is required")
        WaitlistStatus status
) {
}
