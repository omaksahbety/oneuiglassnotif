package com.a53.notifcenter;

import android.graphics.*;
import android.os.Handler;
import android.os.Looper;
import de.robv.android.xposed.XposedBridge;

/** The bending glass lip of the pull-down sheet: refracts a snapshot taken as the finger lands. */
final class Lip {
    private static final String AGSL =
            "uniform shader image; uniform float2 size; uniform float radius; uniform float depth;\n"
          + "half4 main(float2 c) {\n"
          + "  float2 h = size * 0.5; float2 p = c - h; float2 q = abs(p) - (h - radius);\n"
          + "  float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;\n"
          + "  if (d > 0.0 || d < -depth) return half4(0.0);\n"
          + "  float t = 1.0 + d / depth; float bend = 1.0 - sqrt(1.0 - t * t * 0.98);\n"
          + "  float2 n = (q.x >= 0.0 || q.y >= 0.0) ? sign(p) * normalize(max(q, 0.0) + 0.0001)\n"
          + "      : (q.x > q.y ? float2(sign(p.x), 0.0) : float2(0.0, sign(p.y)));\n"
          + "  float2 o = -n * bend * depth * 0.8;\n"
          + "  half3 col = image.eval(c + o).rgb;\n"
          + "  col += half3(smoothstep(-4.0, 0.0, d) * 0.35);\n"
          + "  float a = smoothstep(0.0, 0.35, t) * smoothstep(size.y - radius * 1.6, size.y - radius * 0.4, c.y);\n"
          + "  return half4(clamp(col, 0.0, 1.0) * half(a), half(a));\n"
          + "}";

    private Bitmap shot;
    private RuntimeShader shader;
    private final Paint paint = new Paint();

    void clear() { shot = null; }

    /** Must be called before anything of the panel is on screen. */
    void capture(int width, int height) {
        shot = null;
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            try {
                Class<?> sc;
                try { sc = Class.forName("android.window.ScreenCaptureInternal"); }
                catch (ClassNotFoundException e) { sc = Class.forName("android.window.ScreenCapture"); }
                Object listener = sc.getMethod("createSyncCaptureListener").invoke(null);
                Object wms = Class.forName("android.view.WindowManagerGlobal").getMethod("getWindowManagerService").invoke(null);
                for (java.lang.reflect.Method m : wms.getClass().getMethods()) {
                    if (m.getName().equals("captureDisplay") && m.getParameterTypes().length == 3) m.invoke(wms, 0, null, listener);
                }
                Object buffer = listener.getClass().getMethod("getBuffer").invoke(listener);
                Bitmap b = (Bitmap) buffer.getClass().getMethod("asBitmap").invoke(buffer);
                if (b != null) {
                    Bitmap small = Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), width / 2, height / 2, true);
                    main.post(() -> shot = small);
                }
            } catch (Throwable t) { XposedBridge.log("NotifCenter: no edge lens: " + t); }
        }).start();
    }

    /** Returns false if there is no snapshot, so the caller can draw a plain highlight. */
    boolean draw(Canvas c, float width, float edge, float radius, float depth) {
        if (shot == null) return false;
        if (shader == null) shader = new RuntimeShader(AGSL);
        BitmapShader s = new BitmapShader(shot, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        Matrix m = new Matrix();
        m.setScale(2, 2);
        m.postTranslate(0, radius);
        s.setLocalMatrix(m);
        shader.setInputShader("image", s);
        shader.setFloatUniform("size", width, edge + radius);
        shader.setFloatUniform("radius", radius);
        shader.setFloatUniform("depth", depth);
        paint.setShader(shader);
        c.save();
        c.translate(0, -radius);
        c.drawRect(0, 0, width, edge + radius, paint);
        c.restore();
        return true;
    }
}
