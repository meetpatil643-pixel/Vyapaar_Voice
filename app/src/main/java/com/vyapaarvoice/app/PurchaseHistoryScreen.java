
package com.vyapaarvoice.app;

import android.app.AlertDialog;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class PurchaseHistoryScreen implements Screen {

    private final MainActivity a;
    private final Db db;
    private final View root;

    private final List<Db.Txn> purchases = new ArrayList<>();
    private final List<String> displayItems = new ArrayList<>();
    private ArrayAdapter<String> adapter;

    public PurchaseHistoryScreen(MainActivity activity) {
        a = activity;
        db = Db.get(activity);

        LinearLayout layout = new LinearLayout(a);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(24, 16, 24, 16);

        TextView heading = new TextView(a);
        heading.setText("Purchase history");
        heading.setTextSize(20);
        heading.setPadding(0, 0, 0, 16);
        layout.addView(heading);

        ListView list = new ListView(a);
        layout.addView(list);

        root = layout;

        adapter = new ArrayAdapter<>(
                a,
                android.R.layout.simple_list_item_1,
                displayItems);

        list.setAdapter(adapter);

        list.setOnItemClickListener((parent, view, position, id) ->
                showPurchaseDetails(purchases.get(position)));

        refresh();
    }

    @Override
    public View getView() {
        return root;
    }

    @Override
    public void refresh() {
        purchases.clear();
        displayItems.clear();

        purchases.addAll(db.listTransactions(
                "SUPPLIER_PURCHASE",
                0,
                -1,
                -1,
                0));

        SimpleDateFormat dateFormat =
                new SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault());

        for (Db.Txn txn : purchases) {

            String date = dateFormat.format(new Date(txn.createdAt));

            displayItems.add(
                    txn.partyName
                            + "\n"
                            + date
                            + "\nTotal: "
                            + Fmt.money(txn.amount));
        }

        adapter.notifyDataSetChanged();
    }

    private void showPurchaseDetails(Db.Txn purchase) {

        List<Db.PurchaseItem> items = db.purchaseItems(purchase.id);

        StringBuilder details = new StringBuilder();

        details.append("Supplier: ")
                .append(purchase.partyName)
                .append("\n\n");

        details.append("Purchase items:\n\n");

        for (Db.PurchaseItem item : items) {

            details.append(item.productName)
                    .append("\n");

            details.append("Qty: ")
                    .append(item.quantity)
                    .append(" × ")
                    .append(Fmt.money(item.unitPricePaise))
                    .append("\n");

            details.append("Line total: ")
                    .append(Fmt.money(item.lineTotalPaise))
                    .append("\n\n");
        }

        details.append("Purchase total: ")
                .append(Fmt.money(purchase.amount))
                .append("\n\n");

        details.append("Note: ")
                .append(purchase.note == null || purchase.note.isEmpty()
                        ? "None"
                        : purchase.note);

        new AlertDialog.Builder(a)
                .setTitle("Purchase details")
                .setMessage(details.toString())
                .setPositiveButton("Close", null)
                .show();
    }
}
