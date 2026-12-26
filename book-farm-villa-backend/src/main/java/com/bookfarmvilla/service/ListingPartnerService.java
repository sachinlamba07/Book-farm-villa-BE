package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.CreateListingPartnerRequest;
import com.bookfarmvilla.dto.request.ListingPartnerPropertyRequest;
import com.bookfarmvilla.dto.request.PropertyRequest;
import com.bookfarmvilla.dto.request.ResetListingPartnerPasswordRequest;
import com.bookfarmvilla.dto.response.ListingPartnerAccountResponse;
import com.bookfarmvilla.dto.response.ListingPartnerBookingHistoryResponse;
import com.bookfarmvilla.dto.response.ListingPartnerPropertyResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.PropertyImage;
import com.bookfarmvilla.entity.ReferralEarning;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.entity.enums.PropertyType;
import com.bookfarmvilla.entity.enums.ReferralEarningSource;
import com.bookfarmvilla.entity.enums.Role;
import com.bookfarmvilla.exception.AccountLockedException;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.exception.DuplicateResourceException;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.repository.BookingRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import com.bookfarmvilla.repository.ReferralEarningRepository;
import com.bookfarmvilla.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * BFV Listing Partner: admin-managed accounts (role LISTING_PARTNER in
 * the existing users table, email + password login, mobile is the
 * earning identity) plus the listing partner app's property submission,
 * own listed properties and booking history with the 1% listing earning.
 *
 * A submitted property goes to PENDING_APPROVAL (Waiting for Approval in
 * the official Admin page); approve makes it ACTIVE on website + app.
 * The owner is found/created by owner mobile (separate from the
 * submitter) so the owner can later log in with that number in Partner
 * Mode; the submitter is auto-attached as listing referrer, which is
 * the same field/mechanism admin uses to attach a listing referrer
 * (PUT /api/admin/referral/properties/{id}/listing-referrer), so the
 * existing 1% earning recording applies unchanged.
 */
@Service
public class ListingPartnerService {

    private final UserRepository userRepository;
    private final PropertyRepository propertyRepository;
    private final BookingRepository bookingRepository;
    private final ReferralEarningRepository referralEarningRepository;
    private final PropertyService propertyService;
    private final MobilePartnerService mobilePartnerService;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    @Autowired
    public ListingPartnerService(UserRepository userRepository,
                                 PropertyRepository propertyRepository,
                                 BookingRepository bookingRepository,
                                 ReferralEarningRepository referralEarningRepository,
                                 PropertyService propertyService,
                                 MobilePartnerService mobilePartnerService,
                                 PasswordEncoder passwordEncoder) {
        this(userRepository, propertyRepository, bookingRepository, referralEarningRepository,
                propertyService, mobilePartnerService, passwordEncoder, Clock.systemUTC());
    }

    ListingPartnerService(UserRepository userRepository,
                          PropertyRepository propertyRepository,
                          BookingRepository bookingRepository,
                          ReferralEarningRepository referralEarningRepository,
                          PropertyService propertyService,
                          MobilePartnerService mobilePartnerService,
                          PasswordEncoder passwordEncoder,
                          Clock clock) {
        this.userRepository = userRepository;
        this.propertyRepository = propertyRepository;
        this.bookingRepository = bookingRepository;
        this.referralEarningRepository = referralEarningRepository;
        this.propertyService = propertyService;
        this.mobilePartnerService = mobilePartnerService;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    // ---- Admin: listing partner accounts ----

    /**
     * Public sign-up from the BFV Listing Partner app. The account is
     * created WAITING: login stays blocked until admin approves it.
     * Same validation and duplicate checks as admin creation.
     */
    @Transactional
    public ListingPartnerAccountResponse signUp(CreateListingPartnerRequest request) {
        return createListingPartner(request, "WAITING");
    }

    @Transactional
    public ListingPartnerAccountResponse createAccount(CreateListingPartnerRequest request) {
        return createListingPartner(request, "APPROVED");
    }

    private ListingPartnerAccountResponse createListingPartner(
            CreateListingPartnerRequest request, String approvalStatus) {
        String email = request.email().trim().toLowerCase();
        if (userRepository.existsByEmail(email)) {
            throw new DuplicateResourceException("An account with this email already exists");
        }
        String mobile = MobileAuthService.normalizePhone(request.mobile());
        if (userRepository.findByPhone(mobile).isPresent()) {
            throw new DuplicateResourceException("An account with this mobile already exists");
        }
        User user = new User();
        user.setName(request.name().trim());
        user.setEmail(email);
        user.setPhone(mobile);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole(Role.LISTING_PARTNER);
        user.setAccountClosed(false);
        user.setListingApprovalStatus(approvalStatus);
        return toAccountResponse(userRepository.save(user));
    }

    @Transactional(readOnly = true)
    public List<ListingPartnerAccountResponse> listAccounts() {
        return userRepository.findByRoleOrderByCreatedAtDesc(Role.LISTING_PARTNER).stream()
                .map(this::toAccountResponse)
                .toList();
    }

    /** Sign-ups waiting for admin approval, newest first. */
    @Transactional(readOnly = true)
    public List<ListingPartnerAccountResponse> listWaitingAccounts() {
        return userRepository.findByRoleAndListingApprovalStatusOrderByCreatedAtDesc(
                        Role.LISTING_PARTNER, "WAITING").stream()
                .map(this::toAccountResponse)
                .toList();
    }

    /** Approve a waiting sign-up: login opens. */
    @Transactional
    public ListingPartnerAccountResponse approveAccount(String id) {
        User user = findListingPartner(id);
        user.setListingApprovalStatus("APPROVED");
        user.setAccountClosed(false);
        user.setFailedLoginAttempts(0);
        return toAccountResponse(userRepository.save(user));
    }

    /** Reject a waiting sign-up: login stays blocked, data retained. */
    @Transactional
    public ListingPartnerAccountResponse rejectAccount(String id) {
        User user = findListingPartner(id);
        user.setListingApprovalStatus("REJECTED");
        user.setAccountClosed(true);
        return toAccountResponse(userRepository.save(user));
    }

    @Transactional
    public ListingPartnerAccountResponse resetPassword(String id, ResetListingPartnerPasswordRequest request) {
        User user = findListingPartner(id);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setFailedLoginAttempts(0);
        return toAccountResponse(userRepository.save(user));
    }

    /** Close: account cannot log in (password or OTP) until activated; data retained. */
    @Transactional
    public ListingPartnerAccountResponse closeAccount(String id) {
        User user = findListingPartner(id);
        user.setAccountClosed(true);
        return toAccountResponse(userRepository.save(user));
    }

    @Transactional
    public ListingPartnerAccountResponse activateAccount(String id) {
        User user = findListingPartner(id);
        user.setAccountClosed(false);
        user.setListingApprovalStatus("APPROVED");
        user.setFailedLoginAttempts(0);
        return toAccountResponse(userRepository.save(user));
    }

    private User findListingPartner(String id) {
        return userRepository.findById(id)
                .filter(user -> user.getRole() == Role.LISTING_PARTNER)
                .orElseThrow(() -> ResourceNotFoundException.of("Listing partner", id));
    }

    private ListingPartnerAccountResponse toAccountResponse(User user) {
        return new ListingPartnerAccountResponse(
                user.getId(), user.getName(), user.getEmail(), user.getPhone(),
                user.getRole(), user.isAccountClosed(),
                !user.isAccountClosed() && "APPROVED".equals(user.getListingApprovalStatus()),
                user.getListingApprovalStatus(),
                "WAITING".equals(user.getListingApprovalStatus()),
                user.getCreatedAt());
    }

    // ---- Listing partner app ----

    /**
     * Submit a property: PENDING_APPROVAL, public title is the next team
     * code for the type, owner found/created by owner mobile, venue
     * contact stored, submitter auto-attached as listing referrer.
     */
    @Transactional
    public ListingPartnerPropertyResponse submitProperty(String userId, ListingPartnerPropertyRequest request) {
        User submitter = requireActiveListingPartner(userId);
        String ownerMobile = MobileAuthService.normalizePhone(request.ownerMobile());
        String contactMobile = request.contactMobile() == null || request.contactMobile().isBlank()
                ? ownerMobile
                : MobileAuthService.normalizePhone(request.contactMobile());
        User owner = findOrCreateOwner(ownerMobile, request.ownerName());

        String codeTitle = mobilePartnerService.nextCodeTitle(request.type().canonical());
        var created = propertyService.create(new PropertyRequest(
                null, null, codeTitle, request.originalPropertyName().trim(), request.description(),
                request.type(), request.address(), request.city(),
                request.latitude(), request.longitude(),
                request.price(), request.price(), request.capacity(),
                contactMobile, ListingStatus.PENDING_APPROVAL, null,
                request.amenities(), request.imageUrls()));
        Property property = propertyRepository.findById(created.id())
                .orElseThrow(() -> ResourceNotFoundException.of("Property", created.id()));
        property.setOwnerUser(owner);
        property.setOwnerName(blankToNull(request.ownerName()));
        property.setContactName(blankToNull(request.contactName()));
        property.setArea(blankToNull(request.area()));
        property.setWeekendPrice(request.weekendPrice());
        property.setMinGuests(request.minGuests());
        property.setExtraGuestPrice(request.extraGuestPrice());
        property.setBedrooms(request.bedrooms());
        property.setPricePerPlate(request.pricePerPlate() != null
                ? request.pricePerPlate()
                : request.type().canonical() == PropertyType.WEDDING_LAWN);
        property.setListingReferrerUser(submitter);
        property.setListingReferrerPhone(submitter.getPhone());
        return toPropertyResponse(propertyRepository.save(property));
    }

    @Transactional(readOnly = true)
    public List<ListingPartnerPropertyResponse> listOwnProperties(String userId) {
        requireActiveListingPartner(userId);
        return propertyRepository.findByListingReferrerUserId(userId).stream()
                .map(this::toPropertyResponse)
                .toList();
    }

    /**
     * Bookings on properties this listing partner listed, with the 1%
     * earning. Uses the recorded listing earning row when one exists;
     * otherwise computes it with the same venue-amount / availability
     * logic MobileReferralService uses when recording earnings.
     */
    @Transactional(readOnly = true)
    public List<ListingPartnerBookingHistoryResponse> bookingHistory(String userId) {
        requireActiveListingPartner(userId);
        Instant now = clock.instant();
        Map<String, ReferralEarning> earningByBookingId = referralEarningRepository
                .findByEarnerUserId(userId).stream()
                .filter(earning -> earning.getSourceType() == ReferralEarningSource.LISTING)
                .collect(Collectors.toMap(
                        earning -> earning.getBooking().getId(), earning -> earning, (a, b) -> a));
        return bookingRepository.findByPropertyListingReferrerUserId(userId).stream()
                .map(booking -> toHistoryResponse(booking, earningByBookingId.get(booking.getId()), now))
                .toList();
    }

    private ListingPartnerBookingHistoryResponse toHistoryResponse(
            Booking booking, ReferralEarning recorded, Instant now) {
        Property property = booking.getProperty();
        boolean cancelled = booking.getStatus() == BookingStatus.CANCELLED;
        BigDecimal venueAmount;
        BigDecimal earning;
        boolean available;
        if (recorded != null) {
            venueAmount = recorded.getVenueAmount();
            earning = cancelled ? BigDecimal.ZERO : recorded.getAmount();
            available = recorded.isAvailableAt(now);
        } else {
            venueAmount = MobileReferralService.venueAmount(booking);
            earning = cancelled ? BigDecimal.ZERO
                    : MobileReferralService.percentOf(venueAmount, MobileReferralService.LISTING_PERCENT);
            available = !cancelled && (booking.getStatus() == BookingStatus.COMPLETED
                    || !now.isBefore(MobileReferralService.availableAt(booking)));
        }
        String propertyName = property == null ? null
                : property.getOriginalPropertyName() != null && !property.getOriginalPropertyName().isBlank()
                        ? property.getOriginalPropertyName()
                        : property.getTitle();
        return new ListingPartnerBookingHistoryResponse(
                booking.getId(),
                property != null ? property.getId() : null,
                propertyName,
                property != null ? property.getTitle() : null,
                booking.getBookingDate(),
                booking.getCheckInDate(),
                booking.getCheckOutDate(),
                venueAmount,
                earning,
                available,
                booking.getStatus());
    }

    /** Role is enforced by @PreAuthorize; this also blocks a closed account's old token. */
    private User requireActiveListingPartner(String userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ResourceNotFoundException.of("User", userId));
        if (user.getRole() != Role.LISTING_PARTNER) {
            throw new BadRequestException("This account is not a listing partner account");
        }
        if (user.isAccountClosed()) {
            throw new AccountLockedException(
                    "This account is closed. Please contact BookFarmVilla support.");
        }
        if (!"APPROVED".equals(user.getListingApprovalStatus())) {
            throw new AccountLockedException(
                    "Your account is waiting for approval. Please wait for the BookFarmVilla team to approve it.");
        }
        return user;
    }

    /**
     * Owner login by mobile: reuse the existing account for that number
     * (never change its role/name), or create a placeholder GUEST account
     * the owner later claims by logging in with OTP on the same number.
     */
    private User findOrCreateOwner(String ownerMobile, String ownerName) {
        return userRepository.findByPhone(ownerMobile).orElseGet(() -> {
            User owner = new User();
            owner.setName(ownerName == null || ownerName.isBlank() ? "Property Owner" : ownerName.trim());
            // Placeholder unique email: the users table requires one (same
            // pattern as mobile OTP users); this address is never mailed to.
            owner.setEmail(ownerMobile + "@mobile.bookfarmvilla.local");
            owner.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));
            owner.setPhone(ownerMobile);
            owner.setRole(Role.GUEST);
            return userRepository.save(owner);
        });
    }

    private ListingPartnerPropertyResponse toPropertyResponse(Property property) {
        List<String> imageUrls = property.getImages().stream()
                .map(PropertyImage::getUrl)
                .toList();
        User owner = property.getOwnerUser();
        return new ListingPartnerPropertyResponse(
                property.getId(),
                property.getTitle(),
                property.getOriginalPropertyName(),
                property.getDescription(),
                property.getType(),
                property.getAddress(),
                property.getArea(),
                property.getCity(),
                property.getLatitude(),
                property.getLongitude(),
                property.getStartingPrice(),
                property.getWeekendPrice(),
                property.getCapacity(),
                property.getMinGuests(),
                property.getExtraGuestPrice(),
                property.getBedrooms(),
                property.getPricePerPlate(),
                property.getStatus(),
                imageUrls.isEmpty() ? null : imageUrls.get(0),
                imageUrls,
                property.getAmenities().stream().map(amenity -> amenity.getName()).sorted().toList(),
                property.getOwnerName() != null ? property.getOwnerName()
                        : owner != null ? owner.getName() : null,
                owner != null ? owner.getPhone() : null,
                property.getContactName(),
                property.getContactPhone(),
                property.getCreatedAt());
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
