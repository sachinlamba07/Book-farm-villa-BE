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
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.repository.BookingRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

@Service
public class ReservationService {

    private static final BigDecimal ADVANCE_PERCENTAGE = new BigDecimal("30");
    private static final BigDecimal ROUNDING_UNIT = new BigDecimal("100");

    private final PropertyRepository propertyRepository;
    private final BookingRepository bookingRepository;
    private final BookingService bookingService;
    private final String upiVpa;
    private final String payeeName;

    public ReservationService(
            PropertyRepository propertyRepository,
            BookingRepository bookingRepository,
            BookingService bookingService,
            @Value("${app.payment.upi-vpa}") String upiVpa,
            @Value("${app.payment.upi-payee-name}") String payeeName
    ) {
        this.propertyRepository = propertyRepository;
        this.bookingRepository = bookingRepository;
        this.bookingService = bookingService;
        this.upiVpa = upiVpa;
        this.payeeName = payeeName;
    }

    @Transactional(readOnly = true)
    public ReservationQuoteResponse quote(String propertyId) {
        Property property = getActiveProperty(propertyId);
        BigDecimal startingPrice = property.getStartingPrice();
        if (startingPrice == null || startingPrice.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("This property does not have a valid starting price.");
        }

        return new ReservationQuoteResponse(
                property.getId(),
                property.getTitle(),
                property.getType(),
                startingPrice,
                calculateAdvanceAmount(startingPrice),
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

        BigDecimal advanceAmount = calculateAdvanceAmount(startingPrice);
        BookingRequest bookingRequest = new BookingRequest(
                null,
                request.customerName().trim(),
                request.customerPhone().trim(),
                null,
                property.getId(),
                property.getType(),
                LocalDate.now(),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                List.of(),
                startingPrice,
                advanceAmount,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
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

    private Property getActiveProperty(String propertyId) {
        Property property = propertyRepository.findById(propertyId)
                .orElseThrow(() -> ResourceNotFoundException.of("Property", propertyId));
        if (property.getStatus() != ListingStatus.ACTIVE) {
            throw new BadRequestException("This property is not available for reservation.");
        }
        return property;
    }

    private BigDecimal calculateAdvanceAmount(BigDecimal startingPrice) {
        BigDecimal advance = startingPrice
                .multiply(ADVANCE_PERCENTAGE)
                .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
        return advance
                .divide(ROUNDING_UNIT, 0, RoundingMode.HALF_UP)
                .multiply(ROUNDING_UNIT);
    }
}
