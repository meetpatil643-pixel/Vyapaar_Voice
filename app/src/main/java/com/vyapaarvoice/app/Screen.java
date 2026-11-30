package com.vyapaarvoice.app;

import android.view.View;

/** One screen shown inside the main activity's content area (a bottom-navigation tab or a sub-screen). */
public interface Screen {
    View getView();

    /** Reloads data from the database. Called when the screen is shown and after any change. */
    void refresh();
}
