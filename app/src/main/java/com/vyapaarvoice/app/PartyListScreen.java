package com.vyapaarvoice.app;

import android.content.Intent;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Searchable list of customers or suppliers with their computed balances. */
public class PartyListScreen implements Screen {
    private final MainActivity a;
    private final Db db;
    private final boolean supplier;
    private final View root;
    private final EditText search;
    private final TextView empty;
    private final List<Db.Party> items = new ArrayList<>();
    private final ArrayAdapter<Db.Party> adapter;

    public PartyListScreen(MainActivity activity, boolean supplier) {
        this.a = activity;
        this.db = Db.get(activity);
        this.supplier = supplier;
        root = activity.getLayoutInflater().inflate(R.layout.fragment_list, null);
        search = root.findViewById(R.id.search);
        empty = root.findViewById(R.id.empty);
        search.setVisibility(View.VISIBLE);
        search.setHint(supplier ? "Search suppliers" : "Search customers");
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { refresh(); }
        });
        Button add = root.findViewById(R.id.add_btn);
        add.setText(supplier ? "Add supplier" : "Add customer");
        add.setOnClickListener(v -> Ui.partyDialog(a, supplier, null, this::refresh));

        adapter = new ArrayAdapter<Db.Party>(activity, 0, items) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View row = convertView != null ? convertView
                        : a.getLayoutInflater().inflate(R.layout.item_party, parent, false);
                Db.Party p = items.get(position);
                ((TextView) row.findViewById(R.id.party_name)).setText(p.name);
                ((TextView) row.findViewById(R.id.party_sub)).setText(p.phone.isEmpty() ? "No phone number" : p.phone);
                Ui.bindBalance((TextView) row.findViewById(R.id.party_balance),
                        (TextView) row.findViewById(R.id.party_balance_label), p.balance, supplier);
                return row;
            }
        };
        ListView list = root.findViewById(R.id.list);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            Intent i = new Intent(a, PartyDetailActivity.class);
            i.putExtra(PartyDetailActivity.EXTRA_SUPPLIER, supplier);
            i.putExtra(PartyDetailActivity.EXTRA_ID, items.get(position).id);
            a.startActivity(i);
        });
    }

    @Override
    public View getView() {
        return root;
    }

    @Override
    public void refresh() {
        items.clear();
        items.addAll(db.listParties(supplier, search.getText().toString()));
        adapter.notifyDataSetChanged();
        boolean searching = search.getText().toString().trim().length() > 0;
        empty.setText(searching ? "No match found." : supplier
                ? "No suppliers yet. Tap \"Add supplier\" to create one."
                : "No customers yet. Tap \"Add customer\" to create one.");
        empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
    }
}
