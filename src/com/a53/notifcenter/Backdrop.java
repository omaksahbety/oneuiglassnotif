package com.a53.notifcenter;

import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import de.robv.android.xposed.XposedBridge;

/** The lock wallpaper, sharp for the page and blurred (quarter size) for the glass. */
final class Backdrop {
    static final int SCALE = 4;
    Bitmap sharp, soft;
    private String key = "";

    @SuppressWarnings({"deprecation", "MissingPermission"})
    void load(Context c, int w, int h, int blur) {
        Drawable d = null;
        try {
            WallpaperManager wm = WallpaperManager.getInstance(c);
            String now = wm.getWallpaperId(WallpaperManager.FLAG_LOCK) + "/" + wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM)
                    + "/" + w + "x" + h + "/" + blur;
            if (sharp != null && now.equals(key)) return;
            key = now;
            d = wm.getDrawable(WallpaperManager.FLAG_LOCK);
            if (d == null) d = wm.getDrawable();
        } catch (Throwable t) { XposedBridge.log(t); }

        sharp = Bitmap.createBitmap(w / 2, h / 2, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(sharp);
        if (d != null && d.getIntrinsicWidth() > 0) {
            float s = Math.max(sharp.getWidth() / (float) d.getIntrinsicWidth(), sharp.getHeight() / (float) d.getIntrinsicHeight());
            int dw = Math.round(d.getIntrinsicWidth() * s), dh = Math.round(d.getIntrinsicHeight() * s);
            int x = (sharp.getWidth() - dw) / 2, y = (sharp.getHeight() - dh) / 2;
            d.setBounds(x, y, x + dw, y + dh);
            d.draw(canvas);
        } else {
            Paint p = new Paint();
            p.setShader(new LinearGradient(0, 0, sharp.getWidth(), sharp.getHeight(), 0xff1b2a6b, 0xff2f7f7a, Shader.TileMode.CLAMP));
            canvas.drawPaint(p);
        }
        soft = Bitmap.createScaledBitmap(sharp, w / SCALE, h / SCALE, true).copy(Bitmap.Config.ARGB_8888, true);
        blur(soft, blur * 2 / SCALE);
    }

    private static void blur(Bitmap b, int r) {
        if (r < 1) return;
        int w = b.getWidth(), h = b.getHeight();
        int[] a = new int[w * h], t = new int[w * h];
        b.getPixels(a, 0, w, 0, 0, w, h);
        for (int i = 0; i < 2; i++) {
            pass(a, t, w, h, r, 1, w);
            pass(t, a, h, w, r, w, 1);
        }
        b.setPixels(a, 0, w, 0, 0, w, h);
    }

    private static void pass(int[] in, int[] out, int len, int lines, int r, int step, int lineStep) {
        int div = 2 * r + 1;
        for (int line = 0; line < lines; line++) {
            int base = line * lineStep, red = 0, green = 0, blue = 0;
            for (int i = -r; i <= r; i++) {
                int p = in[base + Math.max(0, Math.min(len - 1, i)) * step];
                red += p >> 16 & 255; green += p >> 8 & 255; blue += p & 255;
            }
            for (int i = 0; i < len; i++) {
                out[base + i * step] = 0xff000000 | red / div << 16 | green / div << 8 | blue / div;
                int add = in[base + Math.min(len - 1, i + r + 1) * step];
                int sub = in[base + Math.max(0, i - r) * step];
                red += (add >> 16 & 255) - (sub >> 16 & 255);
                green += (add >> 8 & 255) - (sub >> 8 & 255);
                blue += (add & 255) - (sub & 255);
            }
        }
    }
}
