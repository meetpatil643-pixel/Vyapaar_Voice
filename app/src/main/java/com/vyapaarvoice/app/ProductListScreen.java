package com.vyapaarvoice.app;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.List;

/** Inventory list. Stock quantities are maintained by the shopkeeper (edit a product to change them). */
public class ProductListScreen implements Screen {
    private final MainActivity a;
    private final Db db;
    private final View root;
    private final EditText search;
    private final TextView empty;
    private final List<Db.Product> items = new ArrayList<>();
    private final ArrayAdapter<Db.Product> adapter;

    public ProductListScreen(MainActivity activity) {
        this.a = activity;
        this.db = Db.get(activity);
        root = activity.getLayoutInflater().inflate(R.layout.fragment_list, null);
        search = root.findViewById(R.id.search);
        empty = root.findViewById(R.id.empty);
        search.setVisibility(View.VISIBLE);
        search.setHint("Search products");
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { refresh(); }
        });
        Button add = root.findViewById(R.id.add_btn);
        LinearLayout parent = (LinearLayout) root;
        Button sale = new Button(activity); sale.setText("Create multi-item sale");
        parent.addView(sale, parent.indexOfChild(add));
        sale.setOnClickListener(v -> MultiSaleDialog.show(a, this::refresh));
        Button purchase = new Button(activity);
        purchase.setText("Create purchase");
        parent.addView(purchase, parent.indexOfChild(add));

        purchase.setOnClickListener(v ->
                PurchaseDialog.show(a, this::refresh));
        add.setText("Add product");
        add.setOnClickListener(v -> Ui.productDialog(a, null, this::refresh));

        adapter = new ArrayAdapter<Db.Product>(activity, 0, items) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View row = convertView != null ? convertView
                        : a.getLayoutInflater().inflate(R.layout.item_product, parent, false);
                Db.Product p = items.get(position);
                ((TextView) row.findViewById(R.id.prod_name)).setText(p.name);
                StringBuilder sub = new StringBuilder();
                sub.append("Sell ").append(p.sellPrice > 0 ? Fmt.money(p.sellPrice) : "not set");
                sub.append(" · Buy ").append(p.buyPrice > 0 ? Fmt.money(p.buyPrice) : "not set");
                sub.append(" per ").append(p.unit);
                ((TextView) row.findViewById(R.id.prod_sub)).setText(sub.toString());
                ((TextView) row.findViewById(R.id.prod_qty)).setText(Fmt.qty(p.quantity) + " " + p.unit);
                row.findViewById(R.id.prod_badge).setVisibility(p.isLow() ? View.VISIBLE : View.GONE);
                return row;
            }
        };
        ListView list = root.findViewById(R.id.list);
        list.setAdapter(adapter);
        list.setOnItemClickListener((adapterView, view, position, id) ->
                Ui.productDialog(a, items.get(position), this::refresh));
    }

    @Override
    public View getView() {
        return root;
    }

    @Override
    public void refresh() {
        items.clear();
        items.addAll(db.listProducts(search.getText().toString()));
        adapter.notifyDataSetChanged();
        boolean searching = search.getText().toString().trim().length() > 0;
        empty.setText(searching ? "No match found." : "No products yet. Tap \"Add product\" to create one.");
        empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
    }
}
