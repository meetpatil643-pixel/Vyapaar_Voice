
package com.vyapaarvoice.app;

import android.app.AlertDialog;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.List;

public class CorrectionHistoryScreen implements Screen {

    private final MainActivity a;
    private final LinearLayout container;
    private final ScrollView root;

    public CorrectionHistoryScreen(MainActivity activity) {

        this.a = activity;

        root = new ScrollView(a);

        container = new LinearLayout(a);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(24, 24, 24, 24);

        root.addView(container);

        loadHistory();
    }

    private void loadHistory() {

        container.removeAllViews();

        Db db = Db.get(a);

        List<Db.Correction> corrections =
                db.listCorrections(100);

        if (corrections == null || corrections.isEmpty()) {

            TextView empty = new TextView(a);
            empty.setText("No corrected transactions yet.");
            empty.setTextSize(18);
            empty.setPadding(16, 32, 16, 32);

            container.addView(empty);
            return;
        }

        SimpleDateFormat dateFormat =
                new SimpleDateFormat(
                        "dd MMM yyyy, hh:mm a",
                        Locale.getDefault());

        for (Db.Correction correction : corrections) {

            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(20, 20, 20, 20);

            TextView title = new TextView(a);
            title.setText(
                    "Correction #"
                            + correction.id);
            title.setTextSize(18);
            title.setTypeface(null, android.graphics.Typeface.BOLD);

            TextView type = new TextView(a);
            type.setText(
                    "Type: "
                            + correction.correctionType);
            type.setTextSize(14);

            TextView transaction = new TextView(a);
            transaction.setText(
                    "Transaction ID: "
                            + correction.transactionId);
            transaction.setTextSize(14);

            TextView reason = new TextView(a);
            reason.setText(
                    "Reason: "
                            + correction.reason);
            reason.setTextSize(14);

            TextView date = new TextView(a);
            date.setText(
                    "Date: "
                            + dateFormat.format(
                            new Date(correction.createdAt)));
            date.setTextSize(14);

            card.addView(title);
            card.addView(type);
            card.addView(transaction);
            card.addView(reason);
            card.addView(date);

            View divider = new View(a);
            divider.setBackgroundColor(0xFFDDDDDD);

            LinearLayout.LayoutParams dividerParams =
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            2);

            dividerParams.setMargins(0, 16, 0, 16);

            card.addView(divider, dividerParams);

            card.setClickable(true);

            card.setOnClickListener(v ->
                    showDetails(correction));

            container.addView(card);
        }
    }

    private void showDetails(Db.Correction correction) {

        String details =
                "Correction ID: "
                        + correction.id
                        + "\n\nTransaction ID: "
                        + correction.transactionId
                        + "\n\nCorrection type: "
                        + correction.correctionType
                        + "\n\nReason: "
                        + correction.reason
                        + "\n\nOld transaction:\n"
                        + correction.oldSnapshot
                        + "\n\nCorrection result:\n"
                        + correction.newSnapshot;

        new AlertDialog.Builder(a)
                .setTitle("Correction details")
                .setMessage(details)
                .setPositiveButton("Close", null)
                .show();
    }

    @Override
    public View getView() {
        return root;
    }

    @Override
    public void refresh() {
        loadHistory();
    }
}
