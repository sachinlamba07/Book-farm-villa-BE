package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.BookingRequest;
import com.bookfarmvilla.dto.request.ReservationRequest;
import com.bookfarmvilla.dto.request.PublicCouponValidateRequest;
import com.bookfarmvilla.dto.response.BookingResponse;
import com.bookfarmvilla.dto.response.PeakPricingQuoteResponse;
import com.bookfarmvilla.dto.response.PublicCouponValidateResponse;
import com.bookfarmvilla.dto.response.ReservationQuoteResponse;
import com.bookfarmvilla.dto.response.ReservationResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.CreatorCoupon;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;
import com.bookfarmvilla.entity.enums.Role;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.exception.DuplicateResourceException;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.repository.BookingRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import com.bookfarmvilla.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

@Service
public class ReservationService {

    private final PropertyRepository propertyRepository;
    private final BookingRepository bookingRepository;
    private final BookingService bookingService;
    private final PropertyAvailabilityService availabilityService;
    private final PeakPricingService peakPricingService;
    private final String upiVpa;
    private final String payeeName;
    private PromoPartnerService promoPartnerService;
    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;

    @Autowired(required = false)
    void setPromoDependencies(
            PromoPartnerService promoPartnerService,
            UserRepository userRepository,
            PasswordEncoder passwordEncoder
    ) {
        this.promoPartnerService = promoPartnerService;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    public ReservationService(
            PropertyRepository propertyRepository,
            BookingRepository bookingRepository,
            BookingService bookingService,
            PropertyAvailabilityService availabilityService,
            PeakPricingService peakPricingService,
            @Value("${app.payment.upi-vpa}") String upiVpa,
            @Value("${app.payment.upi-payee-name}") String payeeName
    ) {
        this.propertyRepository = propertyRepository;
        this.bookingRepository = bookingRepository;
        this.bookingService = bookingService;
        this.availabilityService = availabilityService;
        this.peakPricingService = peakPricingService;
        this.upiVpa = upiVpa;
        this.payeeName = payeeName;
    }

    @Transactional(readOnly = true)
    public ReservationQuoteResponse quote(
            String propertyId,
            LocalDate checkInDate,
            LocalDate checkOutDate
    ) {
        return quote(propertyId, checkInDate, checkOutDate, null);
    }

    @Transactional(readOnly = true)
    public ReservationQuoteResponse quote(
            String propertyId,
            LocalDate checkInDate,
            LocalDate checkOutDate,
            Integer guests
    ) {
        return quote(propertyId, checkInDate, checkOutDate, guests, null, null, null);
    }

    @Transactional(readOnly = true)
    public ReservationQuoteResponse quote(
            String propertyId,
            LocalDate checkInDate,
            LocalDate checkOutDate,
            Integer guests,
            String couponCode,
            String customerPhone,
            String customerEmail
    ) {
        Property property = getActiveProperty(propertyId);
        validateDateRange(checkInDate, checkOutDate);
        // Booked or partner-blocked dates cannot be quoted on the website
        // either. Read-only check here (no row lock); submit() re-checks
        // with the locking guard before creating the booking.
        if (!availabilityService.bookedDates(property.getId(), checkInDate, checkOutDate.minusDays(1))
                .bookedDates().isEmpty()) {
            throw new DuplicateResourceException(
                    "These dates are not available for this property. Please choose different dates.");
        }
        validateGuests(property, guests);

        PeakPricingQuoteResponse pricing = peakPricingService.buildQuote(property, checkInDate, checkOutDate);
        BigDecimal discount = BigDecimal.ZERO;
        BigDecimal grandTotal = pricing.grandTotal();
        BigDecimal advance = pricing.advanceAmount();
        BigDecimal balance = pricing.balanceAmount();
        String appliedCode = null;
        boolean couponApplied = false;
        String couponMessage = null;

        if (couponCode != null && !couponCode.isBlank() && promoPartnerService != null) {
            PublicCouponValidateResponse validated = promoPartnerService.validatePublicCoupon(
                    new PublicCouponValidateRequest(
                            couponCode,
                            property.getId(),
                            checkInDate,
                            checkOutDate,
                            guests,
                            pricing.grandTotal(),
                            BigDecimal.ZERO,
                            customerPhone,
                            customerEmail));
            couponApplied = validated.valid();
            couponMessage = validated.message();
            if (validated.valid()) {
                appliedCode = validated.code();
                discount = validated.discountAmount();
                grandTotal = validated.totalAfterDiscount();
                advance = validated.advanceAmount();
                balance = validated.balanceAmount();
            }
        }

        return new ReservationQuoteResponse(
                property.getId(),
                property.getTitle(),
                property.getType(),
                pricing.basePrice(),
                pricing.grandTotal(),
                0,
                BigDecimal.ZERO,
                grandTotal,
                advance,
                pricing.numberOfNights(),
                upiVpa,
                payeeName,
                pricing.checkInDate(),
                pricing.checkOutDate(),
                pricing.numberOfNights(),
                pricing.baseTotal(),
                pricing.peakUpliftTotal(),
                grandTotal,
                balance,
                pricing.advancePercentage(),
                pricing.advanceRounding(),
                pricing.effectiveWeekendPercentage(),
                pricing.checkInTime(),
                pricing.checkOutTime(),
                pricing.nights(),
                discount,
                appliedCode,
                couponApplied,
                couponMessage
        );
    }

    /**
     * Creates a direct UPI reservation. Always recalculates the peak pricing quote
     * and any creator coupon discount strictly server-side (never trusts any
     * client-supplied total, advance, or discount) and persists the immutable
     * pricing snapshot with the booking.
     */
    @Transactional
    public ReservationResponse submit(ReservationRequest request) {
        Property property = getActiveProperty(request.propertyId());
        String transactionReference = request.transactionReference().trim();
        if (bookingRepository.existsByTransactionReference(transactionReference)) {
            throw new BadRequestException("This transaction reference has already been submitted.");
        }

        validateDateRange(request.checkInDate(), request.checkOutDate());
        availabilityService.assertAvailable(property.getId(), request.checkInDate(), request.checkOutDate());
        validateGuests(property, request.guests());

        // Always recalculate strictly server-side at booking creation time.
        PeakPricingQuoteResponse pricing = peakPricingService.buildQuote(
                property, request.checkInDate(), request.checkOutDate());

        BigDecimal serverDiscount = BigDecimal.ZERO;
        BigDecimal finalGrandTotal = pricing.grandTotal();
        BigDecimal finalAdvance = pricing.advanceAmount();
        CreatorCoupon appliedCoupon = null;
        User customerUser = null;
        String customerEmail = request.customerEmail() == null || request.customerEmail().isBlank()
                ? null : request.customerEmail().trim().toLowerCase();

        if (request.couponCode() != null && !request.couponCode().isBlank() && promoPartnerService != null) {
            String normalizedPhone = MobileAuthService.normalizePhoneSafe(request.customerPhone());
            if (normalizedPhone == null) {
                throw new BadRequestException("Enter a valid phone number to apply a coupon.");
            }
            customerUser = findOrCreateGuestCustomer(request.customerName().trim(), normalizedPhone);
            appliedCoupon = promoPartnerService.lockAndValidateForBooking(
                    request.couponCode(),
                    pricing.grandTotal(),
                    customerUser,
                    normalizedPhone,
                    customerEmail);
            serverDiscount = PromoPartnerService.computeApplicableDiscount(
                    appliedCoupon.getDiscountAmount(), pricing.grandTotal());
            finalGrandTotal = pricing.grandTotal().subtract(serverDiscount).max(BigDecimal.ZERO);
            finalAdvance = peakPricingService.calculateAdvanceAmount(
                    finalGrandTotal, pricing.advancePercentage(), pricing.advanceRounding());
        }

        BookingRequest bookingRequest = new BookingRequest(
                null,
                request.customerName().trim(),
                request.customerPhone().trim(),
                customerEmail,
                property.getId(),
                property.getType(),
                PeakPricingService.todayIst(),
                request.checkInDate(),
                request.checkOutDate(),
                LocalTime.of(14, 0),
                LocalTime.of(11, 0),
                null,
                null,
                null,
                List.of(),
                finalGrandTotal,
                finalAdvance,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                serverDiscount,
                BigDecimal.ZERO,
                "UPI",
                transactionReference,
                "Direct UPI reservation. Payment pending admin verification.",
                BookingStatus.PENDING,
                PaymentStatus.UNPAID
        );

        BookingResponse booking;
        if (appliedCoupon != null) {
            booking = bookingService.createWithPricingSnapshot(
                    bookingRequest, pricing, appliedCoupon.getCode(), customerUser, serverDiscount, finalAdvance);
            Booking bookingEntity = bookingRepository.findById(booking.id())
                    .orElseThrow(() -> ResourceNotFoundException.of("Booking", booking.id()));
            promoPartnerService.recordBookingRedemption(
                    appliedCoupon, bookingEntity, customerUser,
                    request.customerPhone(), customerEmail, serverDiscount);
        } else {
            booking = bookingService.createWithPricingSnapshot(bookingRequest, pricing);
        }
        return new ReservationResponse(
                booking.id(),
                booking.bookingNumber(),
                finalAdvance,
                booking.status(),
                booking.paymentStatus(),
                "UTR submitted. Admin will verify the bank credit and confirm the payment."
        );
    }

    private User findOrCreateGuestCustomer(String name, String normalizedPhone) {
        return userRepository.findFirstByPhoneInOrderByCreatedAtAsc(List.of(
                        normalizedPhone, "+91" + normalizedPhone, "91" + normalizedPhone))
                .orElseGet(() -> {
                    User guest = new User();
                    guest.setName(name.isBlank() ? "Guest" : name);
                    guest.setEmail(normalizedPhone + "@mobile.bookfarmvilla.local");
                    guest.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));
                    guest.setPhone(normalizedPhone);
                    guest.setRole(Role.GUEST);
                    return userRepository.save(guest);
                });
    }

    private void validateGuests(Property property, Integer guests) {
        if (guests == null) {
            return;
        }
        if (guests < 1) {
            throw new BadRequestException("Guests must be at least 1.");
        }
        if (property.getCapacity() != null && property.getCapacity() > 0
                && guests > property.getCapacity()) {
            throw new BadRequestException(
                    "This property can take at most " + property.getCapacity() + " guests.");
        }
    }

    private Property getActiveProperty(String propertyId) {
        Property property = propertyRepository.findById(propertyId)
                .orElseThrow(() -> ResourceNotFoundException.of("Property", propertyId));
        if (property.getStatus() != ListingStatus.ACTIVE) {
            throw new BadRequestException("This property is not available for reservation.");
        }
        return property;
    }

    private void validateDateRange(LocalDate checkInDate, LocalDate checkOutDate) {
        if (checkInDate == null || checkOutDate == null) {
            throw new BadRequestException("Check-in and check-out dates are required.");
        }
        if (checkInDate.isBefore(PeakPricingService.todayIst())) {
            throw new BadRequestException("Check-in date cannot be in the past.");
        }
        if (!checkOutDate.isAfter(checkInDate)) {
            throw new BadRequestException("Check-out date must be after check-in date.");
        }
    }
}
