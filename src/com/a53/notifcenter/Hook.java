package com.a53.notifcenter;

import android.service.notification.NotificationListenerService;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import de.robv.android.xposed.*;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class Hook implements IXposedHookLoadPackage {
    static NotificationListenerService listener;
    private Center center;
    private XSharedPreferences prefs;
    private boolean showing, failed;
    private float lastFraction = -1;
    private Object split; // One UI's separate notification / quick panel helper

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam p) {
        if (!p.packageName.equals("com.android.systemui")) return;
        XposedBridge.log("NotifCenter: loaded in SystemUI");
        prefs = new XSharedPreferences("com.a53.notifcenter", "settings");
        String base = "com.android.systemui.";

        XC_MethodHook notif = new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam m) {
                listener = (NotificationListenerService) m.thisObject;
                if (center != null) center.post(() -> { if (showing) center.refresh(); });
            }
        };
        for (String n : new String[]{"onListenerConnected", "onNotificationPosted", "onNotificationRemoved"}) {
            try {
                XposedBridge.hookAllMethods(XposedHelpers.findClass(base + "statusbar.NotificationListener", p.classLoader), n, notif);
            } catch (Throwable t) { XposedBridge.log(t); }
        }

        try {
            XposedBridge.hookAllConstructors(XposedHelpers.findClass(base + "shade.SecPanelSplitHelper", p.classLoader), new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam m) { split = m.thisObject; }
            });
        } catch (Throwable t) { XposedBridge.log(t); }

        try {
            Class<?> panel = XposedHelpers.findClass(base + "shade.NotificationPanelViewController", p.classLoader);
            // Watch the panel every frame: the expansion methods are small enough to be inlined.
            XposedBridge.hookAllConstructors(panel, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam m) {
                    watch(m.thisObject);
                }
            });
            XposedBridge.log("NotifCenter: panel hooked");
        } catch (Throwable t) { XposedBridge.log(t); }
    }

    private void watch(Object controller) {
        try {
            View panel = (View) XposedHelpers.getObjectField(controller, "mView");
            ViewTreeObserver.OnPreDrawListener frame = () -> {
                try { update(controller); } catch (Throwable t) {
                    if (!failed) { failed = true; XposedBridge.log(t); }
                }
                return true;
            };
            panel.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                public void onViewAttachedToWindow(View v) { v.getViewTreeObserver().addOnPreDrawListener(frame); }
                public void onViewDetachedFromWindow(View v) {}
            });
            if (panel.isAttachedToWindow()) panel.getViewTreeObserver().addOnPreDrawListener(frame);
            XposedBridge.log("NotifCenter: watching panel");
        } catch (Throwable t) { XposedBridge.log(t); }
    }

    private void update(Object controller) {
        View panel = (View) XposedHelpers.getObjectField(controller, "mView");
        float fraction = XposedHelpers.getFloatField(controller, "mExpandedFraction");
        int barState = XposedHelpers.getIntField(controller, "mBarState");
        Object qs = XposedHelpers.getObjectField(controller, "mQsController");
        // With separate panels, getExpanded() is true for both sides, so ask the split helper.
        boolean splitOn = split != null && (Boolean) XposedHelpers.callMethod(split, "isEnabled");
        boolean qsOpen = splitOn ? (Boolean) XposedHelpers.callMethod(split, "isQSState")
                : (Boolean) XposedHelpers.callMethod(qs, "getExpanded");
        if (!showing) prefs.reload();
        // 0 = unlocked shade; lock screen keeps the stock layout
        boolean want = prefs.getBoolean("enabled", true) && barState == 0 && !qsOpen && fraction > 0.01f;

        if (want == showing && fraction == lastFraction) return;
        lastFraction = fraction;
        XposedBridge.log("NotifCenter: show=" + want + " fraction=" + fraction + " bar=" + barState + " qs=" + qsOpen + " split=" + splitOn);

        if (want) {
            ViewGroup root = (ViewGroup) panel.getRootView();
            if (center == null || center.getParent() != root) {
                center = new Center(root.getContext(), prefs);
                root.addView(center, new ViewGroup.LayoutParams(-1, -1));
            }
            if (!showing) { showing = true; center.open(); }
            center.setVisibility(View.VISIBLE);
            center.setAlpha(Math.min(1f, fraction * 1.5f));
            center.setTranslationY((fraction - 1f) * center.dp(80));
            panel.setTransitionAlpha(0f);
        } else {
            showing = false;
            if (center != null) center.setVisibility(View.GONE);
            panel.setTransitionAlpha(1f);
        }
    }
}
