package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.PropertyRequest;
import com.bookfarmvilla.dto.response.PageResponse;
import com.bookfarmvilla.dto.response.EffectiveFlashSaleResponse;
import com.bookfarmvilla.dto.response.PropertyDetailSummaryRow;
import com.bookfarmvilla.dto.response.PropertyImageResponse;
import com.bookfarmvilla.dto.response.PropertyResponse;
import com.bookfarmvilla.dto.response.PropertyV2Response;
import com.bookfarmvilla.entity.Amenity;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.PropertyImage;
import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.entity.enums.PropertyType;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.repository.AmenityRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import com.bookfarmvilla.repository.PropertySpecifications;
import com.bookfarmvilla.util.PropertyCode;
import com.bookfarmvilla.util.PropertySlug;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class PropertyService {

    private static final int MAX_PAGE_SIZE = 100;

    private final PropertyRepository propertyRepository;
    private final AmenityRepository amenityRepository;
    private final FlashSaleService flashSaleService;
    private InAppNotificationService inAppNotificationService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setInAppNotificationService(InAppNotificationService inAppNotificationService) {
        this.inAppNotificationService = inAppNotificationService;
    }

    public PropertyService(PropertyRepository propertyRepository, AmenityRepository amenityRepository,
                           FlashSaleService flashSaleService) {
        this.propertyRepository = propertyRepository;
        this.amenityRepository = amenityRepository;
        this.flashSaleService = flashSaleService;
    }

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = "propertySearch", key =
            "T(java.util.Objects).toString(#city, '') + '|' + "
            + "T(java.util.Objects).toString(#type, '') + '|' + "
            + "T(java.util.Objects).toString(#status, '') + '|' + "
            + "T(java.util.Objects).toString(#minCapacity, '') + '|' + "
            + "T(java.util.Objects).toString(#keyword, '') + '|' + #pageable.toString()")
    public PageResponse<PropertyResponse> search(
            String city, PropertyType type, ListingStatus status, Integer minCapacity, String keyword,
            Pageable pageable) {
        pageable = PageRequest.of(pageable.getPageNumber(), Math.min(pageable.getPageSize(), MAX_PAGE_SIZE),
                pageable.getSort());
        Specification<Property> spec = Specification.where(PropertySpecifications.hasCity(city))
                .and(PropertySpecifications.hasType(type))
                .and(PropertySpecifications.hasStatus(status))
                .and(PropertySpecifications.minCapacity(minCapacity))
                .and(PropertySpecifications.titleContains(keyword));

        Page<Property> page = propertyRepository.findAll(spec, pageable);
        Map<String, EffectiveFlashSaleResponse> effectiveSales =
                resolveEffectiveSales(page.getContent());
        return PageResponse.from(page.map(property ->
                toResponse(property, effectiveSales.get(property.getId()))));
    }

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = "propertyV2Search", key =
            "T(java.util.Objects).toString(#city, '') + '|' + "
            + "T(java.util.Objects).toString(#type, '') + '|' + "
            + "T(java.util.Objects).toString(#status, '') + '|' + "
            + "T(java.util.Objects).toString(#minCapacity, '') + '|' + "
            + "T(java.util.Objects).toString(#keyword, '') + '|' + #pageable.toString()")
    public PageResponse<PropertyV2Response> searchV2(
            String city, PropertyType type, ListingStatus status, Integer minCapacity, String keyword,
            Pageable pageable) {
        pageable = PageRequest.of(pageable.getPageNumber(), Math.min(pageable.getPageSize(), MAX_PAGE_SIZE),
                pageable.getSort());
        Specification<Property> spec = Specification.where(PropertySpecifications.hasCity(city))
                .and(PropertySpecifications.hasType(type))
                .and(PropertySpecifications.hasStatus(status))
                .and(PropertySpecifications.minCapacity(minCapacity))
                .and(PropertySpecifications.titleContains(keyword));

        Page<Property> page = propertyRepository.findAll(spec, pageable);
        Map<String, EffectiveFlashSaleResponse> effectiveSales =
                resolveEffectiveSales(page.getContent());
        return PageResponse.from(page.map(property ->
                toV2Response(property, effectiveSales.get(property.getId()))));
    }

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = "propertyDetails", key = "#id")
    public PropertyResponse findById(String id) {
        Property property = getOrThrow(id);
        return toResponse(property, resolveEffectiveSale(property));
    }

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = "propertyDetailSummaries", key = "#identifier")
    public PropertyResponse findDetailSummaryByIdentifier(String identifier) {
        PropertyDetailSummaryRow row = propertyRepository.findDetailSummaryByIdentifier(identifier)
                .orElseThrow(() -> ResourceNotFoundException.of("Property", identifier));
        Double averageRating = row.ratingCount() != null && row.ratingCount() > 0
                ? row.ratingAverage()
                : null;
        List<PropertyImageResponse> primaryImages = propertyRepository
                .findDetailSummaryPrimaryImage(row.id(), PageRequest.of(0, 1));

        return new PropertyResponse(
                row.id(), row.slug(), row.title(), row.description(), row.type(),
                row.address(), row.city(), row.latitude(), row.longitude(),
                row.startingPrice(), row.endingPrice(), row.capacity(), null,
                row.status(), Set.of(), primaryImages == null ? List.of() : primaryImages, averageRating,
                row.createdAt(), row.modifiedAt(), null,
                row.weekendPrice(), row.minGuests(), row.extraGuestPrice(),
                row.pricePerPlate(), row.bedrooms(), row.weekendUpliftPercentage()
        );
    }

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = "propertyV2Details", key = "#id")
    public PropertyV2Response findByIdV2(String id) {
        Property property = getOrThrow(id);
        return toV2Response(property, resolveEffectiveSale(property));
    }

    /** Distinct cities that have at least one ACTIVE property. */
    @Transactional(readOnly = true)
    @Cacheable(cacheNames = "propertyCities", key = "'active'")
    public List<String> findActiveCities() {
        return propertyRepository.findActiveCities();
    }

    @Transactional
    @CacheEvict(cacheNames = { "flashSales", "propertySearch", "propertyV2Search", "propertyCards", "propertyDetails",
            "propertyDetailSummaries",
            "propertyV2Details", "propertyCities" }, allEntries = true)
    public PropertyResponse create(PropertyRequest request) {
        assertPropertyCodeAvailable(null, request);
        Property property = new Property();
        property.setId(request.id()); // preserved if provided, generated in BaseEntity otherwise
        applyRequest(property, request);
        Property saved = propertyRepository.save(property);
        return toResponse(saved, resolveEffectiveSale(saved));
    }

    @Transactional
    @CacheEvict(cacheNames = { "flashSales", "propertySearch", "propertyV2Search", "propertyCards", "propertyDetails",
            "propertyDetailSummaries",
            "propertyV2Details", "propertyCities" }, allEntries = true)
    public PropertyResponse update(String id, PropertyRequest request) {
        Property property = getOrThrow(id);
        assertPropertyCodeAvailable(property, request);
        applyRequest(property, request);
        Property saved = propertyRepository.save(property);
        return toResponse(saved, resolveEffectiveSale(saved));
    }

    @Transactional
    @CacheEvict(cacheNames = { "flashSales", "propertySearch", "propertyV2Search", "propertyCards", "propertyDetails",
            "propertyDetailSummaries",
            "propertyV2Details", "propertyCities" }, allEntries = true)
    public void delete(String id) {
        propertyRepository.delete(getOrThrow(id));
    }

    /**
     * Change only the listing status (admin approve/reject of a
     * partner-submitted property). Nothing else on the property changes.
     */
    @Transactional
    @CacheEvict(cacheNames = { "flashSales", "propertySearch", "propertyV2Search", "propertyCards", "propertyDetails",
            "propertyDetailSummaries",
            "propertyV2Details", "propertyCities" }, allEntries = true)
    public PropertyResponse setListingStatus(String id, ListingStatus status) {
        return setListingStatus(id, status, null);
    }

    /**
     * Admin approve/reject with the reject reason the submitting
     * partner/listing partner will see in their app. Reason is optional
     * in the API so the existing Admin reject button keeps working
     * until the Admin page sends one; approving clears any old reason.
     */
    @Transactional
    @CacheEvict(cacheNames = { "flashSales", "propertySearch", "propertyV2Search", "propertyCards", "propertyDetails",
            "propertyDetailSummaries",
            "propertyV2Details", "propertyCities" }, allEntries = true)
    public PropertyResponse setListingStatus(String id, ListingStatus status, String rejectionReason) {
        Property property = getOrThrow(id);
        property.setStatus(status);
        if (status == ListingStatus.REJECTED) {
            String reason = rejectionReason == null ? null : rejectionReason.trim();
            property.setRejectionReason(reason == null || reason.isEmpty() ? null
                    : reason.substring(0, Math.min(reason.length(), 500)));
        } else {
            property.setRejectionReason(null);
        }
        Property saved = propertyRepository.save(property);
        notifyPropertyStatusChange(saved, status);
        return toResponse(saved, resolveEffectiveSale(saved));
    }

    private void notifyPropertyStatusChange(Property property, ListingStatus status) {
        if (inAppNotificationService == null || property == null) {
            return;
        }
        if (status != ListingStatus.ACTIVE && status != ListingStatus.REJECTED) {
            return;
        }
        String label = property.getOriginalPropertyName() != null && !property.getOriginalPropertyName().isBlank()
                ? property.getOriginalPropertyName()
                : property.getTitle();
        String type = status == ListingStatus.ACTIVE ? "PROPERTY_APPROVED" : "PROPERTY_REJECTED";
        String title = status == ListingStatus.ACTIVE ? "Property approved" : "Property rejected";
        String body;
        if (status == ListingStatus.ACTIVE) {
            body = "Your property \"" + label + "\" is now approved and live on BookFarmVilla.";
        } else {
            String reason = property.getRejectionReason();
            body = (reason != null && !reason.isBlank())
                    ? "Your property \"" + label + "\" was rejected: " + reason
                    : "Your property \"" + label + "\" was rejected. Please contact support for details.";
        }
        String ownerId = property.getOwnerUser() != null ? property.getOwnerUser().getId() : null;
        String listerId = property.getListingReferrerUser() != null
                ? property.getListingReferrerUser().getId() : null;
        if (ownerId != null) {
            inAppNotificationService.notifySafely(ownerId, type, title, body, "PROPERTY", property.getId());
        }
        if (listerId != null && !listerId.equals(ownerId)) {
            inAppNotificationService.notifySafely(listerId, type, title, body, "PROPERTY", property.getId());
        }
    }

    /**
     * A public code (Farmhouse 1335, HH 102, ...) already registered on
     * another property - in any status, waiting included - can never be
     * given again, whether it arrives through the title or the slug and
     * whether the property comes from Admin, Partner Mode or the Listing
     * Partner app; every create/update passes through here. Keeping the
     * property's own existing code on edit is always allowed, so a
     * legacy duplicate can still be edited and cleaned up. The series
     * lock is held until this transaction commits, so two saves at the
     * same moment cannot both take the same new code.
     */
    private void assertPropertyCodeAvailable(Property existing, PropertyRequest request) {
        Set<PropertyCode.Code> candidate = PropertyCode.codesOf(request.title(), request.slug());
        if (candidate.isEmpty()) {
            return;
        }
        Set<PropertyCode.Code> own = existing == null
                ? Set.of()
                : PropertyCode.codesOf(existing.getTitle(), existing.getSlug());
        Set<PropertyCode.Code> newCodes = new HashSet<>(candidate);
        newCodes.removeAll(own);
        if (newCodes.isEmpty()) {
            return;
        }
        newCodes.stream()
                .map(PropertyCode.Code::series)
                .distinct()
                .sorted(Comparator.comparing(Enum::name))
                .forEach(series -> propertyRepository.lockPropertyCodeSeries(
                        PropertyCode.lockKey(series)));
        for (var row : propertyRepository.findAllPropertyCodes()) {
            if (existing != null && row.id().equals(existing.getId())) {
                continue;
            }
            if (request.id() != null && row.id().equals(request.id())) {
                continue;
            }
            for (PropertyCode.Code taken : PropertyCode.codesOf(row.title(), row.slug())) {
                if (newCodes.contains(taken)) {
                    throw new BadRequestException("Property code " + taken.display()
                            + " is already in use. Please use a different code.");
                }
            }
        }
    }

    /**
     * Blank means "not sent / form field was empty", never "delete the
     * saved value". Farmhouse 1335 lost its description and original name
     * when an edit form submitted empty fields (28 Dec), so an edit can
     * only replace a value with a typed one.
     */
    private String keepIfBlank(String saved, String incoming) {
        return incoming == null || incoming.isBlank() ? saved : incoming.trim();
    }

    private void applyRequest(Property property, PropertyRequest request) {
        property.setTitle(keepIfBlank(property.getTitle(), request.title()));
        property.setCity(keepIfBlank(property.getCity(), request.city()));
        property.setSlug(resolveSlug(property, request.slug()));
        property.setOriginalPropertyName(
                keepIfBlank(property.getOriginalPropertyName(), request.originalPropertyName()));
        property.setDescription(keepIfBlank(property.getDescription(), request.description()));
        if (request.type() != null) {
            property.setType(request.type().canonical());
        }
        property.setAddress(keepIfBlank(property.getAddress(), request.address()));
        if (request.latitude() != null) {
            property.setLatitude(request.latitude());
        }
        if (request.longitude() != null) {
            property.setLongitude(request.longitude());
        }
        if (request.startingPrice() != null && request.startingPrice().signum() > 0) {
            property.setStartingPrice(request.startingPrice());
        }
        if (request.endingPrice() != null && request.endingPrice().signum() > 0) {
            property.setEndingPrice(request.endingPrice());
        }
        if (request.capacity() != null && request.capacity() > 0) {
            property.setCapacity(request.capacity());
        }
        if (Boolean.TRUE.equals(request.clearWeekendUpliftPercentage())) {
            property.setWeekendUpliftPercentage(null);
        } else if (request.weekendUpliftPercentage() != null) {
            if (request.weekendUpliftPercentage().compareTo(java.math.BigDecimal.ZERO) < 0) {
                throw new BadRequestException("Weekend price increase must be 0 or greater.");
            }
            property.setWeekendUpliftPercentage(
                    request.weekendUpliftPercentage().setScale(2, java.math.RoundingMode.HALF_UP));
        }
        property.setContactPhone(keepIfBlank(property.getContactPhone(), request.contactPhone()));
        property.setStatus(request.status() != null ? request.status() : ListingStatus.ACTIVE);
        if (property.getStatus() != ListingStatus.REJECTED) {
            property.setRejectionReason(null);
        }

        boolean amenitiesSent = (request.amenityIds() != null && !request.amenityIds().isEmpty())
                || (request.amenities() != null && !request.amenities().isEmpty());
        if (amenitiesSent) {
            Set<Amenity> amenities = new HashSet<>();
            if (request.amenityIds() != null) {
                Set<Amenity> amenitiesById = new HashSet<>(amenityRepository.findAllById(request.amenityIds()));
                if (amenitiesById.size() != request.amenityIds().size()) {
                    throw new BadRequestException("One or more amenity IDs are invalid");
                }
                amenities.addAll(amenitiesById);
            }

            if (request.amenities() != null) {
                for (String name : request.amenities()) {
                    String normalizedName = name.trim();
                    Amenity amenity = amenityRepository.findByNameIgnoreCase(normalizedName)
                            .orElseGet(() -> {
                                Amenity newAmenity = new Amenity();
                                newAmenity.setName(normalizedName);
                                return amenityRepository.save(newAmenity);
                            });
                    amenities.add(amenity);
                }
            }

            property.setAmenities(amenities);
        }

        if (request.imageUrls() != null && !request.imageUrls().isEmpty()) {
            property.getImages().clear();
            for (int i = 0; i < request.imageUrls().size(); i++) {
                PropertyImage image = new PropertyImage();
                image.setProperty(property);
                image.setUrl(request.imageUrls().get(i));
                image.setPrimary(i == 0);
                property.getImages().add(image);
            }
        }
    }

    private Property getOrThrow(String id) {
        return propertyRepository.findById(id)
                .or(() -> propertyRepository.findBySlug(id))
                .orElseThrow(() -> ResourceNotFoundException.of("Property", id));
    }

    private String resolveSlug(Property property, String requestedSlug) {
        // Editing an existing property without a slug keeps its website
        // URL exactly as it was - never regenerate from title/city.
        if ((requestedSlug == null || requestedSlug.isBlank())
                && property.getId() != null && property.getSlug() != null
                && !property.getSlug().isBlank()) {
            return property.getSlug();
        }
        boolean generated = requestedSlug == null || requestedSlug.isBlank();
        String baseSlug = generated
                ? PropertySlug.from(property.getTitle(), property.getCity())
                : requestedSlug.trim();
        String slug = baseSlug;
        int suffix = 2;
        while (true) {
            Property existing = propertyRepository.findBySlug(slug).orElse(null);
            if (existing == null || existing.getId().equals(property.getId())) {
                return slug;
            }
            if (!generated) {
                throw new BadRequestException("Property slug is already in use");
            }
            slug = PropertySlug.withSuffix(baseSlug, suffix++);
        }
    }

    private PropertyResponse toResponse(
            Property p,
            EffectiveFlashSaleResponse effectiveSale
    ) {
        List<PropertyImageResponse> images = p.getImages().stream()
                .map(img -> new PropertyImageResponse(img.getId(), img.getUrl(), img.isPrimary()))
                .toList();

        Set<String> amenityNames = p.getAmenities().stream()
                .map(Amenity::getName)
                .collect(Collectors.toSet());

        Double avgRating = p.getRatingCount() != null && p.getRatingCount() > 0
                ? p.getRatingAverage()
                : null;

        return new PropertyResponse(
                p.getId(), p.getSlug(), p.getTitle(), p.getDescription(), p.getType(), p.getAddress(), p.getCity(),
                p.getLatitude(), p.getLongitude(), p.getStartingPrice(), p.getEndingPrice(),
                p.getCapacity(), p.getContactPhone(), p.getStatus(),
                amenityNames, images, avgRating, p.getCreatedAt(), p.getModifiedAt(),
                effectiveSale, p.getWeekendPrice(), p.getMinGuests(), p.getExtraGuestPrice(),
                p.getPricePerPlate(), p.getBedrooms(), p.getWeekendUpliftPercentage());
    }

    private PropertyV2Response toV2Response(
            Property property,
            EffectiveFlashSaleResponse effectiveSale
    ) {
        PropertyResponse response = toResponse(property, effectiveSale);
        return new PropertyV2Response(
                response.id(), response.slug(), response.title(), property.getOriginalPropertyName(),
                response.description(),
                response.type(), response.address(), response.city(), response.latitude(), response.longitude(),
                response.startingPrice(), response.endingPrice(), response.capacity(), response.contactPhone(),
                response.status(), response.amenities(), response.images(), response.averageRating(),
                response.createdAt(), response.modifiedAt(), response.flashSale(),
                response.weekendPrice(), response.minGuests(), response.extraGuestPrice(),
                response.pricePerPlate(), response.bedrooms(), response.weekendUpliftPercentage());
    }

    private Map<String, EffectiveFlashSaleResponse> resolveEffectiveSales(
            List<Property> properties
    ) {
        if (flashSaleService == null || properties.isEmpty()) {
            return Map.of();
        }
        Map<String, java.math.BigDecimal> startingPrices = new HashMap<>();
        properties.forEach(property ->
                startingPrices.put(property.getId(), property.getStartingPrice()));
        return flashSaleService.resolveEffectiveSales(startingPrices);
    }

    private EffectiveFlashSaleResponse resolveEffectiveSale(Property property) {
        return flashSaleService == null
                ? null
                : flashSaleService.resolveEffectiveSale(
                        property.getId(), property.getStartingPrice());
    }
}