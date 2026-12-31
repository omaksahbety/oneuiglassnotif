package com.a53.notifcenter;

import android.view.Choreographer;

/** Critically damped spring that keeps the finger's release velocity. */
final class Spring implements Choreographer.FrameCallback {
    interface Listener { void value(float v); void end(float v); }
    private final Listener listener;
    private float value, velocity, target, stiffness = 22f;
    private long last;
    private boolean running;

    Spring(Listener l) { listener = l; }

    void start(float from, float to, float startVelocity) { start(from, to, startVelocity, 22f); }

    void start(float from, float to, float startVelocity, float w) {
        stiffness = w;
        value = from; target = to; velocity = startVelocity; last = 0;
        if (!running) { running = true; Choreographer.getInstance().postFrameCallback(this); }
    }

    void stop() {
        running = false;
        Choreographer.getInstance().removeFrameCallback(this);
    }

    @Override
    public void doFrame(long now) {
        if (!running) return;
        float dt = last == 0 ? 1 / 120f : Math.min((now - last) / 1e9f, 1 / 30f);
        last = now;
        final float w = stiffness;
        float x = value - target, temp = (velocity + w * x) * dt, decay = (float) Math.exp(-w * dt);
        velocity = (velocity - w * temp) * decay;
        value = target + (x + temp) * decay;
        if (Math.abs(value - target) < 0.001f && Math.abs(velocity) < 0.02f) {
            running = false;
            listener.value(target);
            listener.end(target);
        } else {
            listener.value(value);
            Choreographer.getInstance().postFrameCallback(this);
        }
    }
}
