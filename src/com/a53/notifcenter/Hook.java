package com.a53.notifcenter;

import android.content.Context;
import android.content.SharedPreferences;
import android.service.notification.NotificationListenerService;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import de.robv.android.xposed.*;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class Hook implements IXposedHookLoadPackage {
    static NotificationListenerService listener;
    private Center center;
    private XSharedPreferences prefs;
    private static Hook instance;
    private boolean stockOnly; // failsafe: leave One UI's panel alone until SystemUI restarts
    private ViewGroup shadeRoot;
    private VelocityTracker tracker;
    private Object split; // One UI's separate notification / quick panel helper

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam p) {
        if (!p.packageName.equals("com.android.systemui")) return;
        XposedBridge.log("NotifCenter: loaded in SystemUI");
        instance = this;
        prefs = new XSharedPreferences("com.a53.notifcenter", "settings");
        String base = "com.android.systemui.";

        XC_MethodHook notif = new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam m) {
                listener = (NotificationListenerService) m.thisObject;
                if (center != null) center.post(() -> { if (center.getVisibility() == View.VISIBLE) center.refresh(); });
            }
        };
        for (String n : new String[]{"onListenerConnected", "onNotificationPosted", "onNotificationRemoved"}) {
            try {
                XposedBridge.hookAllMethods(XposedHelpers.findClass(base + "statusbar.NotificationListener", p.classLoader), n, notif);
            } catch (Throwable t) { XposedBridge.log(t); }
        }

        // Follow the finger itself for swipes that start on the status bar.
        try {
            XposedBridge.hookAllMethods(XposedHelpers.findClass(base + "statusbar.phone.PhoneStatusBarView", p.classLoader),
                    "onTouchEvent", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam m) {
                    try { touch((MotionEvent) m.args[0]); } catch (Throwable t) { XposedBridge.log(t); }
                }
            });
        } catch (Throwable t) { XposedBridge.log(t); }

        // Keep the home screen clear under our sheet: zero Samsung's panel blur while it is up.
        XC_MethodHook noBlur = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam m) {
                if (!stockOnly && center != null && center.hidesStock() && m.args.length > 0 && m.args[0] instanceof Float) {
                    m.args[0] = 0f;
                }
            }
        };
        String[][] blurs = {{"blur.SecQpBlurController", "doBlur"}, {"blur.ui.viewbinder.SecPanelWindowBlurBinder", "setFraction"}};
        for (String[] b : blurs) {
            try {
                XposedBridge.hookAllMethods(XposedHelpers.findClass(base + b[0], p.classLoader), b[1], noBlur);
                XposedBridge.log("NotifCenter: blur hook " + b[0]);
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
                if (stockOnly) return true;
                try { update(controller); } catch (Throwable t) {
                    XposedBridge.log(t);
                    useStock("update failed");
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

    static void useStock(String why) {
        Hook h = instance;
        if (h == null || h.stockOnly) return;
        h.stockOnly = true;
        XposedBridge.log("NotifCenter: FAILSAFE, stock panel restored (" + why + ")");
        if (h.center != null) h.center.setVisibility(View.GONE);
        if (h.shadeRoot == null) return;
        for (int i = 0; i < h.shadeRoot.getChildCount(); i++) h.shadeRoot.getChildAt(i).setTransitionAlpha(1f);
    }

    /** Third SystemUI start within two minutes of the first: assume a crash loop and stay out. */
    private void crashGuard(Context c) {
        SharedPreferences s = c.createDeviceProtectedStorageContext().getSharedPreferences("notifcenter_guard", 0);
        long now = System.currentTimeMillis();
        long first = s.getLong("first", 0);
        int count = now - first < 120_000 ? s.getInt("count", 0) + 1 : 1;
        s.edit().putLong("first", count == 1 ? now : first).putInt("count", count).commit();
        if (count >= 3) useStock("SystemUI restarted " + count + " times in two minutes");
    }

    private void touch(MotionEvent e) {
        if (center == null || stockOnly) return;
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN || tracker == null) {
            if (tracker == null) tracker = VelocityTracker.obtain(); else tracker.clear();
        }
        MotionEvent raw = MotionEvent.obtain(e);
        raw.setLocation(e.getRawX(), e.getRawY());
        tracker.addMovement(raw);
        raw.recycle();
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { center.arm(); return; }
        tracker.computeCurrentVelocity(1000);
        center.finger(e.getRawY(), e.getActionMasked(), tracker.getYVelocity());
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
        // 0 = unlocked shade; lock screen keeps the stock layout
        boolean want = prefs.getBoolean("enabled", true) && barState == 0 && !qsOpen && fraction > 0.001f;

        ViewGroup root = (ViewGroup) panel.getRootView();
        shadeRoot = root;
        if (center == null || (center.getParent() != null && center.getParent() != root)) {
            // created up front so the first swipe can already be followed
            center = new Center(root.getContext(), prefs);
            center.setVisibility(View.GONE);
            crashGuard(root.getContext());
            if (stockOnly) return;
            ViewGroup.LayoutParams lp = new ViewGroup.LayoutParams(-1, -1);
            root.post(() -> { if (center.getParent() == null) root.addView(center, lp); });
            return;
        }
        if (center.getParent() == null) return;
        center.setWanted(want);

        // hide every stock layer (not just the panel view) so nothing shows through
        float alpha = center.hidesStock() ? 0f : 1f;
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            if (child != center && !child.getClass().getSimpleName().contains("Scrim")) child.setTransitionAlpha(alpha);
        }
    }
}
