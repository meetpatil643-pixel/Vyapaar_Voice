package com.vyapaarvoice.app;

import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** Dashboard. Every figure is read from the database each time the screen is shown. */
public class HomeScreen implements Screen {
    private final MainActivity a;
    private final Db db;
    private final View root;

    public HomeScreen(MainActivity activity) {
        this.a = activity;
        this.db = Db.get(activity);
        root = activity.getLayoutInflater().inflate(R.layout.fragment_home, null);
        root.findViewById(R.id.btn_voice).setOnClickListener(v -> a.startVoice());
        root.findViewById(R.id.qa_cash).setOnClickListener(v -> quick(TxnType.CASH_SALE));
        root.findViewById(R.id.qa_credit).setOnClickListener(v -> quick(TxnType.CREDIT_SALE));
        root.findViewById(R.id.qa_payment).setOnClickListener(v -> quick(TxnType.CUSTOMER_PAYMENT));
        root.findViewById(R.id.qa_expense).setOnClickListener(v -> quick(TxnType.EXPENSE));
        root.findViewById(R.id.view_all).setOnClickListener(v -> a.goToTransactions());
    }

    private void quick(String type) {
        TxnEditor.showManual(a, type, a::refreshCurrent);
    }

    @Override
    public View getView() {
        return root;
    }

    @Override
    public void refresh() {
        long now = System.currentTimeMillis();
        long start = Fmt.dayStart(now);
        long end = Fmt.daysAgoStart(now, -1); // start of tomorrow

        long sales = db.sumByType(TxnType.CASH_SALE, start, end) + db.sumByType(TxnType.CREDIT_SALE, start, end);
        long expenses = db.sumByType(TxnType.EXPENSE, start, end);
        ((TextView) root.findViewById(R.id.today_date)).setText(Fmt.dateLong(now));
        ((TextView) root.findViewById(R.id.val_sales)).setText(Fmt.money(sales));
        ((TextView) root.findViewById(R.id.val_expenses)).setText(Fmt.money(expenses));
        ((TextView) root.findViewById(R.id.val_outstanding)).setText(Fmt.money(db.totalOutstanding(false)));
        ((TextView) root.findViewById(R.id.val_count)).setText(String.valueOf(db.countTransactions(start, end)));

        // Low stock
        List<Db.Product> low = db.lowStockProducts();
        View section = root.findViewById(R.id.low_stock_section);
        LinearLayout lowList = root.findViewById(R.id.low_stock_list);
        lowList.removeAllViews();
        section.setVisibility(low.isEmpty() ? View.GONE : View.VISIBLE);
        int shown = 0;
        for (Db.Product p : low) {
            if (shown == 5) break;
            if (shown > 0) lowList.addView(Ui.divider(a));
            View row = a.getLayoutInflater().inflate(R.layout.item_report_row, lowList, false);
            ((TextView) row.findViewById(R.id.rr_label)).setText(p.name);
            TextView val = row.findViewById(R.id.rr_value);
            val.setText(p.quantity <= 0 ? "Out of stock" : Fmt.qty(p.quantity) + " " + p.unit + " left");
            val.setTextColor(a.getColor(R.color.warning));
            lowList.addView(row);
            shown++;
        }
        if (low.size() > shown) {
            TextView more = new TextView(a);
            more.setText("+" + (low.size() - shown) + " more in Inventory");
            more.setTextSize(13);
            more.setTextColor(a.getColor(R.color.text_secondary));
            more.setPadding(Ui.dp(a, 16), Ui.dp(a, 8), Ui.dp(a, 16), Ui.dp(a, 12));
            lowList.addView(more, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        // Recent transactions
        List<Db.Txn> recent = db.listTransactions(null, 0, -1, -1, 5);
        LinearLayout recentList = root.findViewById(R.id.recent_list);
        recentList.removeAllViews();
        root.findViewById(R.id.recent_empty).setVisibility(recent.isEmpty() ? View.VISIBLE : View.GONE);
        recentList.setVisibility(recent.isEmpty() ? View.GONE : View.VISIBLE);
        for (int i = 0; i < recent.size(); i++) {
            if (i > 0) recentList.addView(Ui.divider(a));
            View row = a.getLayoutInflater().inflate(R.layout.item_txn, recentList, false);
            Ui.bindTxn(row, recent.get(i));
            recentList.addView(row);
        }
    }
}
