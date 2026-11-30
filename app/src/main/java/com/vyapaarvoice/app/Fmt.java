package com.vyapaarvoice.app;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Formatting and parsing helpers. Money is stored as integer paise. Pure Java. */
public final class Fmt {
    private static final long MAX_PAISE = 100_000_000_000L; // 100 crore rupees

    private Fmt() {}

    /** Formats paise as rupees with Indian digit grouping, e.g. 12345678 -> "₹1,23,456.78". */
    public static String money(long paise) {
        boolean neg = paise < 0;
        long abs = Math.abs(paise);
        long rupees = abs / 100;
        long rem = abs % 100;
        String r = Long.toString(rupees);
        String grouped;
        if (r.length() <= 3) {
            grouped = r;
        } else {
            String last3 = r.substring(r.length() - 3);
            String rest = r.substring(0, r.length() - 3);
            StringBuilder sb = new StringBuilder();
            int count = 0;
            for (int i = rest.length() - 1; i >= 0; i--) {
                sb.append(rest.charAt(i));
                count++;
                if (count % 2 == 0 && i > 0) sb.append(',');
            }
            grouped = sb.reverse().toString() + "," + last3;
        }
        String out = "₹" + grouped;
        if (rem != 0) out += String.format(Locale.US, ".%02d", rem);
        return neg ? "-" + out : out;
    }

    /** Parses a rupee amount into paise. Returns -1 if empty, invalid, zero, negative or absurdly large. */
    public static long parseRupees(String s) {
        if (s == null) return -1;
        String t = s.trim().replace(",", "");
        if (t.isEmpty()) return -1;
        try {
            BigDecimal bd = new BigDecimal(t).setScale(2, RoundingMode.HALF_UP);
            if (bd.signum() <= 0) return -1;
            BigDecimal paise = bd.movePointRight(2);
            if (paise.compareTo(BigDecimal.valueOf(MAX_PAISE)) > 0) return -1;
            return paise.longValueExact();
        } catch (NumberFormatException | ArithmeticException e) {
            return -1;
        }
    }

    /** Parses a non-negative price in rupees to paise; empty means 0. Returns -1 if invalid. */
    public static long parsePriceOrZero(String s) {
        if (s == null || s.trim().isEmpty()) return 0;
        try {
            BigDecimal bd = new BigDecimal(s.trim().replace(",", "")).setScale(2, RoundingMode.HALF_UP);
            if (bd.signum() < 0) return -1;
            BigDecimal paise = bd.movePointRight(2);
            if (paise.compareTo(BigDecimal.valueOf(MAX_PAISE)) > 0) return -1;
            return paise.longValueExact();
        } catch (NumberFormatException | ArithmeticException e) {
            return -1;
        }
    }

    /** Parses a non-negative quantity; empty means 0. Returns -1 if invalid. */
    public static double parseQtyOrZero(String s) {
        if (s == null || s.trim().isEmpty()) return 0;
        try {
            double d = Double.parseDouble(s.trim().replace(",", ""));
            if (Double.isNaN(d) || Double.isInfinite(d) || d < 0 || d > 1e9) return -1;
            return d;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Quantity without trailing zeros, e.g. 5.0 -> "5", 2.50 -> "2.5". */
    public static String qty(double q) {
        BigDecimal bd = BigDecimal.valueOf(q).stripTrailingZeros();
        return bd.scale() < 0 ? bd.setScale(0).toPlainString() : bd.toPlainString();
    }

    /** Plain editable number text for paise, e.g. 35000 -> "350", 35050 -> "350.5". */
    public static String paiseToInput(long paise) {
        if (paise == 0) return "";
        BigDecimal bd = BigDecimal.valueOf(paise).movePointLeft(2).stripTrailingZeros();
        return bd.scale() < 0 ? bd.setScale(0).toPlainString() : bd.toPlainString();
    }

    public static long dayStart(long timeMillis) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(timeMillis);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    public static long monthStart(long timeMillis) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(dayStart(timeMillis));
        c.set(Calendar.DAY_OF_MONTH, 1);
        return c.getTimeInMillis();
    }

    public static long daysAgoStart(long nowMillis, int days) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(dayStart(nowMillis));
        c.add(Calendar.DAY_OF_YEAR, -days);
        return c.getTimeInMillis();
    }

    public static String dateTime(long millis) {
        return new SimpleDateFormat("dd MMM, hh:mm a", Locale.ENGLISH).format(new Date(millis));
    }

    public static String dateLong(long millis) {
        return new SimpleDateFormat("EEEE, dd MMMM yyyy", Locale.ENGLISH).format(new Date(millis));
    }
}
