package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.BookingRequest;
import com.bookfarmvilla.dto.request.ReservationRequest;
import com.bookfarmvilla.dto.response.BookingResponse;
import com.bookfarmvilla.dto.response.ReservationQuoteResponse;
import com.bookfarmvilla.dto.response.ReservationResponse;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.exception.DuplicateResourceException;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.repository.BookingRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import com.bookfarmvilla.util.PropertyPricing;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
public class ReservationService {

    private static final BigDecimal ADVANCE_PERCENTAGE = new BigDecimal("40");
    private static final BigDecimal ROUNDING_UNIT = new BigDecimal("100");

    private final PropertyRepository propertyRepository;
    private final BookingRepository bookingRepository;
    private final BookingService bookingService;
    private final PropertyAvailabilityService availabilityService;
    private final String upiVpa;
    private final String payeeName;

    public ReservationService(
            PropertyRepository propertyRepository,
            BookingRepository bookingRepository,
            BookingService bookingService,
            PropertyAvailabilityService availabilityService,
            @Value("${app.payment.upi-vpa}") String upiVpa,
            @Value("${app.payment.upi-payee-name}") String payeeName
    ) {
        this.propertyRepository = propertyRepository;
        this.bookingRepository = bookingRepository;
        this.bookingService = bookingService;
        this.availabilityService = availabilityService;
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
        Property property = getActiveProperty(propertyId);
        BigDecimal startingPrice = property.getStartingPrice();
        if (startingPrice == null || startingPrice.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("This property does not have a valid starting price.");
        }

        long numberOfDays = validateDateRange(checkInDate, checkOutDate);
        // Booked or partner-blocked dates cannot be quoted on the website
        // either. Read-only check here (no row lock); submit() re-checks
        // with the locking guard before creating the booking.
        if (!availabilityService.bookedDates(property.getId(), checkInDate, checkOutDate.minusDays(1))
                .bookedDates().isEmpty()) {
            throw new DuplicateResourceException(
                    "These dates are not available for this property. Please choose different dates.");
        }
        validateGuests(property, guests);
        BigDecimal venueAmount = PropertyPricing.venueAmount(
                property, checkInDate, checkOutDate, guests);
        int gstRate = PropertyPricing.gstRatePercent(property, venueAmount, numberOfDays);
        BigDecimal gstAmount = PropertyPricing.gstAmount(property, venueAmount, numberOfDays);
        // Customer total = venue amount + GST extra. Advance is 40% of
        // this GST-inclusive total; partner/referral/listing earnings
        // stay on the venue amount only (amount + discount - GST).
        BigDecimal totalAmount = venueAmount.add(gstAmount);

        return new ReservationQuoteResponse(
                property.getId(),
                property.getTitle(),
                property.getType(),
                startingPrice,
                venueAmount,
                gstRate,
                gstAmount,
                totalAmount,
                calculateAdvanceAmount(totalAmount),
                numberOfDays,
                upiVpa,
                payeeName
        );
    }

    @Transactional
    public ReservationResponse submit(ReservationRequest request) {
        Property property = getActiveProperty(request.propertyId());
        BigDecimal startingPrice = property.getStartingPrice();
        if (startingPrice == null || startingPrice.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("This property does not have a valid starting price.");
        }

        String transactionReference = request.transactionReference().trim();
        if (bookingRepository.existsByTransactionReference(transactionReference)) {
            throw new BadRequestException("This transaction reference has already been submitted.");
        }

        long numberOfDays = validateDateRange(request.checkInDate(), request.checkOutDate());
        availabilityService.assertAvailable(property.getId(), request.checkInDate(), request.checkOutDate());
        validateGuests(property, request.guests());
        BigDecimal venueAmount = PropertyPricing.venueAmount(
                property, request.checkInDate(), request.checkOutDate(), request.guests());
        BigDecimal gstAmount = PropertyPricing.gstAmount(property, venueAmount, numberOfDays);
        BigDecimal totalAmount = venueAmount.add(gstAmount);
        BigDecimal advanceAmount = calculateAdvanceAmount(totalAmount);
        BookingRequest bookingRequest = new BookingRequest(
                null,
                request.customerName().trim(),
                request.customerPhone().trim(),
                null,
                property.getId(),
                property.getType(),
                LocalDate.now(),
                request.checkInDate(),
                request.checkOutDate(),
                null,
                null,
                null,
                null,
                null,
                List.of(),
                totalAmount,
                advanceAmount,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                gstAmount,
                "UPI",
                transactionReference,
                "Direct UPI reservation. Payment pending admin verification.",
                BookingStatus.PENDING,
                PaymentStatus.UNPAID
        );

        BookingResponse booking = bookingService.create(bookingRequest);
        return new ReservationResponse(
                booking.id(),
                booking.bookingNumber(),
                advanceAmount,
                booking.status(),
                booking.paymentStatus(),
                "UTR submitted. Admin will verify the bank credit and confirm the payment."
        );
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

    private long validateDateRange(LocalDate checkInDate, LocalDate checkOutDate) {
        if (checkInDate == null || checkOutDate == null) {
            throw new BadRequestException("Check-in and check-out dates are required.");
        }
        if (checkInDate.isBefore(LocalDate.now())) {
            throw new BadRequestException("Check-in date cannot be in the past.");
        }
        if (!checkOutDate.isAfter(checkInDate)) {
            throw new BadRequestException("Check-out date must be after check-in date.");
        }
        return ChronoUnit.DAYS.between(checkInDate, checkOutDate);
    }

    private BigDecimal calculateAdvanceAmount(BigDecimal totalAmount) {
        BigDecimal advance = totalAmount
                .multiply(ADVANCE_PERCENTAGE)
                .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
        return advance
                .divide(ROUNDING_UNIT, 0, RoundingMode.HALF_UP)
                .multiply(ROUNDING_UNIT);
    }
}
