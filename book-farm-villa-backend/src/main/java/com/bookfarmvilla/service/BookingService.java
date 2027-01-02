package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.BookingRequest;
import com.bookfarmvilla.dto.request.BookingLineItemRequest;
import com.bookfarmvilla.dto.response.BookingLineItemResponse;
import com.bookfarmvilla.dto.response.BookingResponse;
import com.bookfarmvilla.dto.response.NightPriceResponse;
import com.bookfarmvilla.dto.response.PageResponse;
import com.bookfarmvilla.dto.response.PeakPricingQuoteResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.BookingLineItem;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;
import com.bookfarmvilla.entity.enums.PropertyType;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.repository.BookingRepository;
import com.bookfarmvilla.repository.BookingSpecifications;
import com.bookfarmvilla.repository.PropertyRepository;
import com.bookfarmvilla.util.PropertyPricing;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

@Service
public class BookingService {

    private static final Logger log = LoggerFactory.getLogger(BookingService.class);

    private final BookingRepository bookingRepository;
    private final PropertyRepository propertyRepository;
    private final InvoiceNumberService invoiceNumberService;
    private final BookingNumberService bookingNumberService;
    private final PartnerMoneyService partnerMoneyService;
    private final MobileReferralService mobileReferralService;
    private final PushNotificationService pushNotificationService;
    private InAppNotificationService inAppNotificationService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setInAppNotificationService(InAppNotificationService inAppNotificationService) {
        this.inAppNotificationService = inAppNotificationService;
    }
    private final PeakPricingService peakPricingService;

    public BookingService(
            BookingRepository bookingRepository,
            PropertyRepository propertyRepository,
            InvoiceNumberService invoiceNumberService,
            BookingNumberService bookingNumberService,
            PartnerMoneyService partnerMoneyService,
            MobileReferralService mobileReferralService,
            PushNotificationService pushNotificationService,
            PeakPricingService peakPricingService
    ) {
        this.bookingRepository = bookingRepository;
        this.propertyRepository = propertyRepository;
        this.invoiceNumberService = invoiceNumberService;
        this.bookingNumberService = bookingNumberService;
        this.partnerMoneyService = partnerMoneyService;
        this.mobileReferralService = mobileReferralService;
        this.pushNotificationService = pushNotificationService;
        this.peakPricingService = peakPricingService;
    }

    @Transactional(readOnly = true)
    public PageResponse<BookingResponse> search(
            PropertyType listingType,
            BookingStatus status,
            PaymentStatus paymentStatus,
            String keyword,
            LocalDate fromDate,
            LocalDate toDate,
            Pageable pageable
    ) {
        if (fromDate != null && toDate != null && toDate.isBefore(fromDate)) {
            throw new IllegalArgumentException("End date cannot be before start date.");
        }
        Specification<Booking> spec = Specification.where(BookingSpecifications.hasListingType(listingType))
                .and(BookingSpecifications.hasStatus(status))
                .and(BookingSpecifications.hasPaymentStatus(paymentStatus))
                .and(BookingSpecifications.bookingDateFrom(fromDate))
                .and(BookingSpecifications.bookingDateTo(toDate))
                .and(BookingSpecifications.customerNameContains(keyword));

        Page<Booking> page = bookingRepository.findAll(spec, pageable);
        return PageResponse.from(page.map(this::toResponse));
    }

    @Transactional(readOnly = true)
    public BookingResponse findById(String id) {
        return toResponse(getOrThrow(id));
    }

    @Transactional
    public BookingResponse create(BookingRequest request) {
        Booking booking = new Booking();
        booking.setId(request.id());
        applyRequest(booking, request, true);
        booking.setInvoiceNumber(invoiceNumberService.nextInvoiceNumber());
        booking.setBookingNumber(bookingNumberService.nextBookingNumber());
        Booking saved = bookingRepository.save(booking);
        log.info("Created booking id={}, customer='{}'", saved.getId(), saved.getCustomerName());
        return toResponse(saved);
    }

    /**
     * Creates a booking together with its immutable Peak Pricing snapshot.
     * Later admin changes to global defaults, property overrides, or special rules
     * never affect this saved snapshot.
     */
    @Transactional
    public BookingResponse createWithPricingSnapshot(BookingRequest request, PeakPricingQuoteResponse quote) {
        return createWithPricingSnapshot(request, quote, null, null, null, null);
    }

    /**
     * Creates a booking with its immutable peak pricing snapshot and optional
     * server-verified creator coupon discount (never trusted from the client).
     */
    @Transactional
    public BookingResponse createWithPricingSnapshot(
            BookingRequest request,
            PeakPricingQuoteResponse quote,
            String couponCode,
            com.bookfarmvilla.entity.User customerUser,
            BigDecimal serverDiscountAmount,
            BigDecimal serverAdvanceAmount
    ) {
        Booking booking = new Booking();
        booking.setId(request.id());
        applyRequest(booking, request, true);
        BigDecimal discount = serverDiscountAmount != null
                ? serverDiscountAmount.max(BigDecimal.ZERO)
                : BigDecimal.ZERO;
        BigDecimal grandTotal = quote.grandTotal().subtract(discount).max(BigDecimal.ZERO);
        BigDecimal advance = serverAdvanceAmount != null ? serverAdvanceAmount : quote.advanceAmount();
        BigDecimal balance = grandTotal.subtract(advance).max(BigDecimal.ZERO);

        booking.setBaseTotal(quote.baseTotal());
        booking.setPeakUpliftTotal(quote.peakUpliftTotal());
        booking.setDiscountAmount(discount);
        booking.setGrandTotal(grandTotal);
        booking.setAmount(grandTotal);
        booking.setAdvanceAmount(advance);
        booking.setBalanceAmount(balance);
        if (couponCode != null && !couponCode.isBlank()) {
            booking.setCouponCode(couponCode.trim().toUpperCase());
        }
        if (customerUser != null) {
            booking.setCustomerUser(customerUser);
        }
        booking.setInvoiceNumber(invoiceNumberService.nextInvoiceNumber());
        booking.setBookingNumber(bookingNumberService.nextBookingNumber());
        Booking saved = bookingRepository.save(booking);
        if (peakPricingService != null) {
            peakPricingService.saveSnapshot(saved, quote);
        }
        log.info("Created booking id={} with peak pricing snapshot, grandTotal={}, advance={}, discount={}",
                saved.getId(), grandTotal, advance, discount);
        return toResponse(saved);
    }

    @Transactional
    public BookingResponse update(String id, BookingRequest request) {
        Booking booking = getOrThrow(id);
        applyRequest(booking, request, false);
        if (booking.getInvoiceNumber() == null || booking.getInvoiceNumber().isBlank()) {
            booking.setInvoiceNumber(invoiceNumberService.nextInvoiceNumber());
        }
        if (booking.getBookingNumber() == null || booking.getBookingNumber().isBlank()) {
            booking.setBookingNumber(bookingNumberService.nextBookingNumber());
        }
        Booking saved = bookingRepository.save(booking);
        if (saved.getStatus() == BookingStatus.COMPLETED) {
            // Mobile Refer & Earn: a completed booking releases its
            // earnings; recording here also catches bookings that were
            // confirmed by editing status instead of confirmPayment.
            // Idempotent, so re-saving a completed booking adds nothing.
            mobileReferralService.recordBookingEarning(saved);
            if (inAppNotificationService != null) {
                inAppNotificationService.notifyUnlockedForBooking(saved.getId());
            }
        }
        log.info("Updated booking id={}", id);
        return toResponse(saved);
    }

    @Transactional
    public void delete(String id) {
        if (!bookingRepository.existsById(id)) {
            throw ResourceNotFoundException.of("Booking", id);
        }
        bookingRepository.deleteById(id);
        log.info("Deleted booking id={}", id);
    }

    @Transactional
    public BookingResponse confirmPayment(String id) {
        Booking booking = getOrThrow(id);
        if (booking.getTransactionReference() == null || booking.getTransactionReference().isBlank()) {
            throw new IllegalArgumentException("A transaction reference is required before confirmation.");
        }
        if (booking.getAdvanceAmount() == null || booking.getAdvanceAmount().signum() <= 0) {
            throw new IllegalArgumentException("An advance amount is required before confirmation.");
        }

        boolean alreadyConfirmed = booking.getStatus() == BookingStatus.CONFIRMED;
        booking.setStatus(BookingStatus.CONFIRMED);
        booking.setPaymentStatus(PaymentStatus.PARTIALLY_PAID);
        Booking saved = bookingRepository.save(booking);
        // Mobile money system: advance is verified, so record the partner
        // earning split (20% withdrawal / 10% commission / 10% locked of the
        // venue amount). Idempotent per booking, and a no-op when the
        // property has no assigned owner, so this never changes the
        // existing website/admin confirm flow.
        partnerMoneyService.createForBooking(saved);
        // Mobile Refer & Earn: record referrer (friend's first booking),
        // coupon creator and listing referrer (1% every booking) earnings
        // as pending until checkout/completion. Idempotent per
        // (booking, source) and a no-op when nobody earns, so the
        // existing website/admin confirm flow is unchanged.
        mobileReferralService.recordBookingEarning(saved);
        if (!alreadyConfirmed) {
            // Push: customer gets booking-confirmed, property owner gets
            // new-booking. No-op when Firebase/tokens are not set up.
            String propertyTitle = saved.getProperty() != null
                    ? saved.getProperty().getTitle() : "your venue";
            if (saved.getCustomerUser() != null) {
                pushNotificationService.notifyUser(saved.getCustomerUser().getId(),
                        "Booking confirmed",
                        "Your booking at " + propertyTitle + " is confirmed.",
                        java.util.Map.of("type", "BOOKING_CONFIRMED",
                                "bookingId", saved.getId()));
                if (inAppNotificationService != null) {
                    inAppNotificationService.notifySafely(
                            saved.getCustomerUser().getId(),
                            "BOOKING_CONFIRMED",
                            "Booking confirmed",
                            "Your booking at " + propertyTitle + " is confirmed.",
                            "BOOKING",
                            saved.getId());
                }
            }
            if (saved.getProperty() != null && saved.getProperty().getOwnerUser() != null) {
                pushNotificationService.notifyUser(saved.getProperty().getOwnerUser().getId(),
                        "New booking received",
                        "You have a new confirmed booking at " + propertyTitle + ".",
                        java.util.Map.of("type", "NEW_BOOKING",
                                "bookingId", saved.getId()));
                if (inAppNotificationService != null) {
                    inAppNotificationService.notifySafely(
                            saved.getProperty().getOwnerUser().getId(),
                            "NEW_BOOKING",
                            "New booking received",
                            "You have a new confirmed booking at " + propertyTitle + ".",
                            "BOOKING",
                            saved.getId());
                }
            }
        }
        log.info("Confirmed payment for booking id={}", id);
        return toResponse(saved);
    }

    private void applyRequest(Booking booking, BookingRequest request, boolean createBooking) {
        booking.setCustomerName(request.customerName());
        booking.setCustomerPhone(request.customerPhone());
        booking.setCustomerEmail(request.customerEmail());
        booking.setListingType(request.listingType().canonical());
        booking.setBookingDate(request.bookingDate());
        booking.setCheckInDate(request.checkInDate());
        booking.setCheckOutDate(request.checkOutDate());
        booking.setStartTime(request.startTime());
        booking.setEndTime(request.endTime());
        booking.setGstin(blankToNull(request.gstin()));
        booking.setPlaceOfSupply(blankToNull(request.placeOfSupply()));
        BigDecimal discount = request.discountAmount() != null
                ? request.discountAmount() : BigDecimal.ZERO;
        BigDecimal gst = request.gstAmount() != null ? request.gstAmount() : BigDecimal.ZERO;
        BigDecimal amount = request.amount();
        List<BookingLineItemRequest> effectiveLineItems;
        if (createBooking) {
            effectiveLineItems = expandVenueChargeForDays(request);
        } else {
            // Edit repair only: the Admin form can send the Venue Charge
            // line back as one day (quantity 1) while GST and total
            // already carry the full stay (detail then showed subtotal
            // Rs 10,000 + GST Rs 28,800 = Rs 38,800 against a saved
            // total of Rs 1,88,800). When the expanded line is exactly
            // what the sent total needs, save the expanded line so
            // subtotal, GST and total agree. A consistent old booking
            // (total matches its one-day line) is never expanded.
            List<BookingLineItemRequest> expanded = expandVenueChargeForDays(request);
            effectiveLineItems = !expanded.equals(request.lineItems())
                    && amount != null
                    && subtotalOf(expanded).subtract(discount).add(gst).compareTo(amount) == 0
                    ? expanded
                    : request.lineItems();
        }
        booking.getLineItems().clear();
        booking.getLineItems().addAll(toLineItems(effectiveLineItems));

        Property property = null;
        if (request.propertyId() != null && !request.propertyId().isBlank()) {
            property = propertyRepository.findById(request.propertyId())
                    .orElseThrow(() -> ResourceNotFoundException.of("Property", request.propertyId()));
        }
        booking.setProperty(property);

        // Admin Add Booking: the form sends GST Amount 0 when the team
        // does not type it, and the booking used to save with no GST at
        // all (customer total without GST). On create, a blank/zero GST
        // is filled with the same rule as app/website bookings (stay
        // Rs 7,500/day or less 5%, above 18%, wedding lawn/per-plate
        // 18%, GST extra on the service subtotal, discount after GST)
        // and the total is corrected to subtotal - discount + GST.
        // A GST amount typed by the team is kept as-is. The same create
        // guard expands a one-day Venue Charge line over the booking
        // days (see expandVenueChargeForDays), so the saved subtotal,
        // GST and total all use the full stay price. Edits never
        // auto-change price or GST, so an old booking's saved total is
        // not changed behind the team's back.
        if (createBooking && effectiveLineItems != null && !effectiveLineItems.isEmpty()) {
            BigDecimal subtotal = effectiveLineItems.stream()
                    .map(BookingLineItemRequest::amount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            boolean venueChargeExpanded = !effectiveLineItems.equals(request.lineItems());
            if (subtotal.signum() > 0 && (gst.signum() == 0 || venueChargeExpanded)) {
                if (gst.signum() == 0) {
                    gst = autoGstAmount(request, property, subtotal);
                }
                amount = subtotal.subtract(discount).add(gst);
            }
        }
        booking.setAmount(amount);
        booking.setAdvanceAmount(request.advanceAmount() != null ? request.advanceAmount() : BigDecimal.ZERO);
        BigDecimal commissionPercentage = request.commissionPercentage() != null
                ? request.commissionPercentage()
                : BigDecimal.ZERO;
        BigDecimal commissionAmount = request.commissionAmount() != null
                ? request.commissionAmount()
                : BigDecimal.ZERO;
        // The form calculates commission from its (uncorrected) total.
        // When the create guard corrected the total (GST auto-added or
        // Venue Charge expanded over the days), commission follows the
        // corrected total at the same percentage, so the detail page
        // does not show commission on the old one-day total.
        if (createBooking && commissionPercentage.signum() > 0
                && amount != null && request.amount() != null
                && amount.compareTo(request.amount()) != 0) {
            commissionAmount = percentOf(amount, commissionPercentage);
        }
        booking.setCommissionPercentage(commissionPercentage);
        booking.setCommissionAmount(commissionAmount);
        booking.setDiscountAmount(discount);
        booking.setGstAmount(gst);
        booking.setPaymentMode(blankToNull(request.paymentMode()));
        booking.setTransactionReference(blankToNull(request.transactionReference()));
        booking.setNotes(blankToNull(request.notes()));
        booking.setStatus(request.status() != null ? request.status() : BookingStatus.PENDING);
        booking.setPaymentStatus(request.paymentStatus() != null ? request.paymentStatus() : PaymentStatus.UNPAID);

        validateBookingDates(request);
        validateAmountBreakdown(effectiveLineItems, discount, gst, amount);
    }

    /**
     * Admin Add Booking auto-fills the Venue Charge line with the
     * property's one-day price and quantity 1. When the team picks a
     * multi-day stay, the form did not multiply that line by the days,
     * so a 16-night booking saved at the one-day price. On create, a
     * Venue Charge line that still carries exactly one day's price
     * (quantity 1, amount = rate) is expanded to quantity = days and
     * amount = rate x days. Add-on services are never multiplied, a
     * line already carrying the full-stay amount is left alone. On
     * edit this only repairs a stale one-day line when the sent
     * total already needs the expanded line (see applyRequest), so a
     * consistent old booking cannot change.
     */
    private List<BookingLineItemRequest> expandVenueChargeForDays(BookingRequest request) {
        List<BookingLineItemRequest> lineItems = request.lineItems();
        long days = bookingDays(request);
        if (lineItems == null || lineItems.isEmpty() || days <= 1) {
            return lineItems;
        }
        List<BookingLineItemRequest> expanded = new ArrayList<>(lineItems.size());
        boolean venueChargeDone = false;
        for (BookingLineItemRequest item : lineItems) {
            if (!venueChargeDone && isOneDayVenueCharge(item, days)) {
                expanded.add(new BookingLineItemRequest(
                        item.description(),
                        String.valueOf(days),
                        item.rate(),
                        item.rate().multiply(BigDecimal.valueOf(days))));
                venueChargeDone = true;
            } else {
                expanded.add(item);
            }
        }
        return expanded;
    }

    private boolean isOneDayVenueCharge(BookingLineItemRequest item, long days) {
        if (item.description() == null || item.rate() == null || item.amount() == null
                || item.rate().signum() <= 0
                || item.amount().compareTo(item.rate()) != 0) {
            return false;
        }
        if (!item.description().trim().matches("(?i).*\\bvenue charges?")) {
            return false;
        }
        String quantity = item.quantity() == null ? "" : item.quantity().trim();
        return quantity.matches("(?i)1(?:\\.0+)?(?:\\s*days?)?")
                || quantity.equals(String.valueOf(days));
    }

    private long bookingDays(BookingRequest request) {
        if (request.checkInDate() == null || request.checkOutDate() == null) {
            return 1;
        }
        return Math.max(1, ChronoUnit.DAYS.between(request.checkInDate(), request.checkOutDate()));
    }

    /** Same GST rule as app/website bookings (see PropertyPricing). */
    private BigDecimal autoGstAmount(BookingRequest request, Property property, BigDecimal subtotal) {
        long days = bookingDays(request);
        if (property != null) {
            return PropertyPricing.gstAmount(property, subtotal, days);
        }
        int rate;
        if (request.listingType().canonical() == PropertyType.WEDDING_LAWN) {
            rate = 18;
        } else {
            BigDecimal perDay = subtotal.divide(BigDecimal.valueOf(days), 2, RoundingMode.HALF_UP);
            rate = perDay.compareTo(new BigDecimal("7500")) <= 0 ? 5 : 18;
        }
        return subtotal.multiply(BigDecimal.valueOf(rate))
                .divide(new BigDecimal("100"), 0, RoundingMode.HALF_UP);
    }

    private Booking getOrThrow(String id) {
        return bookingRepository.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("Booking", id));
    }

    private BigDecimal subtotalOf(List<BookingLineItemRequest> lineItems) {
        if (lineItems == null) {
            return BigDecimal.ZERO;
        }
        return lineItems.stream()
                .map(BookingLineItemRequest::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal percentOf(BigDecimal base, BigDecimal percentage) {
        // Keep money scale (18880.00): stripTrailingZeros turned it
        // into 1.888E+4, which broke tests and could show in Admin.
        return base.multiply(percentage)
                .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
    }

    /**
     * Detail-page repair for a booking saved with a one-day Venue
     * Charge line but full-stay GST and total (subtotal Rs 10,000,
     * GST Rs 28,800, total Rs 1,88,800): the Admin detail adds the
     * line items itself, so it showed Rs 38,800. When expanding the
     * Venue Charge over the booking days makes subtotal - discount
     * + GST equal the saved total exactly, return the expanded line.
     * Consistent bookings are returned untouched; nothing is written
     * back to the database here.
     */
    private List<BookingLineItemResponse> repairedLineItems(Booking b) {
        List<BookingLineItemResponse> original = b.getLineItems().stream()
                .map(item -> new BookingLineItemResponse(
                        item.getDescription(),
                        item.getQuantity(),
                        item.getRate(),
                        item.getAmount()))
                .toList();
        if (b.getCheckInDate() == null || b.getCheckOutDate() == null
                || b.getAmount() == null || original.isEmpty()) {
            return original;
        }
        long days = Math.max(1, ChronoUnit.DAYS.between(b.getCheckInDate(), b.getCheckOutDate()));
        if (days <= 1) {
            return original;
        }
        BigDecimal discount = b.getDiscountAmount() != null ? b.getDiscountAmount() : BigDecimal.ZERO;
        BigDecimal gst = b.getGstAmount() != null ? b.getGstAmount() : BigDecimal.ZERO;
        BigDecimal subtotal = original.stream()
                .map(BookingLineItemResponse::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (subtotal.subtract(discount).add(gst).compareTo(b.getAmount()) == 0) {
            return original;
        }
        List<BookingLineItemResponse> expanded = new ArrayList<>(original.size());
        boolean venueChargeDone = false;
        for (BookingLineItemResponse item : original) {
            BookingLineItemRequest asRequest = new BookingLineItemRequest(
                    item.description(), item.quantity(), item.rate(), item.amount());
            if (!venueChargeDone && isOneDayVenueCharge(asRequest, days)) {
                expanded.add(new BookingLineItemResponse(
                        item.description(),
                        String.valueOf(days),
                        item.rate(),
                        item.rate().multiply(BigDecimal.valueOf(days))));
                venueChargeDone = true;
            } else {
                expanded.add(item);
            }
        }
        if (!venueChargeDone) {
            return original;
        }
        BigDecimal expandedSubtotal = expanded.stream()
                .map(BookingLineItemResponse::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return expandedSubtotal.subtract(discount).add(gst).compareTo(b.getAmount()) == 0
                ? expanded
                : original;
    }

    private BookingResponse toResponse(Booking b) {
        List<BookingLineItemResponse> lineItems = repairedLineItems(b);
        BigDecimal commissionAmount = b.getCommissionAmount();
        if (!lineItems.equals(b.getLineItems().stream()
                        .map(item -> new BookingLineItemResponse(
                                item.getDescription(), item.getQuantity(),
                                item.getRate(), item.getAmount()))
                        .toList())
                && b.getCommissionPercentage() != null
                && b.getCommissionPercentage().signum() > 0
                && b.getAmount() != null) {
            // Line items were repaired to the full stay; a commission
            // still calculated on the one-day subtotal or on the wrong
            // detail total follows the saved total instead.
            BigDecimal discount = b.getDiscountAmount() != null ? b.getDiscountAmount() : BigDecimal.ZERO;
            BigDecimal gst = b.getGstAmount() != null ? b.getGstAmount() : BigDecimal.ZERO;
            BigDecimal savedSubtotal = b.getLineItems().stream()
                    .map(BookingLineItem::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal staleOnSubtotal = percentOf(savedSubtotal, b.getCommissionPercentage());
            BigDecimal staleOnWrongTotal = percentOf(
                    savedSubtotal.subtract(discount).add(gst), b.getCommissionPercentage());
            if (commissionAmount != null
                    && (commissionAmount.compareTo(staleOnSubtotal) == 0
                    || commissionAmount.compareTo(staleOnWrongTotal) == 0)) {
                commissionAmount = percentOf(b.getAmount(), b.getCommissionPercentage());
            }
        }
        List<NightPriceResponse> priceNights = (peakPricingService != null
                && b.getId() != null
                && b.getGrandTotal() != null)
                ? peakPricingService.getBookingPriceNights(b.getId())
                : List.of();
        return new BookingResponse(
                b.getId(),
                b.getBookingNumber(),
                b.getCustomerName(),
                b.getCustomerPhone(),
                b.getCustomerEmail(),
                b.getProperty() != null ? b.getProperty().getId() : null,
                b.getProperty() != null ? b.getProperty().getTitle() : null,
                b.getListingType(),
                b.getBookingDate(),
                b.getCheckInDate(),
                b.getCheckOutDate(),
                b.getStartTime(),
                b.getEndTime(),
                b.getInvoiceNumber(),
                b.getGstin(),
                b.getPlaceOfSupply(),
                lineItems,
                b.getAmount(),
                b.getAdvanceAmount(),
                b.getCommissionPercentage(),
                commissionAmount,
                b.getDiscountAmount(),
                b.getGstAmount(),
                b.getPaymentMode(),
                b.getTransactionReference(),
                b.getNotes(),
                b.getStatus(),
                b.getPaymentStatus(),
                b.getCreatedAt(),
                b.getModifiedAt(),
                b.getBaseTotal(),
                b.getPeakUpliftTotal(),
                b.getGrandTotal(),
                b.getBalanceAmount(),
                priceNights
        );
    }

    private List<BookingLineItem> toLineItems(List<BookingLineItemRequest> requests) {
        if (requests == null) {
            return List.of();
        }
        return requests.stream().map(request -> {
            BookingLineItem item = new BookingLineItem();
            item.setDescription(request.description().trim());
            item.setQuantity(request.quantity().trim());
            item.setRate(request.rate());
            item.setAmount(request.amount());
            return item;
        }).toList();
    }

    private void validateBookingDates(BookingRequest request) {
        if (request.checkInDate() != null && request.checkOutDate() != null
                && request.checkOutDate().isBefore(request.checkInDate())) {
            throw new IllegalArgumentException("Check-out date cannot be before check-in date.");
        }
        boolean spansMultipleDays = request.checkInDate() != null
                && request.checkOutDate() != null
                && request.checkOutDate().isAfter(request.checkInDate());
        if (!spansMultipleDays && request.startTime() != null && request.endTime() != null
                && !request.endTime().isAfter(request.startTime())) {
            throw new IllegalArgumentException("End time must be after start time.");
        }
    }

    private void validateAmountBreakdown(List<BookingLineItemRequest> lineItems,
                                         BigDecimal discount, BigDecimal gst, BigDecimal amount) {
        if (lineItems == null || lineItems.isEmpty()) {
            return;
        }
        BigDecimal subtotal = lineItems.stream()
                .map(BookingLineItemRequest::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal expectedTotal = subtotal.subtract(discount).add(gst);
        if (discount.compareTo(subtotal) > 0 || expectedTotal.signum() < 0 || amount == null
                || expectedTotal.compareTo(amount) != 0) {
            throw new IllegalArgumentException(
                    "Total amount must equal service subtotal minus discount plus GST.");
        }
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
