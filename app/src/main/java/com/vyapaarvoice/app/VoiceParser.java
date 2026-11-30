package com.vyapaarvoice.app;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Rule-based parser for spoken bookkeeping sentences in Hindi, English, Gujarati and Marathi
 * (including romanised Hindi such as "Rahul ne 350 rupaye ka saman udhar liya").
 *
 * Design rules (these exist to avoid inventing data):
 * <ol>
 *   <li>Every number is classified separately as MONEY (rupee amount), QUANTITY (followed by a unit or an item
 *       name, e.g. "5 salt packets") or BARE (no clue). A quantity is never used as a rupee amount.</li>
 *   <li>The transaction type is never defaulted. Verbs such as bought/sold/paid/gave/received are only
 *       evidence; the type is decided from the verb together with the party, cash/credit words and whether a
 *       money amount or only goods were mentioned. If that is not enough the type stays null and the user
 *       chooses it in the preview.</li>
 *   <li>No amount is invented. A total is produced only from a spoken money amount, or from quantity multiplied
 *       by a real unit price (spoken "at 20 rupees each", or the sell price of a matching inventory product).</li>
 * </ol>
 * The result only pre-fills an editable preview; nothing is saved without user confirmation.
 * Pure Java (no Android dependencies).
 */
public final class VoiceParser {

    /** An inventory product the parser may match, with its real sell price (0 if no price is set). */
    public static final class ProductRef {
        public final String name;
        public final String unit;
        public final long sellPricePaise;

        public ProductRef(String name, String unit, long sellPricePaise) {
            this.name = name;
            this.unit = unit == null ? "" : unit;
            this.sellPricePaise = sellPricePaise;
        }
    }

    /** Parsed fields. Anything that could not be determined is null / empty / false. */
    public static final class Result {
        /** A TxnType constant, or null when the sentence does not make the type clear. Never defaulted. */
        public String type = null;
        public boolean typeFound = false;
        public String name = "";
        /** True if the name matched an existing customer/supplier name from the lists supplied. */
        public boolean nameMatchedExisting = false;
        /** Rupee amount in paise; only meaningful if amountFound. */
        public long amountPaise = 0;
        public boolean amountFound = false;
        /** True if amountPaise was calculated as quantity x a real unit price. */
        public boolean amountFromUnitPrice = false;
        public boolean quantityFound = false;
        public double quantity = 0;
        public String unit = "";
        /** Item text as heard (e.g. "salt") or the matched inventory product name. */
        public String product = "";
        /** Suggested note, e.g. "5 packet salt". */
        public String note = "";
        /** Plain-language things the user still has to fill in or check. Shown in the preview. */
        public final List<String> issues = new ArrayList<>();
    }

    // ------------------------------------------------------------------ vocabulary

    private static final String[] SUPPLIER_WORDS = {
            "supplier", "wholesaler", "सप्लायर", "सप्लाई", "થોક", "સપ્લાયર", "पुरवठादार", "थोक", "थोक विक्रेता"
    };
    private static final String[] EXPENSE_WORDS = {
            "kharcha", "kharch", "expense", "spent", "spend", "खर्च", "खर्चा", "खर्चे", "ખર્ચ", "खर्चला"
    };
    private static final String[] CREDIT_WORDS = {
            "udhar", "udhaar", "uddhar", "credit", "baki", "उधार", "उधारी", "ઉધાર", "ઉધારી", "बाकी", "ઉધારે"
    };
    private static final String[] CASH_WORDS = {
            "cash", "नकद", "नगद", "रोख", "कैश", "કેશ", "રોકડ"
    };
    /** The shopkeeper sells (seller's point of view). */
    private static final String[] SALE_WORDS = {
            "sale", "sold", "sell", "becha", "bechi", "bech", "bikri", "बिक्री", "बेचा", "बेची", "बेचे",
            "विक्री", "विकले", "विकला", "વેચાણ", "વેચ્યું", "વેચી", "सेल"
    };
    /** Someone obtains goods (buyer's point of view). Alone this does not say who the buyer is or how it is paid. */
    private static final String[] BUYER_WORDS = {
            "bought", "buy", "purchased", "purchase", "took", "taken", "take", "got", "liya", "liye", "kharida",
            "kharidi", "खरीदा", "खरीदी", "लिया", "लिये", "घेतले", "घेतला", "घेतली", "લીધો", "લીધું", "લીધી", "ખરીદ્યું"
    };
    /** Money is paid. Direction depends on who the party is. */
    private static final String[] PAY_WORDS = {
            "paid", "payment", "pay", "jama", "wapas", "returned", "chukaye", "chukaya", "जमा", "चुकाए", "चुकाये",
            "चुकता", "वापस", "भरले", "भरा", "ચૂકવ્યા", "ચુકવ્યા", "ચૂકવી", "જમા", "પાછા", "ચૂકવ"
    };
    private static final String[] RECEIVE_WORDS = {
            "received", "receive", "mila", "mile", "मिला", "मिले", "मिळाले", "प्राप्त"
    };
    private static final String[] GIVE_WORDS = {
            "gave", "give", "diye", "diya", "दिए", "दिये", "दिया", "आपले", "આપ્યા", "આપી"
    };

    private static final String[][] ALL_KEYWORDS = {
            SUPPLIER_WORDS, EXPENSE_WORDS, CREDIT_WORDS, CASH_WORDS, SALE_WORDS, BUYER_WORDS, PAY_WORDS,
            RECEIVE_WORDS, GIVE_WORDS
    };

    /** Words that come right after a person's name ("Rahul ne ...", "Mehta se ..."). */
    private static final Set<String> NAME_AFTER_MARKERS = new HashSet<>(Arrays.asList(
            "ne", "ने", "ને", "ko", "को", "se", "से", "kadun", "कडून", "પાસેથી"));

    /** English words that come right before a person's name ("received 500 from Rahul"). */
    private static final Set<String> NAME_BEFORE_MARKERS = new HashSet<>(Arrays.asList("from", "to"));

    /** Verbs that follow the actor: the token(s) before them are the name ("Rahul has bought ...", "Rahul paid ..."). */
    private static final Set<String> ACTOR_VERBS = new HashSet<>(Arrays.asList(
            "paid", "pays", "bought", "purchased", "took", "taken", "gave", "received", "has", "had", "have",
            "wants", "got", "buys", "takes", "gives", "pay"));

    /** A number right after one of these is a price/total even without "rupees". */
    private static final Set<String> MONEY_CUES = new HashSet<>(Arrays.asList(
            "worth", "for", "total", "amount", "bill", "at"));

    private static final Set<String> PRICE_PER_WORDS = new HashSet<>(Arrays.asList(
            "each", "per", "प्रति", "हर", "પ્રતિ"));

    private static final Set<String> LEADING_FILLER = new HashSet<>(Arrays.asList(
            "the", "a", "an", "some", "kuch", "कुछ"));

    private static final Set<String> STOP_WORDS = new HashSet<>(Arrays.asList(
            "aaj", "आज", "આજે", "today", "kal", "ka", "ki", "ke", "का", "की", "के", "saman", "सामान", "સામાન", "ne", "ने", "ને",
            "ko", "को", "se", "से", "from", "to", "mr", "mrs", "shri", "customer", "supplier", "the", "a", "an", "by", "of",
            "for", "on", "at", "in", "with", "and", "aur", "and", "worth", "total", "amount", "bill", "each", "per", "mein",
            "me", "par", "pe", "ye", "yeh", "woh", "is", "was", "hua", "hui", "hue", "hai", "tha", "thi", "kiya", "diya",
            "i", "we", "he", "she", "they", "you", "my", "me", "some", "kuch", "has", "have", "had", "wants", "also",
            "bhi", "of", "ka.", "ने.", "ke liye", "liye", "लिए", "पर", "में", "ला", "ना"));

    private static final Pattern NUMBER = Pattern.compile("\\d[\\d,]*(?:\\.\\d+)?");

    private static final Map<String, String> UNITS = new HashMap<>();

    static {
        String[][] groups = {
                {"kg", "kg", "kgs", "kilo", "kilos", "kilogram", "kilograms", "किलो", "કિલો", "केजी"},
                {"g", "g", "gm", "gms", "gram", "grams", "ग्राम", "ગ્રામ"},
                {"litre", "l", "ltr", "litre", "litres", "liter", "liters", "लीटर", "लिटर", "લિટર"},
                {"ml", "ml"},
                {"packet", "packet", "packets", "pkt", "pkts", "pack", "packs", "पैकेट", "पाकीट", "पॅकेट", "પેકેટ"},
                {"piece", "piece", "pieces", "pc", "pcs", "नग", "पीस", "નંગ"},
                {"dozen", "dozen", "dozens", "दर्जन", "डझन", "ડઝન"},
                {"box", "box", "boxes", "डिब्बा", "डब्बा", "बॉक्स"},
                {"bottle", "bottle", "bottles", "बोतल", "बाटली"},
                {"bag", "bag", "bags", "sack", "sacks", "बैग", "थैली"},
                {"tin", "tin", "tins"}
        };
        for (String[] g : groups) {
            for (int i = 1; i < g.length; i++) UNITS.put(g[i], g[0]);
        }
    }

    private VoiceParser() {}

    // ------------------------------------------------------------------ tokens

    private static final class Tok {
        final String raw;
        final String low;
        final boolean num;
        final BigDecimal val;

        Tok(String raw) {
            this.raw = raw;
            this.low = raw.toLowerCase(Locale.ROOT);
            BigDecimal v = null;
            if (NUMBER.matcher(raw).matches()) {
                try {
                    v = new BigDecimal(raw.replace(",", ""));
                } catch (NumberFormatException ignored) {
                    v = null;
                }
            }
            this.num = v != null;
            this.val = v;
        }
    }

    private static List<Tok> tokenize(String text) {
        String t = text.replace("₹", " ₹ ")
                .replaceAll("(?i)\\brs\\.?(?=\\s*\\d)", " ₹ ")
                .replace("/-", " ")
                .replaceAll("(?<=\\d)(?=\\p{L})", " ");
        List<Tok> out = new ArrayList<>();
        for (String piece : t.trim().split("\\s+")) {
            if (piece.equals("₹")) {
                out.add(new Tok("₹"));
                continue;
            }
            String c = cleanToken(piece);
            if (!c.isEmpty()) out.add(new Tok(c));
        }
        return out;
    }

    // ------------------------------------------------------------------ main entry points

    public static Result parse(String transcript, List<String> customerNames, List<String> supplierNames) {
        return parse(transcript, customerNames, supplierNames, null);
    }

    public static Result parse(String transcript, List<String> customerNames, List<String> supplierNames,
                               List<ProductRef> products) {
        Result r = new Result();
        if (transcript == null || normalizeDigits(transcript).trim().isEmpty()) {
            r.issues.add("Nothing was heard.");
            return r;
        }
        String text = normalizeDigits(transcript).trim();
        String lower = text.toLowerCase(Locale.ROOT);
        List<Tok> toks = tokenize(text);

        // ---- inventory product (only used to recognise the item and to find a real unit price)
        ProductRef matchedProduct = findProduct(lower, products);
        Set<String> productWords = new HashSet<>();
        if (matchedProduct != null) {
            for (String w : matchedProduct.name.toLowerCase(Locale.ROOT).trim().split("\\s+")) productWords.add(w);
        }

        // ---- 1. classify every number
        Numbers nums = classifyNumbers(toks, productWords);

        // ---- 2. item / quantity text
        String item = nums.qty != null ? nums.qty.productText() : guessItem(toks, containsAny(lower, EXPENSE_WORDS));
        Set<String> exclude = new HashSet<>(productWords);
        for (String w : item.toLowerCase(Locale.ROOT).split("\\s+")) if (!w.isEmpty()) exclude.add(w);
        r.product = matchedProduct != null ? matchedProduct.name : item;
        if (nums.qty != null) {
            r.quantityFound = true;
            r.quantity = nums.qty.value.doubleValue();
            r.unit = nums.qty.unit;
        }

        // ---- 3. party
        String matchedCustomer = findKnownName(lower, customerNames);
        String matchedSupplier = findKnownName(lower, supplierNames);
        boolean supplierContext = containsAny(lower, SUPPLIER_WORDS)
                || (matchedSupplier != null && matchedCustomer == null);
        String guessed = (matchedCustomer == null && matchedSupplier == null) ? guessName(toks, exclude) : "";
        String partyName = matchedCustomer != null && !supplierContext ? matchedCustomer
                : matchedSupplier != null ? matchedSupplier
                : matchedCustomer != null ? matchedCustomer : guessed;
        boolean hasParty = !partyName.isEmpty();

        // ---- 4. type, from context (never defaulted)
        boolean expense = containsAny(lower, EXPENSE_WORDS);
        boolean credit = containsAny(lower, CREDIT_WORDS);
        boolean cash = containsAny(lower, CASH_WORDS);
        boolean saleVerb = containsAny(lower, SALE_WORDS);
        boolean buyerVerb = containsAny(lower, BUYER_WORDS);
        boolean payVerb = containsAny(lower, PAY_WORDS);
        boolean receiveVerb = containsAny(lower, RECEIVE_WORDS);
        boolean giveVerb = containsAny(lower, GIVE_WORDS);
        boolean moneyHeard = !nums.money.isEmpty() || (nums.qty == null && nums.bare.size() == 1);
        boolean goodsOnly = nums.qty != null && nums.money.isEmpty();

        String type = null;
        String typeHint = null;
        if (expense && !supplierContext) {
            type = TxnType.EXPENSE;
        } else if (supplierContext) {
            if ((payVerb || giveVerb) && !goodsOnly) {
                type = TxnType.SUPPLIER_PAYMENT;
            } else if (credit && (buyerVerb || !payVerb)) {
                type = TxnType.SUPPLIER_PURCHASE;
            } else {
                typeHint = "Is this a purchase on credit from the supplier, or a payment to the supplier?";
            }
        } else if ((payVerb || receiveVerb || (giveVerb && !credit)) && !saleVerb && !buyerVerb) {
            if (goodsOnly || !moneyHeard) {
                typeHint = "Only goods were mentioned. Choose what kind of transaction this is.";
            } else if (hasParty) {
                type = TxnType.CUSTOMER_PAYMENT;
            } else {
                typeHint = "Who made or received this payment? Choose the type and enter the name.";
            }
        } else if (saleVerb || (buyerVerb && hasParty)) {
            if (credit) {
                type = TxnType.CREDIT_SALE;
            } else if (cash) {
                type = TxnType.CASH_SALE;
            } else if (saleVerb && !hasParty) {
                type = TxnType.CASH_SALE; // a sale with no customer named and no credit can only be over the counter
            } else {
                typeHint = "Is this a cash sale or a credit sale?";
            }
        } else if (credit && hasParty && !giveVerb) {
            type = TxnType.CREDIT_SALE;
        }
        r.type = type;
        r.typeFound = type != null;

        // ---- 5. name for the preview
        if (type == null || TxnType.needsCustomer(type) || TxnType.needsSupplier(type)) {
            r.name = partyName;
            r.nameMatchedExisting = matchedCustomer != null || matchedSupplier != null;
        }

        // ---- 6. amount (only real money, or quantity x a real unit price)
        resolveAmount(r, nums, matchedProduct, item);

        // ---- 7. note
        if (nums.qty != null) {
            r.note = nums.qty.describe(matchedProduct);
        } else if (!item.isEmpty()) {
            r.note = item;
        }
        if (r.amountFromUnitPrice && !r.note.isEmpty()) {
            r.note = r.note + " @ " + Fmt.money(nums.unitPriceUsed(matchedProduct)) + " each";
        }

        // ---- 8. issues shown to the user
        if (type == null) {
            r.issues.add(typeHint != null ? typeHint : "The type of transaction was not clear. Choose it below.");
        }
        if (!r.amountFound) {
            if (nums.qty != null) {
                r.issues.add("No price or total amount was heard for " + nums.qty.describe(matchedProduct)
                        + ". Enter the amount in rupees.");
            } else if (!nums.bare.isEmpty() && type == null) {
                r.issues.add("A number was heard but it is not clear whether it is an amount. Enter the amount in rupees.");
            } else {
                r.issues.add("No amount was heard. Enter the amount in rupees.");
            }
        }
        if (nums.extraQuantities) {
            r.issues.add("More than one item was heard. Only the first is filled in.");
        }
        if (nums.differentTotals) {
            r.issues.add("More than one amount was heard. Check the amount.");
        }
        if (type != null && (TxnType.needsCustomer(type) || TxnType.needsSupplier(type)) && r.name.isEmpty()) {
            r.issues.add(TxnType.needsSupplier(type) ? "Enter the supplier name." : "Enter the customer name.");
        }
        return r;
    }

    // ------------------------------------------------------------------ numbers

    private static final class Qty {
        BigDecimal value;
        String unit = "";
        final List<String> productWords = new ArrayList<>();

        String productText() {
            return String.join(" ", productWords);
        }

        String describe(ProductRef matched) {
            StringBuilder sb = new StringBuilder(Fmt.qty(value.doubleValue()));
            String u = unit.isEmpty() && matched != null ? matched.unit : unit;
            if (!u.isEmpty()) sb.append(' ').append(u);
            String p = matched != null ? matched.name : productText();
            if (!p.isEmpty()) sb.append(' ').append(p);
            return sb.toString();
        }
    }

    private static final class Money {
        final BigDecimal rupees;
        final boolean perUnit;

        Money(BigDecimal rupees, boolean perUnit) {
            this.rupees = rupees;
            this.perUnit = perUnit;
        }
    }

    private static final class Numbers {
        Qty qty;
        boolean extraQuantities;
        boolean differentTotals;
        final List<Money> money = new ArrayList<>();
        final List<BigDecimal> bare = new ArrayList<>();
        long spokenUnitPricePaise = -1;

        long unitPriceUsed(ProductRef matched) {
            if (spokenUnitPricePaise > 0) return spokenUnitPricePaise;
            return matched != null ? matched.sellPricePaise : 0;
        }
    }

    private static Numbers classifyNumbers(List<Tok> toks, Set<String> productWords) {
        Numbers n = new Numbers();
        int size = toks.size();
        for (int i = 0; i < size; i++) {
            Tok t = toks.get(i);
            if (!t.num) continue;
            BigDecimal value = t.val;
            int next = i + 1;
            boolean multiplied = false;
            if (next < size) {
                BigDecimal f = multiplier(toks.get(next).low);
                if (f != null) {
                    value = value.multiply(f);
                    next++;
                    multiplied = true;
                }
            }
            boolean currencyAfter = next < size && isCurrency(toks.get(next).low);
            boolean currencyBefore = i > 0 && isCurrency(toks.get(i - 1).low);
            if (currencyAfter || currencyBefore || multiplied) {
                addMoney(n, toks, value, currencyAfter ? next + 1 : next);
                continue;
            }
            Qty q = tryQuantity(toks, i, productWords);
            if (q != null) {
                if (n.qty == null) n.qty = q;
                else n.extraQuantities = true;
                continue;
            }
            if (i > 0 && MONEY_CUES.contains(toks.get(i - 1).low)) {
                addMoney(n, toks, value, next);
                continue;
            }
            n.bare.add(value);
        }
        // distinct totals?
        BigDecimal first = null;
        for (Money m : n.money) {
            if (m.perUnit) continue;
            if (first == null) first = m.rupees;
            else if (first.compareTo(m.rupees) != 0) n.differentTotals = true;
        }
        return n;
    }

    private static void addMoney(Numbers n, List<Tok> toks, BigDecimal rupees, int afterIndex) {
        boolean perUnit = false;
        for (int k = afterIndex; k < toks.size() && k < afterIndex + 2; k++) {
            if (PRICE_PER_WORDS.contains(toks.get(k).low)) perUnit = true;
        }
        n.money.add(new Money(rupees, perUnit));
        if (perUnit && n.spokenUnitPricePaise < 0) {
            long p = toPaise(rupees);
            if (p > 0) n.spokenUnitPricePaise = p;
        }
    }

    /** A number is a quantity if it is followed by a unit and/or an item name ("5 salt packets", "2 kilo chini"). */
    private static Qty tryQuantity(List<Tok> toks, int i, Set<String> productWords) {
        Qty q = new Qty();
        q.value = toks.get(i).val;
        int size = toks.size();
        // "salt 5" where salt is a known inventory product
        if (i > 0 && productWords.contains(toks.get(i - 1).low)) {
            q.productWords.add(toks.get(i - 1).raw);
            return q;
        }
        int taken = 0;
        for (int j = i + 1; j < size && taken < 4; j++) {
            Tok tk = toks.get(j);
            String low = tk.low;
            if (tk.num || isCurrency(low) || multiplier(low) != null) break;
            if (low.equals("of")) continue; // "5 packets of salt"
            String u = UNITS.get(low);
            if (u != null) {
                if (q.unit.isEmpty()) q.unit = u;
                else break;
            } else if (STOP_WORDS.contains(low) || isKeywordToken(low)) {
                break;
            } else if (q.productWords.size() < 2) {
                q.productWords.add(tk.raw);
            } else {
                break;
            }
            taken++;
        }
        return (!q.unit.isEmpty() || !q.productWords.isEmpty()) ? q : null;
    }

    private static void resolveAmount(Result r, Numbers n, ProductRef matched, String item) {
        // 1. A spoken total.
        for (Money m : n.money) {
            if (m.perUnit) continue;
            long p = toPaise(m.rupees);
            if (p > 0) {
                r.amountPaise = p;
                r.amountFound = true;
                return;
            }
        }
        // 2. Quantity x a real unit price (spoken "at 20 rupees each", or an inventory sell price).
        if (n.qty != null) {
            long unitPrice = -1;
            if (n.spokenUnitPricePaise > 0) {
                unitPrice = n.spokenUnitPricePaise;
            } else if (matched != null && matched.sellPricePaise > 0 && unitsCompatible(n.qty.unit, matched.unit)) {
                unitPrice = matched.sellPricePaise;
            }
            if (unitPrice > 0) {
                BigDecimal rupees = n.qty.value.multiply(BigDecimal.valueOf(unitPrice, 2));
                long p = toPaise(rupees);
                if (p > 0) {
                    r.amountPaise = p;
                    r.amountFound = true;
                    r.amountFromUnitPrice = true;
                }
            }
            return; // goods were mentioned: a bare number is never guessed to be the price
        }
        // 3. One bare number and no quantity: accepted as the amount only if the type is clear.
        if (n.bare.size() == 1 && r.typeFound) {
            long p = toPaise(n.bare.get(0));
            if (p > 0) {
                r.amountPaise = p;
                r.amountFound = true;
            }
        }
    }

    private static boolean unitsCompatible(String spoken, String productUnit) {
        if (spoken.isEmpty() || productUnit == null || productUnit.isEmpty()) return true;
        String canon = UNITS.get(productUnit.toLowerCase(Locale.ROOT));
        return spoken.equals(canon != null ? canon : productUnit.toLowerCase(Locale.ROOT));
    }

    private static long toPaise(BigDecimal rupees) {
        if (rupees == null) return -1;
        return Fmt.parseRupees(rupees.setScale(2, RoundingMode.HALF_UP).toPlainString());
    }

    private static boolean isCurrency(String low) {
        return low.equals("₹") || low.equals("rs") || low.equals("inr") || low.startsWith("rupa") || low.startsWith("rupe")
                || low.startsWith("rupi") || low.startsWith("रुपय") || low.startsWith("रुपए") || low.startsWith("रूपय")
                || low.startsWith("રૂપિ") || low.startsWith("रुपया");
    }

    private static BigDecimal multiplier(String low) {
        if (isOneOf(low, "thousand", "hazar", "hazaar", "hajar", "हज़ार", "हजार", "હજાર", "हजारो")) {
            return BigDecimal.valueOf(1000);
        }
        if (isOneOf(low, "hundred", "sau", "सौ", "सो", "સો")) return BigDecimal.valueOf(100);
        if (isOneOf(low, "lakh", "lac", "lakhs", "लाख", "લાખ")) return BigDecimal.valueOf(100000);
        return null;
    }

    // ------------------------------------------------------------------ text helpers

    /** Converts any Unicode digits (Devanagari, Gujarati, ...) to ASCII digits. */
    static String normalizeDigits(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isDigit(c)) {
                sb.append((char) ('0' + Character.digit(c, 10)));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static boolean isOneOf(String s, String... options) {
        for (String o : options) if (o.equals(s)) return true;
        return false;
    }

    private static boolean isCombining(char c) {
        int t = Character.getType(c);
        return t == Character.NON_SPACING_MARK || t == Character.COMBINING_SPACING_MARK;
    }

    private static boolean containsAny(String lower, String[] words) {
        for (String w : words) {
            if (containsKeyword(lower, w)) return true;
        }
        return false;
    }

    private static boolean isKeywordToken(String low) {
        for (String[] list : ALL_KEYWORDS) if (containsAny(low, list)) return true;
        return false;
    }

    /**
     * Latin keywords must start at a word boundary (so "pay" does not match inside "rupaye");
     * Indic keywords use a plain substring match because suffixes are commonly attached to words.
     */
    private static boolean containsKeyword(String lower, String w) {
        boolean latinStart = w.charAt(0) < 128 && Character.isLetter(w.charAt(0));
        int from = 0;
        while (true) {
            int idx = lower.indexOf(w, from);
            if (idx < 0) return false;
            if (!latinStart || idx == 0 || !Character.isLetter(lower.charAt(idx - 1))) return true;
            from = idx + 1;
        }
    }

    private static String findKnownName(String lower, List<String> names) {
        if (names == null) return null;
        String best = null;
        for (String n : names) {
            if (n == null) continue;
            String ln = n.trim().toLowerCase(Locale.ROOT);
            if (ln.length() < 2) continue;
            if (containsWord(lower, ln) && (best == null || n.length() > best.length())) {
                best = n.trim();
            }
        }
        return best;
    }

    private static ProductRef findProduct(String lower, List<ProductRef> products) {
        if (products == null) return null;
        ProductRef best = null;
        for (ProductRef p : products) {
            if (p == null || p.name == null) continue;
            String ln = p.name.trim().toLowerCase(Locale.ROOT);
            if (ln.length() < 2) continue;
            if (containsWord(lower, ln) && (best == null || p.name.length() > best.name.length())) best = p;
        }
        return best;
    }

    /** Substring match where the match is not glued to other letters on its left. */
    private static boolean containsWord(String lower, String needle) {
        int from = 0;
        while (true) {
            int idx = lower.indexOf(needle, from);
            if (idx < 0) return false;
            boolean leftOk = idx == 0 || !Character.isLetter(lower.charAt(idx - 1));
            if (leftOk) return true;
            from = idx + 1;
        }
    }

    // ------------------------------------------------------------------ item and name guessing

    /** Words naming what was sold/bought/spent on, e.g. "salt" in "Sold salt for 100" or "tea" in "spent 50 on tea". */
    private static String guessItem(List<Tok> toks, boolean expense) {
        int start = -1;
        for (int i = 0; i < toks.size(); i++) {
            String low = toks.get(i).low;
            boolean trigger = expense
                    ? isOneOf(low, "on", "for", "par", "pe", "पर")
                    : (containsAny(low, SALE_WORDS) || containsAny(low, BUYER_WORDS));
            if (trigger) {
                start = i + 1;
                break;
            }
        }
        if (start < 0) return "";
        List<String> words = new ArrayList<>();
        for (int j = start; j < toks.size() && words.size() < 3; j++) {
            Tok tk = toks.get(j);
            if (words.isEmpty() && LEADING_FILLER.contains(tk.low)) continue;
            if (tk.num || isCurrency(tk.low) || multiplier(tk.low) != null || STOP_WORDS.contains(tk.low)
                    || isKeywordToken(tk.low) || UNITS.containsKey(tk.low)) break;
            words.add(tk.raw);
        }
        return String.join(" ", words);
    }

    private static boolean isNameToken(Tok t, Set<String> exclude) {
        if (t == null || t.raw.isEmpty() || t.num) return false;
        if (!Character.isLetter(t.raw.charAt(0))) return false;
        String low = t.low;
        if (STOP_WORDS.contains(low) || exclude.contains(low) || UNITS.containsKey(low)) return false;
        if (isCurrency(low) || multiplier(low) != null || isKeywordToken(low)) return false;
        return t.raw.length() >= 2;
    }

    /**
     * Name guess from sentence structure only: "NAME ne/ko/se ...", "from/to NAME", "NAME paid/bought/has ...",
     * a glued suffix on the first word (Marathi "राहुलने"), or a capitalised first word. It never falls back to
     * "any word", so items such as "salt" are not mistaken for a person.
     */
    private static String guessName(List<Tok> toks, Set<String> exclude) {
        int n = toks.size();
        for (int i = 0; i < n; i++) {
            if (NAME_AFTER_MARKERS.contains(toks.get(i).low)) {
                String name = nameBefore(toks, i, exclude);
                if (!name.isEmpty()) return name;
            }
        }
        for (int i = 0; i < n - 1; i++) {
            if (NAME_BEFORE_MARKERS.contains(toks.get(i).low)) {
                List<String> cand = new ArrayList<>();
                for (int j = i + 1; j < n && cand.size() < 2 && isNameToken(toks.get(j), exclude); j++) {
                    cand.add(toks.get(j).raw);
                }
                if (!cand.isEmpty()) return toName(cand);
            }
        }
        for (int i = 1; i < n; i++) {
            if (ACTOR_VERBS.contains(toks.get(i).low)) {
                String name = nameBefore(toks, i, exclude);
                if (!name.isEmpty()) return name;
            }
        }
        if (n > 0) {
            Tok first = toks.get(0);
            String stripped = stripSuffix(first.raw);
            if (!stripped.equals(first.raw)
                    && isNameToken(new Tok(stripped), exclude)) {
                return toName(java.util.Collections.singletonList(stripped));
            }
            if (Character.isUpperCase(first.raw.charAt(0)) && isNameToken(first, exclude)) {
                return toName(java.util.Collections.singletonList(first.raw));
            }
        }
        return "";
    }

    private static String nameBefore(List<Tok> toks, int index, Set<String> exclude) {
        List<String> cand = new ArrayList<>();
        for (int j = index - 1; j >= 0 && cand.size() < 2; j--) {
            if (isNameToken(toks.get(j), exclude)) cand.add(0, toks.get(j).raw);
            else break;
        }
        return cand.isEmpty() ? "" : toName(cand);
    }

    private static String cleanToken(String t) {
        int start = 0, end = t.length();
        while (start < end && !Character.isLetterOrDigit(t.charAt(start))) start++;
        while (end > start && !Character.isLetterOrDigit(t.charAt(end - 1)) && !isCombining(t.charAt(end - 1))) end--;
        return t.substring(start, end);
    }

    private static String stripSuffix(String t) {
        if (t.length() > 3 && t.endsWith("ने")) return t.substring(0, t.length() - 2); // Marathi
        if (t.length() > 3 && t.endsWith("ને")) return t.substring(0, t.length() - 2); // Gujarati
        if (t.length() > 2 && t.endsWith("ે")) return t.substring(0, t.length() - 1); // Gujarati "e" sign
        return t;
    }

    private static String toName(List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (sb.length() > 0) sb.append(' ');
            String s = stripSuffix(p);
            if (!s.isEmpty() && Character.isLowerCase(s.charAt(0))) {
                s = Character.toUpperCase(s.charAt(0)) + s.substring(1);
            }
            sb.append(s);
        }
        return sb.toString();
    }
}
