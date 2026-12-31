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
import com.bookfarmvilla.entity.PartnerEarning;
import com.bookfarmvilla.entity.ReferralEarning;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.entity.enums.PropertyType;
import com.bookfarmvilla.entity.enums.Role;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.repository.BookingRepository;
import com.bookfarmvilla.repository.PartnerEarningRepository;
import com.bookfarmvilla.repository.ReferralEarningRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import com.bookfarmvilla.repository.UserRepository;
import com.bookfarmvilla.util.EarningUnlock;
import com.bookfarmvilla.util.PropertyCode;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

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

    @org.springframework.beans.factory.annotation.Value("${app.cloudinary.cloud-name:}")
    private String cloudinaryCloudName;

    private final PropertyRepository propertyRepository;
    private final BookingRepository bookingRepository;
    private final UserRepository userRepository;
    private final PropertyService propertyService;
    private final PasswordEncoder passwordEncoder;
    private final PartnerEarningRepository partnerEarningRepository;
    private final ReferralEarningRepository referralEarningRepository;
    private final Clock clock;
    private InAppNotificationService inAppNotificationService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setInAppNotificationService(InAppNotificationService inAppNotificationService) {
        this.inAppNotificationService = inAppNotificationService;
    }

    public MobilePartnerService(PropertyRepository propertyRepository,
                                BookingRepository bookingRepository,
                                UserRepository userRepository,
                                PropertyService propertyService,
                                PasswordEncoder passwordEncoder,
                                PartnerEarningRepository partnerEarningRepository,
                                ReferralEarningRepository referralEarningRepository,
                                Clock clock) {
        this.propertyRepository = propertyRepository;
        this.bookingRepository = bookingRepository;
        this.userRepository = userRepository;
        this.propertyService = propertyService;
        this.passwordEncoder = passwordEncoder;
        this.partnerEarningRepository = partnerEarningRepository;
        this.referralEarningRepository = referralEarningRepository;
        this.clock = clock;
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
    @CacheEvict(cacheNames = { "flashSales", "propertySearch", "propertyV2Search", "propertyCards",
            "propertyDetails", "propertyDetailSummaries", "propertyV2Details", "propertyCities" },
            allEntries = true)
    public MobilePartnerPropertyResponse createOwnProperty(String userId, MobilePartnerPropertyRequest request) {
        User owner = userRepository.findById(userId)
                .orElseThrow(() -> ResourceNotFoundException.of("User", userId));
        String codeTitle = nextCodeTitle(request.type().canonical());
        var created = propertyService.create(toPropertyRequest(codeTitle, ListingStatus.PENDING_APPROVAL, request));
        Property property = propertyRepository.findById(created.id())
                .orElseThrow(() -> ResourceNotFoundException.of("Property", created.id()));
        property.setOwnerUser(owner);
        property.setOwnerMobile(normalizedPhoneOrNull(owner.getPhone()));
        applyArea(property, request.area());
        applyContactName(property, request.contactName());
        property.setWeekendPrice(normalizeWeekendPrice(request.weekendPrice()));
        applyPriceFields(property, request);
        return toPropertyResponse(propertyRepository.save(property));
    }

    /**
     * Partner edits their own property. Title/code and approval status are
     * kept; editing a REJECTED property sends it back to Waiting for
     * Approval. Another partner's property is treated as not found.
     */
    @Transactional
    @CacheEvict(cacheNames = { "flashSales", "propertySearch", "propertyV2Search", "propertyCards",
            "propertyDetails", "propertyDetailSummaries", "propertyV2Details", "propertyCities" },
            allEntries = true)
    public MobilePartnerPropertyResponse updateOwnProperty(String userId, String propertyId,
                                                           MobilePartnerPropertyRequest request) {
        Property property = propertyRepository.findById(propertyId)
                .filter(p -> p.getOwnerUser() != null && userId.equals(p.getOwnerUser().getId()))
                .orElseThrow(() -> ResourceNotFoundException.of("Property", propertyId));
        ListingStatus status = property.getStatus() == ListingStatus.REJECTED
                ? ListingStatus.PENDING_APPROVAL : property.getStatus();
        java.math.BigDecimal savedEndingPrice = property.getEndingPrice();
        propertyService.update(propertyId, toPropertyRequest(property.getTitle(), status, request));
        Property saved = propertyRepository.findById(propertyId)
                .orElseThrow(() -> ResourceNotFoundException.of("Property", propertyId));
        // Partner edit form has no ending-price field: never wipe the
        // website's saved ending price while editing other details.
        if (savedEndingPrice != null) {
            saved.setEndingPrice(savedEndingPrice);
        }
        applyArea(saved, request.area());
        applyContactName(saved, request.contactName());
        saved.setWeekendPrice(normalizeWeekendPrice(request.weekendPrice()));
        applyPriceFields(saved, request);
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
        property.setOwnerMobile(phone);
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
                property.getOwnerMobile() != null && !property.getOwnerMobile().isBlank()
                        ? property.getOwnerMobile()
                        : owner != null ? owner.getPhone() : null);
    }

    /**
     * Listing Partner app se listing karte waqt owner ka jo number dala
     * gaya tha, owner usi number se login kare to property uske Partner
     * Mode me aani hi chahiye. Agar owner_user_id link miss tha, ya woh
     * usi number ke duplicate placeholder account par tha, to login
     * wale account par property yahin jud jati hai. Sirf exact wahi
     * 10-digit number match hota hai - dusre ki property kabhi nahi
     * aayegi, aur jiska owner number alag hai woh property chhui bhi
     * nahi jati.
     */
    private void claimPropertiesByOwnerMobile(String userId) {
        User user = userRepository.findById(userId).orElse(null);
        if (user == null) {
            return;
        }
        String phone = normalizedPhoneOrNull(user.getPhone());
        if (phone == null) {
            return;
        }
        List<Property> submitted = propertyRepository.findByOwnerMobile(phone);
        if (submitted == null) {
            return;
        }
        for (Property property : submitted) {
            User linked = property.getOwnerUser();
            if (linked == null || !userId.equals(linked.getId())) {
                property.setOwnerUser(user);
                propertyRepository.save(property);
            }
        }
    }

    /** 10-digit mobile, ya number sahi format me na ho to null. */
    private String normalizedPhoneOrNull(String phone) {
        try {
            return MobileAuthService.normalizePhone(phone);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Venue contact person name. A blank/absent value (older app builds)
     * never wipes the saved name; only a typed name replaces it.
     */
    /** Blank area never wipes the saved area (old website data). */
    private void applyArea(Property property, String area) {
        if (area != null && !area.isBlank()) {
            property.setArea(area.trim());
        }
    }

    private void applyContactName(Property property, String contactName) {
        if (contactName != null && !contactName.isBlank()) {
            property.setContactName(contactName.trim());
        }
    }

    /** Weekend price null/zero means "same as weekday price". */
    /**
     * Minimum guests / extra-guest price / per-plate / bedrooms from the
     * Partner form. A field the client did not send (old app build) keeps
     * its saved value, so an edit can never wipe the price rule.
     */
    private void applyPriceFields(Property property, MobilePartnerPropertyRequest request) {
        if (request.minGuests() != null) {
            property.setMinGuests(request.minGuests());
        }
        if (request.extraGuestPrice() != null) {
            property.setExtraGuestPrice(request.extraGuestPrice());
        }
        if (request.bedrooms() != null && request.bedrooms() > 0) {
            property.setBedrooms(request.bedrooms());
        }
        if (request.pricePerPlate() != null) {
            property.setPricePerPlate(request.pricePerPlate());
        } else if (property.getPricePerPlate() == null) {
            property.setPricePerPlate(request.type().canonical()
                    == com.bookfarmvilla.entity.enums.PropertyType.WEDDING_LAWN);
        }
    }

    private BigDecimal normalizeWeekendPrice(BigDecimal weekendPrice) {
        return weekendPrice == null || weekendPrice.signum() <= 0 ? null : weekendPrice;
    }

    private PropertyRequest toPropertyRequest(String title, ListingStatus status,
                                              MobilePartnerPropertyRequest request) {
        UploadSecurity.validateCloudinaryImageUrls(request.imageUrls(), cloudinaryCloudName);
        return new PropertyRequest(
                null, null, title, request.originalPropertyName(), request.description(),
                request.type(), request.address(), request.city(),
                request.latitude(), request.longitude(),
                request.price(), request.price(), request.capacity(),
                request.contactPhone(), status, null,
                request.amenities(), request.imageUrls());
    }

    /**
     * Next public code for the type: highest existing number + 1.
     * Titles like "Farmhouse 1343 (2BHK)" and slugs like
     * "farmhouse-1343-2bhk-faridabad" both count, in every status, so
     * an already-registered code is never handed out again. The series
     * lock is held until the caller's transaction commits, so two
     * properties submitted at the same moment get different codes.
     * Callers must already be inside a transaction (partner create and
     * listing-partner submit both are).
     */
    public String nextCodeTitle(PropertyType type) {
        PropertyType series = type.canonical();
        propertyRepository.lockPropertyCodeSeries(PropertyCode.lockKey(series));
        List<String> titles = new ArrayList<>(propertyRepository.findTitlesByType(series));
        List<String> slugs = new ArrayList<>(propertyRepository.findSlugsByType(series));
        if (series == PropertyType.HOLIDAY_HOME) {
            // Legacy rows may still carry the deprecated AIRBNB type.
            titles.addAll(propertyRepository.findTitlesByType(PropertyType.AIRBNB));
            slugs.addAll(propertyRepository.findSlugsByType(PropertyType.AIRBNB));
        }
        return PropertyCode.nextTitle(series, titles, slugs);
    }

    /**
     * Partner taps Accept Booking: booking is already CONFIRMED, Accept only
     * records the partner has seen it (no Reject option). Idempotent - a
     * second tap keeps the first accepted time.
     */
    @Transactional
    public MobilePartnerBookingResponse acceptOwnBooking(String userId, String bookingId) {
        Booking booking = ownBooking(userId, bookingId);
        if (booking.getStatus() == BookingStatus.CANCELLED) {
            throw new BadRequestException("This booking is cancelled.");
        }
        if (booking.getStatus() != BookingStatus.CONFIRMED
                && booking.getStatus() != BookingStatus.COMPLETED) {
            throw new BadRequestException("This booking is not confirmed yet.");
        }
        if (booking.getPartnerAcceptedAt() == null) {
            booking.setPartnerAcceptedAt(clock.instant());
            bookingRepository.save(booking);
        }
        return toBookingResponse(booking);
    }

    /**
     * Partner taps Check-in when the guest reaches, on the booking day
     * (check-in date through check-out date, IST). Only the partner can do
     * this, only on their own property's confirmed booking. Idempotent.
     */
    @Transactional
    public MobilePartnerBookingResponse checkInOwnBooking(String userId, String bookingId) {
        Booking booking = ownBooking(userId, bookingId);
        if (booking.getPartnerCheckinAt() != null) {
            return toBookingResponse(booking);
        }
        if (booking.getStatus() != BookingStatus.CONFIRMED) {
            throw new BadRequestException("Check-in is available only on a confirmed booking.");
        }
        LocalDate start = booking.getCheckInDate() != null
                ? booking.getCheckInDate() : booking.getBookingDate();
        LocalDate end = booking.getCheckOutDate() != null ? booking.getCheckOutDate() : start;
        LocalDate today = LocalDate.now(clock.withZone(ZoneId.of("Asia/Kolkata")));
        if (today.isBefore(start)) {
            throw new BadRequestException("Check-in will open on the booking date.");
        }
        if (today.isAfter(end)) {
            throw new BadRequestException("This booking date has passed. Please contact Support.");
        }
        Instant now = clock.instant();
        booking.setPartnerCheckinAt(now);
        Booking saved = bookingRepository.save(booking);
        // Nitin rule (29 Dec): if the partner never taps Check-out,
        // every earning on the booking (partner locked 10%, Refer &
        // Earn, creator, Listing Partner 1%) opens automatically 36
        // hours after the booking (scheduled check-in) date/time,
        // whether Check-in was tapped or not. EarningUnlock computes
        // that at read time; the stored times are aligned here too.
        alignEarningsAt(saved, EarningUnlock.modelled(saved));
        return toBookingResponse(saved);
    }

    /**
     * Partner taps Check-out: booking becomes COMPLETED and every earning
     * on it opens immediately - partner locked 10%, Refer &amp; Earn,
     * creator and Listing Partner 1% (Nitin rule, 28 Dec). An earlier
     * modelled unlock time is kept, so a late tap never delays money
     * that was already due. Idempotent.
     */
    @Transactional
    public MobilePartnerBookingResponse checkOutOwnBooking(String userId, String bookingId) {
        Booking booking = ownBooking(userId, bookingId);
        if (booking.getPartnerCheckoutAt() != null) {
            return toBookingResponse(booking);
        }
        if (booking.getStatus() == BookingStatus.CANCELLED) {
            throw new BadRequestException("This booking is cancelled.");
        }
        if (booking.getPartnerCheckinAt() == null) {
            throw new BadRequestException("Please tap Check-in first.");
        }
        Instant now = clock.instant();
        booking.setPartnerCheckoutAt(now);
        booking.setStatus(BookingStatus.COMPLETED);
        bookingRepository.save(booking);
        unlockEarningsAt(booking, now);
        if (inAppNotificationService != null) {
            inAppNotificationService.notifyUnlockedForBooking(booking.getId());
        }
        return toBookingResponse(booking);
    }

    /**
     * Aligns stored unlock times exactly to the modelled 36-hour
     * time. Rows stored under the old rule can hold an earlier time;
     * aligning (not only moving earlier) keeps the stored value equal
     * to what EarningUnlock shows at read time.
     */
    private void alignEarningsAt(Booking booking, Instant opensAt) {
        partnerEarningRepository.findByBookingId(booking.getId()).ifPresent(earning -> {
            if (!opensAt.equals(earning.getLockedOpensAt())) {
                earning.setLockedOpensAt(opensAt);
                partnerEarningRepository.save(earning);
            }
        });
        for (ReferralEarning earning : referralEarningRepository.findByBookingId(booking.getId())) {
            if (!earning.isCancelled() && !opensAt.equals(earning.getAvailableAt())) {
                earning.setAvailableAt(opensAt);
                referralEarningRepository.save(earning);
            }
        }
    }

    /**
     * Opens every earning on this booking at {@code opensAt} at the
     * latest: partner locked 10% and all ReferralEarning rows (referral,
     * creator coupon, listing). Only ever moves an unlock time earlier,
     * never later.
     */
    private void unlockEarningsAt(Booking booking, Instant opensAt) {
        partnerEarningRepository.findByBookingId(booking.getId()).ifPresent(earning -> {
            if (opensAt.isBefore(earning.getLockedOpensAt())) {
                earning.setLockedOpensAt(opensAt);
                partnerEarningRepository.save(earning);
            }
        });
        for (ReferralEarning earning : referralEarningRepository.findByBookingId(booking.getId())) {
            if (!earning.isCancelled() && opensAt.isBefore(earning.getAvailableAt())) {
                earning.setAvailableAt(opensAt);
                referralEarningRepository.save(earning);
            }
        }
    }

    /**
     * Auto-complete (Nitin rule, 29 Dec): a confirmed booking whose
     * partner tapped Check-in and never tapped Check-out becomes
     * COMPLETED once the booking (scheduled check-in) date/time + 36
     * hours has passed, and its earnings open then (EarningUnlock
     * already opens the money at that moment at read time, tap or no
     * tap). partnerCheckoutAt stays null - the partner did not tap
     * it. Called hourly by BookingAutoCompleteScheduler and lazily
     * when the partner lists bookings, so it also happens if a
     * scheduled run was missed. Returns how many were completed.
     * Method name kept from the old 24-hour rule.
     */
    @Transactional
    public int completeBookingsCheckedInOver24Hours() {
        Instant now = clock.instant();
        LocalDate cutoffDate = LocalDate.ofInstant(
                now.minus(36, ChronoUnit.HOURS), ZoneId.of("Asia/Kolkata"));
        int completed = 0;
        for (Booking booking : bookingRepository.findAutoCompleteCandidates(
                BookingStatus.CONFIRMED, cutoffDate)) {
            if (booking.getPartnerCheckinAt() == null
                    || now.isBefore(EarningUnlock.modelled(booking))) {
                continue;
            }
            booking.setStatus(BookingStatus.COMPLETED);
            bookingRepository.save(booking);
            alignEarningsAt(booking, EarningUnlock.modelled(booking));
            completed++;
        }
        return completed;
    }

    /** Own booking by id or booking number; another partner's reads as not found. */
    private Booking ownBooking(String userId, String bookingId) {
        return bookingRepository.findOwnByIdOrNumber(bookingId, userId)
                .orElseThrow(() -> ResourceNotFoundException.of("Booking", bookingId));
    }

    @Transactional
    public PageResponse<MobilePartnerPropertyResponse> listOwnProperties(String userId, Pageable pageable) {
        claimPropertiesByOwnerMobile(userId);
        Page<Property> page = propertyRepository.findByOwnerUserId(userId, unsorted(pageable));
        return PageResponse.from(page.map(this::toPropertyResponse));
    }

    @Transactional
    public PageResponse<MobilePartnerBookingResponse> listOwnBookings(String userId, Pageable pageable) {
        claimPropertiesByOwnerMobile(userId);
        completeBookingsCheckedInOver24Hours();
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
                property.getModifiedAt(),
                property.getMinGuests(),
                property.getExtraGuestPrice(),
                property.getPricePerPlate(),
                property.getBedrooms(),
                property.getStatus() == ListingStatus.REJECTED ? property.getRejectionReason() : null,
                property.getDescription(),
                property.getArea(),
                property.getLatitude(),
                property.getLongitude(),
                property.getAmenities() == null ? List.of()
                        : property.getAmenities().stream()
                                .map(amenity -> amenity.getName())
                                .filter(name -> name != null && !name.isBlank())
                                .sorted().toList(),
                property.getImages() == null ? List.of()
                        : property.getImages().stream()
                                .map(image -> image.getUrl())
                                .filter(url -> url != null && !url.isBlank())
                                .toList(),
                property.getOwnerName(),
                property.getOwnerMobile());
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
                venueAmount(booking),
                gstRate(booking),
                booking.getGstAmount() != null ? booking.getGstAmount() : BigDecimal.ZERO,
                booking.getStatus(),
                booking.getPaymentStatus(),
                booking.getPartnerAcceptedAt(),
                booking.getPartnerCheckinAt(),
                booking.getPartnerCheckoutAt(),
                booking.getCreatedAt(),
                booking.getModifiedAt());
    }

    /** Venue amount excluding GST/coupon: amount + discount - GST. */
    private BigDecimal venueAmount(Booking booking) {
        BigDecimal amount = booking.getAmount() != null ? booking.getAmount() : BigDecimal.ZERO;
        BigDecimal discount = booking.getDiscountAmount() != null
                ? booking.getDiscountAmount() : BigDecimal.ZERO;
        BigDecimal gst = booking.getGstAmount() != null ? booking.getGstAmount() : BigDecimal.ZERO;
        return amount.add(discount).subtract(gst);
    }

    private int gstRate(Booking booking) {
        BigDecimal venue = venueAmount(booking);
        BigDecimal gst = booking.getGstAmount() != null ? booking.getGstAmount() : BigDecimal.ZERO;
        if (venue.signum() <= 0 || gst.signum() <= 0) {
            return 0;
        }
        return gst.multiply(new BigDecimal("100"))
                .divide(venue, 0, java.math.RoundingMode.HALF_UP).intValue();
    }

    /** Ordering is fixed in the repository query; client sort is ignored. */
    private Pageable unsorted(Pageable pageable) {
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
    }
}
