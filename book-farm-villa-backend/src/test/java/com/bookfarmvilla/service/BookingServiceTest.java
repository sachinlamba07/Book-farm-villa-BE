package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.BookingLineItemRequest;
import com.bookfarmvilla.dto.request.BookingRequest;
import com.bookfarmvilla.dto.response.BookingResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.BookingLineItem;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;
import com.bookfarmvilla.entity.enums.PropertyType;
import com.bookfarmvilla.repository.BookingRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import java.util.Optional;

@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private PropertyRepository propertyRepository;

    @Mock
    private InvoiceNumberService invoiceNumberService;

    @Mock
    private BookingNumberService bookingNumberService;

    @Mock
    private PartnerMoneyService partnerMoneyService;

    @Mock
    private MobileReferralService mobileReferralService;

    @Mock
    private PushNotificationService pushNotificationService;

    @Mock
    private PeakPricingService peakPricingService;

    @InjectMocks
    private BookingService bookingService;

    @Test
    void persistsAndReturnsReceiptDetails() {
        when(bookingRepository.save(any(Booking.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(invoiceNumberService.nextInvoiceNumber()).thenReturn("BFV-2026-1104-00001");
        when(bookingNumberService.nextBookingNumber()).thenReturn("BFV-202610-00001");

        BookingResponse response = bookingService.create(request(new BigDecimal("175.00")));

        assertEquals("BFV-2026-1104-00001", response.invoiceNumber());
        assertEquals("BFV-202610-00001", response.bookingNumber());
        assertEquals("booking-001", response.id());
        assertEquals("guest@example.com", response.customerEmail());
        assertEquals(LocalDate.of(2026, 10, 30), response.checkInDate());
        assertEquals("UPI", response.paymentMode());
        assertEquals("UTR12345", response.transactionReference());
        assertEquals("06AAAAA0000A1Z5", response.gstin());
        assertEquals(2, response.lineItems().size());
        assertEquals(new BigDecimal("175.00"), response.amount());
        assertEquals(PaymentStatus.PARTIALLY_PAID, response.paymentStatus());
    }

    @Test
    void rejectsTotalThatDoesNotMatchServicesDiscountAndGst() {
        assertThrows(IllegalArgumentException.class,
                () -> bookingService.create(request(new BigDecimal("174.99"))));

        verify(bookingRepository, never()).save(any(Booking.class));
        verify(invoiceNumberService, never()).nextInvoiceNumber();
        verify(bookingNumberService, never()).nextBookingNumber();
    }

    @Test
    void createWithZeroGstAutoAddsGstAbove7500PerDay() {
        when(bookingRepository.save(any(Booking.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(invoiceNumberService.nextInvoiceNumber()).thenReturn("BFV-2026-1104-00002");
        when(bookingNumberService.nextBookingNumber()).thenReturn("BFV-202610-00002");

        // Admin Add Booking screenshot shape: venue charge Rs 10,000,
        // GST Amount left 0. GST must come as 18% extra, not stay 0.
        BookingResponse response = bookingService.create(adminRequest(
                null, PropertyType.HOLIDAY_HOME, "10000", "0", "10000",
                LocalDate.of(2026, 12, 30), LocalDate.of(2026, 12, 31)));

        assertEquals(new BigDecimal("1800"), response.gstAmount());
        assertEquals(new BigDecimal("11800"), response.amount());
    }

    @Test
    void createWithZeroGstAutoAddsFivePercentAtOrBelow7500PerDay() {
        when(bookingRepository.save(any(Booking.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(invoiceNumberService.nextInvoiceNumber()).thenReturn("BFV-2026-1104-00003");
        when(bookingNumberService.nextBookingNumber()).thenReturn("BFV-202610-00003");

        BookingResponse response = bookingService.create(adminRequest(
                null, PropertyType.FARMHOUSE, "6000", "0", "6000",
                LocalDate.of(2026, 12, 30), LocalDate.of(2026, 12, 31)));

        assertEquals(new BigDecimal("300"), response.gstAmount());
        assertEquals(new BigDecimal("6300"), response.amount());
    }

    @Test
    void createWithZeroGstUsesPerDayThresholdForMultiDayStay() {
        when(bookingRepository.save(any(Booking.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(invoiceNumberService.nextInvoiceNumber()).thenReturn("BFV-2026-1104-00004");
        when(bookingNumberService.nextBookingNumber()).thenReturn("BFV-202610-00004");

        // Rs 14,000 for 2 days = Rs 7,000/day, so 5%, not 18%. The
        // Venue Charge line already carries both days (quantity 2,
        // amount Rs 14,000), so it must not be expanded again.
        BookingResponse response = bookingService.create(adminRequestWithItems(
                null, PropertyType.VILLA,
                List.of(new BookingLineItemRequest(
                        "Venue Charge", "2",
                        new BigDecimal("7000"), new BigDecimal("14000"))),
                "0", "14000",
                LocalDate.of(2026, 12, 30), LocalDate.of(2027, 1, 1)));

        assertEquals(new BigDecimal("700"), response.gstAmount());
        assertEquals(new BigDecimal("14700"), response.amount());
    }

    @Test
    void createWeddingLawnWithZeroGstAutoAddsEighteenPercent() {
        when(bookingRepository.save(any(Booking.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(invoiceNumberService.nextInvoiceNumber()).thenReturn("BFV-2026-1104-00005");
        when(bookingNumberService.nextBookingNumber()).thenReturn("BFV-202610-00005");

        BookingResponse response = bookingService.create(adminRequest(
                null, PropertyType.WEDDING_LAWN, "5000", "0", "5000",
                LocalDate.of(2026, 12, 30), LocalDate.of(2026, 12, 31)));

        assertEquals(new BigDecimal("900"), response.gstAmount());
        assertEquals(new BigDecimal("5900"), response.amount());
    }

    @Test
    void createWithLinkedPropertyUsesPropertyGstRule() {
        Property property = new Property();
        property.setTitle("HH 1");
        property.setType(PropertyType.HOLIDAY_HOME);
        property.setPricePerPlate(false);
        when(propertyRepository.findById("property-1")).thenReturn(Optional.of(property));
        when(bookingRepository.save(any(Booking.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(invoiceNumberService.nextInvoiceNumber()).thenReturn("BFV-2026-1104-00006");
        when(bookingNumberService.nextBookingNumber()).thenReturn("BFV-202610-00006");

        BookingResponse response = bookingService.create(adminRequest(
                "property-1", PropertyType.HOLIDAY_HOME, "10000", "0", "10000",
                LocalDate.of(2026, 12, 30), LocalDate.of(2026, 12, 31)));

        assertEquals(new BigDecimal("1800"), response.gstAmount());
        assertEquals(new BigDecimal("11800"), response.amount());
    }

    @Test
    void createMultiDayExpandsOneDayVenueChargeByDays() {
        when(bookingRepository.save(any(Booking.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(invoiceNumberService.nextInvoiceNumber()).thenReturn("BFV-2026-1104-00008");
        when(bookingNumberService.nextBookingNumber()).thenReturn("BFV-202610-00008");

        // Admin screenshot shape: check-in 30 Dec, check-out 15 Jan
        // (16 nights), Venue Charge Rs 10,000 quantity 1. The saved
        // price must be 16 days: Rs 1,60,000 + GST 18% Rs 28,800.
        BookingResponse response = bookingService.create(adminRequestWithItems(
                null, PropertyType.HOLIDAY_HOME,
                List.of(new BookingLineItemRequest(
                        "HH 1 - Venue Charge", "1",
                        new BigDecimal("10000"), new BigDecimal("10000"))),
                "0", "10000",
                LocalDate.of(2026, 12, 30), LocalDate.of(2027, 1, 15)));

        assertEquals("16", response.lineItems().get(0).quantity());
        assertEquals(new BigDecimal("160000"), response.lineItems().get(0).amount());
        assertEquals(new BigDecimal("28800"), response.gstAmount());
        assertEquals(new BigDecimal("188800"), response.amount());
    }

    @Test
    void createMultiDayDoesNotMultiplyAddOnServices() {
        when(bookingRepository.save(any(Booking.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(invoiceNumberService.nextInvoiceNumber()).thenReturn("BFV-2026-1104-00009");
        when(bookingNumberService.nextBookingNumber()).thenReturn("BFV-202610-00009");

        // 3 days venue Rs 10,000/day + one-time catering Rs 5,000:
        // subtotal Rs 35,000, catering stays Rs 5,000.
        BookingResponse response = bookingService.create(adminRequestWithItems(
                null, PropertyType.FARMHOUSE,
                List.of(
                        new BookingLineItemRequest(
                                "Farmhouse 1330 - Venue Charge", "1",
                                new BigDecimal("10000"), new BigDecimal("10000")),
                        new BookingLineItemRequest(
                                "Catering", "1",
                                new BigDecimal("5000"), new BigDecimal("5000"))),
                "0", "15000",
                LocalDate.of(2026, 12, 30), LocalDate.of(2027, 1, 2)));

        assertEquals(new BigDecimal("30000"), response.lineItems().get(0).amount());
        assertEquals(new BigDecimal("5000"), response.lineItems().get(1).amount());
        assertEquals(new BigDecimal("6300"), response.gstAmount());
        assertEquals(new BigDecimal("41300"), response.amount());
    }

    @Test
    void createMultiDayWithFullStayAmountDoesNotExpandAgain() {
        when(bookingRepository.save(any(Booking.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(invoiceNumberService.nextInvoiceNumber()).thenReturn("BFV-2026-1104-00010");
        when(bookingNumberService.nextBookingNumber()).thenReturn("BFV-202610-00010");

        // Frontend already sent quantity 16 and the full-stay amount:
        // backend must not multiply a second time.
        BookingResponse response = bookingService.create(adminRequestWithItems(
                null, PropertyType.HOLIDAY_HOME,
                List.of(new BookingLineItemRequest(
                        "HH 1 - Venue Charge", "16",
                        new BigDecimal("10000"), new BigDecimal("160000"))),
                "0", "160000",
                LocalDate.of(2026, 12, 30), LocalDate.of(2027, 1, 15)));

        assertEquals("16", response.lineItems().get(0).quantity());
        assertEquals(new BigDecimal("160000"), response.lineItems().get(0).amount());
        assertEquals(new BigDecimal("28800"), response.gstAmount());
        assertEquals(new BigDecimal("188800"), response.amount());
    }

    @Test
    void updateMultiDayDoesNotExpandOldBookingPrice() {
        Booking existing = new Booking();
        existing.setId("booking-old-days");
        existing.setInvoiceNumber("BFV-2026-1104-00011");
        existing.setBookingNumber("BFV-202610-00011");
        when(bookingRepository.findById("booking-old-days")).thenReturn(Optional.of(existing));
        when(bookingRepository.save(any(Booking.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        BookingResponse response = bookingService.update("booking-old-days", adminRequest(
                null, PropertyType.HOLIDAY_HOME, "10000", "1800", "11800",
                LocalDate.of(2026, 12, 30), LocalDate.of(2027, 1, 15)));

        assertEquals("1", response.lineItems().get(0).quantity());
        assertEquals(new BigDecimal("10000"), response.lineItems().get(0).amount());
        assertEquals(new BigDecimal("11800"), response.amount());
    }

    @Test
    void detailRepairsOneDayLineWhenGstAndTotalCarryFullStay() {
        // Nitin detail screenshot: saved total Rs 1,88,800 and GST
        // Rs 28,800 (16 days), but the Venue Charge line still said
        // 1 x Rs 10,000, so the detail page added subtotal Rs 10,000
        // + GST Rs 28,800 and showed Grand Total Rs 38,800.
        Booking saved = new Booking();
        saved.setId("booking-detail");
        saved.setBookingNumber("BFV-202612-00013");
        saved.setCustomerName("test");
        saved.setListingType(PropertyType.HOLIDAY_HOME);
        saved.setBookingDate(LocalDate.of(2026, 12, 29));
        saved.setCheckInDate(LocalDate.of(2026, 12, 30));
        saved.setCheckOutDate(LocalDate.of(2027, 1, 15));
        BookingLineItem venue = new BookingLineItem();
        venue.setDescription("HH 1 - Venue Charge");
        venue.setQuantity("1");
        venue.setRate(new BigDecimal("10000"));
        venue.setAmount(new BigDecimal("10000"));
        saved.getLineItems().add(venue);
        saved.setAmount(new BigDecimal("188800"));
        saved.setGstAmount(new BigDecimal("28800"));
        saved.setDiscountAmount(BigDecimal.ZERO);
        saved.setCommissionPercentage(new BigDecimal("10"));
        saved.setCommissionAmount(new BigDecimal("1000"));
        when(bookingRepository.findById("booking-detail")).thenReturn(Optional.of(saved));

        BookingResponse response = bookingService.findById("booking-detail");

        assertEquals("16", response.lineItems().get(0).quantity());
        assertEquals(new BigDecimal("160000"), response.lineItems().get(0).amount());
        assertEquals(new BigDecimal("28800"), response.gstAmount());
        assertEquals(new BigDecimal("188800"), response.amount());
        assertEquals(new BigDecimal("18880.00"), response.commissionAmount());
    }

    @Test
    void updateWithStaleOneDayLineAndFullStayTotalRepairsLine() {
        Booking existing = new Booking();
        existing.setId("booking-edit-detail");
        existing.setInvoiceNumber("BFV-2026-1104-00012");
        existing.setBookingNumber("BFV-202612-00013");
        when(bookingRepository.findById("booking-edit-detail")).thenReturn(Optional.of(existing));
        when(bookingRepository.save(any(Booking.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // Edit form sends the line back as 1 day but GST/total already
        // carry the full 16-day stay: save the expanded line.
        BookingResponse response = bookingService.update("booking-edit-detail",
                adminRequestWithItems(
                        null, PropertyType.HOLIDAY_HOME,
                        List.of(new BookingLineItemRequest(
                                "HH 1 - Venue Charge", "1",
                                new BigDecimal("10000"), new BigDecimal("10000"))),
                        "28800", "188800",
                        LocalDate.of(2026, 12, 30), LocalDate.of(2027, 1, 15)));

        assertEquals("16", response.lineItems().get(0).quantity());
        assertEquals(new BigDecimal("160000"), response.lineItems().get(0).amount());
        assertEquals(new BigDecimal("28800"), response.gstAmount());
        assertEquals(new BigDecimal("188800"), response.amount());
    }

    @Test
    void createMultiDayCommissionFollowsCorrectedTotal() {
        when(bookingRepository.save(any(Booking.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(invoiceNumberService.nextInvoiceNumber()).thenReturn("BFV-2026-1104-00013");
        when(bookingNumberService.nextBookingNumber()).thenReturn("BFV-202612-00014");

        // Form commission 10% was calculated on its Rs 10,000 total;
        // after the days/GST correction it must be 10% of Rs 1,88,800.
        BookingRequest base = adminRequestWithItems(
                null, PropertyType.HOLIDAY_HOME,
                List.of(new BookingLineItemRequest(
                        "HH 1 - Venue Charge", "1",
                        new BigDecimal("10000"), new BigDecimal("10000"))),
                "0", "10000",
                LocalDate.of(2026, 12, 30), LocalDate.of(2027, 1, 15));
        BookingRequest withCommission = new BookingRequest(
                base.id(), base.customerName(), base.customerPhone(), base.customerEmail(),
                base.propertyId(), base.listingType(), base.bookingDate(),
                base.checkInDate(), base.checkOutDate(), base.startTime(), base.endTime(),
                base.invoiceNumber(), base.gstin(), base.placeOfSupply(), base.lineItems(),
                base.amount(), base.advanceAmount(),
                new BigDecimal("10"), new BigDecimal("1000"),
                base.discountAmount(), base.gstAmount(), base.paymentMode(),
                base.transactionReference(), base.notes(), base.status(), base.paymentStatus());

        BookingResponse response = bookingService.create(withCommission);

        assertEquals(new BigDecimal("188800"), response.amount());
        assertEquals(new BigDecimal("18880.00"), response.commissionAmount());
    }

    @Test
    void updateWithZeroGstDoesNotChangeOldBookingTotal() {
        Booking existing = new Booking();
        existing.setId("booking-old");
        existing.setInvoiceNumber("BFV-2026-1104-00007");
        existing.setBookingNumber("BFV-202610-00007");
        when(bookingRepository.findById("booking-old")).thenReturn(Optional.of(existing));
        when(bookingRepository.save(any(Booking.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        BookingResponse response = bookingService.update("booking-old", adminRequest(
                null, PropertyType.HOLIDAY_HOME, "10000", "0", "10000",
                LocalDate.of(2026, 12, 30), LocalDate.of(2026, 12, 31)));

        assertEquals(new BigDecimal("0"), response.gstAmount());
        assertEquals(new BigDecimal("10000"), response.amount());
    }

    private BookingRequest adminRequest(String propertyId, PropertyType listingType,
                                        String subtotal, String gst, String amount,
                                        LocalDate checkIn, LocalDate checkOut) {
        return adminRequestWithItems(propertyId, listingType,
                List.of(new BookingLineItemRequest(
                        "Venue Charge", "1",
                        new BigDecimal(subtotal), new BigDecimal(subtotal))),
                gst, amount, checkIn, checkOut);
    }

    private BookingRequest adminRequestWithItems(String propertyId, PropertyType listingType,
                                                 List<BookingLineItemRequest> lineItems,
                                                 String gst, String amount,
                                                 LocalDate checkIn, LocalDate checkOut) {
        return new BookingRequest(
                "booking-admin",
                "Guest Name",
                null,
                null,
                propertyId,
                listingType,
                LocalDate.of(2026, 12, 29),
                checkIn,
                checkOut,
                LocalTime.of(14, 0),
                LocalTime.of(11, 0),
                null,
                null,
                null,
                lineItems,
                new BigDecimal(amount),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                new BigDecimal(gst),
                null,
                null,
                null,
                BookingStatus.PENDING,
                PaymentStatus.UNPAID
        );
    }

    private BookingRequest request(BigDecimal amount) {
        return new BookingRequest(
                "booking-001",
                "Guest Name",
                "+91 98765 43210",
                "guest@example.com",
                null,
                PropertyType.FARMHOUSE,
                LocalDate.of(2026, 10, 30),
                LocalDate.of(2026, 10, 30),
                LocalDate.of(2026, 10, 31),
                LocalTime.of(14, 0),
                LocalTime.of(11, 0),
                "invoice-001",
                "06AAAAA0000A1Z5",
                "Haryana",
                List.of(
                        new BookingLineItemRequest(
                                "Venue charges", "1", new BigDecimal("100.00"), new BigDecimal("100.00")),
                        new BookingLineItemRequest(
                                "Catering", "50 Guests", new BigDecimal("1.00"), new BigDecimal("50.00"))),
                amount,
                new BigDecimal("25.00"),
                new BigDecimal("10.00"),
                new BigDecimal("12.50"),
                new BigDecimal("10.00"),
                new BigDecimal("35.00"),
                "UPI",
                "UTR12345",
                "Poolside setup requested",
                BookingStatus.CONFIRMED,
                PaymentStatus.PARTIALLY_PAID
        );
    }
}
