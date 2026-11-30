# VyapaarVoice — Phase 1 Status

## Phase 1: Multi-item Sales + Automatic Stock Deduction

### Implemented in this working copy (database foundation)
- Bumped SQLite helper schema version from 1 to 2.
- Added additive migration creating `sale_items`, preserving existing tables and data.
- Added `Db.SaleItem` model storing product ID/name snapshot, quantity, unit price in paise and line total in paise.
- Added `Db.addSaleWithItems(...)` to atomically validate stock, insert a sale, persist sale line items, deduct stock, and record an optional customer payment against a named-customer sale.
- Added `Db.saleItems(transactionId)` to retrieve persisted item lines.
- Named-customer sales are stored as full-value CREDIT_SALE with an optional CUSTOMER_PAYMENT row for amount paid now, so balance calculation nets the payment against the sale. Anonymous sales require full payment and are stored as CASH_SALE.

### Checks
- Existing `tests/sql_schema_check.py`: passed (run from the `tests` folder).
- Android build: not verified in this environment; Gradle wrapper attempted to download Gradle 8.9 but network access was unavailable.

### Not yet implemented
- UI/cart screen for adding multiple products to a sale.
- UI integration with existing manual and voice transaction flows.
- On-device migration/build testing.
- Regression testing of financial reporting and stock after confirmed sale.

### Next steps
1. Open this working copy in Android Studio and build/sync.
2. Verify schema migration on the existing installed app/database.
3. Build multi-item sale UI and connect it to `addSaleWithItems`.
4. Add UI-level and device regression tests.
