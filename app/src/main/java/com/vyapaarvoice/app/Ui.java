package com.vyapaarvoice.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AutoCompleteTextView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Small shared UI helpers: row binding, confirmation dialogs, customer/supplier and product dialogs. */
public final class Ui {
    private Ui() {}

    public static void toast(Context c, String message) {
        Toast.makeText(c, message, Toast.LENGTH_SHORT).show();
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        v.setBackgroundColor(c.getColor(R.color.divider));
        return v;
    }

    public static int dp(Context c, int dp) {
        return Math.round(dp * c.getResources().getDisplayMetrics().density);
    }

    /** Plain-words description of a balance. Positive: customer owes you / you owe supplier. Negative: advance. */
    public static String balanceDescription(long balance, boolean supplier) {
        if (balance == 0) return "Settled, nothing outstanding";
        if (supplier) return balance > 0 ? "You owe this supplier" : "Paid in advance to this supplier";
        return balance > 0 ? "This customer owes you" : "Customer has paid in advance";
    }

    /** Shows a balance amount and a short caption (To receive / To pay / Advance / Settled). */
    public static void bindBalance(TextView amount, TextView caption, long balance, boolean supplier) {
        Context c = amount.getContext();
        amount.setText(Fmt.money(Math.abs(balance)));
        if (balance == 0) {
            caption.setText("Settled");
            amount.setTextColor(c.getColor(R.color.text_secondary));
        } else if (balance > 0) {
            caption.setText(supplier ? "You owe" : "To receive");
            amount.setTextColor(c.getColor(supplier ? R.color.danger : R.color.positive));
        } else {
            caption.setText("Advance");
            amount.setTextColor(c.getColor(R.color.text_primary));
        }
    }

    /** Fills an item_txn row. */
    public static void bindTxn(View row, Db.Txn t) {
        Context c = row.getContext();
        TextView title = row.findViewById(R.id.txn_title);
        TextView sub = row.findViewById(R.id.txn_sub);
        TextView amount = row.findViewById(R.id.txn_amount);
        String label = TxnType.label(t.type);
        title.setText(t.partyName.isEmpty() ? label : label + " · " + t.partyName);
        StringBuilder s = new StringBuilder(Fmt.dateTime(t.createdAt));
        if (!t.note.isEmpty()) s.append(" · ").append(t.note);
        if ("voice".equals(t.source)) s.append(" · voice");
        sub.setText(s.toString());
        String money = Fmt.money(t.amount);
        if (TxnType.CASH_SALE.equals(t.type) || TxnType.CUSTOMER_PAYMENT.equals(t.type)) {
            amount.setText("+" + money);
            amount.setTextColor(c.getColor(R.color.positive));
        } else if (TxnType.EXPENSE.equals(t.type) || TxnType.SUPPLIER_PAYMENT.equals(t.type)) {
            amount.setText("-" + money);
            amount.setTextColor(c.getColor(R.color.danger));
        } else {
            amount.setText(money);
            amount.setTextColor(c.getColor(R.color.text_primary));
        }
    }

    public static void confirm(Activity a, String title, String message, String positive, final Runnable onYes) {
        new AlertDialog.Builder(a)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(positive, (d, w) -> onYes.run())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private static void showError(TextView err, String message) {
        err.setText(message);
        err.setVisibility(View.VISIBLE);
    }

    /** Add (existing == null) or edit a customer/supplier. onDone runs after a successful save. */
    public static void partyDialog(final Activity a, final boolean supplier, final Db.Party existing, final Runnable onDone) {
        final Db db = Db.get(a);
        View v = a.getLayoutInflater().inflate(R.layout.dialog_party, null);
        final EditText name = v.findViewById(R.id.party_name_input);
        final EditText phone = v.findViewById(R.id.party_phone_input);
        final TextView err = v.findViewById(R.id.party_error);
        if (existing != null) {
            name.setText(existing.name);
            phone.setText(existing.phone);
        }
        String kind = supplier ? "supplier" : "customer";
        final AlertDialog dialog = new AlertDialog.Builder(a)
                .setTitle(existing == null ? "Add " + kind : "Edit " + kind)
                .setView(v)
                .setPositiveButton(R.string.save, null)
                .setNegativeButton(R.string.cancel, null)
                .create();
        dialog.setOnShowListener(di -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(btn -> {
            String n = name.getText().toString().trim();
            if (n.isEmpty()) {
                showError(err, "Enter a name.");
                return;
            }
            boolean ok;
            if (existing == null) {
                ok = db.addParty(supplier, n, phone.getText().toString()) > 0;
            } else {
                ok = db.updateParty(supplier, existing.id, n, phone.getText().toString());
            }
            if (!ok) {
                showError(err, "Someone with this name already exists.");
                return;
            }
            dialog.dismiss();
            if (onDone != null) onDone.run();
        }));
        dialog.show();
    }

    /** Add (existing == null) or edit/delete a product. */
    public static void productDialog(final Activity a, final Db.Product existing, final Runnable onDone) {
        final Db db = Db.get(a);
        View v = a.getLayoutInflater().inflate(R.layout.dialog_product, null);
        final EditText name = v.findViewById(R.id.prod_name_input);
        final AutoCompleteTextView unit = v.findViewById(R.id.prod_unit_input);
        final EditText qty = v.findViewById(R.id.prod_qty_input);
        final EditText buy = v.findViewById(R.id.prod_buy_input);
        final EditText sell = v.findViewById(R.id.prod_sell_input);
        final EditText low = v.findViewById(R.id.prod_low_input);
        final TextView err = v.findViewById(R.id.prod_error);
        unit.setAdapter(new ArrayAdapter<>(a, android.R.layout.simple_dropdown_item_1line,
                new String[]{"kg", "g", "litre", "ml", "piece", "packet", "dozen", "box"}));
        unit.setThreshold(0);
        if (existing != null) {
            name.setText(existing.name);
            unit.setText(existing.unit);
            qty.setText(Fmt.qty(existing.quantity));
            buy.setText(Fmt.paiseToInput(existing.buyPrice));
            sell.setText(Fmt.paiseToInput(existing.sellPrice));
            low.setText(Fmt.qty(existing.lowStock));
        } else {
            unit.setText("piece");
        }
        AlertDialog.Builder b = new AlertDialog.Builder(a)
                .setTitle(existing == null ? "Add product" : "Edit product")
                .setView(v)
                .setPositiveButton(R.string.save, null)
                .setNegativeButton(R.string.cancel, null);
        if (existing != null) {
            b.setNeutralButton(R.string.delete, (d, w) -> confirm(a, "Delete product?",
                    "Delete " + existing.name + " from inventory?", "Delete", () -> {
                        db.deleteProduct(existing.id);
                        if (onDone != null) onDone.run();
                    }));
        }
        final AlertDialog dialog = b.create();
        dialog.setOnShowListener(di -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(btn -> {
            String n = name.getText().toString().trim();
            String u = unit.getText().toString().trim();
            if (n.isEmpty()) {
                showError(err, "Enter the product name.");
                return;
            }
            if (u.isEmpty()) u = "piece";
            double q = Fmt.parseQtyOrZero(qty.getText().toString());
            double l = Fmt.parseQtyOrZero(low.getText().toString());
            long bp = Fmt.parsePriceOrZero(buy.getText().toString());
            long sp = Fmt.parsePriceOrZero(sell.getText().toString());
            if (q < 0 || l < 0) {
                showError(err, "Quantity and low-stock level must be numbers, zero or more.");
                return;
            }
            if (bp < 0 || sp < 0) {
                showError(err, "Prices must be numbers, zero or more.");
                return;
            }
            Db.Product p = existing != null ? existing : new Db.Product();
            p.name = n;
            p.unit = u;
            p.quantity = q;
            p.lowStock = l;
            p.buyPrice = bp;
            p.sellPrice = sp;
            boolean ok = existing == null ? db.addProduct(p) > 0 : db.updateProduct(p);
            if (!ok) {
                showError(err, "A product with this name already exists.");
                return;
            }
            dialog.dismiss();
            if (onDone != null) onDone.run();
        }));
        dialog.show();
    }
}
