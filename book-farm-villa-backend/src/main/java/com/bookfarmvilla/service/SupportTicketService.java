package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.CreateSupportTicketRequest;
import com.bookfarmvilla.dto.response.AdminSupportTicketResponse;
import com.bookfarmvilla.dto.response.PageResponse;
import com.bookfarmvilla.dto.response.SupportTicketResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.SupportTicket;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.SupportTicketMode;
import com.bookfarmvilla.entity.enums.SupportTicketStatus;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.exception.UnauthorizedException;
import com.bookfarmvilla.repository.BookingRepository;
import com.bookfarmvilla.repository.SupportTicketRepository;
import com.bookfarmvilla.repository.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Mobile app support tickets (Slice 5).
 *
 * One login is both customer and partner, so every own-ticket query is
 * scoped by user id AND mode: the customer list never shows partner
 * tickets and the other way round, even for the same user.
 *
 * Cancellation rule: customers cannot cancel a booking directly (there
 * is deliberately no cancel endpoint). They raise a ticket with topic
 * {@code CANCELLATION} in CUSTOMER mode with their own CONFIRMED booking
 * id compulsory; the team reads it and cancels from admin. Partner-mode
 * cancellation tickets are rejected - a partner cannot cancel a
 * customer's booking through support either.
 *
 * Status flow: RECEIVED -> IN_PROGRESS -> RESOLVED (admin), and the
 * ticket owner can reopen RESOLVED -> RECEIVED. Resolving records the
 * admin's id and a name snapshot. Resolved tickets are auto-deleted 72
 * hours after resolved_at via {@link #cleanupResolvedTickets()}; the
 * project has no scheduler yet (@EnableScheduling is not present
 * anywhere), so nothing calls it automatically until scheduling is
 * added - wire it to an hourly @Scheduled job then. Open tickets are
 * never auto-deleted.
 */
@Service
public class SupportTicketService {

    /** Topic value the app must send for a cancellation request. */
    public static final String CANCELLATION_TOPIC = "CANCELLATION";

    /** Resolved tickets are deleted this long after resolved_at. */
    static final Duration RESOLVED_RETENTION = Duration.ofHours(72);

    private final SupportTicketRepository ticketRepository;
    private final BookingRepository bookingRepository;
    private final UserRepository userRepository;
    private final Clock clock;
    private final PushNotificationService pushNotificationService;
    private InAppNotificationService inAppNotificationService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setInAppNotificationService(InAppNotificationService inAppNotificationService) {
        this.inAppNotificationService = inAppNotificationService;
    }

    public SupportTicketService(SupportTicketRepository ticketRepository,
                                BookingRepository bookingRepository,
                                UserRepository userRepository,
                                Clock clock,
                                PushNotificationService pushNotificationService) {
        this.ticketRepository = ticketRepository;
        this.bookingRepository = bookingRepository;
        this.userRepository = userRepository;
        this.clock = clock;
        this.pushNotificationService = pushNotificationService;
    }

    @Transactional
    public SupportTicketResponse createTicket(String userId, CreateSupportTicketRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UnauthorizedException("Authentication required"));
        String topic = request.topic().trim();
        String bookingId = blankToNull(request.bookingId());

        Booking booking = null;
        if (isCancellation(topic)) {
            booking = validateCancellation(userId, request.mode(), bookingId);
        } else if (bookingId != null) {
            booking = validateLinkedBooking(userId, request.mode(), bookingId);
        }

        SupportTicket ticket = new SupportTicket();
        ticket.setUser(user);
        ticket.setMode(request.mode());
        ticket.setTopic(topic);
        ticket.setMessage(request.message().trim());
        ticket.setBooking(booking);
        ticket.setStatus(SupportTicketStatus.RECEIVED);
        return toResponse(ticketRepository.save(ticket));
    }

    @Transactional(readOnly = true)
    public PageResponse<SupportTicketResponse> listOwnTickets(
            String userId, SupportTicketMode mode, Pageable pageable) {
        Page<SupportTicket> page = ticketRepository
                .findByUser_IdAndModeOrderByCreatedAtDesc(userId, mode, unsorted(pageable));
        return PageResponse.from(page.map(this::toResponse));
    }

    /** Owner reopens a resolved ticket: RESOLVED -> RECEIVED, resolver cleared. */
    @Transactional
    public SupportTicketResponse reopenTicket(String userId, String ticketId) {
        SupportTicket ticket = ticketRepository.findByIdAndUser_Id(ticketId, userId)
                .orElseThrow(() -> ResourceNotFoundException.of("Support ticket", ticketId));
        if (ticket.getStatus() != SupportTicketStatus.RESOLVED) {
            throw new BadRequestException("Only a resolved ticket can be reopened");
        }
        ticket.setStatus(SupportTicketStatus.RECEIVED);
        ticket.setResolvedAt(null);
        ticket.setResolvedByUser(null);
        ticket.setResolvedByName(null);
        return toResponse(ticketRepository.save(ticket));
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminSupportTicketResponse> listForAdmin(
            SupportTicketStatus status, SupportTicketMode mode, Pageable pageable) {
        Pageable page = unsorted(pageable);
        Page<SupportTicket> tickets;
        if (status != null && mode != null) {
            tickets = ticketRepository.findByStatusAndModeOrderByCreatedAtDesc(status, mode, page);
        } else if (status != null) {
            tickets = ticketRepository.findByStatusOrderByCreatedAtDesc(status, page);
        } else if (mode != null) {
            tickets = ticketRepository.findByModeOrderByCreatedAtDesc(mode, page);
        } else {
            tickets = ticketRepository.findAllByOrderByCreatedAtDesc(page);
        }
        return PageResponse.from(tickets.map(this::toAdminResponse));
    }

    /** RECEIVED -> IN_PROGRESS. A resolved ticket stays resolved until reopened. */
    @Transactional
    public AdminSupportTicketResponse markInProgress(String ticketId) {
        SupportTicket ticket = findTicket(ticketId);
        if (ticket.getStatus() == SupportTicketStatus.RESOLVED) {
            throw new BadRequestException(
                    "Ticket is already resolved; it can only be reopened by the customer/partner");
        }
        ticket.setStatus(SupportTicketStatus.IN_PROGRESS);
        SupportTicket saved = ticketRepository.save(ticket);
        pushNotificationService.notifyUser(saved.getUser().getId(),
                "Support update",
                "Our team is working on your support request.",
                java.util.Map.of("type", "SUPPORT_TICKET", "ticketId", saved.getId()));
        if (inAppNotificationService != null && saved.getUser() != null) {
            inAppNotificationService.notifySafely(
                    saved.getUser().getId(),
                    "SUPPORT_TICKET_UPDATED",
                    "Support update",
                    "Our team is working on your support ticket (" + saved.getTopic() + ").",
                    "SUPPORT_TICKET",
                    saved.getId());
        }
        return toAdminResponse(saved);
    }

    /**
     * RECEIVED/IN_PROGRESS -> RESOLVED, recording who resolved it.
     * Resolving an already-resolved ticket is a no-op so the original
     * resolver and the 72-hour deletion clock are never overwritten.
     */
    @Transactional
    public AdminSupportTicketResponse markResolved(String ticketId, String adminUserId) {
        SupportTicket ticket = findTicket(ticketId);
        if (ticket.getStatus() == SupportTicketStatus.RESOLVED) {
            return toAdminResponse(ticket);
        }
        User admin = userRepository.findById(adminUserId)
                .orElseThrow(() -> new UnauthorizedException("Authentication required"));
        ticket.setStatus(SupportTicketStatus.RESOLVED);
        ticket.setResolvedAt(Instant.now(clock));
        ticket.setResolvedByUser(admin);
        ticket.setResolvedByName(admin.getName());
        SupportTicket saved = ticketRepository.save(ticket);
        pushNotificationService.notifyUser(saved.getUser().getId(),
                "Support request resolved",
                "Your support request has been resolved. Open the app to see it.",
                java.util.Map.of("type", "SUPPORT_TICKET", "ticketId", saved.getId()));
        if (inAppNotificationService != null && saved.getUser() != null) {
            inAppNotificationService.notifySafely(
                    saved.getUser().getId(),
                    "SUPPORT_TICKET_RESOLVED",
                    "Support ticket resolved",
                    "Your support ticket (" + saved.getTopic() + ") has been resolved.",
                    "SUPPORT_TICKET",
                    saved.getId());
        }
        return toAdminResponse(saved);
    }

    /**
     * Deletes tickets resolved more than 72 hours ago and returns how
     * many were deleted. NOT scheduled yet: the project has no
     * @EnableScheduling, so call this from an hourly @Scheduled job once
     * scheduling is added (or manually) - until then resolved tickets
     * stay until this runs. Open tickets are never touched.
     */
    @Transactional
    public int cleanupResolvedTickets() {
        Instant cutoff = Instant.now(clock).minus(RESOLVED_RETENTION);
        return ticketRepository.deleteResolvedBefore(cutoff);
    }

    private Booking validateCancellation(String userId, SupportTicketMode mode, String bookingId) {
        if (mode != SupportTicketMode.CUSTOMER) {
            throw new BadRequestException(
                    "Cancellation tickets can only be raised in customer mode");
        }
        if (bookingId == null) {
            throw new BadRequestException(
                    "Please select the booking you want to cancel");
        }
        // Own booking only: another customer's booking id (or a booking
        // with no customer link) looks exactly like a missing booking.
        Booking booking = bookingRepository.findByIdAndCustomerUserId(bookingId, userId)
                .orElseThrow(() -> new BadRequestException(
                        "Selected booking was not found for your account"));
        if (booking.getStatus() != BookingStatus.CONFIRMED) {
            throw new BadRequestException(
                    "Only a confirmed booking can be sent for cancellation");
        }
        return booking;
    }

    /**
     * A booking linked to a non-cancellation ticket must still belong to
     * the caller: own booking in customer mode, a booking on the
     * partner's own property in partner mode.
     */
    private Booking validateLinkedBooking(String userId, SupportTicketMode mode, String bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new BadRequestException(
                        "Selected booking was not found for your account"));
        boolean own = switch (mode) {
            case CUSTOMER -> booking.getCustomerUser() != null
                    && userId.equals(booking.getCustomerUser().getId());
            case PARTNER -> booking.getProperty() != null
                    && booking.getProperty().getOwnerUser() != null
                    && userId.equals(booking.getProperty().getOwnerUser().getId());
            case LISTING -> booking.getProperty() != null
                    && booking.getProperty().getListingReferrerUser() != null
                    && userId.equals(booking.getProperty().getListingReferrerUser().getId());
        };
        if (!own) {
            throw new BadRequestException(
                    "Selected booking was not found for your account");
        }
        return booking;
    }

    private SupportTicket findTicket(String ticketId) {
        return ticketRepository.findById(ticketId)
                .orElseThrow(() -> ResourceNotFoundException.of("Support ticket", ticketId));
    }

    private boolean isCancellation(String topic) {
        return CANCELLATION_TOPIC.equalsIgnoreCase(topic);
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private Pageable unsorted(Pageable pageable) {
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
    }

    private SupportTicketResponse toResponse(SupportTicket ticket) {
        Booking booking = ticket.getBooking();
        return new SupportTicketResponse(
                ticket.getId(),
                ticket.getMode(),
                ticket.getTopic(),
                ticket.getMessage(),
                booking != null ? booking.getId() : null,
                booking != null ? booking.getBookingNumber() : null,
                ticket.getStatus(),
                ticket.getResolvedAt(),
                ticket.getResolvedByUser() != null ? ticket.getResolvedByUser().getId() : null,
                ticket.getResolvedByName(),
                ticket.getCreatedAt(),
                ticket.getModifiedAt());
    }

    private AdminSupportTicketResponse toAdminResponse(SupportTicket ticket) {
        Booking booking = ticket.getBooking();
        User user = ticket.getUser();
        return new AdminSupportTicketResponse(
                ticket.getId(),
                user != null ? user.getId() : null,
                user != null ? user.getName() : null,
                user != null ? user.getPhone() : null,
                ticket.getMode(),
                ticket.getTopic(),
                ticket.getMessage(),
                booking != null ? booking.getId() : null,
                booking != null ? booking.getBookingNumber() : null,
                ticket.getStatus(),
                ticket.getResolvedAt(),
                ticket.getResolvedByUser() != null ? ticket.getResolvedByUser().getId() : null,
                ticket.getResolvedByName(),
                ticket.getCreatedAt(),
                ticket.getModifiedAt());
    }
}
