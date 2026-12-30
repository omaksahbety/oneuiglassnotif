package com.a53.notifcenter;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.*;

public class Settings extends Activity {
    private SharedPreferences prefs;
    private LinearLayout col;

    @Override
    @SuppressWarnings("deprecation")
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(48, 96, 48, 48);
        setContentView(col);
        try {
            prefs = getSharedPreferences("settings", Context.MODE_WORLD_READABLE);
        } catch (SecurityException e) {
            label("Enable this module in LSPosed, restart SystemUI, then reopen.");
            return;
        }
        toggle("Enabled", "enabled");
        toggle("Clock and date", "clock");
        toggle("Stack by app", "stack");
        slider("Background dim", "dim", 35);
        slider("Card opacity", "card", 22);
        label("Changes apply the next time you open the panel.");
    }

    private void label(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setPadding(0, 32, 0, 8);
        col.addView(t);
    }

    private void toggle(String name, String key) {
        Switch s = new Switch(this);
        s.setText(name);
        s.setPadding(0, 24, 0, 24);
        s.setChecked(prefs.getBoolean(key, true));
        s.setOnCheckedChangeListener((v, on) -> prefs.edit().putBoolean(key, on).apply());
        col.addView(s);
    }

    private void slider(String name, String key, int def) {
        label(name);
        SeekBar s = new SeekBar(this);
        s.setMax(80);
        s.setProgress(prefs.getInt(key, def));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar v, int p, boolean user) { prefs.edit().putInt(key, p).apply(); }
            public void onStartTrackingTouch(SeekBar v) {}
            public void onStopTrackingTouch(SeekBar v) {}
        });
        col.addView(s);
    }
}
