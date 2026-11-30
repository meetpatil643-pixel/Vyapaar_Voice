package com.vyapaarvoice.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.UUID;

/**
 * The single form used to create a transaction, both for manual entry and as the editable preview of a
 * voice entry. Each form instance has its own unique ref, so the same form can never save twice.
 */
public final class TxnEditor {

    public interface Callback {
        void onSaved();
    }

    private TxnEditor() {}

    /**
     * @param typeChoices  which types the user may choose from (e.g. TxnType.ALL)
     * @param type         preselected type, or null when it is not known: then a "Choose type" placeholder is
     *                     selected and the user must pick one before saving (nothing is defaulted)
     * @param fixedPartyId if >= 0 the party is fixed (opened from a customer/supplier screen), otherwise -1
     * @param source       "manual" or "voice"
     * @param info         optional line shown at the top (e.g. what was heard), or null
     * @param confirm      ask "Save this?" before writing (always true for voice)
     */
    public static void show(final Activity a, final String[] typeChoices, String type, final long fixedPartyId,
                            String partyName, long amountPaise, String note, final String source, String info,
                            final boolean confirm, final Callback cb) {
        final Db db = Db.get(a);
        final String[] types;
        if (type == null) {
            types = new String[typeChoices.length + 1];
            types[0] = ""; // placeholder entry: "Choose type"
            System.arraycopy(typeChoices, 0, types, 1, typeChoices.length);
        } else {
            types = typeChoices;
        }
        final String ref = UUID.randomUUID().toString();
        final boolean[] saved = {false};

        View v = a.getLayoutInflater().inflate(R.layout.dialog_txn, null);
        final Spinner typeSp = v.findViewById(R.id.txn_type);
        final TextView partyLabel = v.findViewById(R.id.txn_party_label);
        final AutoCompleteTextView party = v.findViewById(R.id.txn_party);
        final EditText amount = v.findViewById(R.id.txn_amount_input);
        final EditText noteEt = v.findViewById(R.id.txn_note_input);
        final TextView err = v.findViewById(R.id.txn_error);
        TextView infoTv = v.findViewById(R.id.txn_voice_note);

        if (info != null && !info.isEmpty()) {
            infoTv.setText(info);
            infoTv.setVisibility(View.VISIBLE);
        }

        String[] labels = new String[types.length];
        int selected = 0;
        for (int i = 0; i < types.length; i++) {
            labels[i] = types[i].isEmpty() ? "Choose type" : TxnType.label(types[i]);
            if (types[i].equals(type)) selected = i;
        }
        ArrayAdapter<String> typeAdapter = new ArrayAdapter<>(a, android.R.layout.simple_spinner_item, labels);
        typeAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        typeSp.setAdapter(typeAdapter);
        typeSp.setSelection(selected);

        party.setText(partyName == null ? "" : partyName);
        amount.setText(Fmt.paiseToInput(amountPaise));
        noteEt.setText(note == null ? "" : note);
        if (fixedPartyId >= 0) party.setEnabled(false);

        typeSp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                String t = types[position];
                boolean cust = TxnType.needsCustomer(t);
                boolean supp = TxnType.needsSupplier(t);
                int vis = (cust || supp) ? View.VISIBLE : View.GONE;
                partyLabel.setVisibility(vis);
                party.setVisibility(vis);
                partyLabel.setText(supp ? "Supplier" : "Customer");
                if (fixedPartyId < 0 && (cust || supp)) {
                    party.setAdapter(new ArrayAdapter<>(a, android.R.layout.simple_dropdown_item_1line,
                            db.partyNames(supp)));
                }
                err.setVisibility(View.GONE);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        final AlertDialog dialog = new AlertDialog.Builder(a)
                .setTitle("voice".equals(source) ? "Check voice entry" : "New transaction")
                .setView(v)
                .setPositiveButton(R.string.save, null)
                .setNegativeButton(R.string.cancel, null)
                .create();

        dialog.setOnShowListener(di -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(btn -> {
            final String t = types[typeSp.getSelectedItemPosition()];
            final long paise = Fmt.parseRupees(amount.getText().toString());
            final boolean cust = TxnType.needsCustomer(t);
            final boolean supp = TxnType.needsSupplier(t);
            final String pn = party.getText().toString().trim();
            final String nt = noteEt.getText().toString().trim();
            if (t.isEmpty()) {
                err.setText("Choose the transaction type.");
                err.setVisibility(View.VISIBLE);
                return;
            }
            if (paise < 0) {
                err.setText("Enter an amount greater than zero.");
                err.setVisibility(View.VISIBLE);
                return;
            }
            if ((cust || supp) && pn.isEmpty()) {
                err.setText(supp ? "Enter the supplier name." : "Enter the customer name.");
                err.setVisibility(View.VISIBLE);
                return;
            }
            final Runnable doSave = () -> {
                if (saved[0]) return;
                saved[0] = true;
                long id = db.addTransaction(ref, t, fixedPartyId, pn, paise, nt, source);
                if (id < 0) {
                    saved[0] = false;
                    Ui.toast(a, "Could not save this transaction.");
                    return;
                }
                dialog.dismiss();
                Ui.toast(a, "Saved: " + TxnType.label(t) + " " + Fmt.money(paise));
                if (cb != null) cb.onSaved();
            };
            if (!confirm) {
                doSave.run();
                return;
            }
            StringBuilder msg = new StringBuilder();
            msg.append(TxnType.label(t)).append(": ").append(Fmt.money(paise));
            if (cust || supp) {
                msg.append('\n').append(supp ? "Supplier: " : "Customer: ").append(pn);
                if (fixedPartyId < 0 && db.findPartyId(supp, pn) < 0) {
                    msg.append(" (new, will be added)");
                }
            }
            if (!nt.isEmpty()) msg.append("\nNote: ").append(nt);
            new AlertDialog.Builder(a)
                    .setTitle("Save this transaction?")
                    .setMessage(msg.toString())
                    .setPositiveButton(R.string.save, (d, w) -> doSave.run())
                    .setNegativeButton("Go back", null)
                    .show();
        }));
        dialog.show();
    }

    /** Convenience for a plain manual entry with all types available. */
    public static void showManual(Activity a, String type, Callback cb) {
        show(a, TxnType.ALL, type, -1, "", 0, "", "manual", null, false, cb);
    }
}
