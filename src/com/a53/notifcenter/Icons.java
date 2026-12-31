package com.a53.notifcenter;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.util.Xml;
import de.robv.android.xposed.XposedBridge;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import org.xmlpull.v1.XmlPullParser;

/** Launcher icon packs (appfilter.xml format), falling back to the app's own icon. */
final class Icons {
    private String pack = "";
    private Resources res;
    private final Map<String, String> byComponent = new HashMap<>();
    private final Map<String, String> byPackage = new HashMap<>();

    void use(Context c, String name) {
        if (name.equals(pack)) return;
        pack = name; res = null;
        byComponent.clear(); byPackage.clear();
        if (name.isEmpty()) return;
        try {
            res = c.getPackageManager().getResourcesForApplication(name);
            int id = res.getIdentifier("appfilter", "xml", name);
            if (id != 0) {
                read(res.getXml(id));
            } else {
                try (InputStream in = res.getAssets().open("appfilter.xml")) {
                    XmlPullParser p = Xml.newPullParser();
                    p.setInput(in, "utf-8");
                    read(p);
                }
            }
        } catch (Exception e) { XposedBridge.log(e); }
    }

    private void read(XmlPullParser p) throws Exception {
        for (int e = p.next(); e != XmlPullParser.END_DOCUMENT; e = p.next()) {
            if (e != XmlPullParser.START_TAG || !"item".equals(p.getName())) continue;
            String comp = p.getAttributeValue(null, "component"), draw = p.getAttributeValue(null, "drawable");
            if (comp == null || draw == null || !comp.startsWith("ComponentInfo{")) continue;
            String flat = comp.substring(14, comp.length() - 1);
            int slash = flat.indexOf('/');
            if (slash < 0) continue;
            byComponent.put(flat, draw);
            byPackage.putIfAbsent(flat.substring(0, slash), draw);
        }
    }

    Drawable get(Context c, String app) {
        PackageManager pm = c.getPackageManager();
        if (res != null) {
            String name = null;
            Intent launch = pm.getLaunchIntentForPackage(app);
            ComponentName cn = launch == null ? null : launch.getComponent();
            if (cn != null) name = byComponent.get(cn.getPackageName() + "/" + cn.getClassName());
            if (name == null) name = byPackage.get(app);
            if (name != null) {
                int id = res.getIdentifier(name, "drawable", pack);
                if (id != 0) return res.getDrawable(id, null);
            }
        }
        try {
            return (Drawable) PackageManager.class.getMethod("semGetApplicationIconForIconTray", String.class, int.class)
                    .invoke(pm, app, 1);
        } catch (Exception ignored) {}
        try { return pm.getApplicationIcon(app); } catch (Exception e) { return null; }
    }
}
