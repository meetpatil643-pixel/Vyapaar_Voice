package com.vyapaarvoice.app;

import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.List;

/**
 * Simple business summary. "Sales" are revenue. Profit is NOT calculated because the app does not record
 * the cost of the goods sold; "net cash movement" only adds up money that actually came in or went out.
 */
public class ReportsScreen implements Screen {
    private static final String[] PERIODS = {"Today", "Last 7 days", "This month", "All time"};

    private final MainActivity a;
    private final Db db;
    private final View root;
    private final Spinner periodSp;
    private final LinearLayout flow;
    private final LinearLayout outstanding;

    public ReportsScreen(MainActivity activity) {
        this.a = activity;
        this.db = Db.get(activity);
        root = activity.getLayoutInflater().inflate(R.layout.fragment_reports, null);
        periodSp = root.findViewById(R.id.report_period);
        flow = root.findViewById(R.id.report_flow);
        outstanding = root.findViewById(R.id.report_outstanding);
        ArrayAdapter<String> ad = new ArrayAdapter<>(a, android.R.layout.simple_spinner_item, PERIODS);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        periodSp.setAdapter(ad);
        periodSp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) { refresh(); }
            @Override public void onNothingSelected(AdapterView<?> p) { }
        });
    }

    @Override
    public View getView() {
        return root;
    }

    private void row(ViewGroup parent, String label, String value, boolean bold) {
        if (parent.getChildCount() > 0) parent.addView(Ui.divider(a));
        View r = a.getLayoutInflater().inflate(R.layout.item_report_row, parent, false);
        TextView l = r.findViewById(R.id.rr_label);
        TextView v = r.findViewById(R.id.rr_value);
        l.setText(label);
        v.setText(value);
        if (bold) l.setTypeface(null, android.graphics.Typeface.BOLD);
        parent.addView(r);
    }

    @Override
    public void refresh() {
        long now = System.currentTimeMillis();
        long from;
        switch (periodSp.getSelectedItemPosition()) {
            case 0: from = Fmt.dayStart(now); break;
            case 1: from = Fmt.daysAgoStart(now, 6); break;
            case 2: from = Fmt.monthStart(now); break;
            default: from = 0;
        }
        long to = Long.MAX_VALUE;
        long cash = db.sumByType(TxnType.CASH_SALE, from, to);
        long credit = db.sumByType(TxnType.CREDIT_SALE, from, to);
        long received = db.sumByType(TxnType.CUSTOMER_PAYMENT, from, to);
        long expenses = db.sumByType(TxnType.EXPENSE, from, to);
        long paidSuppliers = db.sumByType(TxnType.SUPPLIER_PAYMENT, from, to);
        long purchases = db.sumByType(TxnType.SUPPLIER_PURCHASE, from, to);
        long net = cash + received - expenses - paidSuppliers;

        flow.removeAllViews();
        row(flow, "Cash sales", Fmt.money(cash), false);
        row(flow, "Credit sales", Fmt.money(credit), false);
        row(flow, "Total sales (revenue)", Fmt.money(cash + credit), true);
        row(flow, "Payments received from customers", Fmt.money(received), false);
        row(flow, "Expenses", Fmt.money(expenses), false);
        row(flow, "Purchases on credit from suppliers", Fmt.money(purchases), false);
        row(flow, "Payments made to suppliers", Fmt.money(paidSuppliers), false);
        row(flow, "Net cash movement (not profit)", Fmt.money(net), true);
        row(flow, "Transactions recorded", String.valueOf(db.countTransactions(from, to)), false);

        outstanding.removeAllViews();
        row(outstanding, "Customers owe you", Fmt.money(db.totalOutstanding(false)), true);
        addPartyRows(false);
        row(outstanding, "You owe suppliers", Fmt.money(db.totalOutstanding(true)), true);
        addPartyRows(true);
    }

    private void addPartyRows(boolean supplier) {
        List<Db.Party> parties = db.listParties(supplier, "");
        boolean any = false;
        for (Db.Party p : parties) {
            if (p.balance > 0) {
                row(outstanding, "    " + p.name, Fmt.money(p.balance), false);
                any = true;
            }
        }
        if (!any) row(outstanding, "    Nothing outstanding", "", false);
    }
}
