package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.SpecialPricingRuleRequest;
import com.bookfarmvilla.dto.response.NightPriceResponse;
import com.bookfarmvilla.dto.response.PeakPricingQuoteResponse;
import com.bookfarmvilla.entity.PricingSettings;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.SpecialPricingRule;
import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.entity.enums.PropertyType;
import com.bookfarmvilla.entity.enums.SpecialPricingScope;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.repository.BookingPriceNightRepository;
import com.bookfarmvilla.repository.PricingSettingsRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import com.bookfarmvilla.repository.SpecialPricingRuleRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(MockitoExtension.class)
class PeakPricingServiceTest {

    @Mock
    private PricingSettingsRepository settingsRepository;

    @Mock
    private SpecialPricingRuleRepository ruleRepository;

    @Mock
    private PropertyRepository propertyRepository;

    @Mock
    private BookingPriceNightRepository bookingPriceNightRepository;

    private PeakPricingService service;

    @BeforeEach
    void setUp() {
        service = new PeakPricingService(
                settingsRepository,
                ruleRepository,
                propertyRepository,
                bookingPriceNightRepository,
                new ObjectMapper()
        );
    }

    private PricingSettings defaultSettings() {
        PricingSettings s = new PricingSettings();
        s.setId(PricingSettings.DEFAULT_ID);
        s.setDefaultWeekendPercentage(new BigDecimal("30.00"));
        s.setAdvancePercentage(new BigDecimal("30.00"));
        s.setAdvanceRounding(new BigDecimal("100.00"));
        return s;
    }

    private Property property(String id, String title, String basePrice, BigDecimal weekendOverride) {
        Property p = new Property();
        p.setId(id);
        p.setTitle(title);
        p.setType(PropertyType.FARMHOUSE);
        p.setStatus(ListingStatus.ACTIVE);
        p.setStartingPrice(new BigDecimal(basePrice));
        p.setWeekendUpliftPercentage(weekendOverride);
        return p;
    }

    private SpecialPricingRule rule(
            String id,
            String name,
            LocalDate start,
            LocalDate end,
            String percentage,
            SpecialPricingScope scope,
            boolean active,
            Set<Property> properties
    ) {
        SpecialPricingRule r = new SpecialPricingRule();
        r.setId(id);
        r.setName(name);
        r.setStartNightDate(start);
        r.setEndNightDate(end);
        r.setPercentage(new BigDecimal(percentage));
        r.setScope(scope);
        r.setActive(active);
        if (properties != null) {
            r.setProperties(properties);
        }
        return r;
    }

    @Test
    void caseA_friToMon_chargesFriBaseAndSatSunWeekend() {
        // Fri 1 Jan 2027 -> Mon 4 Jan 2027: 8,000 + 10,400 + 10,400 = 28,800
        // Advance: 30% = 8,640 -> rounded nearest 100 = 8,600; Balance = 20,200
        Property p = property("prop-a", "Villa A", "8000", null);

        PeakPricingQuoteResponse quote = service.calculateQuote(
                p,
                LocalDate.of(2027, 1, 1),
                LocalDate.of(2027, 1, 4),
                defaultSettings(),
                List.of()
        );

        assertEquals(3, quote.numberOfNights());
        assertEquals(0, new BigDecimal("24000").compareTo(quote.baseTotal()));
        assertEquals(0, new BigDecimal("4800").compareTo(quote.peakUpliftTotal()));
        assertEquals(0, new BigDecimal("28800").compareTo(quote.grandTotal()));
        assertEquals(0, new BigDecimal("8600").compareTo(quote.advanceAmount()));
        assertEquals(0, new BigDecimal("20200").compareTo(quote.balanceAmount()));

        NightPriceResponse fri = quote.nights().get(0);
        assertEquals(LocalDate.of(2027, 1, 1), fri.date());
        assertEquals("FRIDAY", fri.dayOfWeek());
        assertEquals(0, new BigDecimal("8000").compareTo(fri.finalPrice()));
        assertEquals(0, BigDecimal.ZERO.compareTo(fri.appliedPercentage()));
        assertFalse(fri.isPeak());
        assertTrue(fri.reasons().isEmpty());

        NightPriceResponse sat = quote.nights().get(1);
        assertEquals("SATURDAY", sat.dayOfWeek());
        assertEquals(0, new BigDecimal("10400").compareTo(sat.finalPrice()));
        assertEquals(0, new BigDecimal("30").compareTo(sat.appliedPercentage()));
        assertTrue(sat.isPeak());
        assertEquals(List.of("Weekend"), sat.reasons());

        NightPriceResponse sun = quote.nights().get(2);
        assertEquals("SUNDAY", sun.dayOfWeek());
        assertEquals(0, new BigDecimal("10400").compareTo(sun.finalPrice()));
        assertEquals(List.of("Weekend"), sun.reasons());
    }

    @Test
    void caseB_friToSat_isNotWeekend() {
        Property p = property("prop-a", "Villa A", "8000", null);

        PeakPricingQuoteResponse quote = service.calculateQuote(
                p,
                LocalDate.of(2027, 1, 1),
                LocalDate.of(2027, 1, 2),
                defaultSettings(),
                List.of()
        );

        assertEquals(1, quote.numberOfNights());
        assertEquals(0, new BigDecimal("8000").compareTo(quote.grandTotal()));
        assertEquals(0, BigDecimal.ZERO.compareTo(quote.peakUpliftTotal()));
        assertEquals(0, new BigDecimal("2400").compareTo(quote.advanceAmount()));
        assertEquals(0, new BigDecimal("5600").compareTo(quote.balanceAmount()));
    }

    @Test
    void caseC_satToSun_isWeekend() {
        Property p = property("prop-a", "Villa A", "8000", null);

        PeakPricingQuoteResponse quote = service.calculateQuote(
                p,
                LocalDate.of(2027, 1, 2),
                LocalDate.of(2027, 1, 3),
                defaultSettings(),
                List.of()
        );

        assertEquals(1, quote.numberOfNights());
        assertEquals(0, new BigDecimal("10400").compareTo(quote.grandTotal()));
        assertEquals(0, new BigDecimal("3100").compareTo(quote.advanceAmount()));
        assertEquals(0, new BigDecimal("7300").compareTo(quote.balanceAmount()));
    }

    @Test
    void caseD_propertyWeekendOverrideAndZeroDisable() {
        Property override20 = property("prop-20", "Villa 20", "8000", new BigDecimal("20"));
        PeakPricingQuoteResponse quote20 = service.calculateQuote(
                override20,
                LocalDate.of(2027, 1, 2),
                LocalDate.of(2027, 1, 3),
                defaultSettings(),
                List.of()
        );
        assertEquals(0, new BigDecimal("9600").compareTo(quote20.grandTotal()));
        assertEquals(0, new BigDecimal("20").compareTo(quote20.nights().get(0).appliedPercentage()));

        Property override0 = property("prop-0", "Villa 0", "8000", BigDecimal.ZERO);
        PeakPricingQuoteResponse quote0 = service.calculateQuote(
                override0,
                LocalDate.of(2027, 1, 2),
                LocalDate.of(2027, 1, 3),
                defaultSettings(),
                List.of()
        );
        assertEquals(0, new BigDecimal("8000").compareTo(quote0.grandTotal()));
        assertEquals(0, BigDecimal.ZERO.compareTo(quote0.nights().get(0).appliedPercentage()));
        assertFalse(quote0.nights().get(0).isPeak());
        assertTrue(quote0.nights().get(0).reasons().isEmpty());
    }

    @Test
    void caseE_christmasOnSaturday_doesNotStackAndShowsBothReasons() {
        // 25 Dec 2027 is a Saturday
        Property p = property("prop-a", "Villa A", "8000", null);
        SpecialPricingRule christmas = rule(
                "r1", "Christmas",
                LocalDate.of(2027, 12, 25),
                LocalDate.of(2027, 12, 25),
                "30", SpecialPricingScope.ALL, true, Set.of()
        );

        PeakPricingQuoteResponse quote = service.calculateQuote(
                p,
                LocalDate.of(2027, 12, 25),
                LocalDate.of(2027, 12, 26),
                defaultSettings(),
                List.of(christmas)
        );

        NightPriceResponse night = quote.nights().get(0);
        assertEquals("SATURDAY", night.dayOfWeek());
        assertEquals(0, new BigDecimal("10400").compareTo(night.finalPrice()));
        assertEquals(0, new BigDecimal("30").compareTo(night.appliedPercentage()));
        assertEquals(List.of("Christmas", "Weekend"), night.reasons());
    }

    @Test
    void caseF_newYearSelectedProperty_appliesOnlyToSelectedProperty() {
        // 31 Dec 2027 is a Friday (not weekend)
        Property propA = property("prop-a", "Villa A", "8000", null);
        Property propC = property("prop-c", "Villa C", "8000", null);
        SpecialPricingRule newYear = rule(
                "r2", "New Year",
                LocalDate.of(2027, 12, 31),
                LocalDate.of(2027, 12, 31),
                "100", SpecialPricingScope.SELECTED, true, Set.of(propA)
        );

        PeakPricingQuoteResponse quoteA = service.calculateQuote(
                propA,
                LocalDate.of(2027, 12, 31),
                LocalDate.of(2028, 1, 1),
                defaultSettings(),
                List.of(newYear)
        );
        assertEquals(0, new BigDecimal("16000").compareTo(quoteA.grandTotal()));
        assertEquals(List.of("New Year"), quoteA.nights().get(0).reasons());

        PeakPricingQuoteResponse quoteC = service.calculateQuote(
                propC,
                LocalDate.of(2027, 12, 31),
                LocalDate.of(2028, 1, 1),
                defaultSettings(),
                List.of(newYear)
        );
        assertEquals(0, new BigDecimal("8000").compareTo(quoteC.grandTotal()));
        assertFalse(quoteC.nights().get(0).isPeak());
    }

    @Test
    void caseG_partialOverlap_inactiveIgnored_selectedBeatsAllAndWeekend_andRoundingAddsUp() {
        Property propA = property("prop-a", "Villa A", "7777", null);

        // Multi-night ALL rule overlapping only Sat 2 Jan (out of Fri 1 Jan -> Mon 4 Jan)
        SpecialPricingRule allRule = rule(
                "r-all", "Festival All",
                LocalDate.of(2027, 1, 2),
                LocalDate.of(2027, 1, 2),
                "50", SpecialPricingScope.ALL, true, Set.of()
        );
        // Inactive rule with huge % must be ignored
        SpecialPricingRule inactiveRule = rule(
                "r-inactive", "Inactive Huge",
                LocalDate.of(2027, 1, 1),
                LocalDate.of(2027, 1, 5),
                "200", SpecialPricingScope.SELECTED, false, Set.of(propA)
        );
        // SELECTED rule with 25% on Sun 3 Jan beats both ALL 50% and Weekend 30%!
        SpecialPricingRule selectedLower = rule(
                "r-sel", "VIP Special",
                LocalDate.of(2027, 1, 3),
                LocalDate.of(2027, 1, 3),
                "25", SpecialPricingScope.SELECTED, true, Set.of(propA)
        );
        SpecialPricingRule allHigherOnSun = rule(
                "r-all-sun", "Mega All",
                LocalDate.of(2027, 1, 3),
                LocalDate.of(2027, 1, 3),
                "60", SpecialPricingScope.ALL, true, Set.of()
        );
        // Same-type conflict on Sat 2 Jan: two ALL rules (50% vs 40%) -> 50% wins
        SpecialPricingRule allLowerOnSat = rule(
                "r-all-sat2", "Smaller All",
                LocalDate.of(2027, 1, 2),
                LocalDate.of(2027, 1, 2),
                "40", SpecialPricingScope.ALL, true, Set.of()
        );

        PeakPricingQuoteResponse quote = service.calculateQuote(
                propA,
                LocalDate.of(2027, 1, 1),
                LocalDate.of(2027, 1, 4),
                defaultSettings(),
                List.of(allRule, inactiveRule, selectedLower, allHigherOnSun, allLowerOnSat)
        );

        // Fri 1 Jan: no rule, not weekend -> 0% -> 7777
        assertEquals(0, BigDecimal.ZERO.compareTo(quote.nights().get(0).appliedPercentage()));
        assertEquals(0, new BigDecimal("7777").compareTo(quote.nights().get(0).finalPrice()));

        // Sat 2 Jan: max(ALL 50%, ALL 40%, Weekend 30%) = 50% -> 7777 * 1.5 = 11665.5 -> HALF_UP = 11666
        assertEquals(0, new BigDecimal("50").compareTo(quote.nights().get(1).appliedPercentage()));
        assertEquals(0, new BigDecimal("11666").compareTo(quote.nights().get(1).finalPrice()));

        // Sun 3 Jan: SELECTED 25% beats ALL 60% and Weekend 30% -> 7777 * 1.25 = 9721.25 -> 9721
        assertEquals(0, new BigDecimal("25").compareTo(quote.nights().get(2).appliedPercentage()));
        assertEquals(0, new BigDecimal("9721").compareTo(quote.nights().get(2).finalPrice()));
        assertTrue(quote.nights().get(2).reasons().contains("VIP Special"));
        assertTrue(quote.nights().get(2).reasons().contains("Weekend"));

        // Exact accounting invariants: every displayed number adds up!
        assertEquals(0, quote.baseTotal().add(quote.peakUpliftTotal()).compareTo(quote.grandTotal()));
        assertEquals(0, quote.advanceAmount().add(quote.balanceAmount()).compareTo(quote.grandTotal()));
    }

    @Test
    void validationRejectsInvalidRulesAndDates() {
        SpecialPricingRuleRequest endBeforeStart = new SpecialPricingRuleRequest(
                "Bad Dates",
                LocalDate.of(2027, 1, 10),
                LocalDate.of(2027, 1, 5),
                new BigDecimal("20"),
                SpecialPricingScope.ALL,
                Set.of(),
                true,
                null
        );
        assertThrows(BadRequestException.class, () -> service.createRule(endBeforeStart, "admin"));

        SpecialPricingRuleRequest selectedEmpty = new SpecialPricingRuleRequest(
                "Empty Selected",
                LocalDate.of(2027, 1, 10),
                LocalDate.of(2027, 1, 12),
                new BigDecimal("20"),
                SpecialPricingScope.SELECTED,
                Set.of(),
                true,
                null
        );
        assertThrows(BadRequestException.class, () -> service.createRule(selectedEmpty, "admin"));

        SpecialPricingRuleRequest negativePct = new SpecialPricingRuleRequest(
                "Negative Pct",
                LocalDate.of(2027, 1, 10),
                LocalDate.of(2027, 1, 12),
                new BigDecimal("-5"),
                SpecialPricingScope.ALL,
                Set.of(),
                true,
                null
        );
        assertThrows(BadRequestException.class, () -> service.createRule(negativePct, "admin"));

        Property p = property("prop-a", "Villa A", "8000", null);
        assertThrows(BadRequestException.class, () -> service.calculateQuote(
                p, LocalDate.of(2027, 1, 5), LocalDate.of(2027, 1, 5), defaultSettings(), List.of()));
    }
}
