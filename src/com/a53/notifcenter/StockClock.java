package com.a53.notifcenter;

import android.graphics.*;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextClock;
import de.robv.android.xposed.XposedBridge;
import java.util.regex.Pattern;

/** A snapshot of the user's own lock screen clock, taken from SystemUI's view tree. */
final class StockClock {
    private static final Pattern YES = Pattern.compile("(?i)clock");
    private static final Pattern NO = Pattern.compile("(?i)status|header|qs|quick|notification|aod|shelf");
    private View best;

    /** Returns null if no clock is found or it renders blank, so the caller can draw its own. */
    Bitmap snapshot(View root, View skip) {
        best = null;
        find(root, skip);
        if (best == null) return null;
        try {
            refresh(best);
            Bitmap b = Bitmap.createBitmap(best.getWidth(), best.getHeight(), Bitmap.Config.ARGB_8888);
            best.draw(new Canvas(b));
            Bitmap probe = Bitmap.createScaledBitmap(b, 40, 40, true);
            for (int x = 0; x < 40; x++)
                for (int y = 0; y < 40; y++)
                    if (Color.alpha(probe.getPixel(x, y)) > 40) return b;
            XposedBridge.log("NotifCenter: stock clock rendered blank: " + name(best));
        } catch (Throwable t) { XposedBridge.log(t); }
        return null;
    }

    private void find(View v, View skip) {
        if (v == skip) return;
        String n = name(v);
        float density = v.getResources().getDisplayMetrics().density;
        if (YES.matcher(n).find() && !NO.matcher(n).find()
                && v.getWidth() > v.getResources().getDisplayMetrics().widthPixels / 4
                && v.getHeight() > 48 * density && v.getHeight() < v.getResources().getDisplayMetrics().heightPixels * 0.6f) {
            XposedBridge.log("NotifCenter: clock candidate " + n + " " + v.getWidth() + "x" + v.getHeight());
            if (best == null || v.getWidth() * v.getHeight() > best.getWidth() * best.getHeight()) best = v;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) find(g.getChildAt(i), skip);
        }
    }

    private static String name(View v) {
        String id = "";
        try { if (v.getId() != View.NO_ID) id = v.getResources().getResourceEntryName(v.getId()); } catch (Exception ignored) {}
        return v.getClass().getSimpleName() + "#" + id;
    }

    private static void refresh(View v) {
        if (v instanceof TextClock) {
            try { TextClock.class.getMethod("refreshTime").invoke(v); } catch (Exception ignored) {}
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) refresh(g.getChildAt(i));
        }
    }
}
