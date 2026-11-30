
package com.vyapaarvoice.app;

import android.app.AlertDialog;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;

public class MoreScreen implements Screen {

    private final MainActivity a;
    private final View root;

    public MoreScreen(MainActivity activity) {
        this.a = activity;

        root = activity.getLayoutInflater()
                .inflate(R.layout.fragment_more, null);

        root.findViewById(R.id.more_suppliers)
                .setOnClickListener(v ->
                        a.openSub("Suppliers",
                                new PartyListScreen(a, true)));

        root.findViewById(R.id.more_reports)
                .setOnClickListener(v ->
                        a.openSub("Reports",
                                new ReportsScreen(a)));

        root.findViewById(R.id.more_language)
                .setOnClickListener(v -> chooseLanguage());

        if (root instanceof LinearLayout) {

            LinearLayout layout = (LinearLayout) root;

            Button purchaseHistory = new Button(a);
            purchaseHistory.setText("Purchase history");
            layout.addView(purchaseHistory);

            purchaseHistory.setOnClickListener(v ->
                    a.openSub("Purchase history",
                            new PurchaseHistoryScreen(a)));

            Button correctionHistory = new Button(a);
            correctionHistory.setText("Correction history");
            layout.addView(correctionHistory);

            correctionHistory.setOnClickListener(v ->
                    a.openSub("Correction history",
                            new CorrectionHistoryScreen(a)));
        }
    }

    private void chooseLanguage() {

        new AlertDialog.Builder(a)
                .setTitle("Voice language")
                .setSingleChoiceItems(
                        VoiceFlow.LANG_NAMES,
                        VoiceFlow.savedLangIndex(a),
                        (d, which) -> {

                            VoiceFlow.saveLangIndex(a, which);
                            d.dismiss();

                            Ui.toast(a,
                                    "Voice language: "
                                            + VoiceFlow.LANG_NAMES[which]);
                        })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    @Override
    public View getView() {
        return root;
    }

    @Override
    public void refresh() {
        // Static content.
    }
}
