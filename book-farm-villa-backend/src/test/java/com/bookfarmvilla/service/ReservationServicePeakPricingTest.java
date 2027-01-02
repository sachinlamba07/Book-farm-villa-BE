package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.ReservationRequest;
import com.bookfarmvilla.dto.response.BookingResponse;
import com.bookfarmvilla.dto.response.ReservationResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.BookingPriceNight;
import com.bookfarmvilla.entity.PricingSettings;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;
import com.bookfarmvilla.entity.enums.PropertyType;
import com.bookfarmvilla.repository.BookingPriceNightRepository;
import com.bookfarmvilla.repository.BookingRepository;
import com.bookfarmvilla.repository.PricingSettingsRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import com.bookfarmvilla.repository.SpecialPricingRuleRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReservationServicePeakPricingTest {

    @Mock
    private PropertyRepository propertyRepository;

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private PricingSettingsRepository settingsRepository;

    @Mock
    private SpecialPricingRuleRepository ruleRepository;

    @Mock
    private BookingPriceNightRepository bookingPriceNightRepository;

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
    private PropertyAvailabilityService availabilityService;

    @Test
    void caseH_submitRecalculatesServerSideAndSnapshotIsImmutableAfterAdminPriceChange() {
        PeakPricingService peakPricingService = new PeakPricingService(
                settingsRepository, ruleRepository, propertyRepository,
                bookingPriceNightRepository, new ObjectMapper());
        BookingService bookingService = new BookingService(
                bookingRepository, propertyRepository, invoiceNumberService,
                bookingNumberService, partnerMoneyService, mobileReferralService,
                pushNotificationService, peakPricingService);
        ReservationService reservationService = new ReservationService(
                propertyRepository, bookingRepository, bookingService,
                availabilityService, peakPricingService, "test@upi", "BookFarmVilla");

        Property property = new Property();
        property.setId("prop-a");
        property.setTitle("Villa A");
        property.setType(PropertyType.VILLA);
        property.setStatus(ListingStatus.ACTIVE);
        property.setStartingPrice(new BigDecimal("8000"));

        PricingSettings settings = new PricingSettings();
        settings.setId(PricingSettings.DEFAULT_ID);
        settings.setDefaultWeekendPercentage(new BigDecimal("30.00"));
        settings.setAdvancePercentage(new BigDecimal("30.00"));
        settings.setAdvanceRounding(new BigDecimal("100.00"));

        when(propertyRepository.findById("prop-a")).thenReturn(Optional.of(property));
        when(bookingRepository.existsByTransactionReference("UTR999888777")).thenReturn(false);
        when(settingsRepository.findById(PricingSettings.DEFAULT_ID)).thenReturn(Optional.of(settings));
        when(ruleRepository.findActiveOverlapping(any(), any())).thenReturn(List.of());
        when(invoiceNumberService.nextInvoiceNumber()).thenReturn("INV-1");
        when(bookingNumberService.nextBookingNumber()).thenReturn("BFV-1");

        final Booking[] savedBookingHolder = new Booking[1];
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            if (b.getId() == null) b.setId("bk-1");
            savedBookingHolder[0] = b;
            return b;
        });

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<BookingPriceNight>> nightsCaptor = ArgumentCaptor.forClass(List.class);

        // ReservationRequest has no client-supplied total/advance field, so the server
        // MUST calculate next Fri + Sat + Sun = 8,000 + 10,400 + 10,400 = 28,800, advance = 8,600.
        LocalDate friday = PeakPricingService.todayIst()
                .with(TemporalAdjusters.nextOrSame(DayOfWeek.FRIDAY));
        ReservationResponse res = reservationService.submit(new ReservationRequest(
                "prop-a",
                "Test Guest",
                "9876543210",
                "UTR999888777",
                friday,
                friday.plusDays(3)
        ));

        assertEquals(0, new BigDecimal("8600").compareTo(res.advanceAmount()));
        assertEquals(BookingStatus.PENDING, res.status());
        assertEquals(PaymentStatus.UNPAID, res.paymentStatus());

        Booking saved = savedBookingHolder[0];
        assertEquals(0, new BigDecimal("24000").compareTo(saved.getBaseTotal()));
        assertEquals(0, new BigDecimal("4800").compareTo(saved.getPeakUpliftTotal()));
        assertEquals(0, new BigDecimal("28800").compareTo(saved.getGrandTotal()));
        assertEquals(0, new BigDecimal("8600").compareTo(saved.getAdvanceAmount()));
        assertEquals(0, new BigDecimal("20200").compareTo(saved.getBalanceAmount()));

        verify(bookingPriceNightRepository).saveAll(nightsCaptor.capture());
        List<BookingPriceNight> persistedNights = nightsCaptor.getValue();
        assertEquals(3, persistedNights.size());

        // Simulate admin raising base price to ₹20,000 and weekend % to 60% AFTER booking!
        property.setStartingPrice(new BigDecimal("20000"));
        property.setWeekendUpliftPercentage(new BigDecimal("60"));
        settings.setDefaultWeekendPercentage(new BigDecimal("60"));

        // Existing booking's saved snapshot must remain completely unchanged.
        when(bookingRepository.findById("bk-1")).thenReturn(Optional.of(saved));
        when(bookingPriceNightRepository.findByBooking_IdOrderByNightDateAsc("bk-1"))
                .thenReturn(persistedNights);

        BookingResponse adminDetails = bookingService.findById("bk-1");
        assertEquals(0, new BigDecimal("24000").compareTo(adminDetails.baseTotal()));
        assertEquals(0, new BigDecimal("4800").compareTo(adminDetails.peakUpliftTotal()));
        assertEquals(0, new BigDecimal("28800").compareTo(adminDetails.grandTotal()));
        assertEquals(0, new BigDecimal("8600").compareTo(adminDetails.advanceAmount()));
        assertEquals(0, new BigDecimal("20200").compareTo(adminDetails.balanceAmount()));
        assertEquals(3, adminDetails.priceNights().size());
        assertEquals(0, new BigDecimal("8000").compareTo(adminDetails.priceNights().get(0).finalPrice()));
        assertEquals(0, new BigDecimal("10400").compareTo(adminDetails.priceNights().get(1).finalPrice()));
        assertEquals(0, new BigDecimal("10400").compareTo(adminDetails.priceNights().get(2).finalPrice()));
    }
}
