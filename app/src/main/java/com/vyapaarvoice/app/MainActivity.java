package com.vyapaarvoice.app;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

/** Hosts the five bottom-navigation tabs. Suppliers and Reports open as sub-screens of "More". */
public class MainActivity extends Activity {
    private static final int HOME = 0, CUSTOMERS = 1, TRANSACTIONS = 2, INVENTORY = 3, MORE = 4;

    private final int[] navIds = {R.id.nav_home, R.id.nav_customers, R.id.nav_transactions, R.id.nav_inventory, R.id.nav_more};
    private final int[] iconIds = {R.id.nav_home_icon, R.id.nav_customers_icon, R.id.nav_transactions_icon,
            R.id.nav_inventory_icon, R.id.nav_more_icon};
    private final int[] labelIds = {R.id.nav_home_label, R.id.nav_customers_label, R.id.nav_transactions_label,
            R.id.nav_inventory_label, R.id.nav_more_label};
    private final String[] titles = {"VyapaarVoice", "Customers", "Transactions", "Inventory", "More"};

    private Screen[] screens;
    private FrameLayout content;
    private TextView title;
    private int tab = HOME;
    private Screen sub;
    private VoiceFlow voice;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        content = findViewById(R.id.content);
        title = findViewById(R.id.screen_title);
        voice = new VoiceFlow(this, this::refreshCurrent);

        screens = new Screen[]{
                new HomeScreen(this),
                new PartyListScreen(this, false),
                new TxnListScreen(this),
                new ProductListScreen(this),
                new MoreScreen(this)
        };
        for (int i = 0; i < navIds.length; i++) {
            final int index = i;
            findViewById(navIds[i]).setOnClickListener(v -> selectTab(index));
        }
        title.setOnClickListener(v -> {
            if (sub != null) closeSub();
        });
        if (savedInstanceState != null) tab = savedInstanceState.getInt("tab", HOME);
        selectTab(tab);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("tab", tab);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshCurrent();
    }

    public void refreshCurrent() {
        Screen s = sub != null ? sub : screens[tab];
        s.refresh();
    }

    public void selectTab(int index) {
        sub = null;
        tab = index;
        show(screens[index], titles[index]);
        for (int i = 0; i < navIds.length; i++) {
            boolean on = i == index;
            int color = getColor(on ? R.color.primary : R.color.nav_inactive);
            ((ImageView) findViewById(iconIds[i])).setImageTintList(ColorStateList.valueOf(color));
            TextView label = findViewById(labelIds[i]);
            label.setTextColor(color);
            label.setTypeface(null, on ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        }
    }

    public void goToTransactions() {
        selectTab(TRANSACTIONS);
    }

    /** Opens a screen under the More tab (Suppliers, Reports). The title acts as a back button. */
    public void openSub(String name, Screen screen) {
        sub = screen;
        show(screen, "‹  " + name);
        title.setContentDescription("Back from " + name);
    }

    private void closeSub() {
        selectTab(MORE);
    }

    private void show(Screen s, String name) {
        title.setText(name);
        title.setContentDescription(null);
        content.removeAllViews();
        content.addView(s.getView());
        s.refresh();
    }

    public void startVoice() {
        voice.start();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == VoiceFlow.REQ_AUDIO) {
            voice.onPermissionResult(grantResults.length > 0
                    && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED);
        }
    }

    @Override
    public void onBackPressed() {
        if (sub != null) {
            closeSub();
        } else if (tab != HOME) {
            selectTab(HOME);
        } else {
            super.onBackPressed();
        }
    }
}
