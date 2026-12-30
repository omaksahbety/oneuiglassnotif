package com.a53.notifcenter;

import android.graphics.*;

/** Liquid glass painter. Refraction maths adapted from Kyant0/AndroidLiquidGlass (Apache-2.0). */
final class Glass {
    private static final String AGSL =
            "uniform shader image; uniform float2 size; uniform float radius; uniform float depth;\n"
          + "uniform float amount; uniform float disp; uniform float sat; uniform float tint;\n"
          + "float sd(float2 p, float2 h, float r) { float2 q = abs(p) - (h - r);\n"
          + "  return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r; }\n"
          + "float2 grad(float2 p, float2 h, float r) { float2 q = abs(p) - (h - r);\n"
          + "  if (q.x >= 0.0 || q.y >= 0.0) return sign(p) * normalize(max(q, 0.0) + 0.0001);\n"
          + "  float gx = step(q.y, q.x); return sign(p) * float2(gx, 1.0 - gx); }\n"
          + "half4 main(float2 c) {\n"
          + "  float2 h = size * 0.5; float2 p = c - h; float r = min(radius, min(h.x, h.y));\n"
          + "  float d = sd(p, h, r); float a = clamp(0.5 - d, 0.0, 1.0);\n"
          + "  if (a <= 0.0) return half4(0.0);\n"
          + "  float t = clamp(1.0 + min(d, 0.0) / max(depth, 1.0), 0.0, 1.0);\n"
          + "  float bend = 1.0 - sqrt(1.0 - t * t);\n"
          + "  float2 n = normalize(grad(p, h, min(r * 1.5, min(h.x, h.y))) + 0.25 * normalize(p + 0.0001));\n"
          + "  float2 o = -n * bend * amount;\n"
          + "  half3 col = half3(image.eval(c + o * (1.0 + disp)).r, image.eval(c + o).g, image.eval(c + o * (1.0 - disp)).b);\n"
          + "  half l = dot(col, half3(0.2126, 0.7152, 0.0722));\n"
          + "  col = clamp(mix(half3(l), col, half(sat)), 0.0, 1.0);\n"
          + "  col = mix(col, half3(1.0), half(tint));\n"
          + "  float rim = smoothstep(-3.0, 0.0, d) * (0.15 + 0.6 * pow(abs(dot(n, normalize(float2(-0.6, -0.8)))), 2.0));\n"
          + "  col = clamp(col + half3(rim), 0.0, 1.0);\n"
          + "  return half4(col * half(a), half(a));\n"
          + "}";

    private final RuntimeShader shader = new RuntimeShader(AGSL);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private BitmapShader source;
    private Bitmap bitmap;

    /** x,y: position of the pane on the page, so the glass shows what is really behind it. */
    void draw(Canvas c, Bitmap back, float scale, float x, float y, float w, float h, Center page) {
        if (back == null || w <= 0 || h <= 0) return;
        if (back != bitmap) {
            bitmap = back;
            source = new BitmapShader(back, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            source.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        }
        matrix.setScale(scale, scale);
        matrix.postTranslate(-x, -y);
        source.setLocalMatrix(matrix);
        shader.setInputShader("image", source);
        shader.setFloatUniform("size", w, h);
        shader.setFloatUniform("radius", page.dp(page.pref("radius")));
        shader.setFloatUniform("depth", page.dp(page.pref("depth")));
        shader.setFloatUniform("amount", page.dp(page.pref("strength")));
        shader.setFloatUniform("disp", page.pref("dispersion") / 100f);
        shader.setFloatUniform("sat", page.pref("saturation") / 100f);
        shader.setFloatUniform("tint", page.pref("tint") / 100f);
        paint.setShader(shader);
        c.drawRect(0, 0, w, h, paint);
    }
}
