package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.FlashSaleRequest;
import com.bookfarmvilla.dto.response.EffectiveFlashSaleResponse;
import com.bookfarmvilla.dto.response.FlashSaleResponse;
import com.bookfarmvilla.entity.FlashSale;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.enums.FlashSaleScope;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.repository.FlashSaleRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class FlashSaleService {

    private final FlashSaleRepository flashSaleRepository;
    private final PropertyRepository propertyRepository;

    public FlashSaleService(FlashSaleRepository flashSaleRepository, PropertyRepository propertyRepository) {
        this.flashSaleRepository = flashSaleRepository;
        this.propertyRepository = propertyRepository;
    }

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = "flashSales", key = "'all'")
    public List<FlashSaleResponse> findAll() {
        return flashSaleRepository.findAllWithProperties(
                        Sort.by(Sort.Direction.DESC, "createdAt"))
                .stream()
                .map(this::toAdminResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public FlashSaleResponse findById(String id) {
        return toAdminResponse(getOrThrow(id));
    }

    @Transactional
    @CacheEvict(cacheNames = {"flashSales", "propertySearch", "propertyV2Search", "propertyCards", "propertyDetails",
            "propertyDetailSummaries", "propertyV2Details", "propertyCities"}, allEntries = true)
    public FlashSaleResponse create(FlashSaleRequest request) {
        FlashSale sale = new FlashSale();
        applyRequest(sale, request);
        return toAdminResponse(flashSaleRepository.save(sale));
    }

    @Transactional
    @CacheEvict(cacheNames = {"flashSales", "propertySearch", "propertyV2Search", "propertyCards", "propertyDetails",
            "propertyDetailSummaries", "propertyV2Details", "propertyCities"}, allEntries = true)
    public FlashSaleResponse update(String id, FlashSaleRequest request) {
        FlashSale sale = getOrThrow(id);
        applyRequest(sale, request);
        return toAdminResponse(flashSaleRepository.save(sale));
    }

    @Transactional
    @CacheEvict(cacheNames = {"flashSales", "propertySearch", "propertyV2Search", "propertyCards", "propertyDetails",
            "propertyDetailSummaries", "propertyV2Details", "propertyCities"}, allEntries = true)
    public void delete(String id) {
        flashSaleRepository.delete(getOrThrow(id));
    }

    @Transactional(readOnly = true)
    public EffectiveFlashSaleResponse resolveEffectiveSale(String propertyId, BigDecimal startingPrice) {
        if (startingPrice == null || startingPrice.compareTo(BigDecimal.ZERO) < 0) {
            return null;
        }

        return resolveEffectiveSales(Map.of(propertyId, startingPrice)).get(propertyId);
    }

    @Transactional(readOnly = true)
    public Map<String, EffectiveFlashSaleResponse> resolveEffectiveSales(
            Map<String, BigDecimal> startingPrices
    ) {
        if (startingPrices == null || startingPrices.isEmpty()) {
            return Map.of();
        }

        Instant now = Instant.now();
        List<FlashSale> candidates = flashSaleRepository.findActiveCandidates(now);
        Map<String, EffectiveFlashSaleResponse> resolved = new HashMap<>();

        startingPrices.forEach((propertyId, startingPrice) -> {
            if (startingPrice == null || startingPrice.compareTo(BigDecimal.ZERO) < 0) {
                return;
            }

            for (FlashSale sale : candidates) {
                if (saleAppliesToProperty(sale, propertyId)) {
                    resolved.put(propertyId, toEffectiveSale(sale, startingPrice, now));
                    break;
                }
            }
        });

        return resolved;
    }

    private EffectiveFlashSaleResponse toEffectiveSale(
            FlashSale sale,
            BigDecimal startingPrice,
            Instant now
    ) {
        BigDecimal percentage = sale.getDiscountPercentage();
        BigDecimal originalPrice = startingPrice.multiply(
                BigDecimal.ONE.add(percentage.divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP)))
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal amountSaved = originalPrice.subtract(startingPrice).setScale(2, RoundingMode.HALF_UP);

        return new EffectiveFlashSaleResponse(
                sale.getId(), sale.getName(), percentage, originalPrice, startingPrice,
                amountSaved, sale.getStartsAt(), sale.getEndsAt(), now, sale.isCountdownVisible());
    }

    private boolean saleAppliesToProperty(FlashSale sale, String propertyId) {
        if (sale.getScope() == FlashSaleScope.ALL_PROPERTIES) {
            return true;
        }
        return sale.getProperties().stream().anyMatch(property -> property.getId().equals(propertyId));
    }

    private void applyRequest(FlashSale sale, FlashSaleRequest request) {
        if (request.startsAt() == null || request.endsAt() == null) {
            throw new BadRequestException("Start and expiry times are required");
        }
        if (!request.endsAt().isAfter(request.startsAt())) {
            throw new BadRequestException("Expiry time must be after start time");
        }
        if (request.scope() == null) {
            throw new BadRequestException("Offer scope is required");
        }
        if (request.discountPercentage() == null
                || request.discountPercentage().compareTo(BigDecimal.ZERO) <= 0
                || request.discountPercentage().compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new BadRequestException("Discount percentage must be greater than zero and at most 100");
        }

        sale.setName(request.name().trim());
        sale.setDiscountPercentage(request.discountPercentage().setScale(2, RoundingMode.HALF_UP));
        sale.setScope(request.scope());
        sale.setStartsAt(request.startsAt());
        sale.setEndsAt(request.endsAt());
        sale.setCountdownVisible(request.countdownVisible() == null || request.countdownVisible());
        sale.setEnabled(request.enabled() == null || request.enabled());

        Set<Property> selectedProperties = new HashSet<>();
        if (request.scope() == FlashSaleScope.SELECTED_PROPERTIES) {
            if (request.propertyIds() == null || request.propertyIds().isEmpty()) {
                throw new BadRequestException("At least one property is required for a selected-property offer");
            }
            for (String propertyId : request.propertyIds()) {
                Property property = propertyRepository.findById(propertyId)
                        .orElseThrow(() -> ResourceNotFoundException.of("Property", propertyId));
                if (property.getStartingPrice() == null) {
                    throw new BadRequestException("Selected property must have a starting price: " + property.getTitle());
                }
                selectedProperties.add(property);
            }
        }
        sale.setProperties(selectedProperties);
    }

    private FlashSale getOrThrow(String id) {
        return flashSaleRepository.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("Flash sale", id));
    }

    private FlashSaleResponse toAdminResponse(FlashSale sale) {
        Instant now = Instant.now();
        String status;
        if (!sale.isEnabled()) {
            status = "DISABLED";
        } else if (now.isBefore(sale.getStartsAt())) {
            status = "FUTURE";
        } else if (!now.isBefore(sale.getEndsAt())) {
            status = "EXPIRED";
        } else {
            status = "ACTIVE";
        }

        Set<String> propertyIds = sale.getProperties().stream()
                .map(Property::getId)
                .collect(Collectors.toSet());

        return new FlashSaleResponse(
                sale.getId(), sale.getName(), sale.getDiscountPercentage(), sale.getScope(), propertyIds,
                sale.getStartsAt(), sale.getEndsAt(), sale.isCountdownVisible(), sale.isEnabled(), status,
                now, sale.getCreatedAt(), sale.getModifiedAt());
    }
}
