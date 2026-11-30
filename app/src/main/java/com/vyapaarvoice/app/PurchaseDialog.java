
package com.vyapaarvoice.app;

import android.app.AlertDialog;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class PurchaseDialog {

    private final MainActivity a;
    private final Db db;
    private final Runnable onSaved;

    private LinearLayout rowsContainer;
    private TextView totalText;
    private TextView dueText;
    private EditText paidInput;
    private EditText supplierInput;

    private final List<Db.Product> products = new ArrayList<>();
    private final List<PurchaseRow> rows = new ArrayList<>();

    private long totalPaise = 0;

    private static class PurchaseRow {
        View root;
        Spinner productSpinner;
        EditText quantityInput;
        EditText priceInput;
        TextView lineTotal;
    }

    private PurchaseDialog(MainActivity activity, Runnable callback) {
        a = activity;
        db = Db.get(activity);
        onSaved = callback;
    }

    public static void show(MainActivity activity, Runnable onSaved) {
        new PurchaseDialog(activity, onSaved).open();
    }

    private void open() {

        products.clear();
        products.addAll(db.listProducts(""));

        if (products.isEmpty()) {
            Ui.toast(a, "Add products to inventory first.");
            return;
        }

        LinearLayout layout = new LinearLayout(a);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32, 24, 32, 24);

        ScrollView scroll = new ScrollView(a);
        LinearLayout content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);

        scroll.addView(content);

        // Supplier
        TextView supplierLabel = label("Supplier");
        content.addView(supplierLabel);

        supplierInput = new EditText(a);
        supplierInput.setHint("Supplier name");
        supplierInput.setSingleLine(true);
        content.addView(supplierInput);

        List<String> supplierNames = db.partyNames(true);

        if (!supplierNames.isEmpty()) {
            Spinner supplierSpinner = new Spinner(a);

            ArrayAdapter<String> supplierAdapter =
                    new ArrayAdapter<>(a,
                            android.R.layout.simple_spinner_dropdown_item,
                            supplierNames);

            supplierSpinner.setAdapter(supplierAdapter);

            supplierSpinner.setOnItemSelectedListener(
                    new android.widget.AdapterView.OnItemSelectedListener() {
                        @Override
                        public void onItemSelected(
                                android.widget.AdapterView<?> parent,
                                View view,
                                int position,
                                long id) {

                            supplierInput.setText(supplierNames.get(position));
                        }

                        @Override
                        public void onNothingSelected(
                                android.widget.AdapterView<?> parent) {
                        }
                    });

            content.addView(supplierSpinner);
        }

        // Purchase item rows
        TextView itemsLabel = label("Purchase items");
        content.addView(itemsLabel);

        rowsContainer = new LinearLayout(a);
        rowsContainer.setOrientation(LinearLayout.VERTICAL);
        content.addView(rowsContainer);

        Button addRowButton = new Button(a);
        addRowButton.setText("+ Add product");
        content.addView(addRowButton);

        addRowButton.setOnClickListener(v -> addRow());

        // Total
        totalText = label("Total: ₹0.00");
        content.addView(totalText);

        // Paid
        TextView paidLabel = label("Amount paid");
        content.addView(paidLabel);

        paidInput = new EditText(a);
        paidInput.setHint("Amount paid in ₹");
        paidInput.setInputType(
                android.text.InputType.TYPE_CLASS_NUMBER
                        | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        paidInput.setText("0");
        content.addView(paidInput);

        // Due
        dueText = label("Remaining payable: ₹0.00");
        content.addView(dueText);

        // Note
        EditText noteInput = new EditText(a);
        noteInput.setHint("Purchase note (optional)");
        content.addView(noteInput);

        paidInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(
                    CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count) {
                updateTotals();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        layout.addView(scroll);

        AlertDialog dialog = new AlertDialog.Builder(a)
                .setTitle("Create purchase")
                .setView(layout)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save purchase", null)
                .create();

        addRow();

        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                    .setOnClickListener(v -> savePurchase(noteInput, dialog));
        });

        dialog.show();
    }

    private void addRow() {

        PurchaseRow row = new PurchaseRow();

        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, 12, 0, 12);

        row.root = box;

        // Product selector
        row.productSpinner = new Spinner(a);

        List<String> productNames = new ArrayList<>();
        for (Db.Product p : products) {
            productNames.add(p.name + " (" + p.unit + ")");
        }

        ArrayAdapter<String> productAdapter =
                new ArrayAdapter<>(a,
                        android.R.layout.simple_spinner_dropdown_item,
                        productNames);

        row.productSpinner.setAdapter(productAdapter);
        box.addView(row.productSpinner);

        // Quantity
        row.quantityInput = new EditText(a);
        row.quantityInput.setHint("Quantity");
        row.quantityInput.setInputType(
                android.text.InputType.TYPE_CLASS_NUMBER
                        | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        row.quantityInput.setText("1");
        box.addView(row.quantityInput);

        // Purchase price
        row.priceInput = new EditText(a);
        row.priceInput.setHint("Price per unit (₹)");
        row.priceInput.setInputType(
                android.text.InputType.TYPE_CLASS_NUMBER
                        | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);

        row.priceInput.setText(
                String.valueOf(products.get(0).buyPrice / 100.0));

        box.addView(row.priceInput);

        // Line total
        row.lineTotal = label("Line total: ₹0.00");
        box.addView(row.lineTotal);

        // Remove
        Button removeButton = new Button(a);
        removeButton.setText("Remove item");
        box.addView(removeButton);

        removeButton.setOnClickListener(v -> {
            if (rows.size() <= 1) {
                Ui.toast(a, "At least one product is required.");
                return;
            }

            rows.remove(row);
            rowsContainer.removeView(box);
            updateTotals();
        });

        row.productSpinner.setOnItemSelectedListener(
                new android.widget.AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(
                            android.widget.AdapterView<?> parent,
                            View view,
                            int position,
                            long id) {

                        Db.Product p = products.get(position);
                        row.priceInput.setText(
                                String.valueOf(p.buyPrice / 100.0));
                        updateTotals();
                    }

                    @Override
                    public void onNothingSelected(
                            android.widget.AdapterView<?> parent) {
                    }
                });

        TextWatcher watcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(
                    CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count) {
                updateTotals();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        };

        row.quantityInput.addTextChangedListener(watcher);
        row.priceInput.addTextChangedListener(watcher);

        rows.add(row);
        rowsContainer.addView(box);
        updateTotals();
    }

    private void updateTotals() {

        totalPaise = 0;

        for (PurchaseRow row : rows) {

            double quantity = parseDouble(
                    row.quantityInput.getText().toString());

            double price = parseDouble(
                    row.priceInput.getText().toString());

            long line = Math.round(quantity * price * 100);

            if (quantity > 0 && price >= 0) {
                totalPaise += line;
            }

            row.lineTotal.setText(
                    "Line total: ₹" + formatMoney(line));
        }

        totalText.setText("Total: ₹" + formatMoney(totalPaise));

        long paid = Math.round(
                parseDouble(paidInput.getText().toString()) * 100);

        long due = totalPaise - paid;

        dueText.setText(
                "Remaining payable: ₹" + formatMoney(due));
    }

    private void savePurchase(EditText noteInput, AlertDialog dialog) {

        String supplierName = supplierInput.getText().toString().trim();

        if (supplierName.isEmpty()) {
            supplierInput.setError("Enter supplier name");
            return;
        }

        List<Db.PurchaseItem> items = new ArrayList<>();

        for (PurchaseRow row : rows) {

            int position = row.productSpinner.getSelectedItemPosition();

            if (position < 0 || position >= products.size()) {
                Ui.toast(a, "Select a product.");
                return;
            }

            Db.Product product = products.get(position);

            double quantity = parseDouble(
                    row.quantityInput.getText().toString());

            double price = parseDouble(
                    row.priceInput.getText().toString());

            if (quantity <= 0 || price < 0) {
                Ui.toast(a, "Check quantity and price.");
                return;
            }

            long unitPricePaise = Math.round(price * 100);

            items.add(new Db.PurchaseItem(
                    product.id,
                    product.name,
                    quantity,
                    unitPricePaise));
        }

        long paidPaise = Math.round(
                parseDouble(paidInput.getText().toString()) * 100);

        if (paidPaise < 0 || paidPaise > totalPaise) {
            Ui.toast(a, "Paid amount cannot exceed purchase total.");
            return;
        }

        String ref = UUID.randomUUID().toString();

        long result = db.addPurchaseWithItems(
                ref,
                db.findPartyId(true, supplierName),
                supplierName,
                items,
                paidPaise,
                noteInput.getText().toString(),
                "manual");

        if (result > 0) {
            Ui.toast(a, "Purchase saved successfully.");
            if (onSaved != null) {
                onSaved.run();
            }
            dialog.dismiss();
        } else {
            Ui.toast(a, "Purchase failed. Please check the entries.");
        }
    }

    private TextView label(String text) {
        TextView t = new TextView(a);
        t.setText(text);
        t.setPadding(0, 8, 0, 8);
        return t;
    }

    private double parseDouble(String value) {
        try {
            return Double.parseDouble(value.trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private String formatMoney(long paise) {
        return String.format("%.2f", paise / 100.0);
    }
}
