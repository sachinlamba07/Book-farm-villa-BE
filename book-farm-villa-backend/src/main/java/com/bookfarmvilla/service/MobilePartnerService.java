package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.MobilePartnerPropertyRequest;
import com.bookfarmvilla.dto.request.PropertyRequest;
import com.bookfarmvilla.dto.response.MobilePartnerBookingResponse;
import com.bookfarmvilla.dto.response.MobilePartnerPropertyResponse;
import com.bookfarmvilla.dto.response.PageResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.entity.enums.PropertyType;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.repository.BookingRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import com.bookfarmvilla.repository.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
    private final UserRepository userRepository;
    private final PropertyService propertyService;

    public MobilePartnerService(PropertyRepository propertyRepository,
                                BookingRepository bookingRepository,
                                UserRepository userRepository,
                                PropertyService propertyService) {
        this.propertyRepository = propertyRepository;
        this.bookingRepository = bookingRepository;
        this.userRepository = userRepository;
        this.propertyService = propertyService;
    }

    /**
     * Partner submits a new property from Partner Mode. It is saved with
     * status PENDING_APPROVAL so it appears in Waiting for Approval on the
     * official Admin page; approve makes it ACTIVE on website + app.
     * The public title is the next team code for the type (e.g.
     * "Farmhouse 1344"); the partner's original name is stored in
     * original_property_name, which public APIs never expose.
     * Owner is the logged-in partner (owner_user_id).
     */
    @Transactional
    public MobilePartnerPropertyResponse createOwnProperty(String userId, MobilePartnerPropertyRequest request) {
        User owner = userRepository.findById(userId)
                .orElseThrow(() -> ResourceNotFoundException.of("User", userId));
        String codeTitle = nextCodeTitle(request.type().canonical());
        var created = propertyService.create(toPropertyRequest(codeTitle, ListingStatus.PENDING_APPROVAL, request));
        Property property = propertyRepository.findById(created.id())
                .orElseThrow(() -> ResourceNotFoundException.of("Property", created.id()));
        property.setOwnerUser(owner);
        return toPropertyResponse(propertyRepository.save(property));
    }

    /**
     * Partner edits their own property. Title/code and approval status are
     * kept; editing a REJECTED property sends it back to Waiting for
     * Approval. Another partner's property is treated as not found.
     */
    @Transactional
    public MobilePartnerPropertyResponse updateOwnProperty(String userId, String propertyId,
                                                           MobilePartnerPropertyRequest request) {
        Property property = propertyRepository.findById(propertyId)
                .filter(p -> p.getOwnerUser() != null && userId.equals(p.getOwnerUser().getId()))
                .orElseThrow(() -> ResourceNotFoundException.of("Property", propertyId));
        ListingStatus status = property.getStatus() == ListingStatus.REJECTED
                ? ListingStatus.PENDING_APPROVAL : property.getStatus();
        propertyService.update(propertyId, toPropertyRequest(property.getTitle(), status, request));
        Property saved = propertyRepository.findById(propertyId)
                .orElseThrow(() -> ResourceNotFoundException.of("Property", propertyId));
        return toPropertyResponse(saved);
    }

    private PropertyRequest toPropertyRequest(String title, ListingStatus status,
                                              MobilePartnerPropertyRequest request) {
        return new PropertyRequest(
                null, null, title, request.originalPropertyName(), request.description(),
                request.type(), request.address(), request.city(),
                request.latitude(), request.longitude(),
                request.price(), request.price(), request.capacity(),
                request.contactPhone(), status, null,
                request.amenities(), request.imageUrls());
    }

    /** Next public code for the type: highest existing number + 1. */
    public String nextCodeTitle(PropertyType type) {
        String prefix = switch (type) {
            case FARMHOUSE -> "Farmhouse ";
            case VILLA -> "Villa ";
            case HOLIDAY_HOME -> "HH ";
            case WEDDING_LAWN -> "Wedding Lawn ";
            case AIRBNB -> "HH ";
        };
        Pattern digits = Pattern.compile("(\\d+)\\s*$");
        int max = 0;
        for (String title : propertyRepository.findTitlesByType(type)) {
            if (title == null) continue;
            Matcher matcher = digits.matcher(title.trim());
            if (matcher.find()) {
                max = Math.max(max, Integer.parseInt(matcher.group(1)));
            }
        }
        return prefix + (max + 1);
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
