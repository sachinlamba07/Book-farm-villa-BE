package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.LinkPropertyOwnerRequest;
import com.bookfarmvilla.dto.request.MobilePartnerPropertyRequest;
import com.bookfarmvilla.dto.request.PartnerPropertyPriceRequest;
import com.bookfarmvilla.dto.response.AdminPropertyOwnerResponse;
import com.bookfarmvilla.dto.request.PropertyRequest;
import com.bookfarmvilla.dto.response.MobilePartnerBookingResponse;
import com.bookfarmvilla.dto.response.MobilePartnerPropertyResponse;
import com.bookfarmvilla.dto.response.PageResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.entity.enums.PropertyType;
import com.bookfarmvilla.entity.enums.Role;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.repository.BookingRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import com.bookfarmvilla.repository.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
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
    private final PasswordEncoder passwordEncoder;

    public MobilePartnerService(PropertyRepository propertyRepository,
                                BookingRepository bookingRepository,
                                UserRepository userRepository,
                                PropertyService propertyService,
                                PasswordEncoder passwordEncoder) {
        this.propertyRepository = propertyRepository;
        this.bookingRepository = bookingRepository;
        this.userRepository = userRepository;
        this.propertyService = propertyService;
        this.passwordEncoder = passwordEncoder;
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
        applyContactName(property, request.contactName());
        property.setWeekendPrice(normalizeWeekendPrice(request.weekendPrice()));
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
        applyContactName(saved, request.contactName());
        saved.setWeekendPrice(normalizeWeekendPrice(request.weekendPrice()));
        return toPropertyResponse(propertyRepository.save(saved));
    }

    /**
     * Partner changes only the price of their own property (weekday +
     * optional weekend). Nothing else on the property is touched, so an
     * old website listing keeps its photos, description and amenities.
     * Another partner's property is treated as not found.
     */
    @Transactional
    @CacheEvict(cacheNames = { "flashSales", "propertySearch", "propertyV2Search", "propertyCards",
            "propertyDetails", "propertyDetailSummaries", "propertyV2Details", "propertyCities" },
            allEntries = true)
    public MobilePartnerPropertyResponse updateOwnPropertyPrice(String userId, String propertyId,
                                                                PartnerPropertyPriceRequest request) {
        Property property = propertyRepository.findById(propertyId)
                .filter(p -> p.getOwnerUser() != null && userId.equals(p.getOwnerUser().getId()))
                .orElseThrow(() -> ResourceNotFoundException.of("Property", propertyId));
        property.setStartingPrice(request.price());
        property.setEndingPrice(request.price());
        property.setWeekendPrice(normalizeWeekendPrice(request.weekendPrice()));
        return toPropertyResponse(propertyRepository.save(property));
    }

    /**
     * Admin links an existing property to a partner login by mobile
     * number (owner_user_id backfill for old website listings). After
     * linking, the partner sees the property in Partner Mode and can
     * update its calendar and price. If the number has never logged in,
     * a placeholder user is created the same way mobile OTP signup does,
     * so the partner's first OTP login with that number picks it up.
     * Re-linking to a different number simply moves the property.
     */
    @Transactional
    public AdminPropertyOwnerResponse linkPropertyOwner(String propertyId, LinkPropertyOwnerRequest request) {
        Property property = propertyRepository.findById(propertyId)
                .orElseThrow(() -> ResourceNotFoundException.of("Property", propertyId));
        String phone = MobileAuthService.normalizePhone(request.partnerMobile());
        User owner = userRepository.findByPhone(phone).orElseGet(() -> {
            User user = new User();
            user.setName(request.partnerName() == null || request.partnerName().isBlank()
                    ? "Partner" : request.partnerName().trim());
            user.setEmail(phone + "@mobile.bookfarmvilla.local");
            user.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));
            user.setPhone(phone);
            user.setRole(Role.GUEST);
            return userRepository.save(user);
        });
        property.setOwnerUser(owner);
        return toAdminOwnerResponse(propertyRepository.save(property));
    }

    /** Admin: properties not yet linked to any partner login. */
    @Transactional(readOnly = true)
    public PageResponse<AdminPropertyOwnerResponse> listUnassignedProperties(Pageable pageable) {
        Page<Property> page = propertyRepository.findByOwnerUserIsNullOrderByCreatedAtDesc(unsorted(pageable));
        return PageResponse.from(page.map(this::toAdminOwnerResponse));
    }

    private AdminPropertyOwnerResponse toAdminOwnerResponse(Property property) {
        User owner = property.getOwnerUser();
        return new AdminPropertyOwnerResponse(
                property.getId(),
                property.getTitle(),
                property.getCity(),
                property.getStatus(),
                property.getStartingPrice(),
                property.getWeekendPrice(),
                owner != null ? owner.getId() : null,
                owner != null ? owner.getName() : null,
                owner != null ? owner.getPhone() : null);
    }

    /**
     * Venue contact person name. A blank/absent value (older app builds)
     * never wipes the saved name; only a typed name replaces it.
     */
    private void applyContactName(Property property, String contactName) {
        if (contactName != null && !contactName.isBlank()) {
            property.setContactName(contactName.trim());
        }
    }

    /** Weekend price null/zero means "same as weekday price". */
    private BigDecimal normalizeWeekendPrice(BigDecimal weekendPrice) {
        return weekendPrice == null || weekendPrice.signum() <= 0 ? null : weekendPrice;
    }

    private PropertyRequest toPropertyRequest(String title, ListingStatus status,
                                              MobilePartnerPropertyRequest request) {
        UploadSecurity.validateCloudinaryImageUrls(request.imageUrls());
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
                property.getWeekendPrice(),
                property.getCapacity(),
                property.getOriginalPropertyName(),
                property.getContactName(),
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
