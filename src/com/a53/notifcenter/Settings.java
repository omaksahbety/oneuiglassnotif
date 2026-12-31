package com.a53.notifcenter;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.widget.*;
import java.util.*;

public class Settings extends Activity {
    private SharedPreferences prefs;
    private LinearLayout col;

    @Override
    @SuppressWarnings("deprecation")
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(48, 96, 48, 96);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(col);
        setContentView(scroll);
        try {
            prefs = getSharedPreferences("settings", Context.MODE_WORLD_READABLE);
        } catch (SecurityException e) {
            label("Enable this module in LSPosed, restart SystemUI, then reopen.");
            return;
        }
        build();
    }

    private void build() {
        col.removeAllViews();
        toggle("Enabled", "enabled");
        toggle("Clock and date", "clock");
        toggle("Use my lock screen clock", "stockclock");
        toggle("Start stacked", "stack");
        label("Failsafe: long press the \"Notification center\" title to get the One UI panel back until SystemUI restarts.");

        label("Icon pack: " + name(prefs.getString("iconpack", "")));
        button("Choose icon pack", this::choosePack);

        label("Glass presets");
        for (int i = 0; i < Prefs.PRESETS.length; i++) {
            int[] values = Prefs.VALUES[i];
            button(Prefs.PRESETS[i], () -> {
                SharedPreferences.Editor e = prefs.edit();
                for (int k = 0; k < Prefs.KEYS.length; k++) e.putInt(Prefs.KEYS[k], values[k]);
                e.apply();
                build();
            });
        }
        for (int i = 0; i < Prefs.KEYS.length; i++) slider(Prefs.NAMES[i], Prefs.KEYS[i], Prefs.MAX[i]);
        label("Changes apply the next time you open the panel.");
    }

    private String name(String pkg) {
        if (pkg.isEmpty()) return "system icons";
        try {
            return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) { return pkg; }
    }

    private void choosePack() {
        Map<String, String> packs = new LinkedHashMap<>();
        packs.put("", "System icons");
        for (String action : new String[]{"org.adw.launcher.THEMES", "com.novalauncher.THEME"}) {
            for (ResolveInfo r : getPackageManager().queryIntentActivities(new Intent(action), 0)) {
                packs.put(r.activityInfo.packageName, r.loadLabel(getPackageManager()).toString());
            }
        }
        List<String> ids = new ArrayList<>(packs.keySet());
        new AlertDialog.Builder(this)
                .setItems(packs.values().toArray(new String[0]), (d, which) -> {
                    prefs.edit().putString("iconpack", ids.get(which)).apply();
                    build();
                }).show();
    }

    private void button(String s, Runnable r) {
        Button b = new Button(this);
        b.setText(s);
        b.setOnClickListener(v -> r.run());
        col.addView(b);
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

    private void slider(String name, String key, int max) {
        TextView t = new TextView(this);
        int start = prefs.getInt(key, Prefs.def(key));
        t.setText(name + ": " + start);
        t.setPadding(0, 32, 0, 8);
        col.addView(t);
        SeekBar s = new SeekBar(this);
        s.setMax(max);
        s.setProgress(start);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar v, int p, boolean user) {
                t.setText(name + ": " + p);
                prefs.edit().putInt(key, p).apply();
            }
            public void onStartTrackingTouch(SeekBar v) {}
            public void onStopTrackingTouch(SeekBar v) {}
        });
        col.addView(s);
    }
}
