CREATE TABLE flash_sales (
    id VARCHAR(36) PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    discount_percentage NUMERIC(5,2) NOT NULL,
    scope VARCHAR(20) NOT NULL,
    starts_at TIMESTAMP WITH TIME ZONE NOT NULL,
    ends_at TIMESTAMP WITH TIME ZONE NOT NULL,
    countdown_visible BOOLEAN NOT NULL DEFAULT TRUE,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    modified_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT chk_flash_sales_percentage CHECK (discount_percentage > 0 AND discount_percentage <= 100),
    CONSTRAINT chk_flash_sales_dates CHECK (ends_at > starts_at)
);

CREATE TABLE flash_sale_properties (
    flash_sale_id VARCHAR(36) NOT NULL,
    property_id VARCHAR(36) NOT NULL,
    PRIMARY KEY (flash_sale_id, property_id),
    CONSTRAINT fk_flash_sale_properties_sale
        FOREIGN KEY (flash_sale_id) REFERENCES flash_sales(id) ON DELETE CASCADE,
    CONSTRAINT fk_flash_sale_properties_property
        FOREIGN KEY (property_id) REFERENCES properties(id) ON DELETE CASCADE
);

CREATE INDEX idx_flash_sales_active_dates ON flash_sales(enabled, starts_at, ends_at);
CREATE INDEX idx_flash_sale_properties_property ON flash_sale_properties(property_id, flash_sale_id);
