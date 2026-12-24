package com.bookfarmvilla.dto.request;

import com.bookfarmvilla.entity.enums.SupportTicketMode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Raise a support ticket from the app. Topic {@code CANCELLATION}
 * (customer mode only) requires {@code bookingId} of the customer's own
 * CONFIRMED booking - enforced in SupportTicketService, since customers
 * cannot cancel a booking directly. For other topics bookingId is
 * optional, but if sent it must be the customer's own booking (customer
 * mode) or a booking on the partner's own property (partner mode).
 */
public record CreateSupportTicketRequest(
        @NotNull(message = "Mode is required")
        SupportTicketMode mode,

        @NotBlank(message = "Topic is required")
        @Size(max = 60, message = "Topic must be at most 60 characters")
        String topic,

        @NotBlank(message = "Message is required")
        @Size(max = 2000, message = "Message must be at most 2000 characters")
        String message,

        String bookingId
) {
}
