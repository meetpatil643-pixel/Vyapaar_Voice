package com.vyapaarvoice.app;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteConstraintException;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * SQLite storage for VyapaarVoice. All money is stored as integer paise.
 *
 * Balances are never stored; they are always computed from the transactions table, so they cannot drift:
 *   customer balance = credit sales - customer payments      (what the customer owes you)
 *   supplier balance = purchases on credit - supplier payments (what you owe the supplier)
 *
 * Upgrades: bump VERSION and add an additive step in onUpgrade. Data is never dropped.
 */
public class Db extends SQLiteOpenHelper {
    private static final String NAME = "vyapaarvoice.db";
    private static final int VERSION = 4;

    private static final String CUSTOMER_BALANCE_EXPR =
            "CASE WHEN t.status = 'ACTIVE' AND t.type = 'CREDIT_SALE' "
                    + "THEN t.amount "
                    + "WHEN t.status = 'ACTIVE' AND t.type = 'CUSTOMER_PAYMENT' "
                    + "THEN -t.amount ELSE 0 END";

    private static final String SUPPLIER_BALANCE_EXPR =
            "CASE WHEN t.status = 'ACTIVE' AND t.type = 'SUPPLIER_PURCHASE' "
                    + "THEN t.amount "
                    + "WHEN t.status = 'ACTIVE' AND t.type = 'SUPPLIER_PAYMENT' "
                    + "THEN -t.amount ELSE 0 END";

    /** A customer or a supplier together with its computed balance. */
    public static class Party {
        public long id;
        public String name;
        public String phone;
        public long balance;
    }

    public static class Product {
        public long id;
        public String name;
        public String unit;
        public double quantity;
        public long buyPrice;
        public long sellPrice;
        public double lowStock;

        public boolean isLow() {
            return quantity <= lowStock;
        }
    }

    /** Item belonging to a multi-product sale. Monetary values are stored in paise. */
    public static class SaleItem {
        public long productId;
        public String productName;
        public double quantity;
        public long unitPricePaise;
        public long lineTotalPaise;

        public SaleItem(long productId, String productName, double quantity, long unitPricePaise) {
            this.productId = productId;
            this.productName = productName;
            this.quantity = quantity;
            this.unitPricePaise = unitPricePaise;
            this.lineTotalPaise = Math.round(quantity * unitPricePaise);
        }
    }
    public static class PurchaseItem {
        public long productId;
        public String productName;
        public double quantity;
        public long unitPricePaise;
        public long lineTotalPaise;

        public PurchaseItem(long productId, String productName,
                            double quantity, long unitPricePaise) {
            this.productId = productId;
            this.productName = productName;
            this.quantity = quantity;
            this.unitPricePaise = unitPricePaise;
            this.lineTotalPaise = Math.round(quantity * unitPricePaise);
        }
    }
    public static class Txn {
        public long id;
        public String ref;
        public String type;
        public long customerId = -1;
        public long supplierId = -1;
        public String partyName = "";
        public long amount;
        public String note = "";
        public String source = "manual";
        public long createdAt;
    }

    /** Stored audit record for a corrected transaction. */
    public static class Correction {
        public long id;
        public long transactionId;
        public String correctionType = "";
        public String reason = "";
        public String oldSnapshot = "";
        public String newSnapshot = "";
        public long createdAt;
    }

    private static Db instance;

    public static synchronized Db get(Context context) {
        if (instance == null) instance = new Db(context.getApplicationContext());
        return instance;
    }

    private Db(Context context) {
        super(context, NAME, null, VERSION);
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        super.onConfigure(db);
        db.setForeignKeyConstraintsEnabled(true);
    }
    private void createSaleItemsTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS sale_items ("
                + "_id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "transaction_id INTEGER NOT NULL REFERENCES transactions(_id) ON DELETE CASCADE,"
                + "product_id INTEGER NOT NULL REFERENCES products(_id) ON DELETE RESTRICT,"
                + "product_name TEXT NOT NULL,"
                + "quantity REAL NOT NULL CHECK(quantity > 0),"
                + "unit_price INTEGER NOT NULL CHECK(unit_price >= 0),"
                + "line_total INTEGER NOT NULL CHECK(line_total >= 0))");

        db.execSQL("CREATE INDEX IF NOT EXISTS idx_sale_items_txn ON sale_items(transaction_id)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_sale_items_product ON sale_items(product_id)");
    }
    private void createCorrectionLogTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS transaction_corrections ("
                + "_id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "original_transaction_id INTEGER NOT NULL,"
                + "correction_type TEXT NOT NULL,"
                + "reason TEXT NOT NULL DEFAULT '',"
                + "old_snapshot TEXT NOT NULL,"
                + "new_snapshot TEXT NOT NULL DEFAULT '',"
                + "created_at INTEGER NOT NULL)");
    }
    private void addTransactionStatusColumn(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE transactions "
                + "ADD COLUMN status TEXT NOT NULL DEFAULT 'ACTIVE'");
    }
    private void createPurchaseItemsTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS purchase_items ("
                + "_id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "transaction_id INTEGER NOT NULL REFERENCES transactions(_id) ON DELETE CASCADE,"
                + "product_id INTEGER NOT NULL REFERENCES products(_id) ON DELETE RESTRICT,"
                + "product_name TEXT NOT NULL,"
                + "quantity REAL NOT NULL CHECK(quantity > 0),"
                + "unit_price INTEGER NOT NULL CHECK(unit_price >= 0),"
                + "line_total INTEGER NOT NULL CHECK(line_total >= 0))");

        db.execSQL("CREATE INDEX IF NOT EXISTS idx_purchase_items_txn "
                + "ON purchase_items(transaction_id)");

        db.execSQL("CREATE INDEX IF NOT EXISTS idx_purchase_items_product "
                + "ON purchase_items(product_id)");
    }
    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE customers ("
                + "_id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "name TEXT NOT NULL COLLATE NOCASE UNIQUE,"
                + "phone TEXT NOT NULL DEFAULT '',"
                + "created_at INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE suppliers ("
                + "_id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "name TEXT NOT NULL COLLATE NOCASE UNIQUE,"
                + "phone TEXT NOT NULL DEFAULT '',"
                + "created_at INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE products ("
                + "_id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "name TEXT NOT NULL COLLATE NOCASE UNIQUE,"
                + "unit TEXT NOT NULL DEFAULT 'piece',"
                + "quantity REAL NOT NULL DEFAULT 0,"
                + "buy_price INTEGER NOT NULL DEFAULT 0,"
                + "sell_price INTEGER NOT NULL DEFAULT 0,"
                + "low_stock REAL NOT NULL DEFAULT 0,"
                + "created_at INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE transactions ("
                + "_id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "ref TEXT NOT NULL UNIQUE,"
                + "type TEXT NOT NULL,"
                + "customer_id INTEGER REFERENCES customers(_id) ON DELETE SET NULL,"
                + "supplier_id INTEGER REFERENCES suppliers(_id) ON DELETE SET NULL,"
                + "party_name TEXT NOT NULL DEFAULT '',"
                + "amount INTEGER NOT NULL CHECK (amount > 0),"
                + "note TEXT NOT NULL DEFAULT '',"
                + "source TEXT NOT NULL DEFAULT 'manual',"
                + "created_at INTEGER NOT NULL)");

        db.execSQL("CREATE INDEX idx_txn_created ON transactions(created_at)");
        db.execSQL("CREATE INDEX idx_txn_customer ON transactions(customer_id)");
        db.execSQL("CREATE INDEX idx_txn_supplier ON transactions(supplier_id)");
        db.execSQL("ALTER TABLE transactions "
                + "ADD COLUMN status TEXT NOT NULL DEFAULT 'ACTIVE'");

        createCorrectionLogTable(db);
        // Required for multi-item sales on fresh installations.
        createSaleItemsTable(db);
        createPurchaseItemsTable(db);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {

        if (oldVersion < 2) {
            createSaleItemsTable(db);
        }

        if (oldVersion < 3) {
            createPurchaseItemsTable(db);
        }

        if (oldVersion < 4) {
            addTransactionStatusColumn(db);
            createCorrectionLogTable(db);
        }
    }

    // ------------------------------------------------------------------ parties

    private static String table(boolean supplier) {
        return supplier ? "suppliers" : "customers";
    }

    private static String idCol(boolean supplier) {
        return supplier ? "supplier_id" : "customer_id";
    }

    /** Returns the new id, or -1 if a party with that name already exists. */
    public long addParty(boolean supplier, String name, String phone) {
        ContentValues v = new ContentValues();
        v.put("name", name.trim());
        v.put("phone", phone == null ? "" : phone.trim());
        v.put("created_at", System.currentTimeMillis());
        return getWritableDatabase().insertWithOnConflict(table(supplier), null, v, SQLiteDatabase.CONFLICT_IGNORE);
    }

    /** Returns false if the new name clashes with another party. */
    public boolean updateParty(boolean supplier, long id, String name, String phone) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues v = new ContentValues();
            v.put("name", name.trim());
            v.put("phone", phone == null ? "" : phone.trim());
            int n = db.update(table(supplier), v, "_id=?", new String[]{String.valueOf(id)});
            ContentValues tv = new ContentValues();
            tv.put("party_name", name.trim());
            db.update("transactions", tv, idCol(supplier) + "=?", new String[]{String.valueOf(id)});
            db.setTransactionSuccessful();
            return n > 0;
        } catch (SQLiteConstraintException e) {
            return false;
        } finally {
            db.endTransaction();
        }
    }

    /** Deletes the party. Its transactions are kept (with the name snapshot) but are no longer linked to anyone. */
    public void deleteParty(boolean supplier, long id) {
        getWritableDatabase().delete(table(supplier), "_id=?", new String[]{String.valueOf(id)});
    }

    public long findPartyId(boolean supplier, String name) {
        if (name == null || name.trim().isEmpty()) return -1;
        return scalar("SELECT _id FROM " + table(supplier) + " WHERE name = ? COLLATE NOCASE", -1, name.trim());
    }

    public List<String> partyNames(boolean supplier) {
        List<String> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT name FROM " + table(supplier) + " ORDER BY name COLLATE NOCASE", null);
        try {
            while (c.moveToNext()) out.add(c.getString(0));
        } finally {
            c.close();
        }
        return out;
    }

    private String partySql(boolean supplier, String where) {
        String expr = supplier ? SUPPLIER_BALANCE_EXPR : CUSTOMER_BALANCE_EXPR;
        return "SELECT p._id, p.name, p.phone, COALESCE(SUM(" + expr + "), 0) FROM " + table(supplier) + " p "
                + "LEFT JOIN transactions t ON t." + idCol(supplier) + " = p._id " + where
                + " GROUP BY p._id ORDER BY p.name COLLATE NOCASE";
    }

    private Party readParty(Cursor c) {
        Party p = new Party();
        p.id = c.getLong(0);
        p.name = c.getString(1);
        p.phone = c.getString(2);
        p.balance = c.getLong(3);
        return p;
    }

    public List<Party> listParties(boolean supplier, String query) {
        List<Party> out = new ArrayList<>();
        String q = query == null ? "" : query.trim();
        Cursor c = getReadableDatabase().rawQuery(partySql(supplier, "WHERE p.name LIKE ? OR p.phone LIKE ?"),
                new String[]{"%" + q + "%", "%" + q + "%"});
        try {
            while (c.moveToNext()) out.add(readParty(c));
        } finally {
            c.close();
        }
        return out;
    }

    public Party getParty(boolean supplier, long id) {
        Cursor c = getReadableDatabase().rawQuery(partySql(supplier, "WHERE p._id = ?"), new String[]{String.valueOf(id)});
        try {
            return c.moveToFirst() ? readParty(c) : null;
        } finally {
            c.close();
        }
    }

    /** Sum of positive balances: money customers owe you / money you owe suppliers. */
    public long totalOutstanding(boolean supplier) {
        String expr = supplier ? SUPPLIER_BALANCE_EXPR : CUSTOMER_BALANCE_EXPR;

        return scalar(
                "SELECT COALESCE(SUM(b), 0) FROM ("
                        + "SELECT SUM(" + expr + ") AS b "
                        + "FROM transactions t "
                        + "WHERE t.status = 'ACTIVE' "
                        + "AND t." + idCol(supplier) + " IS NOT NULL "
                        + "GROUP BY t." + idCol(supplier) + " "
                        + "HAVING b > 0)",
                0
        );
    }

    // ------------------------------------------------------------------ transactions

    /**
     * Saves a transaction exactly once. The ref is a unique token created when the entry form is opened,
     * so a double tap or a re-delivered callback cannot save twice.
     *
     * @param partyId id of an existing customer/supplier, or -1 to look the party up by name (and create it if new)
     * @return the new row id, or -1 if this ref was already saved (or the data is invalid)
     */
    public long addTransaction(String ref, String type, long partyId, String partyName, long amountPaise,
                               String note, String source) {
        if (amountPaise <= 0 || ref == null) return -1;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            boolean cust = TxnType.needsCustomer(type);
            boolean supp = TxnType.needsSupplier(type);
            long pid = -1;
            String pname = "";
            if (cust || supp) {
                pid = partyId;
                pname = partyName == null ? "" : partyName.trim();
                if (pid < 0) {
                    if (pname.isEmpty()) return -1;
                    pid = findPartyId(supp, pname);
                    if (pid < 0) {
                        pid = addParty(supp, pname, "");
                        if (pid < 0) return -1;
                    }
                }
                Party p = getParty(supp, pid);
                if (p == null) return -1;
                pname = p.name;
            }
            ContentValues v = new ContentValues();
            v.put("ref", ref);
            v.put("type", type);
            if (cust) v.put("customer_id", pid);
            if (supp) v.put("supplier_id", pid);
            v.put("party_name", pname);
            v.put("amount", amountPaise);
            v.put("note", note == null ? "" : note.trim());
            v.put("source", source == null ? "manual" : source);
            v.put("created_at", System.currentTimeMillis());
            long id = db.insertWithOnConflict("transactions", null, v, SQLiteDatabase.CONFLICT_IGNORE);
            if (id > 0) db.setTransactionSuccessful();
            return id;
        } finally {
            db.endTransaction();
        }
    }

    /**
     * Atomically saves a productized sale and its inventory deductions.
     * For a named customer, the sale is recorded as CREDIT_SALE for the full amount and
     * a CUSTOMER_PAYMENT row records the portion paid now; the net balance is outstanding.
     * For an anonymous counter sale, a CASH_SALE is recorded only when fully paid.
     * Returns sale transaction id, or -1 on validation/error.
     */
    public long addSaleWithItems(String saleRef, long customerId, String customerName,
                                 List<SaleItem> items, long paidNowPaise, String note, String source) {
        if (saleRef == null || items == null || items.isEmpty() || paidNowPaise < 0) return -1;
        long total = 0;
        for (SaleItem item : items) {
            if (item == null || item.productId <= 0 || item.quantity <= 0 || item.unitPricePaise < 0) return -1;
            item.lineTotalPaise = Math.round(item.quantity * item.unitPricePaise);
            if (item.lineTotalPaise <= 0 || Long.MAX_VALUE - total < item.lineTotalPaise) return -1;
            total += item.lineTotalPaise;
        }
        if (total <= 0 || paidNowPaise > total) return -1;
        boolean namedCustomer = customerId >= 0 || (customerName != null && !customerName.trim().isEmpty());
        if (!namedCustomer && paidNowPaise != total) return -1; // anonymous sale must be paid in full

        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            long resolvedCustomerId = -1;
            String resolvedName = "";
            if (namedCustomer) {
                resolvedCustomerId = customerId;
                resolvedName = customerName == null ? "" : customerName.trim();
                if (resolvedCustomerId < 0) {
                    resolvedCustomerId = findPartyId(false, resolvedName);
                    if (resolvedCustomerId < 0) resolvedCustomerId = addParty(false, resolvedName, "");
                }
                Party party = getParty(false, resolvedCustomerId);
                if (party == null) return -1;
                resolvedName = party.name;
            }

            // Validate all product IDs and available stock before changing anything.
            // Validate combined demand for each product before changing anything.
// This prevents duplicate cart rows from bypassing stock validation.
            java.util.Map<Long, Double> combinedDemand = new java.util.HashMap<>();

            for (SaleItem item : items) {
                combinedDemand.merge(item.productId, item.quantity, Double::sum);
            }

// Validate each product against the combined requested quantity.
            for (java.util.Map.Entry<Long, Double> entry : combinedDemand.entrySet()) {
                long productId = entry.getKey();
                double requiredQuantity = entry.getValue();

                Cursor c = db.rawQuery(
                        "SELECT name, quantity FROM products WHERE _id=?",
                        new String[]{String.valueOf(productId)}
                );

                try {
                    if (!c.moveToFirst()) return -1;

                    double availableQuantity = c.getDouble(1);

                    if (availableQuantity + 1e-9 < requiredQuantity) {
                        return -1;
                    }

                    // Preserve the product name for every cart row referencing this product.
                    String productName = c.getString(0);

                    for (SaleItem item : items) {
                        if (item.productId == productId) {
                            item.productName = productName;
                        }
                    }
                } finally {
                    c.close();
                }
            }

            String saleType = namedCustomer ? TxnType.CREDIT_SALE : TxnType.CASH_SALE;
            ContentValues sale = new ContentValues();
            sale.put("ref", saleRef); sale.put("type", saleType);
            if (namedCustomer) sale.put("customer_id", resolvedCustomerId);
            sale.put("party_name", resolvedName); sale.put("amount", total);
            sale.put("note", note == null ? "" : note.trim());
            sale.put("source", source == null ? "manual" : source);
            sale.put("created_at", System.currentTimeMillis());
            long saleId = db.insertWithOnConflict("transactions", null, sale, SQLiteDatabase.CONFLICT_IGNORE);
            if (saleId <= 0) return -1;

            for (SaleItem item : items) {
                ContentValues iv = new ContentValues();
                iv.put("transaction_id", saleId); iv.put("product_id", item.productId);
                iv.put("product_name", item.productName); iv.put("quantity", item.quantity);
                iv.put("unit_price", item.unitPricePaise); iv.put("line_total", item.lineTotalPaise);
                if (db.insert("sale_items", null, iv) < 0) return -1;
                android.database.sqlite.SQLiteStatement st = db.compileStatement("UPDATE products SET quantity=quantity-? WHERE _id=? AND quantity>=?");
                st.bindDouble(1, item.quantity); st.bindLong(2, item.productId); st.bindDouble(3, item.quantity);
                int updated = st.executeUpdateDelete(); st.close();
                if (updated != 1) return -1;
            }

            if (namedCustomer && paidNowPaise > 0) {
                ContentValues payment = new ContentValues();
                payment.put("ref", saleRef + "-payment"); payment.put("type", TxnType.CUSTOMER_PAYMENT);
                payment.put("customer_id", resolvedCustomerId); payment.put("party_name", resolvedName);
                payment.put("amount", paidNowPaise); payment.put("note", "Payment for sale " + saleRef);
                payment.put("source", source == null ? "manual" : source);
                payment.put("created_at", System.currentTimeMillis());
                if (db.insertWithOnConflict("transactions", null, payment, SQLiteDatabase.CONFLICT_IGNORE) <= 0) return -1;
            }
            db.setTransactionSuccessful();
            return saleId;
        } catch (RuntimeException e) {
            return -1;
        } finally {
            db.endTransaction();
        }
    }

    /** Returns the line items of a productized sale. */
    /**
     * Atomically saves a supplier purchase, purchase line items,
     * increases inventory and records an optional supplier payment.
     *
     * All monetary values are stored in paise.
     *
     * Returns the purchase transaction ID or -1 on failure.
     */
    public long addPurchaseWithItems(
            String purchaseRef,
            long supplierId,
            String supplierName,
            List<PurchaseItem> items,
            long paidNowPaise,
            String note,
            String source) {

        if (purchaseRef == null || purchaseRef.trim().isEmpty()
                || items == null || items.isEmpty()
                || paidNowPaise < 0) {
            return -1;
        }

        long total = 0;

        for (PurchaseItem item : items) {
            if (item == null
                    || item.productId <= 0
                    || item.quantity <= 0
                    || item.unitPricePaise < 0) {
                return -1;
            }

            item.lineTotalPaise = Math.round(
                    item.quantity * item.unitPricePaise);

            if (item.lineTotalPaise <= 0
                    || Long.MAX_VALUE - total < item.lineTotalPaise) {
                return -1;
            }

            total += item.lineTotalPaise;
        }

        if (total <= 0 || paidNowPaise > total) {
            return -1;
        }

        if (supplierName == null || supplierName.trim().isEmpty()) {
            return -1;
        }

        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();

        try {
            // Resolve supplier
            long resolvedSupplierId = supplierId;
            String resolvedName = supplierName.trim();

            if (resolvedSupplierId < 0) {
                resolvedSupplierId = findPartyId(true, resolvedName);

                if (resolvedSupplierId < 0) {
                    resolvedSupplierId = addParty(true, resolvedName, "");

                    if (resolvedSupplierId < 0) {
                        return -1;
                    }
                }
            }

            Party supplier = getParty(true, resolvedSupplierId);

            if (supplier == null) {
                return -1;
            }

            resolvedName = supplier.name;

            // Validate product existence and combined quantities.
            java.util.Map<Long, Double> combinedDemand =
                    new java.util.HashMap<>();

            for (PurchaseItem item : items) {
                combinedDemand.merge(
                        item.productId,
                        item.quantity,
                        Double::sum);
            }

            for (Long productId : combinedDemand.keySet()) {

                Cursor c = db.rawQuery(
                        "SELECT name FROM products WHERE _id=?",
                        new String[]{String.valueOf(productId)});

                try {
                    if (!c.moveToFirst()) {
                        return -1;
                    }

                    String productName = c.getString(0);

                    for (PurchaseItem item : items) {
                        if (item.productId == productId) {
                            item.productName = productName;
                        }
                    }

                } finally {
                    c.close();
                }
            }

            // Insert the purchase transaction.
            ContentValues purchase = new ContentValues();

            purchase.put("ref", purchaseRef);
            purchase.put("type", TxnType.SUPPLIER_PURCHASE);
            purchase.put("supplier_id", resolvedSupplierId);
            purchase.put("party_name", resolvedName);
            purchase.put("amount", total);
            purchase.put("note", note == null ? "" : note.trim());
            purchase.put("source", source == null ? "manual" : source);
            purchase.put("created_at", System.currentTimeMillis());

            long purchaseId = db.insertWithOnConflict(
                    "transactions",
                    null,
                    purchase,
                    SQLiteDatabase.CONFLICT_IGNORE);

            if (purchaseId <= 0) {
                return -1;
            }

            // Save items and increase stock.
            for (PurchaseItem item : items) {

                ContentValues iv = new ContentValues();

                iv.put("transaction_id", purchaseId);
                iv.put("product_id", item.productId);
                iv.put("product_name", item.productName);
                iv.put("quantity", item.quantity);
                iv.put("unit_price", item.unitPricePaise);
                iv.put("line_total", item.lineTotalPaise);

                if (db.insert("purchase_items", null, iv) < 0) {
                    return -1;
                }

                android.database.sqlite.SQLiteStatement stockUpdate =
                        db.compileStatement(
                                "UPDATE products SET quantity=quantity+?, buy_price=? WHERE _id=?");

                stockUpdate.bindDouble(1, item.quantity);
                stockUpdate.bindLong(2, item.unitPricePaise);
                stockUpdate.bindLong(3, item.productId);

                int updated = stockUpdate.executeUpdateDelete();
                stockUpdate.close();

                if (updated != 1) {
                    return -1;
                }
            }

            // Record money paid to supplier.
            if (paidNowPaise > 0) {

                ContentValues payment = new ContentValues();

                payment.put("ref", purchaseRef + "-payment");
                payment.put("type", TxnType.SUPPLIER_PAYMENT);
                payment.put("supplier_id", resolvedSupplierId);
                payment.put("party_name", resolvedName);
                payment.put("amount", paidNowPaise);
                payment.put("note", "Payment for purchase " + purchaseRef);
                payment.put("source", source == null ? "manual" : source);
                payment.put("created_at", System.currentTimeMillis());

                long paymentId = db.insertWithOnConflict(
                        "transactions",
                        null,
                        payment,
                        SQLiteDatabase.CONFLICT_IGNORE);

                if (paymentId <= 0) {
                    return -1;
                }
            }

            db.setTransactionSuccessful();
            return purchaseId;

        } catch (RuntimeException e) {
            return -1;

        } finally {
            db.endTransaction();
        }
    }
    public List<SaleItem> saleItems(long transactionId) {
        List<SaleItem> items = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery("SELECT product_id, product_name, quantity, unit_price, line_total FROM sale_items WHERE transaction_id=? ORDER BY _id",
                new String[]{String.valueOf(transactionId)});
        try {
            while (c.moveToNext()) {
                SaleItem item = new SaleItem(c.getLong(0), c.getString(1), c.getDouble(2), c.getLong(3));
                item.lineTotalPaise = c.getLong(4); items.add(item);
            }
        } finally { c.close(); }
        return items;
    }

    public List<PurchaseItem> purchaseItems(long transactionId) {
        List<PurchaseItem> items = new ArrayList<>();

        Cursor c = getReadableDatabase().rawQuery(
                "SELECT product_id, product_name, quantity, unit_price, line_total "
                        + "FROM purchase_items WHERE transaction_id=? ORDER BY _id",
                new String[]{String.valueOf(transactionId)});

        try {
            while (c.moveToNext()) {
                PurchaseItem item = new PurchaseItem(
                        c.getLong(0),
                        c.getString(1),
                        c.getDouble(2),
                        c.getLong(3));

                item.lineTotalPaise = c.getLong(4);
                items.add(item);
            }
        } finally {
            c.close();
        }

        return items;
    }

    /**
     * Direct transaction deletion is intentionally disabled.
     * Transactions must be corrected through audited correction methods.
     */
    @Deprecated
    public void deleteTransaction(long id) {
        // Intentionally disabled to protect financial records.
    }

    /**
     * @param type       a TxnType constant, or null for all types
     * @param from       only transactions at or after this time (0 for no limit)
     * @param customerId filter by customer, or -1
     * @param supplierId filter by supplier, or -1
     * @param limit      maximum rows, or 0 for no limit
     */
    public List<Txn> listTransactions(String type, long from, long customerId, long supplierId, int limit) {
        StringBuilder sql = new StringBuilder(
                "SELECT t._id, t.ref, t.type, t.customer_id, t.supplier_id, "
                        + "COALESCE(c.name, s.name, NULLIF(t.party_name, ''), ''), "
                        + "t.amount, t.note, t.source, t.created_at "
                        + "FROM transactions t "
                        + "LEFT JOIN customers c ON c._id = t.customer_id "
                        + "LEFT JOIN suppliers s ON s._id = t.supplier_id "
                        + "WHERE t.status = 'ACTIVE' AND t.created_at >= ?");
        List<String> args = new ArrayList<>();
        args.add(String.valueOf(from));
        if (type != null) {
            sql.append(" AND t.type = ?");
            args.add(type);
        }
        if (customerId >= 0) {
            sql.append(" AND t.customer_id = ?");
            args.add(String.valueOf(customerId));
        }
        if (supplierId >= 0) {
            sql.append(" AND t.supplier_id = ?");
            args.add(String.valueOf(supplierId));
        }
        sql.append(" ORDER BY t.created_at DESC, t._id DESC");
        if (limit > 0) sql.append(" LIMIT ").append(limit);
        List<Txn> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(sql.toString(), args.toArray(new String[0]));
        try {
            while (c.moveToNext()) {
                Txn t = new Txn();
                t.id = c.getLong(0);
                t.ref = c.getString(1);
                t.type = c.getString(2);
                t.customerId = c.isNull(3) ? -1 : c.getLong(3);
                t.supplierId = c.isNull(4) ? -1 : c.getLong(4);
                t.partyName = c.getString(5);
                t.amount = c.getLong(6);
                t.note = c.getString(7);
                t.source = c.getString(8);
                t.createdAt = c.getLong(9);
                out.add(t);
            }
        } finally {
            c.close();
        }
        return out;
    }
    public Txn getTransaction(long id) {
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT t._id, t.ref, t.type, t.customer_id, t.supplier_id, "
                        + "COALESCE(c.name, s.name, NULLIF(t.party_name, ''), ''), "
                        + "t.amount, t.note, t.source, t.created_at "
                        + "FROM transactions t "
                        + "LEFT JOIN customers c ON c._id = t.customer_id "
                        + "LEFT JOIN suppliers s ON s._id = t.supplier_id "
                        + "WHERE t._id = ? AND t.status = 'ACTIVE'",
                new String[]{String.valueOf(id)});

        try {
            if (!c.moveToFirst()) return null;

            Txn t = new Txn();
            t.id = c.getLong(0);
            t.ref = c.getString(1);
            t.type = c.getString(2);
            t.customerId = c.isNull(3) ? -1 : c.getLong(3);
            t.supplierId = c.isNull(4) ? -1 : c.getLong(4);
            t.partyName = c.getString(5);
            t.amount = c.getLong(6);
            t.note = c.getString(7);
            t.source = c.getString(8);
            t.createdAt = c.getLong(9);

            return t;
        } finally {
            c.close();
        }
    }
    public boolean recordCorrection(
            long transactionId,
            String correctionType,
            String reason,
            String oldSnapshot,
            String newSnapshot) {

        if (transactionId <= 0 || correctionType == null
                || oldSnapshot == null) {
            return false;
        }

        ContentValues values = new ContentValues();
        values.put("original_transaction_id", transactionId);
        values.put("correction_type", correctionType);
        values.put("reason", reason == null ? "" : reason.trim());
        values.put("old_snapshot", oldSnapshot);
        values.put("new_snapshot", newSnapshot == null ? "" : newSnapshot);
        values.put("created_at", System.currentTimeMillis());

        long result = getWritableDatabase().insert(
                "transaction_corrections", null, values);

        return result > 0;
    }
    public boolean correctSale(long transactionId, String reason) {

        if (transactionId <= 0 || reason == null
                || reason.trim().isEmpty()) {
            return false;
        }

        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();

        try {

            Cursor c = db.rawQuery(
                    "SELECT ref, type, amount, note, source, created_at "
                            + "FROM transactions "
                            + "WHERE _id=? AND status='ACTIVE'",
                    new String[]{String.valueOf(transactionId)}
            );

            String saleRef;
            String saleType;
            long saleAmount;
            String oldSnapshot;

            try {

                if (!c.moveToFirst()) {
                    return false;
                }

                saleRef = c.getString(0);
                saleType = c.getString(1);
                saleAmount = c.getLong(2);

                if (!TxnType.CASH_SALE.equals(saleType)
                        && !TxnType.CREDIT_SALE.equals(saleType)) {
                    return false;
                }

                oldSnapshot =
                        "ref=" + saleRef
                                + ";type=" + saleType
                                + ";amount=" + saleAmount
                                + ";note=" + c.getString(3)
                                + ";source=" + c.getString(4)
                                + ";created_at=" + c.getLong(5);

            } finally {
                c.close();
            }

            // Require sale item records to exist.
            Cursor itemCheck = db.rawQuery(
                    "SELECT COUNT(*) FROM sale_items WHERE transaction_id=?",
                    new String[]{String.valueOf(transactionId)}
            );

            try {
                if (!itemCheck.moveToFirst()
                        || itemCheck.getInt(0) <= 0) {
                    return false;
                }
            } finally {
                itemCheck.close();
            }

            // Restore the quantities sold.
            Cursor items = db.rawQuery(
                    "SELECT product_id, quantity "
                            + "FROM sale_items WHERE transaction_id=?",
                    new String[]{String.valueOf(transactionId)}
            );

            try {

                while (items.moveToNext()) {

                    long productId = items.getLong(0);
                    double quantity = items.getDouble(1);

                    android.database.sqlite.SQLiteStatement stock =
                            db.compileStatement(
                                    "UPDATE products "
                                            + "SET quantity=quantity+? "
                                            + "WHERE _id=?"
                            );

                    stock.bindDouble(1, quantity);
                    stock.bindLong(2, productId);

                    int updated = stock.executeUpdateDelete();
                    stock.close();

                    if (updated != 1) {
                        return false;
                    }
                }

            } finally {
                items.close();
            }

            // Deactivate the original sale.
            ContentValues inactive = new ContentValues();
            inactive.put("status", "INACTIVE");

            int saleUpdated = db.update(
                    "transactions",
                    inactive,
                    "_id=? AND status='ACTIVE'",
                    new String[]{String.valueOf(transactionId)}
            );

            if (saleUpdated != 1) {
                return false;
            }

            // Deactivate the linked payment, if present.
            int paymentUpdated = db.update(
                    "transactions",
                    inactive,
                    "ref=? AND type='CUSTOMER_PAYMENT' "
                            + "AND status='ACTIVE'",
                    new String[]{saleRef + "-payment"}
            );

            // Audit record.
            ContentValues audit = new ContentValues();

            audit.put("original_transaction_id", transactionId);
            audit.put("correction_type", "CANCEL_SALE");
            audit.put("reason", reason.trim());
            audit.put("old_snapshot", oldSnapshot);
            audit.put(
                    "new_snapshot",
                    "Sale cancelled; inventory restored; "
                            + "linked payment rows deactivated: "
                            + paymentUpdated
            );
            audit.put("created_at", System.currentTimeMillis());

            long auditId = db.insert(
                    "transaction_corrections",
                    null,
                    audit
            );

            if (auditId <= 0) {
                return false;
            }

            db.setTransactionSuccessful();
            return true;

        } catch (RuntimeException e) {
            return false;

        } finally {
            db.endTransaction();
        }
    }
    public boolean correctExpense(long transactionId, String reason) {
        if (transactionId <= 0 || reason == null
                || reason.trim().isEmpty()) {
            return false;
        }

        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();

        try {
            Cursor c = db.rawQuery(
                    "SELECT ref, type, amount, note, source, created_at "
                            + "FROM transactions "
                            + "WHERE _id=? AND status='ACTIVE'",
                    new String[]{String.valueOf(transactionId)}
            );

            String oldSnapshot;

            try {
                if (!c.moveToFirst()) {
                    return false;
                }

                if (!TxnType.EXPENSE.equals(c.getString(1))) {
                    return false;
                }

                oldSnapshot =
                        "ref=" + c.getString(0)
                                + ";type=" + c.getString(1)
                                + ";amount=" + c.getLong(2)
                                + ";note=" + c.getString(3)
                                + ";source=" + c.getString(4)
                                + ";created_at=" + c.getLong(5);

            } finally {
                c.close();
            }

            ContentValues inactive = new ContentValues();
            inactive.put("status", "INACTIVE");

            int updated = db.update(
                    "transactions",
                    inactive,
                    "_id=? AND status='ACTIVE'",
                    new String[]{String.valueOf(transactionId)}
            );

            if (updated != 1) {
                return false;
            }

            ContentValues audit = new ContentValues();
            audit.put("original_transaction_id", transactionId);
            audit.put("correction_type", "CANCEL_EXPENSE");
            audit.put("reason", reason.trim());
            audit.put("old_snapshot", oldSnapshot);
            audit.put("new_snapshot", "Expense cancelled");
            audit.put("created_at", System.currentTimeMillis());

            long auditId = db.insert(
                    "transaction_corrections",
                    null,
                    audit
            );

            if (auditId <= 0) {
                return false;
            }

            db.setTransactionSuccessful();
            return true;

        } catch (RuntimeException e) {
            return false;

        } finally {
            db.endTransaction();
        }
    }

    /** Returns correction audit history, newest first. */
    public List<Correction> listCorrections(int limit) {
        List<Correction> out = new ArrayList<>();

        Cursor c = getReadableDatabase().rawQuery(
                "SELECT _id, original_transaction_id, "
                        + "correction_type, reason, old_snapshot, "
                        + "new_snapshot, created_at "
                        + "FROM transaction_corrections "
                        + "ORDER BY created_at DESC, _id DESC "
                        + "LIMIT ?",
                new String[]{String.valueOf(
                        limit > 0 ? limit : 100
                )}
        );

        try {
            while (c.moveToNext()) {
                Correction correction = new Correction();
                correction.id = c.getLong(0);
                correction.transactionId = c.getLong(1);
                correction.correctionType = c.getString(2);
                correction.reason = c.getString(3);
                correction.oldSnapshot = c.getString(4);
                correction.newSnapshot = c.getString(5);
                correction.createdAt = c.getLong(6);
                out.add(correction);
            }
        } finally {
            c.close();
        }

        return out;
    }

    /** Sum in paise of one transaction type in [from, to). */
    public long sumByType(String type, long from, long to) {
        return scalar(
                "SELECT COALESCE(SUM(amount), 0) "
                        + "FROM transactions "
                        + "WHERE status = 'ACTIVE' "
                        + "AND type = ? "
                        + "AND created_at >= ? "
                        + "AND created_at < ?",
                0,
                type,
                String.valueOf(from),
                String.valueOf(to)
        );
    }

    public int countTransactions(long from, long to) {
        return (int) scalar(
                "SELECT COUNT(*) "
                        + "FROM transactions "
                        + "WHERE status = 'ACTIVE' "
                        + "AND created_at >= ? "
                        + "AND created_at < ?",
                0,
                String.valueOf(from),
                String.valueOf(to)
        );
    }

    // ------------------------------------------------------------------ products

    private static final String PRODUCT_COLS = "_id, name, unit, quantity, buy_price, sell_price, low_stock";

    private Product readProduct(Cursor c) {
        Product p = new Product();
        p.id = c.getLong(0);
        p.name = c.getString(1);
        p.unit = c.getString(2);
        p.quantity = c.getDouble(3);
        p.buyPrice = c.getLong(4);
        p.sellPrice = c.getLong(5);
        p.lowStock = c.getDouble(6);
        return p;
    }

    private ContentValues productValues(Product p) {
        ContentValues v = new ContentValues();
        v.put("name", p.name.trim());
        v.put("unit", p.unit.trim());
        v.put("quantity", p.quantity);
        v.put("buy_price", p.buyPrice);
        v.put("sell_price", p.sellPrice);
        v.put("low_stock", p.lowStock);
        return v;
    }

    /** Returns the new id, or -1 if a product with that name already exists. */
    public long addProduct(Product p) {
        ContentValues v = productValues(p);
        v.put("created_at", System.currentTimeMillis());
        return getWritableDatabase().insertWithOnConflict("products", null, v, SQLiteDatabase.CONFLICT_IGNORE);
    }

    /** Returns false if the name clashes with another product. */
    public boolean updateProduct(Product p) {
        try {
            return getWritableDatabase().update("products", productValues(p), "_id=?",
                    new String[]{String.valueOf(p.id)}) > 0;
        } catch (SQLiteConstraintException e) {
            return false;
        }
    }

    public void deleteProduct(long id) {
        getWritableDatabase().delete("products", "_id=?", new String[]{String.valueOf(id)});
    }

    public List<Product> listProducts(String query) {
        List<Product> out = new ArrayList<>();
        String q = query == null ? "" : query.trim();
        Cursor c = getReadableDatabase().rawQuery("SELECT " + PRODUCT_COLS
                + " FROM products WHERE name LIKE ? ORDER BY name COLLATE NOCASE", new String[]{"%" + q + "%"});
        try {
            while (c.moveToNext()) out.add(readProduct(c));
        } finally {
            c.close();
        }
        return out;
    }

    /** Products at or below their low-stock threshold (includes out-of-stock items). */
    public List<Product> lowStockProducts() {
        List<Product> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery("SELECT " + PRODUCT_COLS
                + " FROM products WHERE quantity <= low_stock ORDER BY quantity ASC, name COLLATE NOCASE", null);
        try {
            while (c.moveToNext()) out.add(readProduct(c));
        } finally {
            c.close();
        }
        return out;
    }

    // ------------------------------------------------------------------ helpers

    private long scalar(String sql, long fallback, String... args) {
        Cursor c = getReadableDatabase().rawQuery(sql, args.length == 0 ? null : args);
        try {
            return c.moveToFirst() && !c.isNull(0) ? c.getLong(0) : fallback;
        } finally {
            c.close();
        }
    }
}
