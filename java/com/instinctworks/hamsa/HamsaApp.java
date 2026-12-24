package com.instinctworks.hamsa;

import android.app.Application;
import android.content.Context;
import android.content.res.Configuration;

import java.util.Locale;

/** Keeps the whole app in Egyptian Arabic, right to left, whatever the phone's language is. */
public class HamsaApp extends Application {

    @Override
    protected void attachBaseContext(Context base) {
        Locale ar = new Locale("ar", "EG");
        Locale.setDefault(ar);
        Configuration c = new Configuration(base.getResources().getConfiguration());
        c.setLocale(ar);
        c.setLayoutDirection(ar);
        super.attachBaseContext(base.createConfigurationContext(c));
    }
}
