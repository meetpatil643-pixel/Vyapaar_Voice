
package com.vyapaarvoice.app;

import android.app.AlertDialog;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Full transaction history with type and period filters. */
public class TxnListScreen implements Screen {

    private final MainActivity a;
    private final Db db;
    private final View root;
    private final Spinner typeSp;
    private final Spinner periodSp;
    private final TextView empty;

    private final List<Db.Txn> items = new ArrayList<>();
    private final ArrayAdapter<Db.Txn> adapter;

    private static final String[] PERIODS = {
            "All time",
            "Today",
            "Last 7 days",
            "This month"
    };

    public TxnListScreen(MainActivity activity) {

        this.a = activity;
        this.db = Db.get(activity);

        root = activity.getLayoutInflater()
                .inflate(R.layout.fragment_list, null);

        empty = root.findViewById(R.id.empty);

        root.findViewById(R.id.filter_row)
                .setVisibility(View.VISIBLE);

        typeSp = root.findViewById(R.id.filter_type);
        periodSp = root.findViewById(R.id.filter_period);

        String[] typeLabels = new String[TxnType.ALL.length + 1];

        typeLabels[0] = "All types";

        for (int i = 0; i < TxnType.ALL.length; i++) {
            typeLabels[i + 1] = TxnType.label(TxnType.ALL[i]);
        }

        typeSp.setAdapter(spinnerAdapter(typeLabels));
        periodSp.setAdapter(spinnerAdapter(PERIODS));

        AdapterView.OnItemSelectedListener l =
                new AdapterView.OnItemSelectedListener() {

                    @Override
                    public void onItemSelected(
                            AdapterView<?> parent,
                            View view,
                            int position,
                            long id) {
                        refresh();
                    }

                    @Override
                    public void onNothingSelected(AdapterView<?> parent) {
                    }
                };

        typeSp.setOnItemSelectedListener(l);
        periodSp.setOnItemSelectedListener(l);

        Button add = root.findViewById(R.id.add_btn);

        add.setText("Add transaction");

        add.setOnClickListener(v ->
                TxnEditor.showManual(
                        a,
                        TxnType.CASH_SALE,
                        this::refresh
                )
        );

        adapter = new ArrayAdapter<Db.Txn>(activity, 0, items) {

            @Override
            public View getView(
                    int position,
                    View convertView,
                    ViewGroup parent) {

                View row = convertView != null
                        ? convertView
                        : a.getLayoutInflater()
                        .inflate(R.layout.item_txn, parent, false);

                Ui.bindTxn(row, items.get(position));

                return row;
            }
        };

        ListView list = root.findViewById(R.id.list);

        list.setAdapter(adapter);

        list.setOnItemClickListener(
                (parent, view, position, id) ->
                        showDetails(items.get(position))
        );
    }

    private ArrayAdapter<String> spinnerAdapter(String[] values) {

        ArrayAdapter<String> ad = new ArrayAdapter<>(
                a,
                android.R.layout.simple_spinner_item,
                values
        );

        ad.setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item
        );

        return ad;
    }

    private void showDetails(final Db.Txn t) {

        StringBuilder sb = new StringBuilder();

        sb.append(Fmt.money(t.amount)).append('\n');

        if (!t.partyName.isEmpty()) {

            sb.append(
                    TxnType.needsSupplier(t.type)
                            ? "Supplier: "
                            : "Customer: "
            ).append(t.partyName).append('\n');
        }

        sb.append(Fmt.dateTime(t.createdAt)).append('\n');

        if (!t.note.isEmpty()) {
            sb.append("Note: ")
                    .append(t.note)
                    .append('\n');
        }

        sb.append("Entered by ")
                .append("voice".equals(t.source)
                        ? "voice"
                        : "hand");

        new AlertDialog.Builder(a)
                .setTitle(TxnType.label(t.type))
                .setMessage(sb.toString())
                .setPositiveButton("Close", null)
                .setNegativeButton(
                        "Correction",
                        (d, w) -> handleCorrection(t)
                )
                .show();
    }

    /**
     * Handles audited corrections for supported transaction types.
     */
    private void handleCorrection(final Db.Txn t) {

        boolean isExpense = TxnType.EXPENSE.equals(t.type);

        boolean isSale =
                TxnType.CASH_SALE.equals(t.type)
                        || TxnType.CREDIT_SALE.equals(t.type);

        if (!isExpense && !isSale) {

            new AlertDialog.Builder(a)
                    .setTitle("Correction unavailable")
                    .setMessage(
                            "Safe correction is not yet available "
                                    + "for this transaction type.\n\n"
                                    + "No changes have been made."
                    )
                    .setPositiveButton("OK", null)
                    .show();

            return;
        }

        final String label = isExpense ? "expense" : "sale";

        EditText reasonInput = new EditText(a);
        reasonInput.setHint("Reason for correction");
        reasonInput.setSingleLine(false);
        reasonInput.setMinLines(2);
        reasonInput.setMaxLines(4);

        new AlertDialog.Builder(a)
                .setTitle("Correct " + label)
                .setMessage(
                        "This correction will preserve the original "
                                + "record and audit history.\n\n"
                                + (isSale
                                ? "The sale will be cancelled and "
                                + "its sold stock restored."
                                : "The expense will be excluded "
                                + "from active financial records.")
                                + "\n\nEnter a reason:"
                )
                .setView(reasonInput)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Continue", (dialog, which) -> {

                    String reason = reasonInput.getText()
                            .toString()
                            .trim();

                    if (reason.isEmpty()) {

                        new AlertDialog.Builder(a)
                                .setTitle("Reason required")
                                .setMessage(
                                        "Please enter a reason "
                                                + "for this correction."
                                )
                                .setPositiveButton("OK", null)
                                .show();

                        return;
                    }

                    new AlertDialog.Builder(a)
                            .setTitle("Confirm correction")
                            .setMessage(
                                    "Are you sure you want to "
                                            + "correct this "
                                            + label + "?\n\n"
                                            + "Reason: " + reason
                                            + "\n\n"
                                            + (isSale
                                            ? "The sale will be "
                                            + "cancelled, stock restored "
                                            + "and linked payment "
                                            + "deactivated."
                                            : "The expense will be "
                                            + "removed from active "
                                            + "expense totals.")
                            )
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton(
                                    "Confirm",
                                    (confirmDialog, confirmWhich) -> {

                                        boolean success;

                                        if (isSale) {
                                            success = db.correctSale(
                                                    t.id,
                                                    reason
                                            );
                                        } else {
                                            success = db.correctExpense(
                                                    t.id,
                                                    reason
                                            );
                                        }

                                        if (success) {

                                            refresh();

                                            new AlertDialog.Builder(a)
                                                    .setTitle(
                                                            "Correction successful"
                                                    )
                                                    .setMessage(
                                                            "The "
                                                                    + label
                                                                    + " has been "
                                                                    + "corrected. "
                                                                    + "Its original "
                                                                    + "record and "
                                                                    + "reason have "
                                                                    + "been preserved."
                                                    )
                                                    .setPositiveButton(
                                                            "OK",
                                                            null
                                                    )
                                                    .show();

                                        } else {

                                            new AlertDialog.Builder(a)
                                                    .setTitle(
                                                            "Correction failed"
                                                    )
                                                    .setMessage(
                                                            "The "
                                                                    + label
                                                                    + " could not "
                                                                    + "be corrected. "
                                                                    + "No changes "
                                                                    + "were saved."
                                                    )
                                                    .setPositiveButton(
                                                            "OK",
                                                            null
                                                    )
                                                    .show();
                                        }
                                    })
                            .show();
                })
                .show();
    }

    @Override
    public View getView() {
        return root;
    }

    @Override
    public void refresh() {

        int ti = typeSp.getSelectedItemPosition();

        String type = ti <= 0
                ? null
                : TxnType.ALL[ti - 1];

        long now = System.currentTimeMillis();

        long from;

        switch (periodSp.getSelectedItemPosition()) {

            case 1:
                from = Fmt.dayStart(now);
                break;

            case 2:
                from = Fmt.daysAgoStart(now, 6);
                break;

            case 3:
                from = Fmt.monthStart(now);
                break;

            default:
                from = 0;
        }

        items.clear();

        items.addAll(
                db.listTransactions(
                        type,
                        from,
                        -1,
                        -1,
                        500
                )
        );

        adapter.notifyDataSetChanged();

        empty.setText(
                "No transactions match these filters."
        );

        empty.setVisibility(
                items.isEmpty()
                        ? View.VISIBLE
                        : View.GONE
        );
    }
}
