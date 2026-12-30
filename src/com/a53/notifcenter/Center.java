package com.a53.notifcenter;

import android.app.Notification;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.*;
import de.robv.android.xposed.XSharedPreferences;
import de.robv.android.xposed.XposedBridge;
import java.util.*;

class Center extends FrameLayout {
    private final XSharedPreferences prefs;
    private final LinearLayout list;
    private final ScrollView scroll;
    private final TextClock date, time;
    private final Set<String> spread = new HashSet<>();
    private float downX, downY;

    Center(Context c, XSharedPreferences p) {
        super(c);
        prefs = p;
        setClickable(true);
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(48), dp(16), dp(24));

        date = clock(18, "EEE d MMMM", "EEE d MMMM");
        time = clock(96, "h:mm", "HH:mm");
        col.addView(date);
        col.addView(time);

        LinearLayout header = new LinearLayout(c);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(8), dp(12), 0, dp(12));
        TextView title = text("Notification center", 22, true, 1);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView clear = text("\u2715", 16, false, 1);
        clear.setGravity(Gravity.CENTER);
        clear.setBackground(glass(dp(18)));
        clear.setOnClickListener(v -> {
            if (Hook.listener != null) Hook.listener.cancelAllNotifications();
        });
        header.addView(clear, new LinearLayout.LayoutParams(dp(36), dp(36)));
        col.addView(header);

        list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll = new ScrollView(c);
        scroll.addView(list);
        col.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        addView(col, new LayoutParams(-1, -1));
    }

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    void open() {
        spread.clear();
        setBackgroundColor(Color.argb(prefs.getInt("dim", 35) * 255 / 100, 0, 0, 0));
        int v = prefs.getBoolean("clock", true) ? VISIBLE : GONE;
        date.setVisibility(v);
        time.setVisibility(v);
        scroll.scrollTo(0, 0);
        refresh();
    }

    void refresh() {
        list.removeAllViews();
        if (Hook.listener == null) return;
        try {
            StatusBarNotification[] all = Hook.listener.getActiveNotifications();
            if (all == null) return;
            Arrays.sort(all, (a, b) -> Long.compare(b.getPostTime(), a.getPostTime()));
            boolean stack = prefs.getBoolean("stack", true);
            Map<String, List<StatusBarNotification>> groups = new LinkedHashMap<>();
            for (StatusBarNotification n : all) {
                if ((n.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
                if (title(n).length() == 0 && body(n).length() == 0) continue;
                groups.computeIfAbsent(stack ? n.getPackageName() : n.getKey(), k -> new ArrayList<>()).add(n);
            }
            for (Map.Entry<String, List<StatusBarNotification>> g : groups.entrySet()) {
                List<StatusBarNotification> items = g.getValue();
                if (items.size() > 1 && !spread.contains(g.getKey())) {
                    card(items.get(0), g.getKey(), items.size() - 1);
                } else {
                    for (StatusBarNotification n : items) card(n, g.getKey(), 0);
                }
            }
        } catch (Throwable t) { XposedBridge.log(t); }
    }

    private static CharSequence title(StatusBarNotification n) {
        CharSequence s = n.getNotification().extras.getCharSequence(Notification.EXTRA_TITLE);
        return s == null ? "" : s;
    }

    private static CharSequence body(StatusBarNotification n) {
        CharSequence s = n.getNotification().extras.getCharSequence(Notification.EXTRA_TEXT);
        return s == null ? "" : s;
    }

    private void card(StatusBarNotification n, String group, int hidden) {
        LinearLayout card = new LinearLayout(getContext());
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.setBackground(glass(dp(24)));

        ImageView icon = new ImageView(getContext());
        try {
            Drawable d = getContext().getPackageManager().getApplicationIcon(n.getPackageName());
            icon.setImageDrawable(d);
        } catch (Exception e) {
            icon.setImageDrawable(n.getNotification().getSmallIcon().loadDrawable(getContext()));
        }
        card.addView(icon, new LinearLayout.LayoutParams(dp(40), dp(40)));

        LinearLayout texts = new LinearLayout(getContext());
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(dp(12), 0, 0, 0);
        LinearLayout top = new LinearLayout(getContext());
        top.addView(text(title(n), 15, true, 1), new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(text(DateFormat.getTimeFormat(getContext()).format(new Date(n.getPostTime())), 12, false, 1));
        texts.addView(top);
        texts.addView(text(body(n), 14, false, 4));
        if (hidden > 0) texts.addView(text("+" + hidden + " more", 12, true, 1));
        card.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));

        card.setOnClickListener(v -> {
            if (hidden > 0) { spread.add(group); refresh(); return; }
            try {
                if (n.getNotification().contentIntent != null) {
                    n.getNotification().contentIntent.send();
                    collapse();
                }
            } catch (Exception e) { XposedBridge.log(e); }
        });
        card.setOnTouchListener(new OnTouchListener() {
            float x, y;
            boolean swiping;
            @Override public boolean onTouch(View v, MotionEvent e) {
                float dx = e.getRawX() - x;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        x = e.getRawX(); y = e.getRawY(); swiping = false;
                        return false;
                    case MotionEvent.ACTION_MOVE:
                        if (!swiping && Math.abs(dx) > dp(16) && Math.abs(dx) > Math.abs(e.getRawY() - y)) {
                            swiping = true;
                            v.setPressed(false);
                            v.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        if (swiping) v.setTranslationX(dx);
                        return swiping;
                    case MotionEvent.ACTION_UP:
                        if (!swiping) return false;
                        if (Math.abs(dx) > v.getWidth() / 3f && n.isClearable() && Hook.listener != null) {
                            Hook.listener.cancelNotification(n.getKey());
                            v.setVisibility(GONE);
                        } else v.animate().translationX(0);
                        return true;
                    default:
                        v.animate().translationX(0);
                        return false;
                }
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(10);
        list.addView(card, lp);
    }

    // swipe up from the end of the list closes the panel
    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getRawX();
            downY = e.getRawY();
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        boolean atEnd = !scroll.canScrollVertically(1);
        super.dispatchTouchEvent(e);
        if (e.getActionMasked() == MotionEvent.ACTION_UP) {
            float up = downY - e.getRawY();
            if (atEnd && up > dp(120) && up > Math.abs(e.getRawX() - downX)) collapse();
        }
        return true;
    }

    private void collapse() {
        try {
            Object sb = getContext().getSystemService("statusbar");
            sb.getClass().getMethod("collapsePanels").invoke(sb);
        } catch (Exception e) { XposedBridge.log(e); }
    }

    private GradientDrawable glass(int radius) {
        int a = prefs.getInt("card", 22) * 255 / 100;
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Color.argb(Math.min(255, a + 25), 255, 255, 255), Color.argb(a, 255, 255, 255)});
        g.setCornerRadius(radius);
        g.setStroke(Math.max(1, dp(1)), Color.argb(90, 255, 255, 255));
        return g;
    }

    private TextView text(CharSequence s, int sp, boolean bold, int lines) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(Color.WHITE);
        t.setMaxLines(lines);
        t.setEllipsize(TextUtils.TruncateAt.END);
        if (bold) t.setTypeface(null, 1);
        return t;
    }

    private TextClock clock(int sp, String f12, String f24) {
        TextClock t = new TextClock(getContext());
        t.setFormat12Hour(f12);
        t.setFormat24Hour(f24);
        t.setTextSize(sp);
        t.setTextColor(Color.argb(220, 255, 255, 255));
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        return t;
    }
}
