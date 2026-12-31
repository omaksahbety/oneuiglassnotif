package com.a53.notifcenter;

import android.animation.ValueAnimator;
import android.app.Notification;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import de.robv.android.xposed.XSharedPreferences;
import de.robv.android.xposed.XposedBridge;
import java.util.*;

class Center extends FrameLayout {
    private final XSharedPreferences prefs;
    private final LinearLayout list, col, header;
    private View torchButton, cameraButton;
    private final Path sheet = new Path();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    final Lip lip = new Lip();
    private boolean spreadAll, open;
    private boolean revealed; // notifications rise in once the sheet has fully landed
    private final ScrollView scroll;
    private final TextClock date, time;
    private final Icons icons = new Icons();
    private final StockClock stockClock = new StockClock();
    private final ImageView stock;
    final Backdrop backdrop = new Backdrop();
    boolean busy; // a card gesture is running: do not rebuild the list under it
    private boolean pending;

    // page position: 0 = fully above the screen, 1 = fully open
    private float progress;
    private boolean following, closing, wanted;
    private final Spring spring;

    private float downX, downY, startProgress;
    private boolean dragging;
    private VelocityTracker tracker;

    Center(Context c, XSharedPreferences p) {
        super(c);
        prefs = p;
        setClickable(true);
        setWillNotDraw(false);
        spring = new Spring(new Spring.Listener() {
            public void value(float v) { place(v); }
            public void end(float v) {
                if (v >= 1f) reveal();
                if (v > 0) return;
                lip.clear();
                setVisibility(GONE);
                if (wanted && closing) collapse();
            }
        });

        col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(wp(0.04f), Math.round(screen() * 0.088f), wp(0.04f), 0);
        date = clock(19, "EEE d MMMM", "EEE d MMMM");
        time = clock(92, "h:mm", "HH:mm");
        time.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, wp(0.3f));
        time.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        time.setTextColor(0x99808080);
        col.addView(date);
        col.addView(time);
        stock = new ImageView(c);
        stock.setScaleType(ImageView.ScaleType.FIT_CENTER);
        stock.setAdjustViewBounds(true);
        stock.setMaxHeight(Math.round(screen() * 0.15f)); // big clocks shrink to fit
        col.addView(stock, new LinearLayout.LayoutParams(-1, -2));

        header = new LinearLayout(c);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(wp(0.015f), dp(8), wp(0.008f), dp(8));
        TextView title = sized("Notification Center", 16, false, 1);
        title.setOnLongClickListener(v -> {
            Hook.useStock("long press on the title");
            return true;
        });
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Card clear = new Card(c, this);
        clear.setGravity(Gravity.CENTER);
        clear.addView(text("\u2715", 15, true, 1));
        clear.setOnClickListener(v -> {
            if (Hook.listener != null) Hook.listener.cancelAllNotifications();
        });
        header.addView(clear, new LinearLayout.LayoutParams(wp(0.073f), wp(0.073f)));

        list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, 0, 0, wp(0.3f));
        list.setGravity(Gravity.BOTTOM);
        scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(list);
        scroll.setOnScrollChangeListener((v, a, b, d, e) -> pile());
        list.addOnLayoutChangeListener((v, a, b, d, e, f, g, h, i) -> post(this::pile));
        col.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        addView(col, new LayoutParams(-1, -1));
        torchButton = shortcut("\uD83D\uDD26", v -> torch());
        cameraButton = shortcut("\uD83D\uDCF7", v -> camera());
        addView(torchButton, corner(Gravity.BOTTOM | Gravity.START));
        addView(cameraButton, corner(Gravity.BOTTOM | Gravity.END));
    }

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    int wp(float fraction) { return Math.round(getResources().getDisplayMetrics().widthPixels * fraction); }

    private TextView sized(CharSequence s, float sp, boolean bold, int lines) {
        TextView t = text(s, 14, bold, lines);
        t.setTextSize(sp); // sp: follows the system font and font size
        return t;
    }

    /** Finger just touched the status bar: snapshot the screen for the edge lens. */
    void arm() {
        if (getVisibility() == VISIBLE) return;
        lip.capture(getResources().getDisplayMetrics().widthPixels, (int) screen());
    }

    int pref(String key) { return prefs.getInt(key, Prefs.def(key)); }

    private float screen() { return getResources().getDisplayMetrics().heightPixels; }

    private void place(float p) {
        progress = Math.max(0f, Math.min(1f, p));
        int h = getHeight() > 0 ? getHeight() : (int) screen();
        float edge = (progress - 1f) * h, shown = fade();
        date.setTranslationY(edge * 1.4f);
        time.setTranslationY(edge * 1.4f);
        stock.setTranslationY(edge * 1.4f);
        col.setAlpha(shown);
        torchButton.setTranslationY(edge); // the buttons ride the sheet's edge
        cameraButton.setTranslationY(edge);
        if (progress < 0.9f) { revealed = false; list.setAlpha(0f); }
        invalidate();
    }

    /** 0 while the sheet is mostly clear, 1 once the wallpaper has fully arrived. */
    private float fade() {
        float t = Math.max(0f, Math.min(1f, (progress - 0.82f) / 0.14f));
        return t * t * (3f - 2f * t);
    }

    private void reveal() {
        if (revealed) return;
        revealed = true;
        list.setAlpha(1f);
        rise(170);
    }

    /** Header fades in, then the cards come up from below the screen, one layer after another. */
    private void rise(long delay) {
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            boolean head = child == header;
            child.animate().cancel();
            child.setTranslationY(head ? 0 : screen() * 0.25f);
            child.setAlpha(head ? 0f : 1f);
            child.animate().translationY(0).alpha(child.getTag() instanceof Float ? (Float) child.getTag() : 1f)
                    .setStartDelay(head ? delay : delay + 100 + (i - 1) * 70L).setDuration(head ? 180 : 500)
                    .setInterpolator(new DecelerateInterpolator(2f))
                    .setUpdateListener(a -> child.invalidate())
                    .withEndAction(this::pile);
        }
    }

    @Override
    protected void dispatchDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), edge = progress * h;
        float r = progress >= 0.999f ? 0 : wp(0.09f);
        sheet.rewind();
        sheet.addRoundRect(0, -r, w, edge, r, r, Path.Direction.CW);

        // dim what is still below the sheet
        c.save();
        c.clipOutPath(sheet);
        c.drawColor(Color.argb((int) (90 * progress), 0, 0, 0));
        c.restore();

        c.save();
        c.clipPath(sheet);
        int alpha = (int) (255 * fade());
        if (backdrop.sharp == null) {
            c.drawColor(Color.argb(alpha, 0, 0, 0));
        } else {
            paint.setShader(null);
            paint.setAlpha(alpha);
            c.drawBitmap(backdrop.sharp, null, new RectF(0, 0, w, h), paint);
            c.drawColor(Color.argb(pref("dim") * alpha / 100, 0, 0, 0));
        }
        super.dispatchDraw(c);
        c.restore();

        if (progress < 0.999f && progress > 0f) { // glass lip and home bar at the leading edge
            paint.setAlpha(255);
            c.save();
            c.clipPath(sheet);
            if (fade() > 0f || !lip.draw(c, w, edge, r, wp(0.07f))) {
                paint.setShader(new LinearGradient(0, edge - wp(0.06f), 0, edge, 0x00ffffff, 0x40ffffff, Shader.TileMode.CLAMP));
                c.drawRect(0, edge - wp(0.06f), w, edge, paint);
                paint.setShader(null);
            }
            c.restore();
        }
        paint.setShader(null);
        paint.setColor(0xe6ffffff);
        c.drawRoundRect(w * 0.33f, edge - wp(0.033f), w * 0.67f, edge - wp(0.02f), dp(3), dp(3), paint);
    }

    /** The stock panel opened or closed. */
    void setWanted(boolean want) {
        if (want == wanted) return;
        wanted = want;
        if (want) {
            closing = false;
            if (getVisibility() != VISIBLE || progress <= 0) prepare();
            setVisibility(VISIBLE);
            if (!following) spring.start(progress, 1f, 0, 11f);
        } else {
            following = false;
            if (!closing) { closing = true; spring.start(progress, 0f, 0); }
        }
    }

    /** Finger positions from a swipe that began on the status bar. */
    void finger(float rawY, int action, float velocity) {
        boolean end = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL;
        if (!wanted) { if (end) following = false; return; }
        float p = rawY / screen();
        if (!end) {
            following = true;
            spring.stop();
            place(p);
        } else if (following) {
            following = false;
            float v = velocity / screen();
            boolean open = v > 0.4f || (v > -0.4f && p > 0.3f);
            closing = !open;
            spring.start(progress, open ? 1f : 0f, v, open ? 11f : 22f);
        }
    }

    private void prepare() {
        place(0);
        spreadAll = false;
        busy = pending = false;
        prefs.reload();
        backdrop.load(getContext(), getResources().getDisplayMetrics().widthPixels, (int) screen(), pref("blur"));
        icons.use(getContext(), prefs.getString("iconpack", ""));
        boolean clock = prefs.getBoolean("clock", true);
        Bitmap mine = clock && prefs.getBoolean("stockclock", true) ? stockClock.snapshot(getRootView(), this) : null;
        stock.setImageBitmap(mine);
        stock.setVisibility(mine != null ? VISIBLE : GONE);
        int v = clock && mine == null ? VISIBLE : GONE;
        date.setVisibility(GONE);
        time.setVisibility(v);
        scroll.scrollTo(0, 0);
        refresh();
    }

    /** Cards reaching the bottom of the expanded list tuck under each other instead of scrolling off. */
    private void pile() {
        boolean expanded = spreadAll || !prefs.getBoolean("stack", true);
        float limit = scroll.getScrollY() + scroll.getHeight() - list.getPaddingBottom();
        for (int i = 1; i < list.getChildCount(); i++) {
            View card = list.getChildAt(i);
            if (!expanded || card.getHeight() == 0) continue;
            float over = Math.max(0f, card.getBottom() - limit);
            float depth = over / card.getHeight();
            float tucked = Math.min(depth, 2f);
            card.setPivotX(card.getWidth() / 2f);
            card.setPivotY(card.getHeight());
            card.setTranslationY(-over + tucked * dp(10));
            card.setScaleX(1f - 0.06f * tucked);
            card.setScaleY(1f - 0.06f * tucked);
            card.setAlpha(depth > 3f ? 0f : 1f - 0.22f * tucked);
            card.setZ(-i);
        }
        redrawGlass(list);
    }

    private static void redrawGlass(ViewGroup g) {
        for (int i = 0; i < g.getChildCount(); i++) g.getChildAt(i).invalidate();
    }

    void gestureDone() {
        busy = false;
        if (pending) { pending = false; refresh(); }
    }

    /** Collapse the swiped row so the rest slide up, then clear it. */
    void remove(Card card, Runnable clear) {
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) card.getLayoutParams();
        int height = card.getHeight(), margin = lp.bottomMargin;
        card.setVisibility(INVISIBLE);
        ValueAnimator a = ValueAnimator.ofFloat(1f, 0f);
        a.setDuration(220);
        a.setInterpolator(new DecelerateInterpolator(1.6f));
        a.addUpdateListener(v -> {
            float f = (float) v.getAnimatedValue();
            lp.height = Math.max(1, Math.round(height * f));
            lp.bottomMargin = Math.round(margin * f);
            card.requestLayout();
            redrawGlass(list);
            if (f == 0f) {
                list.removeView(card);
                clear.run();
                gestureDone();
            }
        });
        a.start();
    }

    void refresh() {
        if (busy) { pending = true; return; }
        list.removeAllViews();
        list.addView(header);
        if (Hook.listener == null) return;
        try {
            StatusBarNotification[] all = Hook.listener.getActiveNotifications();
            if (all == null) return;
            Arrays.sort(all, (a, b) -> Long.compare(b.getPostTime(), a.getPostTime()));
            boolean stack = prefs.getBoolean("stack", true);
            List<StatusBarNotification> items = new ArrayList<>();
            for (StatusBarNotification n : all) {
                if ((n.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
                if (extra(n, Notification.EXTRA_TITLE).length() == 0 && extra(n, Notification.EXTRA_TEXT).length() == 0) continue;
                items.add(n);
            }
            if (items.size() > 1 && stack && !spreadAll) {
                card(items.get(0), items.size() - 1);
            } else {
                for (StatusBarNotification n : items) card(n, 0);
            }
        } catch (Throwable t) {
            XposedBridge.log(t);
            post(() -> Hook.useStock("drawing the list failed"));
        }
    }

    private static CharSequence extra(StatusBarNotification n, String key) {
        CharSequence s = n.getNotification().extras.getCharSequence(key);
        return s == null ? "" : s;
    }

    private void card(StatusBarNotification n, int hidden) {
        Context c = getContext();
        Card card = new Card(c, this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setMinimumHeight(wp(0.17f));
        card.setPadding(wp(0.055f), wp(0.025f), wp(0.03f), wp(0.025f));

        Drawable app = icons.get(c, n.getPackageName());
        Icon large = n.getNotification().getLargeIcon();
        Drawable avatar = large == null ? null : large.loadDrawable(c);
        ImageView pic = new ImageView(c);
        pic.setImageDrawable(avatar != null ? avatar : app);
        FrameLayout icon = new FrameLayout(c);
        icon.addView(pic, new LayoutParams(wp(0.085f), wp(0.085f)));
        if (avatar != null) {
            pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
            pic.setClipToOutline(true);
            pic.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline o) { o.setOval(0, 0, v.getWidth(), v.getHeight()); }
            });
            ImageView badge = new ImageView(c);
            badge.setImageDrawable(app);
            icon.addView(badge, new LayoutParams(wp(0.042f), wp(0.042f), Gravity.BOTTOM | Gravity.END));
        }
        card.addView(icon, new LinearLayout.LayoutParams(wp(0.09f), wp(0.09f)));

        LinearLayout texts = new LinearLayout(c);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(wp(0.045f), 0, wp(0.02f), 0);
        String label = n.getPackageName();
        try {
            label = c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(label, 0)).toString();
        } catch (Exception ignored) {}
        CharSequence when = android.text.format.DateFormat.getTimeFormat(c).format(new Date(n.getPostTime()));
        TextView source = sized(label + "  " + when, 11, false, 1);
        source.setVisibility(GONE);
        texts.addView(source);
        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.BOTTOM);
        TextView title = sized(extra(n, Notification.EXTRA_TITLE), 14, false, 1);
        title.setMaxWidth(wp(0.46f));
        top.addView(title);
        TextView time = sized(when, 11, false, 1);
        time.setPadding(wp(0.02f), 0, 0, 0);
        top.addView(time);
        texts.addView(top);
        TextView body = sized(extra(n, Notification.EXTRA_TEXT), 13, false, 2);
        texts.addView(body);
        card.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));

        TextView chevron = sized("\u2304", 12, true, 1);
        chevron.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable dot = new android.graphics.drawable.GradientDrawable();
        dot.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        dot.setColor(0x22ffffff);
        chevron.setBackground(dot);
        chevron.setOnClickListener(v -> {
            boolean expand = source.getVisibility() == GONE;
            android.transition.TransitionManager.beginDelayedTransition(list);
            source.setVisibility(expand ? VISIBLE : GONE);
            time.setVisibility(expand ? GONE : VISIBLE);
            body.setMaxLines(expand ? 8 : 2);
            chevron.setText(expand ? "\u2303" : "\u2304");
        });
        card.addView(chevron, new LinearLayout.LayoutParams(wp(0.053f), wp(0.053f)));

        card.setOnClickListener(v -> {
            if (hidden > 0) { spreadAll = true; refresh(); rise(0); return; }
            try {
                if (n.getNotification().contentIntent != null) {
                    n.getNotification().contentIntent.send();
                    collapse();
                }
            } catch (Exception e) { XposedBridge.log(e); }
        });
        if (n.isClearable()) card.dismiss = () -> {
            if (Hook.listener != null) Hook.listener.cancelNotification(n.getKey());
        };
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = hidden > 0 ? 0 : dp(8);
        list.addView(card, lp);
        for (int i = 1; i <= Math.min(2, hidden); i++) {
            Card under = new Card(c, this);
            under.setClickable(false);
            float alpha = i == 1 ? 0.75f : 0.5f;
            under.setTag(alpha);
            under.setAlpha(alpha);
            LinearLayout.LayoutParams peek = new LinearLayout.LayoutParams(-1, wp(0.05f));
            peek.setMargins(wp(0.035f) * i, -wp(0.025f), wp(0.035f) * i, 0);
            under.setZ(-i);
            list.addView(under, peek);
        }
    }

    // swipe up from the bottom edge, or past the end of the list, to leave
    private boolean exitGesture(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getRawX(); downY = e.getRawY(); dragging = false;
            startProgress = progress;
            if (tracker == null) tracker = VelocityTracker.obtain(); else tracker.clear();
        }
        MotionEvent raw = MotionEvent.obtain(e);
        raw.setLocation(e.getRawX(), e.getRawY());
        tracker.addMovement(raw);
        raw.recycle();
        if (!dragging && !busy && e.getActionMasked() == MotionEvent.ACTION_MOVE) {
            float up = downY - e.getRawY();
            boolean allowed = downY > screen() - dp(170) || !scroll.canScrollVertically(1);
            if (allowed && up > dp(10) && up > Math.abs(e.getRawX() - downX)) {
                dragging = true;
                downY = e.getRawY();
                spring.stop();
            }
        }
        return dragging;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        return exitGesture(e);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action != MotionEvent.ACTION_DOWN) exitGesture(e);
        if (!dragging) return true;
        place(startProgress + (e.getRawY() - downY) / screen());
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            dragging = false;
            tracker.computeCurrentVelocity(1000);
            float v = tracker.getYVelocity() / screen();
            closing = action == MotionEvent.ACTION_UP && (v < -0.45f || (v < 0.45f && progress < 0.7f));
            spring.start(progress, closing ? 0f : 1f, v, closing ? 22f : 13f);
        }
        return true;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) getParent().requestDisallowInterceptTouchEvent(true);
        return super.dispatchTouchEvent(e);
    }

    private Card shortcut(String glyph, View.OnClickListener click) {
        Card b = new Card(getContext(), this);
        b.setGravity(Gravity.CENTER);
        b.addView(text(glyph, 20, false, 1));
        b.setOnClickListener(click);
        return b;
    }

    private LayoutParams corner(int gravity) {
        LayoutParams lp = new LayoutParams(wp(0.12f), wp(0.12f), gravity);
        lp.setMargins(wp(0.115f), 0, wp(0.115f), wp(0.108f));
        return lp;
    }

    private boolean torchOn;

    private void torch() {
        try {
            android.hardware.camera2.CameraManager m = getContext().getSystemService(android.hardware.camera2.CameraManager.class);
            m.setTorchMode(m.getCameraIdList()[0], !torchOn);
            torchOn = !torchOn;
        } catch (Exception e) { XposedBridge.log(e); }
    }

    private void camera() {
        try {
            getContext().startActivity(new android.content.Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            collapse();
        } catch (Exception e) { XposedBridge.log(e); }
    }

    boolean hidesStock() { return wanted || getVisibility() == VISIBLE; }

    private void collapse() {
        try {
            Object sb = getContext().getSystemService("statusbar");
            sb.getClass().getMethod("collapsePanels").invoke(sb);
        } catch (Exception e) { XposedBridge.log(e); }
    }

    private TextView text(CharSequence s, int sp, boolean bold, int lines) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(Color.WHITE);
        t.setShadowLayer(6, 0, 1, 0x66000000);
        t.setMaxLines(lines);
        t.setEllipsize(TextUtils.TruncateAt.END);
        if (bold) t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    private TextClock clock(int sp, String f12, String f24) {
        TextClock t = new TextClock(getContext());
        t.setFormat12Hour(f12);
        t.setFormat24Hour(f24);
        t.setTextSize(sp);
        t.setTextColor(Color.argb(225, 255, 255, 255));
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        return t;
    }
}
