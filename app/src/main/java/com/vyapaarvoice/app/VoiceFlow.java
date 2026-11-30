package com.vyapaarvoice.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;

/**
 * Voice bookkeeping workflow:
 * mic tap -> permission -> recognise -> transcript (editable) -> parse -> editable preview ->
 * confirmation -> save -> refresh. Nothing is saved without the user confirming. If recognition is
 * unavailable or fails, the user can type the sentence or enter the transaction manually.
 */
public final class VoiceFlow {
    public static final int REQ_AUDIO = 4107;

    private static final String PREFS = "vyapaarvoice_prefs";
    private static final String KEY_LANG = "voice_lang";

    public static final String[] LANG_NAMES = {"Hindi", "English (India)", "Gujarati", "Marathi"};
    public static final String[] LANG_TAGS = {"hi-IN", "en-IN", "gu-IN", "mr-IN"};

    private final Activity activity;
    private final Runnable onSaved;

    private SpeechRecognizer recognizer;
    private AlertDialog dialog;
    private TextView status;
    private EditText transcript;
    private Button listenBtn;
    private Spinner langSp;
    private boolean listening = false;

    public VoiceFlow(Activity activity, Runnable onSaved) {
        this.activity = activity;
        this.onSaved = onSaved;
    }

    public static int savedLangIndex(Context c) {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int i = sp.getInt(KEY_LANG, 0);
        return i >= 0 && i < LANG_TAGS.length ? i : 0;
    }

    public static void saveLangIndex(Context c, int i) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_LANG, i).apply();
    }

    /** Entry point for the microphone button. */
    public void start() {
        if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            showDialog(true);
        } else {
            activity.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
        }
    }

    /** Forwarded from Activity.onRequestPermissionsResult. */
    public void onPermissionResult(boolean granted) {
        if (granted) {
            showDialog(true);
        } else {
            // Without the microphone the user can still type the sentence or use manual entry.
            showDialog(false);
            setStatus("Microphone permission was not granted. You can type what you want to record, or enter it manually.");
        }
    }

    private void showDialog(boolean micAllowed) {
        View v = activity.getLayoutInflater().inflate(R.layout.dialog_voice, null);
        status = v.findViewById(R.id.voice_status);
        transcript = v.findViewById(R.id.voice_transcript);
        listenBtn = v.findViewById(R.id.voice_listen);
        langSp = v.findViewById(R.id.voice_lang);

        ArrayAdapter<String> ad = new ArrayAdapter<>(activity, android.R.layout.simple_spinner_item, LANG_NAMES);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        langSp.setAdapter(ad);
        langSp.setSelection(savedLangIndex(activity));
        langSp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            boolean first = true;

            @Override
            public void onItemSelected(AdapterView<?> p, View view, int pos, long id) {
                saveLangIndex(activity, pos);
                if (first) {
                    first = false;
                    return;
                }
                if (listening) stopListening();
            }

            @Override
            public void onNothingSelected(AdapterView<?> p) {
            }
        });

        dialog = new AlertDialog.Builder(activity)
                .setTitle("Record by voice")
                .setView(v)
                .setPositiveButton("Continue", null)
                .setNeutralButton("Enter manually", null)
                .setNegativeButton(R.string.cancel, null)
                .create();
        dialog.setOnDismissListener(d -> destroyRecognizer());
        dialog.setOnShowListener(di -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b -> onContinue());
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(b -> {
                dialog.dismiss();
                TxnEditor.showManual(activity, TxnType.CASH_SALE, this::saved);
            });
        });
        dialog.show();

        listenBtn.setOnClickListener(b -> {
            if (listening) stopListening();
            else startListening();
        });

        if (!micAllowed) {
            listenBtn.setEnabled(false);
        } else if (!SpeechRecognizer.isRecognitionAvailable(activity)) {
            listenBtn.setEnabled(false);
            setStatus("Speech recognition is not available on this device. Type what you want to record, or enter it manually.");
        } else {
            startListening();
        }
    }

    private void setStatus(String s) {
        if (status != null) status.setText(s);
    }

    private void startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(activity)) return;
        destroyRecognizer();
        recognizer = SpeechRecognizer.createSpeechRecognizer(activity);
        recognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle params) { setStatus("Listening... speak now."); }
            @Override public void onBeginningOfSpeech() { setStatus("Listening..."); }
            @Override public void onRmsChanged(float rmsdB) { }
            @Override public void onBufferReceived(byte[] buffer) { }
            @Override public void onEndOfSpeech() { setStatus("Processing..."); }

            @Override
            public void onError(int error) {
                setListening(false);
                setStatus(errorText(error));
            }

            @Override
            public void onResults(Bundle results) {
                setListening(false);
                ArrayList<String> list = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (list == null || list.isEmpty()) {
                    setStatus("Nothing was recognised. Tap \"Listen again\" or type it.");
                    return;
                }
                transcript.setText(list.get(0));
                transcript.setSelection(transcript.getText().length());
                setStatus("Check the text below. Edit it if needed, then tap Continue.");
            }

            @Override
            public void onPartialResults(Bundle partial) {
                ArrayList<String> list = partial.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (list != null && !list.isEmpty()) transcript.setText(list.get(0));
            }

            @Override public void onEvent(int eventType, Bundle params) { }
        });
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        String tag = LANG_TAGS[langSp.getSelectedItemPosition()];
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag);
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        setListening(true);
        setStatus("Starting...");
        recognizer.startListening(i);
    }

    private void stopListening() {
        if (recognizer != null) recognizer.cancel();
        setListening(false);
        setStatus("Stopped. Tap \"Listen again\" or type it.");
    }

    private void setListening(boolean on) {
        listening = on;
        if (listenBtn != null) listenBtn.setText(on ? "Stop" : activity.getString(R.string.listen_again));
    }

    private void destroyRecognizer() {
        if (recognizer != null) {
            recognizer.destroy();
            recognizer = null;
        }
        listening = false;
    }

    private static String errorText(int error) {
        switch (error) {
            case SpeechRecognizer.ERROR_NO_MATCH:
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                return "Could not hear anything clearly. Tap \"Listen again\", type it, or enter it manually.";
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                return "Speech recognition needs a network connection for this language on this device. Type it or enter it manually.";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                return "Microphone permission is missing.";
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                return "The recogniser is busy. Wait a moment and tap \"Listen again\".";
            case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED:
            case SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE:
                return "This language is not available for speech recognition on this device. Try another language or type it.";
            default:
                return "Speech recognition failed (code " + error + "). Tap \"Listen again\", type it, or enter it manually.";
        }
    }

    private void onContinue() {
        final String text = transcript.getText().toString().trim();
        if (text.isEmpty()) {
            setStatus("Nothing to record yet. Speak, type a sentence, or use \"Enter manually\".");
            return;
        }
        Db db = Db.get(activity);
        java.util.List<VoiceParser.ProductRef> products = new ArrayList<>();
        for (Db.Product p : db.listProducts("")) {
            products.add(new VoiceParser.ProductRef(p.name, p.unit, p.sellPrice));
        }
        VoiceParser.Result r = VoiceParser.parse(text, db.partyNames(false), db.partyNames(true), products);
        dialog.dismiss();

// If the parser detected multiple items, route to the multi-item
// sale workflow rather than silently creating a single-item transaction.
        boolean multipleItemsDetected = false;

        for (String issue : r.issues) {
            if (issue.contains("More than one item was heard")) {
                multipleItemsDetected = true;
                break;
            }
        }

        if (multipleItemsDetected && (TxnType.CASH_SALE.equals(r.type)
                || TxnType.CREDIT_SALE.equals(r.type))) {

            MultiSaleDialog.show(activity, this::saved, text);
            return;
        }

// Standard single-transaction voice workflow.
        StringBuilder info = new StringBuilder("Heard: \"").append(text).append("\"");

        if (r.amountFromUnitPrice) {
            info.append("\nAmount = quantity x the sell price saved in your inventory. Check it.");
        }


        // Only what was actually understood is pre-filled. An unknown type stays unselected (null) and a
        // missing amount stays empty; the user is told what is missing and must fill it in before saving.
        StringBuilder voiceInfo = new StringBuilder("Heard: \"").append(text).append("\"");
        if (r.amountFromUnitPrice) {
            voiceInfo.append("\nAmount = quantity x the sell price saved in your inventory. Check it.");
        }
        if (r.issues.isEmpty()) {
            voiceInfo.append("\nPlease check the details below before saving.");
        } else {
            for (String issue : r.issues) voiceInfo.append("\n- ").append(issue);
        }
        TxnEditor.show(activity, TxnType.ALL, r.type, -1, r.name, r.amountFound ? r.amountPaise : 0,
                r.note, "voice", voiceInfo.toString(), true, this::saved);
    }

    private void saved() {
        if (onSaved != null) onSaved.run();
    }
}
