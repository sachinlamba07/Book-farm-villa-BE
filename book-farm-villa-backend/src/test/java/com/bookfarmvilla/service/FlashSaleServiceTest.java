package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.response.EffectiveFlashSaleResponse;
import com.bookfarmvilla.entity.FlashSale;
import com.bookfarmvilla.entity.enums.FlashSaleScope;
import com.bookfarmvilla.repository.FlashSaleRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FlashSaleServiceTest {

    @Mock
    private FlashSaleRepository flashSaleRepository;

    @Mock
    private PropertyRepository propertyRepository;

    @InjectMocks
    private FlashSaleService flashSaleService;

    @Test
    void resolvesAllPropertyPricesWithOneCandidateQuery() {
        FlashSale sale = new FlashSale();
        sale.setId("sale-id");
        sale.setName("Weekend offer");
        sale.setDiscountPercentage(new BigDecimal("10"));
        sale.setScope(FlashSaleScope.ALL_PROPERTIES);
        sale.setStartsAt(Instant.now().minusSeconds(60));
        sale.setEndsAt(Instant.now().plusSeconds(60));

        when(flashSaleRepository.findActiveCandidates(any(Instant.class)))
                .thenReturn(List.of(sale));

        Map<String, EffectiveFlashSaleResponse> resolved =
                flashSaleService.resolveEffectiveSales(Map.of(
                        "property-1", new BigDecimal("10000"),
                        "property-2", new BigDecimal("20000")
                ));

        assertEquals(2, resolved.size());
        assertEquals(new BigDecimal("10000"), resolved.get("property-1").discountedPrice());
        assertEquals(new BigDecimal("20000"), resolved.get("property-2").discountedPrice());
        verify(flashSaleRepository).findActiveCandidates(any(Instant.class));
    }
}
