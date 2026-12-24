package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.response.MobilePartnerBookingResponse;
import com.bookfarmvilla.dto.response.MobilePartnerPropertyResponse;
import com.bookfarmvilla.dto.response.PageResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.repository.BookingRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/**
 * Partner Mode reads for the mobile app, scoped to the logged-in partner.
 *
 * Ownership link: properties.owner_user_id -> users.id (added by
 * V20__mobile_property_owner_link.sql; there was no property-to-owner link
 * before - partners is only an enquiry table and vendors are not linked to
 * properties). One login therefore works for both customer and Partner Mode.
 * A partner only sees properties assigned to their user id, and bookings on
 * those properties. Unassigned properties (owner_user_id NULL) appear for
 * nobody in Partner Mode until the team assigns an owner.
 */
@Service
public class MobilePartnerService {

    private final PropertyRepository propertyRepository;
    private final BookingRepository bookingRepository;

    public MobilePartnerService(PropertyRepository propertyRepository,
                                BookingRepository bookingRepository) {
        this.propertyRepository = propertyRepository;
        this.bookingRepository = bookingRepository;
    }

    @Transactional(readOnly = true)
    public PageResponse<MobilePartnerPropertyResponse> listOwnProperties(String userId, Pageable pageable) {
        Page<Property> page = propertyRepository.findByOwnerUserId(userId, unsorted(pageable));
        return PageResponse.from(page.map(this::toPropertyResponse));
    }

    @Transactional(readOnly = true)
    public PageResponse<MobilePartnerBookingResponse> listOwnBookings(String userId, Pageable pageable) {
        Page<Booking> page = bookingRepository.findByPropertyOwnerUserId(userId, unsorted(pageable));
        return PageResponse.from(page.map(this::toBookingResponse));
    }

    private MobilePartnerPropertyResponse toPropertyResponse(Property property) {
        return new MobilePartnerPropertyResponse(
                property.getId(),
                property.getSlug(),
                property.getTitle(),
                property.getType(),
                property.getCity(),
                property.getAddress(),
                property.getStartingPrice(),
                property.getEndingPrice(),
                property.getCapacity(),
                property.getContactPhone(),
                property.getStatus(),
                property.getRatingAverage(),
                property.getRatingCount(),
                property.getCreatedAt(),
                property.getModifiedAt());
    }

    private MobilePartnerBookingResponse toBookingResponse(Booking booking) {
        BigDecimal amount = booking.getAmount() != null ? booking.getAmount() : BigDecimal.ZERO;
        BigDecimal advance = booking.getAdvanceAmount() != null ? booking.getAdvanceAmount() : BigDecimal.ZERO;
        BigDecimal balance = amount.subtract(advance);
        if (balance.signum() < 0) {
            balance = BigDecimal.ZERO;
        }
        return new MobilePartnerBookingResponse(
                booking.getId(),
                booking.getBookingNumber(),
                booking.getCustomerName(),
                booking.getCustomerPhone(),
                booking.getProperty() != null ? booking.getProperty().getId() : null,
                booking.getProperty() != null ? booking.getProperty().getTitle() : null,
                booking.getListingType(),
                booking.getBookingDate(),
                booking.getCheckInDate(),
                booking.getCheckOutDate(),
                booking.getStartTime(),
                booking.getEndTime(),
                amount,
                advance,
                balance,
                booking.getStatus(),
                booking.getPaymentStatus(),
                booking.getCreatedAt(),
                booking.getModifiedAt());
    }

    /** Ordering is fixed in the repository query; client sort is ignored. */
    private Pageable unsorted(Pageable pageable) {
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
    }
}
