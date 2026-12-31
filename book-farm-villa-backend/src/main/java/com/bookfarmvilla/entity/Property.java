package com.bookfarmvilla.entity;

import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.entity.enums.PropertyType;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Entity
@Table(name = "properties")
@Getter
@Setter
@NoArgsConstructor
public class Property extends BaseEntity {

    @Column(nullable = false)
    private String title;

    @Column(nullable = false, unique = true)
    private String slug;

    @Column(name = "original_property_name")
    private String originalPropertyName;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PropertyType type;

    private String address;

    @Column(nullable = false)
    private String city;

    /** Exact coordinates for the property, used to plot it on a map. Both optional. */
    private Double latitude;

    private Double longitude;

    @Column(name = "starting_price", precision = 12, scale = 2)
    private java.math.BigDecimal startingPrice;

    @Column(name = "ending_price", precision = 12, scale = 2)
    private java.math.BigDecimal endingPrice;

    private Integer capacity;

    @Column(name = "contact_phone", nullable = false)
    private String contactPhone;

    @Column(name = "rating_avg", nullable = false)
    private Double ratingAverage = 0.0;

    @Column(name = "rating_count", nullable = false)
    private Long ratingCount = 0L;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ListingStatus status = ListingStatus.ACTIVE;

    /**
     * Why the team rejected this listing (admin reject). Shown only to
     * the partner/listing partner who submitted it, never to customers.
     * Cleared when the property leaves REJECTED (approve or edit-resubmit).
     */
    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    /**
     * Optional link to the property owner's login (mobile app Partner Mode).
     * Nullable/additive: existing website listings keep this null until the
     * team assigns an owner.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "owner_user_id")
    private User ownerUser;

    /**
     * Listing referrer who listed this property (mobile Slice 4): earns 1%
     * of the venue amount on every booking. Attached by admin only.
     * Nullable/additive; phone is kept for a listing partner who has not
     * signed up yet.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "listing_referrer_user_id")
    private User listingReferrerUser;

    @Column(name = "listing_referrer_phone", length = 20)
    private String listingReferrerPhone;

    // Listing-partner submission details (additive, all nullable so
    // existing website listings are untouched).
    private String area;

    @Column(name = "weekend_price", precision = 12, scale = 2)
    private java.math.BigDecimal weekendPrice;

    /**
     * Per-property weekend uplift % override for Peak Pricing (Saturday & Sunday nights).
     * NULL = use global default from pricing_settings (default 30%); 0 = disabled for this property.
     */
    @Column(name = "weekend_uplift_percentage", precision = 5, scale = 2)
    private java.math.BigDecimal weekendUpliftPercentage;

    @Column(name = "min_guests")
    private Integer minGuests;

    @Column(name = "extra_guest_price", precision = 12, scale = 2)
    private java.math.BigDecimal extraGuestPrice;

    private Integer bedrooms;

    /** Venue contact person name; the number is the existing contactPhone. */
    @Column(name = "contact_name")
    private String contactName;

    /** Owner name as submitted by the listing partner (owner login is ownerUser). */
    @Column(name = "owner_name")
    private String ownerName;

    /**
     * Owner mobile (10 digits) as submitted by the listing partner.
     * Kept on the property itself, not only through ownerUser, so the
     * number never disappears from the listing/admin view and the owner
     * logging in with this number can claim the property even if the
     * owner_user_id link was missing or pointed at a duplicate account.
     * Never sent to customers/public APIs.
     */
    @Column(name = "owner_mobile", length = 20)
    private String ownerMobile;

    /** True when price is per plate (wedding lawns); null = not set by submitter. */
    @Column(name = "price_per_plate")
    private Boolean pricePerPlate;

    @OneToMany(mappedBy = "property", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("isPrimary DESC")
    @BatchSize(size = 50)
    private List<PropertyImage> images = new ArrayList<>();

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "property_amenities",
            joinColumns = @JoinColumn(name = "property_id"),
            inverseJoinColumns = @JoinColumn(name = "amenity_id")
    )
    @BatchSize(size = 50)
    private Set<Amenity> amenities = new HashSet<>();
}
