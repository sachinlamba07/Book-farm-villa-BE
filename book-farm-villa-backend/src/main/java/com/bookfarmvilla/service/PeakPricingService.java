package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.PricingSettingsRequest;
import com.bookfarmvilla.dto.request.SpecialPricingRuleRequest;
import com.bookfarmvilla.dto.response.CalendarPricesResponse;
import com.bookfarmvilla.dto.response.NightPriceResponse;
import com.bookfarmvilla.dto.response.PeakPricingQuoteResponse;
import com.bookfarmvilla.dto.response.PricingSettingsResponse;
import com.bookfarmvilla.dto.response.SpecialPricingRuleResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.BookingPriceNight;
import com.bookfarmvilla.entity.PricingSettings;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.SpecialPricingRule;
import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.entity.enums.SpecialPricingScope;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.repository.BookingPriceNightRepository;
import com.bookfarmvilla.repository.PricingSettingsRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import com.bookfarmvilla.repository.SpecialPricingRuleRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Core Peak Pricing engine:
 * - Per-night pricing [checkIn, checkOut) in Asia/Kolkata; weekend = Sat/Sun nights only.
 * - Per-property weekend override (0 = off, null = global default from pricing_settings).
 * - No stacking: SELECTED rule for this property beats everything (highest % on ties);
 *   otherwise max(ALL rule %, weekend %). All matching reasons are returned.
 * - Advance = advance_percentage (30%) of grandTotal rounded to nearest advance_rounding (100).
 * - INR BigDecimal HALF_UP per night; totals are sums of rounded nights.
 */
@Service
public class PeakPricingService {

    public static final ZoneId IST_ZONE = ZoneId.of("Asia/Kolkata");
    public static final String CHECK_IN_TIME = "14:00";
    public static final String CHECK_OUT_TIME = "11:00";
    public static final String REASON_WEEKEND = "Weekend";
    static final long MAX_CALENDAR_DAYS = 186;

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal ZERO_PCT = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {};
    private static final Comparator<SpecialPricingRule> RULE_PRIORITY_ORDER = Comparator
            .comparing(SpecialPricingRule::getPercentage, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(SpecialPricingRule::getName, Comparator.nullsLast(String::compareToIgnoreCase));

    private final PricingSettingsRepository settingsRepository;
    private final SpecialPricingRuleRepository ruleRepository;
    private final PropertyRepository propertyRepository;
    private final BookingPriceNightRepository bookingPriceNightRepository;
    private final ObjectMapper objectMapper;

    public PeakPricingService(
            PricingSettingsRepository settingsRepository,
            SpecialPricingRuleRepository ruleRepository,
            PropertyRepository propertyRepository,
            BookingPriceNightRepository bookingPriceNightRepository,
            ObjectMapper objectMapper
    ) {
        this.settingsRepository = settingsRepository;
        this.ruleRepository = ruleRepository;
        this.propertyRepository = propertyRepository;
        this.bookingPriceNightRepository = bookingPriceNightRepository;
        this.objectMapper = objectMapper;
    }

    public static LocalDate todayIst() {
        return LocalDate.now(IST_ZONE);
    }

    @Transactional(readOnly = true)
    public PricingSettings getOrDefaultSettings() {
        return settingsRepository.findById(PricingSettings.DEFAULT_ID)
                .orElseGet(this::defaultSettings);
    }

    @Transactional(readOnly = true)
    public PricingSettingsResponse getSettings() {
        return toSettingsResponse(getOrDefaultSettings());
    }

    @Transactional
    public PricingSettingsResponse updateSettings(PricingSettingsRequest request, String updatedBy) {
        if (request.defaultWeekendPercentage() == null
                || request.defaultWeekendPercentage().compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("Default weekend percentage must be 0 or greater.");
        }
        PricingSettings settings = settingsRepository.findById(PricingSettings.DEFAULT_ID)
                .orElseGet(this::defaultSettings);
        settings.setDefaultWeekendPercentage(scalePct(request.defaultWeekendPercentage()));
        settings.setUpdatedBy(blankToNull(updatedBy));
        return toSettingsResponse(settingsRepository.save(settings));
    }

    @Transactional(readOnly = true)
    public List<SpecialPricingRuleResponse> listRules(
            Boolean active,
            String search,
            LocalDate from,
            LocalDate to
    ) {
        String normalizedSearch = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        return ruleRepository.findAllWithProperties().stream()
                .filter(rule -> active == null || rule.isActive() == active)
                .filter(rule -> matchesSearch(rule, normalizedSearch))
                .filter(rule -> from == null || !rule.getEndNightDate().isBefore(from))
                .filter(rule -> to == null || !rule.getStartNightDate().isAfter(to))
                .map(this::toRuleResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public SpecialPricingRuleResponse getRuleById(String id) {
        return toRuleResponse(getRuleOrThrow(id));
    }

    @Transactional
    public SpecialPricingRuleResponse createRule(SpecialPricingRuleRequest request, String actor) {
        SpecialPricingRule rule = new SpecialPricingRule();
        applyRuleRequest(rule, request, actor, true);
        return toRuleResponse(ruleRepository.save(rule));
    }

    @Transactional
    public SpecialPricingRuleResponse updateRule(String id, SpecialPricingRuleRequest request, String actor) {
        SpecialPricingRule rule = getRuleOrThrow(id);
        applyRuleRequest(rule, request, actor, false);
        return toRuleResponse(ruleRepository.save(rule));
    }

    @Transactional
    public void deleteRule(String id) {
        ruleRepository.delete(getRuleOrThrow(id));
    }

    @Transactional(readOnly = true)
    public CalendarPricesResponse calendarPrices(
            String propertyIdOrSlug,
            LocalDate from,
            LocalDate to,
            String month
    ) {
        Property property = resolveProperty(propertyIdOrSlug);
        if (property.getStatus() != ListingStatus.ACTIVE) {
            throw new BadRequestException("This property is not available for reservation.");
        }
        BigDecimal basePrice = requireValidBasePrice(property);
        LocalDate[] range = resolveCalendarRange(from, to, month);
        LocalDate rangeFrom = range[0];
        LocalDate rangeTo = range[1];

        BigDecimal effectiveWeekendPct = resolveWeekendPercentage(property, getOrDefaultSettings());
        List<SpecialPricingRule> overlappingRules = ruleRepository.findActiveOverlapping(rangeFrom, rangeTo);

        List<NightPriceResponse> days = new ArrayList<>();
        for (LocalDate date = rangeFrom; !date.isAfter(rangeTo); date = date.plusDays(1)) {
            days.add(priceNight(property.getId(), date, basePrice, effectiveWeekendPct, overlappingRules));
        }

        return new CalendarPricesResponse(
                property.getId(), roundRupee(basePrice), scalePct(effectiveWeekendPct),
                rangeFrom, rangeTo, days
        );
    }

    @Transactional(readOnly = true)
    public PeakPricingQuoteResponse previewQuote(
            String propertyId,
            LocalDate checkInDate,
            LocalDate checkOutDate
    ) {
        validateStayDates(checkInDate, checkOutDate);
        return buildQuote(resolveProperty(propertyId), checkInDate, checkOutDate);
    }

    @Transactional(readOnly = true)
    public PeakPricingQuoteResponse buildQuote(
            Property property,
            LocalDate checkInDate,
            LocalDate checkOutDate
    ) {
        validateStayDates(checkInDate, checkOutDate);
        PricingSettings settings = getOrDefaultSettings();
        List<SpecialPricingRule> overlappingRules =
                ruleRepository.findActiveOverlapping(checkInDate, checkOutDate.minusDays(1));
        return calculateQuote(property, checkInDate, checkOutDate, settings, overlappingRules);
    }

    public PeakPricingQuoteResponse calculateQuote(
            Property property,
            LocalDate checkInDate,
            LocalDate checkOutDate,
            PricingSettings settings,
            List<SpecialPricingRule> candidateRules
    ) {
        validateStayDates(checkInDate, checkOutDate);
        BigDecimal basePrice = requireValidBasePrice(property);
        BigDecimal effectiveWeekendPct = resolveWeekendPercentage(property, settings);
        List<SpecialPricingRule> rules = candidateRules == null ? List.of() : candidateRules;

        List<NightPriceResponse> nights = new ArrayList<>();
        BigDecimal baseTotal = BigDecimal.ZERO;
        BigDecimal peakUpliftTotal = BigDecimal.ZERO;
        BigDecimal grandTotal = BigDecimal.ZERO;

        for (LocalDate night = checkInDate; night.isBefore(checkOutDate); night = night.plusDays(1)) {
            NightPriceResponse nightQuote = priceNight(
                    property.getId(), night, basePrice, effectiveWeekendPct, rules);
            nights.add(nightQuote);
            baseTotal = baseTotal.add(nightQuote.basePrice());
            peakUpliftTotal = peakUpliftTotal.add(nightQuote.upliftAmount());
            grandTotal = grandTotal.add(nightQuote.finalPrice());
        }

        BigDecimal advancePct = settings.getAdvancePercentage() != null
                ? settings.getAdvancePercentage()
                : PricingSettings.DEFAULT_ADVANCE_PCT;
        BigDecimal advanceRounding = settings.getAdvanceRounding() != null
                && settings.getAdvanceRounding().compareTo(BigDecimal.ZERO) > 0
                ? settings.getAdvanceRounding()
                : PricingSettings.DEFAULT_ADVANCE_ROUNDING;

        BigDecimal advanceAmount = calculateAdvanceAmount(grandTotal, advancePct, advanceRounding);

        return new PeakPricingQuoteResponse(
                property.getId(), property.getTitle(), checkInDate, checkOutDate,
                nights.size(), roundRupee(basePrice), scalePct(effectiveWeekendPct),
                nights, baseTotal, peakUpliftTotal, grandTotal,
                scalePct(advancePct), roundRupee(advanceRounding),
                advanceAmount, grandTotal.subtract(advanceAmount),
                CHECK_IN_TIME, CHECK_OUT_TIME
        );
    }

    NightPriceResponse priceNight(
            String propertyId,
            LocalDate nightDate,
            BigDecimal rawBasePrice,
            BigDecimal effectiveWeekendPct,
            List<SpecialPricingRule> candidateRules
    ) {
        BigDecimal basePrice = roundRupee(rawBasePrice);
        DayOfWeek dow = nightDate.getDayOfWeek();
        boolean weekendActive = (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY)
                && effectiveWeekendPct.compareTo(BigDecimal.ZERO) > 0;
        BigDecimal weekendPct = weekendActive ? scalePct(effectiveWeekendPct) : ZERO_PCT;

        List<SpecialPricingRule> selectedRules = new ArrayList<>();
        List<SpecialPricingRule> allRules = new ArrayList<>();
        for (SpecialPricingRule rule : candidateRules) {
            if (!ruleAppliesOnDate(rule, nightDate)) {
                continue;
            }
            if (rule.getScope() == SpecialPricingScope.SELECTED && ruleMatchesProperty(rule, propertyId)) {
                selectedRules.add(rule);
            } else if (rule.getScope() == SpecialPricingScope.ALL) {
                allRules.add(rule);
            }
        }
        selectedRules.sort(RULE_PRIORITY_ORDER);
        allRules.sort(RULE_PRIORITY_ORDER);

        BigDecimal appliedPct;
        Set<String> reasons = new LinkedHashSet<>();

        if (!selectedRules.isEmpty()) {
            // Priority 1: SELECTED-scope rule containing this property beats everything.
            appliedPct = scalePct(selectedRules.get(0).getPercentage());
            addRuleNames(reasons, selectedRules);
            if (weekendActive) {
                reasons.add(REASON_WEEKEND);
            }
        } else if (!allRules.isEmpty()) {
            // Priority 2: HIGHER of (max ALL-scope rule %) and (weekend %).
            BigDecimal bestAllPct = scalePct(allRules.get(0).getPercentage());
            if (weekendPct.compareTo(bestAllPct) > 0) {
                appliedPct = weekendPct;
                reasons.add(REASON_WEEKEND);
                addRuleNames(reasons, allRules);
            } else {
                appliedPct = bestAllPct;
                addRuleNames(reasons, allRules);
                if (weekendActive) {
                    reasons.add(REASON_WEEKEND);
                }
            }
        } else {
            // Priority 3: Weekend uplift only (Saturday or Sunday night).
            appliedPct = weekendPct;
            if (weekendActive) {
                reasons.add(REASON_WEEKEND);
            }
        }

        BigDecimal multiplier = BigDecimal.ONE.add(appliedPct.divide(HUNDRED, 10, RoundingMode.HALF_UP));
        BigDecimal finalPrice = basePrice.multiply(multiplier).setScale(0, RoundingMode.HALF_UP);
        return new NightPriceResponse(
                nightDate, dow.name(), basePrice, appliedPct,
                List.copyOf(reasons), finalPrice.subtract(basePrice), finalPrice,
                appliedPct.compareTo(BigDecimal.ZERO) > 0
        );
    }

    public BigDecimal calculateAdvanceAmount(
            BigDecimal grandTotal,
            BigDecimal advancePercentage,
            BigDecimal roundingUnit
    ) {
        if (grandTotal == null || grandTotal.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal advance = grandTotal.multiply(advancePercentage)
                .divide(HUNDRED, 2, RoundingMode.HALF_UP);
        if (roundingUnit == null || roundingUnit.compareTo(BigDecimal.ONE) <= 0) {
            return roundRupee(advance);
        }
        return roundRupee(advance.divide(roundingUnit, 0, RoundingMode.HALF_UP).multiply(roundingUnit));
    }

    @Transactional
    public void saveSnapshot(Booking booking, PeakPricingQuoteResponse quote) {
        List<BookingPriceNight> entities = quote.nights().stream().map(night -> {
            BookingPriceNight row = new BookingPriceNight();
            row.setBooking(booking);
            row.setNightDate(night.date());
            row.setDayOfWeek(night.dayOfWeek());
            row.setBasePrice(night.basePrice());
            row.setAppliedPercentage(night.appliedPercentage());
            row.setReasons(serializeReasons(night.reasons()));
            row.setUpliftAmount(night.upliftAmount());
            row.setFinalPrice(night.finalPrice());
            return row;
        }).toList();
        bookingPriceNightRepository.saveAll(entities);
    }

    @Transactional(readOnly = true)
    public List<NightPriceResponse> getBookingPriceNights(String bookingId) {
        return bookingPriceNightRepository.findByBooking_IdOrderByNightDateAsc(bookingId).stream()
                .map(row -> new NightPriceResponse(
                        row.getNightDate(),
                        row.getDayOfWeek(),
                        row.getBasePrice(),
                        row.getAppliedPercentage(),
                        deserializeReasons(row.getReasons()),
                        row.getUpliftAmount(),
                        row.getFinalPrice(),
                        row.getAppliedPercentage() != null && row.getAppliedPercentage().compareTo(BigDecimal.ZERO) > 0
                ))
                .toList();
    }

    public BigDecimal resolveWeekendPercentage(Property property, PricingSettings settings) {
        if (property.getWeekendUpliftPercentage() != null) {
            return property.getWeekendUpliftPercentage();
        }
        if (settings != null && settings.getDefaultWeekendPercentage() != null) {
            return settings.getDefaultWeekendPercentage();
        }
        return PricingSettings.DEFAULT_WEEKEND_PCT;
    }

    private PricingSettings defaultSettings() {
        PricingSettings defaults = new PricingSettings();
        defaults.setId(PricingSettings.DEFAULT_ID);
        defaults.setDefaultWeekendPercentage(PricingSettings.DEFAULT_WEEKEND_PCT);
        defaults.setAdvancePercentage(PricingSettings.DEFAULT_ADVANCE_PCT);
        defaults.setAdvanceRounding(PricingSettings.DEFAULT_ADVANCE_ROUNDING);
        return defaults;
    }

    private void validateStayDates(LocalDate checkInDate, LocalDate checkOutDate) {
        if (checkInDate == null || checkOutDate == null) {
            throw new BadRequestException("Check-in and check-out dates are required.");
        }
        if (!checkOutDate.isAfter(checkInDate)) {
            throw new BadRequestException("Check-out date must be after check-in date.");
        }
    }

    private LocalDate[] resolveCalendarRange(LocalDate from, LocalDate to, String month) {
        LocalDate rangeFrom;
        LocalDate rangeTo;
        if (month != null && !month.isBlank()) {
            try {
                YearMonth ym = YearMonth.parse(month.trim());
                rangeFrom = ym.atDay(1);
                rangeTo = ym.atEndOfMonth();
            } catch (Exception ex) {
                throw new BadRequestException("Month must be in YYYY-MM format.");
            }
        } else {
            rangeFrom = from != null ? from : todayIst().withDayOfMonth(1);
            rangeTo = to != null ? to : rangeFrom.plusMonths(2).minusDays(1);
        }
        if (rangeTo.isBefore(rangeFrom)) {
            throw new BadRequestException("End date cannot be before start date.");
        }
        if (ChronoUnit.DAYS.between(rangeFrom, rangeTo) + 1 > MAX_CALENDAR_DAYS) {
            throw new BadRequestException("Date range is too large. Please request at most "
                    + MAX_CALENDAR_DAYS + " days at a time.");
        }
        return new LocalDate[]{rangeFrom, rangeTo};
    }

    private boolean matchesSearch(SpecialPricingRule rule, String normalizedSearch) {
        return normalizedSearch.isEmpty()
                || rule.getName().toLowerCase(Locale.ROOT).contains(normalizedSearch)
                || (rule.getNotes() != null && rule.getNotes().toLowerCase(Locale.ROOT).contains(normalizedSearch));
    }

    private boolean ruleAppliesOnDate(SpecialPricingRule rule, LocalDate nightDate) {
        return rule.isActive()
                && !nightDate.isBefore(rule.getStartNightDate())
                && !nightDate.isAfter(rule.getEndNightDate());
    }

    private boolean ruleMatchesProperty(SpecialPricingRule rule, String propertyId) {
        return propertyId != null && rule.getProperties().stream()
                .anyMatch(p -> propertyId.equals(p.getId()));
    }

    private void addRuleNames(Set<String> target, List<SpecialPricingRule> rules) {
        for (SpecialPricingRule rule : rules) {
            target.add(rule.getName());
        }
    }

    private void applyRuleRequest(
            SpecialPricingRule rule,
            SpecialPricingRuleRequest request,
            String actor,
            boolean creating
    ) {
        if (request.name() == null || request.name().isBlank()) {
            throw new BadRequestException("Rule name is required.");
        }
        if (request.startNightDate() == null || request.endNightDate() == null) {
            throw new BadRequestException("Start night date and end night date are required.");
        }
        if (request.endNightDate().isBefore(request.startNightDate())) {
            throw new BadRequestException("End night date must be on or after start night date.");
        }
        if (request.percentage() == null || request.percentage().compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("Percentage increase must be 0 or greater.");
        }
        if (request.scope() == null) {
            throw new BadRequestException("Rule scope is required (ALL or SELECTED).");
        }

        rule.setName(request.name().trim());
        rule.setStartNightDate(request.startNightDate());
        rule.setEndNightDate(request.endNightDate());
        rule.setPercentage(scalePct(request.percentage()));
        rule.setScope(request.scope());
        rule.setActive(request.active() == null || request.active());
        rule.setNotes(blankToNull(request.notes()));
        rule.setProperties(resolveSelectedProperties(request));
        if (creating) {
            rule.setCreatedBy(blankToNull(actor));
        }
        rule.setUpdatedBy(blankToNull(actor));
    }

    private Set<Property> resolveSelectedProperties(SpecialPricingRuleRequest request) {
        if (request.scope() != SpecialPricingScope.SELECTED) {
            return new HashSet<>();
        }
        Set<String> propertyIds = request.propertyIds();
        if (propertyIds == null || propertyIds.isEmpty()) {
            throw new BadRequestException("At least one property must be selected for SELECTED scope.");
        }
        Set<Property> selected = new HashSet<>();
        for (String propertyId : propertyIds) {
            if (propertyId == null || propertyId.isBlank()) {
                throw new BadRequestException("Invalid property ID in rule selection.");
            }
            Property property = propertyRepository.findById(propertyId.trim())
                    .orElseThrow(() -> ResourceNotFoundException.of("Property", propertyId));
            selected.add(property);
        }
        return selected;
    }

    private SpecialPricingRule getRuleOrThrow(String id) {
        return ruleRepository.findByIdWithProperties(id)
                .orElseThrow(() -> ResourceNotFoundException.of("Special pricing rule", id));
    }

    private Property resolveProperty(String idOrSlug) {
        return propertyRepository.findById(idOrSlug)
                .or(() -> propertyRepository.findBySlug(idOrSlug))
                .orElseThrow(() -> ResourceNotFoundException.of("Property", idOrSlug));
    }

    private BigDecimal requireValidBasePrice(Property property) {
        BigDecimal startingPrice = property.getStartingPrice();
        if (startingPrice == null || startingPrice.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("This property does not have a valid starting price.");
        }
        return startingPrice;
    }

    private PricingSettingsResponse toSettingsResponse(PricingSettings settings) {
        return new PricingSettingsResponse(
                scalePct(settings.getDefaultWeekendPercentage()),
                scalePct(settings.getAdvancePercentage()),
                roundRupee(settings.getAdvanceRounding()),
                settings.getUpdatedBy(),
                settings.getModifiedAt()
        );
    }

    private SpecialPricingRuleResponse toRuleResponse(SpecialPricingRule rule) {
        List<Property> sortedProps = rule.getProperties().stream()
                .sorted(Comparator.comparing(Property::getTitle, Comparator.nullsLast(String::compareToIgnoreCase)))
                .toList();
        Set<String> propertyIds = new LinkedHashSet<>();
        List<String> propertyNames = new ArrayList<>();
        for (Property p : sortedProps) {
            propertyIds.add(p.getId());
            propertyNames.add(p.getTitle());
        }
        return new SpecialPricingRuleResponse(
                rule.getId(), rule.getName(), rule.getStartNightDate(), rule.getEndNightDate(),
                scalePct(rule.getPercentage()), rule.getScope(), propertyIds, propertyNames,
                rule.isActive(), rule.getNotes(), rule.getCreatedBy(), rule.getUpdatedBy(),
                rule.getCreatedAt(), rule.getModifiedAt()
        );
    }

    private String serializeReasons(List<String> reasons) {
        try {
            return objectMapper.writeValueAsString(reasons == null ? List.of() : reasons);
        } catch (JsonProcessingException ex) {
            return "[]";
        }
    }

    private List<String> deserializeReasons(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, STRING_LIST_TYPE);
        } catch (JsonProcessingException ex) {
            return List.of(json);
        }
    }

    private BigDecimal roundRupee(BigDecimal value) {
        return value.setScale(0, RoundingMode.HALF_UP);
    }

    private BigDecimal scalePct(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
