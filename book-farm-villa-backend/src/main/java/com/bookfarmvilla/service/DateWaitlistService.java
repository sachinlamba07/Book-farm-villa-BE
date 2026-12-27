package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.JoinWaitlistRequest;
import com.bookfarmvilla.dto.request.UpdateWaitlistStatusRequest;
import com.bookfarmvilla.dto.response.AdminWaitlistEntryResponse;
import com.bookfarmvilla.dto.response.BookedDatesResponse;
import com.bookfarmvilla.dto.response.WaitlistEntryResponse;
import com.bookfarmvilla.entity.DateWaitlistEntry;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.entity.enums.WaitlistStatus;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.exception.UnauthorizedException;
import com.bookfarmvilla.repository.DateWaitlistRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import com.bookfarmvilla.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Cancel-date waitlist (Phase 1, additive: new table and endpoints only,
 * the existing booking/cancel flow is untouched).
 *
 * A customer can join only for a date that is actually unavailable under
 * the existing {@link PropertyAvailabilityService} occupancy rule
 * (PENDING/CONFIRMED/COMPLETED bookings block their nights). If the date
 * is free the join is rejected - the customer should just book it.
 * Joining twice returns the existing entry (unique user+property+date);
 * a CLOSED entry reopens to WAITING on re-join. Every customer query is
 * scoped to the logged-in user id from the JWT principal.
 *
 * No automatic notification yet: the Firebase server setting is still
 * pending, so the team reads the admin list after a cancellation and
 * informs the customer manually, then marks the entry NOTIFIED.
 * TODO: send a push via PushNotificationService once Firebase is set.
 */
@Service
public class DateWaitlistService {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final DateWaitlistRepository waitlistRepository;
    private final PropertyRepository propertyRepository;
    private final UserRepository userRepository;
    private final PropertyAvailabilityService availabilityService;
    private final Clock clock;

    public DateWaitlistService(DateWaitlistRepository waitlistRepository,
                               PropertyRepository propertyRepository,
                               UserRepository userRepository,
                               PropertyAvailabilityService availabilityService,
                               Clock clock) {
        this.waitlistRepository = waitlistRepository;
        this.propertyRepository = propertyRepository;
        this.userRepository = userRepository;
        this.availabilityService = availabilityService;
        this.clock = clock;
    }

    @Transactional
    public WaitlistEntryResponse join(String userId, JoinWaitlistRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UnauthorizedException("Authentication required"));
        LocalDate date = request.date();
        if (date.isBefore(LocalDate.ofInstant(clock.instant(), INDIA))) {
            throw new BadRequestException("Please choose a future date.");
        }

        // Also validates the property exists and is ACTIVE (404 otherwise),
        // and resolves a slug to the real property id.
        BookedDatesResponse booked = availabilityService.bookedDates(
                request.propertyId(), date, date);
        String propertyId = booked.propertyId();

        var existing = waitlistRepository
                .findByUser_IdAndProperty_IdAndWaitlistDate(userId, propertyId, date);
        if (existing.isPresent()) {
            DateWaitlistEntry entry = existing.get();
            if (entry.getStatus() == WaitlistStatus.CLOSED) {
                entry.setStatus(WaitlistStatus.WAITING);
                entry = waitlistRepository.save(entry);
            }
            return toResponse(entry);
        }

        if (!booked.bookedDates().contains(date)) {
            throw new BadRequestException("This date is available. You can book it now.");
        }

        Property property = propertyRepository.findById(propertyId)
                .orElseThrow(() -> ResourceNotFoundException.of("Property", propertyId));
        DateWaitlistEntry entry = new DateWaitlistEntry();
        entry.setUser(user);
        entry.setProperty(property);
        entry.setWaitlistDate(date);
        entry.setStatus(WaitlistStatus.WAITING);
        return toResponse(waitlistRepository.save(entry));
    }

    @Transactional(readOnly = true)
    public List<WaitlistEntryResponse> listOwn(String userId) {
        return waitlistRepository
                .findByUser_IdOrderByWaitlistDateAscCreatedAtAsc(userId).stream()
                .map(DateWaitlistService::toResponse)
                .toList();
    }

    /** Own entry only; another customer's entry reads as not found. */
    @Transactional
    public void removeOwn(String userId, String entryId) {
        DateWaitlistEntry entry = waitlistRepository.findByIdAndUser_Id(entryId, userId)
                .orElseThrow(() -> ResourceNotFoundException.of("Waitlist entry", entryId));
        waitlistRepository.delete(entry);
    }

    @Transactional(readOnly = true)
    public List<AdminWaitlistEntryResponse> listForAdmin() {
        return waitlistRepository.findAllByOrderByWaitlistDateAscCreatedAtAsc().stream()
                .map(DateWaitlistService::toAdminResponse)
                .toList();
    }

    @Transactional
    public AdminWaitlistEntryResponse updateStatus(
            String entryId, UpdateWaitlistStatusRequest request) {
        DateWaitlistEntry entry = waitlistRepository.findById(entryId)
                .orElseThrow(() -> ResourceNotFoundException.of("Waitlist entry", entryId));
        entry.setStatus(request.status());
        return toAdminResponse(waitlistRepository.save(entry));
    }

    private static WaitlistEntryResponse toResponse(DateWaitlistEntry entry) {
        return new WaitlistEntryResponse(
                entry.getId(),
                entry.getProperty().getId(),
                entry.getWaitlistDate(),
                entry.getStatus(),
                entry.getCreatedAt());
    }

    private static AdminWaitlistEntryResponse toAdminResponse(DateWaitlistEntry entry) {
        Property property = entry.getProperty();
        User customer = entry.getUser();
        return new AdminWaitlistEntryResponse(
                entry.getId(),
                property.getId(),
                property.getSlug(),
                property.getTitle(),
                entry.getWaitlistDate(),
                entry.getStatus(),
                customer.getName(),
                customer.getPhone(),
                entry.getCreatedAt());
    }
}
