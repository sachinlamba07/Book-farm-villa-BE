package com.bookfarmvilla.entity;

import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;
import com.bookfarmvilla.entity.enums.PropertyType;
import jakarta.persistence.Column;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * An admin-recorded booking transaction. Bookings are created by the internal
 * team after confirming a booking over the phone - there is no public/self-serve
 * booking flow (see the "call a booking expert" model for this project).
 */
@Entity
@Table(name = "bookings")
@Getter
@Setter
@NoArgsConstructor
public class Booking extends BaseEntity {

    @Column(name = "customer_name", nullable = false)
    private String customerName;

    @Column(name = "customer_phone")
    private String customerPhone;

    @Column(name = "customer_email")
    private String customerEmail;

    /** Optional link to the actual listing, if the admin booked a specific one. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "property_id")
    private Property property;

    /**
     * Optional link to the logged-in customer (mobile app bookings).
     * Nullable/additive: admin and website bookings created without a login
     * keep this null and are unchanged.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_user_id")
    private User customerUser;

    @Enumerated(EnumType.STRING)
    @Column(name = "listing_type", nullable = false)
    private PropertyType listingType;

    @Column(name = "booking_date", nullable = false)
    private LocalDate bookingDate;

    @Column(name = "check_in_date")
    private LocalDate checkInDate;

    @Column(name = "check_out_date")
    private LocalDate checkOutDate;

    @Column(name = "start_time")
    private LocalTime startTime;

    @Column(name = "end_time")
    private LocalTime endTime;

    @Column(name = "invoice_number", length = 80)
    private String invoiceNumber;

    @Column(name = "booking_number", nullable = false, unique = true, length = 20)
    private String bookingNumber;

    @Column(name = "gstin", length = 32)
    private String gstin;

    @Column(name = "place_of_supply", length = 120)
    private String placeOfSupply;

    @ElementCollection
    @CollectionTable(name = "booking_line_items", joinColumns = @JoinColumn(name = "booking_id"))
    @OrderColumn(name = "line_order")
    private List<BookingLineItem> lineItems = new ArrayList<>();

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "advance_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal advanceAmount = BigDecimal.ZERO;

    @Column(name = "commission_percentage", nullable = false, precision = 5, scale = 2)
    private BigDecimal commissionPercentage = BigDecimal.ZERO;

    @Column(name = "commission_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal commissionAmount = BigDecimal.ZERO;

    @Column(name = "discount_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Column(name = "gst_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal gstAmount = BigDecimal.ZERO;

    /** Immutable peak pricing snapshot columns (nullable for legacy/manual bookings). */
    @Column(name = "base_total", precision = 12, scale = 2)
    private BigDecimal baseTotal;

    @Column(name = "peak_uplift_total", precision = 12, scale = 2)
    private BigDecimal peakUpliftTotal;

    @Column(name = "grand_total", precision = 12, scale = 2)
    private BigDecimal grandTotal;

    @Column(name = "balance_amount", precision = 12, scale = 2)
    private BigDecimal balanceAmount;

    @Column(name = "payment_mode", length = 40)
    private String paymentMode;

    @Column(name = "transaction_reference", length = 120)
    private String transactionReference;

    /** Optional coupon code applied on this booking (authoritative link is coupon_redemptions). */
    @Column(name = "coupon_code", length = 30)
    private String couponCode;

    @Column(name = "notes", length = 2000)
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BookingStatus status = BookingStatus.PENDING;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status", nullable = false)
    private PaymentStatus paymentStatus = PaymentStatus.UNPAID;

    /** Partner tapped Accept Booking (seen it). Null = not accepted yet. */
    @Column(name = "partner_accepted_at")
    private Instant partnerAcceptedAt;

    /** Partner tapped Check-in on the booking day. Null = not checked in. */
    @Column(name = "partner_checkin_at")
    private Instant partnerCheckinAt;

    /** Partner tapped Check-out; booking becomes COMPLETED. */
    @Column(name = "partner_checkout_at")
    private Instant partnerCheckoutAt;
}
