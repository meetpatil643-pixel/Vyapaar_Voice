package com.vyapaarvoice.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Plain-Java tests for VoiceParser / Fmt (no JUnit needed). Run from the project root:
 *   javac -encoding UTF-8 -d out app/src/main/java/com/vyapaarvoice/app/{TxnType,Fmt,VoiceParser}.java tests/ParserTest.java
 *   java -Dfile.encoding=UTF-8 -cp out com.vyapaarvoice.app.ParserTest
 */
public class ParserTest {
    static int fail = 0, pass = 0;
    static final List<String> NONE = new ArrayList<>();

    static void check(String name, boolean ok, String detail) {
        if (ok) pass++;
        else {
            fail++;
            System.out.println("FAIL " + name + " -> " + detail);
        }
    }

    static String show(VoiceParser.Result r) {
        return "type=" + r.type + " amount=" + (r.amountFound ? r.amountPaise / 100.0 : "none") + " name='" + r.name
                + "' qty=" + (r.quantityFound ? r.quantity + " " + r.unit : "none") + " product='" + r.product
                + "' note='" + r.note + "' issues=" + r.issues;
    }

    /** type == null means "must stay undecided"; rupees == null means "must not have an amount". */
    static VoiceParser.Result t(String s, String type, Long rupees, String name) {
        return t(s, NONE, NONE, null, type, rupees, name);
    }

    static VoiceParser.Result t(String s, List<String> cust, List<String> sup, List<VoiceParser.ProductRef> prods,
                                String type, Long rupees, String name) {
        VoiceParser.Result r = VoiceParser.parse(s, cust, sup, prods);
        boolean typeOk = type == null ? (r.type == null && !r.typeFound) : (type.equals(r.type) && r.typeFound);
        boolean amountOk = rupees == null ? !r.amountFound : (r.amountFound && r.amountPaise == rupees * 100);
        boolean nameOk = name == null || r.name.equalsIgnoreCase(name);
        check(s, typeOk && amountOk && nameOk, show(r) + "  | expected type=" + type + " amount=" + rupees + " name=" + name);
        return r;
    }

    public static void main(String[] a) {
        List<String> c = Arrays.asList("Rahul", "Sunita Devi");
        List<String> sp = Arrays.asList("Mehta Traders");

        // ---- the reported bug: quantity must not become money, type must not default
        VoiceParser.Result r = t("Rahul has bought 5 salt packets", null, null, "Rahul");
        check("qty 5 packet salt", r.quantityFound && r.quantity == 5 && r.unit.equals("packet")
                && r.product.equalsIgnoreCase("salt"), show(r));
        check("asks for the missing price", r.issues.toString().contains("No price or total amount"), show(r));
        check("asks for the type", r.issues.toString().contains("cash sale or a credit sale"), show(r));
        t("Rahul bought 5 salt packets", null, null, "Rahul");
        t("Rahul bought 5", null, null, null);                       // bare number never guessed as money
        t("5 packets of salt", null, null, null);

        // ---- the five cases requested
        r = t("Sold salt for 100 rupees cash", TxnType.CASH_SALE, 100L, "");
        check("sold salt: item is note, no quantity", r.note.equals("salt") && !r.quantityFound, show(r));
        t("Rahul took salt worth 250 on credit", TxnType.CREDIT_SALE, 250L, "Rahul");
        t("Rahul paid 200 rupees", TxnType.CUSTOMER_PAYMENT, 200L, "Rahul");
        r = t("I spent 50 rupees on tea", TxnType.EXPENSE, 50L, "");
        check("spent on tea: note tea", r.note.equals("tea"), show(r));

        // ---- sale / credit / cash decisions need context, not a single verb
        t("Rahul bought 5 salt packets on credit", TxnType.CREDIT_SALE, null, "Rahul");
        t("Rahul bought 5 salt packets for 90 rupees cash", TxnType.CASH_SALE, 90L, "");   // cash sale keeps no customer
        t("Rahul bought tea for 40 rupees", null, 40L, "Rahul");      // cash or credit unknown -> ask
        t("I bought tea for 50 rupees", null, 50L, null);            // buyer is the shop: not a customer sale
        t("Sold 3 packets of salt at 20 rupees each", TxnType.CASH_SALE, 60L, null);
        t("Rahul ko salt becha 100 rupaye ka", null, 100L, "Rahul");
        t("Rahul ne 5 packet namak udhar liya", TxnType.CREDIT_SALE, null, "Rahul");
        r = t("Rahul ne 2 kilo chini 100 rupaye mein liya", null, 100L, "Rahul");
        check("2 kilo chini", r.quantityFound && r.quantity == 2 && r.unit.equals("kg"), show(r));
        r = t("sold 2.5 kg sugar for 110 rupees cash", TxnType.CASH_SALE, 110L, null);
        check("decimal qty", r.quantityFound && r.quantity == 2.5, show(r));

        // ---- paid / received / gave are not enough on their own
        t("Rahul received 500 rupees", TxnType.CUSTOMER_PAYMENT, 500L, "Rahul");
        t("Rahul gave 500 rupees", TxnType.CUSTOMER_PAYMENT, 500L, "Rahul");
        t("Rahul paid 500", TxnType.CUSTOMER_PAYMENT, 500L, "Rahul");
        t("Rahul ne udhar chukaye 300 rupaye", TxnType.CUSTOMER_PAYMENT, 300L, "Rahul");
        t("gave 500 rupees", null, 500L, null);                       // nobody named
        t("Rahul gave 5 packets", null, null, null);                  // goods, no money
        t("Rahul paid 5 packets", null, null, null);
        t("Rahul ko 500 udhar diye", null, null, "Rahul");           // lending money: type unclear, so the bare 500 is not trusted as an amount
        t("500", null, null, null);
        t("hello how are you", null, null, null);
        t("", null, null, null);

        // ---- the examples from the original brief
        t("Rahul ne 350 rupaye ka saman udhar liya", TxnType.CREDIT_SALE, 350L, "Rahul");
        t("Rahul paid 500 rupees", TxnType.CUSTOMER_PAYMENT, 500L, "Rahul");
        t("Aaj 200 rupaye kharcha hua", TxnType.EXPENSE, 200L, null);
        t("1000 rupaye ki cash sale hui", TxnType.CASH_SALE, 1000L, null);
        t("Rahul ne 350 rupaye ka saman udhar liya", c, NONE, null, TxnType.CREDIT_SALE, 350L, "Rahul");
        t("sunita devi paid 1,200 rupees", c, NONE, null, TxnType.CUSTOMER_PAYMENT, 1200L, "Sunita Devi");
        t("2 hazar rupaye ki cash sale", TxnType.CASH_SALE, 2000L, null);
        t("Rs. 500 kharcha", TxnType.EXPENSE, 500L, null);
        t("₹350 expense", TxnType.EXPENSE, 350L, null);
        t("kharcha 500", TxnType.EXPENSE, 500L, null);

        // ---- other languages
        t("राहुल ने 350 रुपये का सामान उधार लिया", TxnType.CREDIT_SALE, 350L, null);
        t("आज 200 रुपये खर्च हुआ", TxnType.EXPENSE, 200L, null);
        t("१००० रुपये की कैश सेल", TxnType.CASH_SALE, 1000L, null);
        t("રાહુલે 350 રૂપિયાનો સામાન ઉધાર લીધો", TxnType.CREDIT_SALE, 350L, null);
        t("આજે 200 રૂપિયા ખર્ચ થયો", TxnType.EXPENSE, 200L, null);
        t("राहुलने 350 रुपयांचे सामान उधार घेतले", TxnType.CREDIT_SALE, 350L, null);
        t("आज 200 रुपये खर्च झाला", TxnType.EXPENSE, 200L, null);
        r = t("राहुल ने 5 पैकेट नमक उधार लिया", TxnType.CREDIT_SALE, null, null);
        check("Hindi qty is not money", r.quantityFound && r.quantity == 5 && r.unit.equals("packet"), show(r));

        // ---- suppliers
        t("Mehta Traders ko 5000 rupaye diye", NONE, sp, null, TxnType.SUPPLIER_PAYMENT, 5000L, "Mehta Traders");
        t("Mehta Traders se 8000 rupaye ka maal udhar liya", NONE, sp, null, TxnType.SUPPLIER_PURCHASE, 8000L, "Mehta Traders");
        t("Mehta Traders se 5 packet namak liya", NONE, sp, null, null, null, "Mehta Traders");

        // ---- inventory: total = quantity x a REAL unit price, never invented
        List<VoiceParser.ProductRef> inv = Arrays.asList(
                new VoiceParser.ProductRef("Salt", "packet", 2000),   // Rs 20 per packet
                new VoiceParser.ProductRef("Sugar", "kg", 0),          // no price set
                new VoiceParser.ProductRef("Rice", "kg", 6000));
        r = t("Rahul bought 5 salt packets", NONE, NONE, inv, null, 100L, "Rahul");
        check("total from inventory price", r.amountFromUnitPrice && r.note.contains("5 packet Salt")
                && r.note.contains("₹20"), show(r));
        t("Rahul bought 5 salt packets on credit", NONE, NONE, inv, TxnType.CREDIT_SALE, 100L, "Rahul");
        t("Rahul bought 5 salt packets", NONE, NONE, null, null, null, "Rahul");           // no inventory -> no amount
        t("Rahul bought 2 kg sugar", NONE, NONE, inv, null, null, "Rahul");               // product has no price
        t("Rahul bought 5 kg salt", NONE, NONE, inv, null, null, "Rahul");                // unit mismatch (kg vs packet)
        t("Rahul bought 2 kg rice on credit", NONE, NONE, inv, TxnType.CREDIT_SALE, 120L, "Rahul");
        t("Rahul bought 5 salt packets for 90 rupees cash", NONE, NONE, inv, TxnType.CASH_SALE, 90L, ""); // spoken total wins over inventory price
        r = t("Rahul bought salt 5", NONE, NONE, inv, null, 100L, "Rahul");               // "salt 5": 5 is a quantity
        check("salt 5 is quantity", r.quantityFound && r.quantity == 5, show(r));

        // ---- Fmt
        check("money1", Fmt.money(12345678).equals("₹1,23,456.78"), Fmt.money(12345678));
        check("money2", Fmt.money(35000).equals("₹350"), Fmt.money(35000));
        check("money3", Fmt.money(0).equals("₹0"), Fmt.money(0));
        check("money4", Fmt.money(-50000).equals("-₹500"), Fmt.money(-50000));
        check("money5", Fmt.money(100000000L).equals("₹10,00,000"), Fmt.money(100000000L));
        check("parse1", Fmt.parseRupees("350") == 35000, "");
        check("parse2", Fmt.parseRupees("1,200.50") == 120050, "");
        check("parse3", Fmt.parseRupees("0") == -1 && Fmt.parseRupees("-5") == -1 && Fmt.parseRupees("abc") == -1
                && Fmt.parseRupees("") == -1, "");
        check("parse4", Fmt.parseRupees("99999999999999") == -1, "");
        check("qty", Fmt.qty(5.0).equals("5") && Fmt.qty(2.5).equals("2.5") && Fmt.qty(100).equals("100"), Fmt.qty(100));
        check("input", Fmt.paiseToInput(35050).equals("350.5") && Fmt.paiseToInput(35000).equals("350"),
                Fmt.paiseToInput(35000));
        long now = System.currentTimeMillis();
        check("daystart", Fmt.dayStart(now) <= now && Fmt.daysAgoStart(now, -1) > now, "");

        System.out.println("passed " + pass + " failed " + fail);
        if (fail > 0) System.exit(1);
    }
}
