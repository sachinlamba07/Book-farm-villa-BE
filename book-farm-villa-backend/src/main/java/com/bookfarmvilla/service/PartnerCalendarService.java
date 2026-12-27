package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.response.PartnerBlockedDatesResponse;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.PropertyBlockedDate;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.repository.PropertyBlockedDateRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

/**
 * Partner Mode calendar: the owner blocks/opens dates of their own
 * property (venue closed or given offline). Blocked dates are stored in
 * {@code property_blocked_dates} and merged into the public booked-dates
 * response by {@link PropertyAvailabilityService}, so the customer app
 * and the website both show them unavailable and booking creation
 * rejects them. Another partner's property is treated as not found,
 * same as the other Partner Mode endpoints.
 */
@Service
public class PartnerCalendarService {

    /** Partner calendar shows at most 12 months ahead, like the app. */
    private static final long MAX_AHEAD_DAYS = 400;

    private final PropertyRepository propertyRepository;
    private final PropertyBlockedDateRepository blockedDateRepository;

    public PartnerCalendarService(PropertyRepository propertyRepository,
                                  PropertyBlockedDateRepository blockedDateRepository) {
        this.propertyRepository = propertyRepository;
        this.blockedDateRepository = blockedDateRepository;
    }

    @Transactional(readOnly = true)
    public PartnerBlockedDatesResponse listBlockedDates(String userId, String propertyId) {
        Property property = ownProperty(userId, propertyId);
        return response(property);
    }

    /** Block one date. Blocking an already-blocked date is a no-op. */
    @Transactional
    public PartnerBlockedDatesResponse blockDate(String userId, String propertyId, LocalDate date) {
        Property property = ownProperty(userId, propertyId);
        if (date == null) {
            throw new BadRequestException("Date is required.");
        }
        if (date.isBefore(LocalDate.now())) {
            throw new BadRequestException("Past dates cannot be blocked.");
        }
        if (date.isAfter(LocalDate.now().plusDays(MAX_AHEAD_DAYS))) {
            throw new BadRequestException("Dates can be blocked up to 12 months ahead only.");
        }
        if (blockedDateRepository.findByProperty_IdAndBlockedDate(property.getId(), date).isEmpty()) {
            PropertyBlockedDate blocked = new PropertyBlockedDate();
            blocked.setProperty(property);
            blocked.setBlockedDate(date);
            blockedDateRepository.save(blocked);
        }
        return response(property);
    }

    /** Open one blocked date. Opening a date that is not blocked is a no-op. */
    @Transactional
    public PartnerBlockedDatesResponse openDate(String userId, String propertyId, LocalDate date) {
        Property property = ownProperty(userId, propertyId);
        if (date == null) {
            throw new BadRequestException("Date is required.");
        }
        blockedDateRepository.deleteByProperty_IdAndBlockedDate(property.getId(), date);
        return response(property);
    }

    private Property ownProperty(String userId, String propertyId) {
        return propertyRepository.findById(propertyId)
                .filter(p -> p.getOwnerUser() != null && userId.equals(p.getOwnerUser().getId()))
                .orElseThrow(() -> ResourceNotFoundException.of("Property", propertyId));
    }

    private PartnerBlockedDatesResponse response(Property property) {
        List<LocalDate> dates = blockedDateRepository
                .findByProperty_IdAndBlockedDateBetweenOrderByBlockedDateAsc(
                        property.getId(), LocalDate.now(), LocalDate.now().plusDays(MAX_AHEAD_DAYS))
                .stream()
                .map(PropertyBlockedDate::getBlockedDate)
                .toList();
        return new PartnerBlockedDatesResponse(property.getId(), dates);
    }
}
