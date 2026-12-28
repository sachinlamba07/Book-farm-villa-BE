package com.bookfarmvilla.util;

import com.bookfarmvilla.entity.enums.PropertyType;

import java.util.Collection;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Public team code of a property, e.g. "Farmhouse 1344", "HH 103",
 * "Villa 2202" or "Wedding Lawn 3205". The code is the series prefix
 * plus its number; anything after the number (bedrooms, city) is not
 * part of the code, so "Farmhouse 1335 (4BHK)", "Farmhouse1335" and
 * "Farmhouse (1335)" are all the same code and must never be given to
 * two properties.
 */
public final class PropertyCode {

    /** One public code: its series (canonical property type) and number. */
    public record Code(PropertyType series, int number) {
        public String display() {
            return prefix(series) + number;
        }
    }

    private static final Map<PropertyType, Pattern> TITLE_PATTERNS = new EnumMap<>(PropertyType.class);
    private static final Pattern SLUG_PATTERN = Pattern.compile(
            "^(farmhouse|villa|hh|holiday-home|wedding-lawn)-(\\d+)(?:-|$)",
            Pattern.CASE_INSENSITIVE);

    static {
        // Anchored at the start so a bedroom count later in the title is
        // never read as the code, and the negative lookahead keeps a
        // title like "Farmhouse 4BHK" (no code, only bedrooms) out.
        TITLE_PATTERNS.put(PropertyType.FARMHOUSE, titlePattern("farm\\s*house"));
        TITLE_PATTERNS.put(PropertyType.VILLA, titlePattern("villa"));
        TITLE_PATTERNS.put(PropertyType.HOLIDAY_HOME, titlePattern("(?:hh|holiday\\s*home)"));
        TITLE_PATTERNS.put(PropertyType.WEDDING_LAWN, titlePattern("wedding\\s*lawn"));
    }

    private PropertyCode() {
    }

    private static Pattern titlePattern(String prefix) {
        return Pattern.compile(
                "^\\s*" + prefix + "\\s*\\(?\\s*(\\d+)(?!\\s*bhk\\b)",
                Pattern.CASE_INSENSITIVE);
    }

    public static String prefix(PropertyType type) {
        return switch (type.canonical()) {
            case FARMHOUSE -> "Farmhouse ";
            case VILLA -> "Villa ";
            case HOLIDAY_HOME -> "HH ";
            case WEDDING_LAWN -> "Wedding Lawn ";
            case AIRBNB -> "HH ";
        };
    }

    /**
     * Lowest number already used by each series on the live site, so a
     * fresh/emptied series continues from its own range (Farmhouse 1310,
     * HH 101, Villa 2201, Wedding Lawn 3201) instead of restarting at 1.
     */
    private static int seriesFloor(PropertyType type) {
        return switch (type.canonical()) {
            case FARMHOUSE -> 1309;
            case VILLA -> 2200;
            case HOLIDAY_HOME -> 100;
            case WEDDING_LAWN -> 3200;
            case AIRBNB -> 100;
        };
    }

    /** Code at the start of a title, whichever series it names. */
    public static Optional<Code> parseTitle(String title) {
        if (title == null || title.isBlank()) {
            return Optional.empty();
        }
        for (Map.Entry<PropertyType, Pattern> entry : TITLE_PATTERNS.entrySet()) {
            Matcher matcher = entry.getValue().matcher(title.trim());
            if (matcher.find()) {
                return number(matcher.group(1)).map(n -> new Code(entry.getKey(), n));
            }
        }
        return Optional.empty();
    }

    /** Code at the start of a slug, e.g. "farmhouse-1335-4bhk-gurugram". */
    public static Optional<Code> parseSlug(String slug) {
        if (slug == null || slug.isBlank()) {
            return Optional.empty();
        }
        Matcher matcher = SLUG_PATTERN.matcher(slug.trim());
        if (!matcher.find()) {
            return Optional.empty();
        }
        PropertyType series = switch (matcher.group(1).toLowerCase(java.util.Locale.ROOT)) {
            case "farmhouse" -> PropertyType.FARMHOUSE;
            case "villa" -> PropertyType.VILLA;
            case "wedding-lawn" -> PropertyType.WEDDING_LAWN;
            default -> PropertyType.HOLIDAY_HOME;
        };
        return number(matcher.group(2)).map(n -> new Code(series, n));
    }

    /** Every code a property carries, from its title and its slug. */
    public static Set<Code> codesOf(String title, String slug) {
        Set<Code> codes = new HashSet<>();
        parseTitle(title).ifPresent(codes::add);
        parseSlug(slug).ifPresent(codes::add);
        return codes;
    }

    /**
     * Next free code title for a series: highest number already used in
     * any title or slug of that series, plus one. Titles with a bedroom
     * suffix ("Farmhouse 1343 (2BHK)") count, which the old
     * digits-at-the-end reading missed and so handed out codes that
     * were already registered.
     */
    public static String nextTitle(PropertyType type,
                                   Collection<String> titles,
                                   Collection<String> slugs) {
        PropertyType series = type.canonical();
        int max = seriesFloor(series);
        if (titles != null) {
            for (String title : titles) {
                Optional<Code> code = parseTitle(title);
                if (code.isPresent() && code.get().series() == series) {
                    max = Math.max(max, code.get().number());
                }
            }
        }
        if (slugs != null) {
            for (String slug : slugs) {
                Optional<Code> code = parseSlug(slug);
                if (code.isPresent() && code.get().series() == series) {
                    max = Math.max(max, code.get().number());
                }
            }
        }
        return prefix(series) + (max + 1);
    }

    /** Advisory-lock key serializing code assignment within one series. */
    public static String lockKey(PropertyType type) {
        return "bookfarmvilla:property-code:" + type.canonical().name();
    }

    private static Optional<Integer> number(String digits) {
        if (digits == null || digits.length() > 9) {
            return Optional.empty();
        }
        return Optional.of(Integer.parseInt(digits));
    }
}
