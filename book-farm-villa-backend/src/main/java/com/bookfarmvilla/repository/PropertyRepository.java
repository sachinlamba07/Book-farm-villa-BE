package com.bookfarmvilla.repository;

import com.bookfarmvilla.dto.response.PropertyCardAmenityRow;
import com.bookfarmvilla.dto.response.PropertyDetailSummaryRow;
import com.bookfarmvilla.dto.response.PropertyImageResponse;
import com.bookfarmvilla.dto.response.PropertyTypeCountRow;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.enums.PropertyType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PropertyRepository extends JpaRepository<Property, String>, JpaSpecificationExecutor<Property> {
    Optional<Property> findBySlug(String slug);

    @Query("""
            select new com.bookfarmvilla.dto.response.PropertyDetailSummaryRow(
                p.id, p.slug, p.title, p.description, p.type, p.address, p.city,
                p.latitude, p.longitude, p.startingPrice, p.endingPrice, p.capacity,
                p.status, p.ratingAverage, p.ratingCount, p.createdAt, p.modifiedAt)
            from Property p
            where p.id = :identifier or p.slug = :identifier
            """)
    Optional<PropertyDetailSummaryRow> findDetailSummaryByIdentifier(
            @Param("identifier") String identifier
    );

    @Query("""
            select new com.bookfarmvilla.dto.response.PropertyImageResponse(image.id, image.url, image.isPrimary)
            from PropertyImage image
            where image.property.id = :propertyId
            order by image.isPrimary desc, image.createdAt
            """)
    List<PropertyImageResponse> findDetailSummaryPrimaryImage(
            @Param("propertyId") String propertyId,
            Pageable pageable
    );

    /** BFV Listing Partner app: only properties this listing partner submitted. */
    @Query("select property from Property property where property.listingReferrerUser.id = :listingReferrerUserId order by property.createdAt desc")
    List<Property> findByListingReferrerUserId(@Param("listingReferrerUserId") String listingReferrerUserId);

    /** Mobile Partner Mode: only properties owned by the logged-in partner. */
    @Query("select property from Property property where property.ownerUser.id = :ownerUserId order by property.createdAt desc")
    Page<Property> findByOwnerUserId(@Param("ownerUserId") String ownerUserId, Pageable pageable);

    /** Admin owner-linking: old listings not yet assigned to a partner login. */
    Page<Property> findByOwnerUserIsNullOrderByCreatedAtDesc(Pageable pageable);

    @Query("""
            select new com.bookfarmvilla.dto.response.PropertyCardAmenityRow(property.id, amenity.name)
            from Property property join property.amenities amenity
            where property.id in :propertyIds
            order by property.id, amenity.name
            """)
    List<PropertyCardAmenityRow> findCardAmenities(@Param("propertyIds") List<String> propertyIds);

    /** Titles of one type, used to assign the next public code (e.g. Farmhouse 1344). */
    @Query("select property.title from Property property where property.type = :type")
    List<String> findTitlesByType(@Param("type") PropertyType type);

    /** Distinct cities of ACTIVE properties, for the city filter dropdown. */
    @Query("""
            select distinct p.city from Property p
            where p.status = com.bookfarmvilla.entity.enums.ListingStatus.ACTIVE
            order by p.city
            """)
    List<String> findActiveCities();

    /** Number of properties per type (all statuses), for the admin dashboard. */
    @Query("""
            select new com.bookfarmvilla.dto.response.PropertyTypeCountRow(p.type, count(p))
            from Property p
            group by p.type
            """)
    List<PropertyTypeCountRow> countGroupedByType();

    /**
     * Mobile double-booking guard: locks the property row for the caller's
     * transaction so concurrent app bookings for the same property are
     * serialized (see PropertyAvailabilityService.assertAvailable).
     */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Property p where p.id = :id")
    Optional<Property> findByIdForUpdate(@Param("id") String id);
}