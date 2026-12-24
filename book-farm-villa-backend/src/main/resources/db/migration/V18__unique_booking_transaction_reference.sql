CREATE UNIQUE INDEX IF NOT EXISTS idx_bookings_transaction_reference
    ON bookings(transaction_reference)
    WHERE transaction_reference IS NOT NULL;
