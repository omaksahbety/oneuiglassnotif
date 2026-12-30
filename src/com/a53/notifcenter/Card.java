package com.a53.notifcenter;

import android.content.Context;
import android.graphics.Canvas;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.widget.LinearLayout;

/** A glass notification row that can be flung away sideways. */
class Card extends LinearLayout {
    private final Center page;
    private final Glass glass = new Glass();
    private VelocityTracker tracker;
    private float x, y;
    private boolean swiping;
    Runnable dismiss; // null when the notification cannot be cleared

    Card(Context c, Center page) {
        super(c);
        this.page = page;
        setWillNotDraw(false);
        setClickable(true);
    }

    @Override
    protected void onDraw(Canvas c) {
        float px = 0, py = 0;
        android.view.View v = this;
        while (v != page && v.getParent() instanceof android.view.View) {
            android.view.View parent = (android.view.View) v.getParent();
            px += v.getLeft() + v.getTranslationX() - parent.getScrollX();
            py += v.getTop() + v.getTranslationY() - parent.getScrollY();
            v = parent;
        }
        glass.draw(c, page.backdrop.soft, Backdrop.SCALE, px, py, getWidth(), getHeight(), page);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        track(e);
        return swiping;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        track(e);
        int action = e.getActionMasked();
        if (!swiping) return super.onTouchEvent(e);
        float dx = e.getRawX() - x;
        if (action == MotionEvent.ACTION_MOVE) {
            move(dismiss == null ? dx * 0.25f : dx);
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            tracker.computeCurrentVelocity(1000);
            float v = tracker.getXVelocity();
            boolean fling = Math.abs(v) > page.dp(600) && Math.signum(v) == Math.signum(dx);
            boolean gone = action == MotionEvent.ACTION_UP && dismiss != null && (fling || Math.abs(dx) > getWidth() * 0.45f);
            settle(gone ? Math.signum(dx) * page.getWidth() : 0, v, gone);
            swiping = false;
        }
        return true;
    }

    private void track(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            x = e.getRawX(); y = e.getRawY(); swiping = false;
            if (tracker == null) tracker = VelocityTracker.obtain(); else tracker.clear();
        }
        if (tracker == null) return;
        // velocity in screen coordinates: the view moves under the finger
        MotionEvent raw = MotionEvent.obtain(e);
        raw.setLocation(e.getRawX(), e.getRawY());
        tracker.addMovement(raw);
        raw.recycle();
        float dx = Math.abs(e.getRawX() - x);
        if (!swiping && e.getActionMasked() == MotionEvent.ACTION_MOVE && dx > page.dp(10) && dx > Math.abs(e.getRawY() - y) * 1.3f) {
            swiping = true;
            page.busy = true;
            setPressed(false);
            cancelLongPress();
            getParent().requestDisallowInterceptTouchEvent(true);
        }
    }

    private void move(float tx) {
        setTranslationX(tx);
        setAlpha(1f - Math.min(0.7f, Math.abs(tx) / page.getWidth()));
        invalidate();
    }

    private void settle(float target, float velocity, boolean gone) {
        float width = page.getWidth();
        new Spring(new Spring.Listener() {
            public void value(float v) { move(v * width); }
            public void end(float v) {
                if (gone) page.remove(Card.this, dismiss); else page.gestureDone();
            }
        }).start(getTranslationX() / width, target / width, velocity / width);
    }
}
