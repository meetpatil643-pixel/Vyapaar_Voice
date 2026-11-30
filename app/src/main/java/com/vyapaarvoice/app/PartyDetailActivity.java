package com.vyapaarvoice.app;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Details of one customer or supplier: balance, actions, edit/delete and full transaction history. */
public class PartyDetailActivity extends Activity {
    public static final String EXTRA_SUPPLIER = "supplier";
    public static final String EXTRA_ID = "id";

    private Db db;
    private boolean supplier;
    private long id;
    private Db.Party party;
    private final List<Db.Txn> items = new ArrayList<>();
    private ArrayAdapter<Db.Txn> adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_party_detail);
        db = Db.get(this);
        supplier = getIntent().getBooleanExtra(EXTRA_SUPPLIER, false);
        id = getIntent().getLongExtra(EXTRA_ID, -1);

        findViewById(R.id.pd_back).setOnClickListener(v -> finish());

        Button a1 = findViewById(R.id.pd_action1);
        Button a2 = findViewById(R.id.pd_action2);
        final String[] types = supplier
                ? new String[]{TxnType.SUPPLIER_PURCHASE, TxnType.SUPPLIER_PAYMENT}
                : new String[]{TxnType.CREDIT_SALE, TxnType.CUSTOMER_PAYMENT};
        a1.setText(supplier ? "Record purchase" : "Credit sale");
        a2.setText(supplier ? "Pay supplier" : "Receive payment");
        a1.setOnClickListener(v -> openEditor(types, types[0]));
        a2.setOnClickListener(v -> openEditor(types, types[1]));

        findViewById(R.id.pd_edit).setOnClickListener(v -> {
            if (party != null) Ui.partyDialog(this, supplier, party, this::load);
        });
        findViewById(R.id.pd_delete).setOnClickListener(v -> {
            if (party == null) return;
            Ui.confirm(this, "Delete " + (supplier ? "supplier?" : "customer?"),
                    "Delete " + party.name + "? Their past transactions stay in your history but will no longer "
                            + "count towards any outstanding balance.", "Delete", () -> {
                        db.deleteParty(supplier, id);
                        finish();
                    });
        });

        adapter = new ArrayAdapter<Db.Txn>(this, 0, items) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View row = convertView != null ? convertView
                        : getLayoutInflater().inflate(R.layout.item_txn, parent, false);
                Ui.bindTxn(row, items.get(position));
                return row;
            }
        };
        ((ListView) findViewById(R.id.pd_list)).setAdapter(adapter);
    }

    private void openEditor(String[] types, String type) {
        if (party == null) return;
        TxnEditor.show(this, types, type, party.id, party.name, 0, "", "manual", null, false, this::load);
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        party = db.getParty(supplier, id);
        if (party == null) {
            finish();
            return;
        }
        ((TextView) findViewById(R.id.pd_title)).setText(party.name);
        ((TextView) findViewById(R.id.pd_phone)).setText(party.phone.isEmpty() ? "No phone number" : "Phone: " + party.phone);
        TextView label = findViewById(R.id.pd_balance_label);
        TextView value = findViewById(R.id.pd_balance);
        Ui.bindBalance(value, label, party.balance, supplier);
        value.setText(Fmt.money(Math.abs(party.balance)));
        label.setText(Ui.balanceDescription(party.balance, supplier));

        items.clear();
        items.addAll(db.listTransactions(null, 0, supplier ? -1 : id, supplier ? id : -1, 0));
        adapter.notifyDataSetChanged();
        findViewById(R.id.pd_empty).setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
    }
}
