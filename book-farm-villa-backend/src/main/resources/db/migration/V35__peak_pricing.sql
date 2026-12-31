-- Peak Pricing feature: global settings, per-property weekend override,
-- special/festival date rules (no festivals pre-seeded), and immutable
-- booking pricing snapshot.

-- 1) Global pricing settings (single row id = 'DEFAULT')
CREATE TABLE pricing_settings (
    id                          VARCHAR(36) PRIMARY KEY,
    default_weekend_percentage  NUMERIC(5, 2) NOT NULL DEFAULT 30.00,
    advance_percentage          NUMERIC(5, 2) NOT NULL DEFAULT 30.00,
    advance_rounding            NUMERIC(12, 2) NOT NULL DEFAULT 100.00,
    updated_by                  VARCHAR(255),
    created_at                  TIMESTAMP WITH TIME ZONE NOT NULL,
    modified_at                 TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT chk_pricing_settings_weekend_pct CHECK (default_weekend_percentage >= 0),
    CONSTRAINT chk_pricing_settings_advance_pct CHECK (advance_percentage >= 0 AND advance_percentage <= 100),
    CONSTRAINT chk_pricing_settings_advance_rounding CHECK (advance_rounding >= 1)
);

-- Seed ONLY the default global pricing setting (no festival/special rules seeded).
INSERT INTO pricing_settings (
    id,
    default_weekend_percentage,
    advance_percentage,
    advance_rounding,
    updated_by,
    created_at,
    modified_at
) VALUES (
    'DEFAULT',
    30.00,
    30.00,
    100.00,
    'system',
    NOW(),
    NOW()
);

-- 2) Per-property weekend uplift override (NULL = use global default; 0 = off)
ALTER TABLE properties
    ADD COLUMN weekend_uplift_percentage NUMERIC(5, 2) NULL;

ALTER TABLE properties
    ADD CONSTRAINT chk_properties_weekend_uplift
        CHECK (weekend_uplift_percentage IS NULL OR weekend_uplift_percentage >= 0);

-- 3) Special / festival pricing rules (date-only night ranges, inclusive)
CREATE TABLE special_pricing_rules (
    id                VARCHAR(36) PRIMARY KEY,
    name              VARCHAR(255) NOT NULL,
    start_night_date  DATE NOT NULL,
    end_night_date    DATE NOT NULL,
    percentage        NUMERIC(5, 2) NOT NULL,
    scope             VARCHAR(20) NOT NULL,
    is_active         BOOLEAN NOT NULL DEFAULT TRUE,
    notes             TEXT,
    created_by        VARCHAR(255),
    updated_by        VARCHAR(255),
    created_at        TIMESTAMP WITH TIME ZONE NOT NULL,
    modified_at       TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT chk_special_pricing_rules_dates CHECK (end_night_date >= start_night_date),
    CONSTRAINT chk_special_pricing_rules_pct CHECK (percentage >= 0),
    CONSTRAINT chk_special_pricing_rules_scope CHECK (scope IN ('ALL', 'SELECTED'))
);

CREATE INDEX idx_special_pricing_rules_active_dates
    ON special_pricing_rules(is_active, start_night_date, end_night_date);

-- 4) Property mapping for SELECTED-scope special pricing rules
CREATE TABLE special_pricing_rule_properties (
    rule_id      VARCHAR(36) NOT NULL,
    property_id  VARCHAR(36) NOT NULL,
    PRIMARY KEY (rule_id, property_id),
    CONSTRAINT fk_special_pricing_rule_properties_rule
        FOREIGN KEY (rule_id) REFERENCES special_pricing_rules(id) ON DELETE CASCADE,
    CONSTRAINT fk_special_pricing_rule_properties_property
        FOREIGN KEY (property_id) REFERENCES properties(id) ON DELETE CASCADE
);

CREATE INDEX idx_special_pricing_rule_properties_property
    ON special_pricing_rule_properties(property_id);

-- 5) Immutable booking pricing snapshot columns (nullable so existing bookings are untouched)
ALTER TABLE bookings
    ADD COLUMN base_total NUMERIC(12, 2) NULL,
    ADD COLUMN peak_uplift_total NUMERIC(12, 2) NULL,
    ADD COLUMN grand_total NUMERIC(12, 2) NULL,
    ADD COLUMN balance_amount NUMERIC(12, 2) NULL;

-- Night-by-night immutable snapshot for each booking created with peak pricing
CREATE TABLE booking_price_nights (
    id                  VARCHAR(36) PRIMARY KEY,
    booking_id          VARCHAR(36) NOT NULL REFERENCES bookings(id) ON DELETE CASCADE,
    night_date          DATE NOT NULL,
    day_of_week         VARCHAR(16) NOT NULL,
    base_price          NUMERIC(12, 2) NOT NULL,
    applied_percentage  NUMERIC(5, 2) NOT NULL,
    reasons             TEXT,
    uplift_amount       NUMERIC(12, 2) NOT NULL,
    final_price         NUMERIC(12, 2) NOT NULL,
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL,
    modified_at         TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_booking_price_nights_booking_date UNIQUE (booking_id, night_date)
);

CREATE INDEX idx_booking_price_nights_booking_id
    ON booking_price_nights(booking_id);
