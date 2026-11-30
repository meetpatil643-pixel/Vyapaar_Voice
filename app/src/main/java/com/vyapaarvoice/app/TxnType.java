package com.vyapaarvoice.app;

/** Transaction type constants and helpers. Pure Java (no Android dependencies). */
public final class TxnType {
    public static final String CASH_SALE = "CASH_SALE";
    public static final String CREDIT_SALE = "CREDIT_SALE";
    public static final String CUSTOMER_PAYMENT = "CUSTOMER_PAYMENT";
    public static final String EXPENSE = "EXPENSE";
    public static final String SUPPLIER_PURCHASE = "SUPPLIER_PURCHASE";
    public static final String SUPPLIER_PAYMENT = "SUPPLIER_PAYMENT";

    /** Order used in type pickers. */
    public static final String[] ALL = {
            CASH_SALE, CREDIT_SALE, CUSTOMER_PAYMENT, EXPENSE, SUPPLIER_PURCHASE, SUPPLIER_PAYMENT
    };

    private TxnType() {}

    public static String label(String type) {
        switch (type) {
            case CASH_SALE: return "Cash sale";
            case CREDIT_SALE: return "Credit sale";
            case CUSTOMER_PAYMENT: return "Payment received";
            case EXPENSE: return "Expense";
            case SUPPLIER_PURCHASE: return "Purchase on credit";
            case SUPPLIER_PAYMENT: return "Supplier payment";
            default: return type;
        }
    }

    public static boolean needsCustomer(String type) {
        return CREDIT_SALE.equals(type) || CUSTOMER_PAYMENT.equals(type);
    }

    public static boolean needsSupplier(String type) {
        return SUPPLIER_PURCHASE.equals(type) || SUPPLIER_PAYMENT.equals(type);
    }

    /** True for types that bring money/value in (shown with a plus sign). */
    public static boolean isInflow(String type) {
        return CASH_SALE.equals(type) || CREDIT_SALE.equals(type) || CUSTOMER_PAYMENT.equals(type);
    }

    public static int indexOf(String type) {
        for (int i = 0; i < ALL.length; i++) {
            if (ALL[i].equals(type)) return i;
        }
        return 0;
    }
}
