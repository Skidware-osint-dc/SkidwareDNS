package com.skidwaredns.app.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;

/**
 * Repeating light-gray → black sine-wave wallpaper. One tile, BitmapShader REPEAT.
 */
public final class WavyBackgroundDrawable {

    private static BitmapDrawable cached;

    private WavyBackgroundDrawable() {}

    public static synchronized BitmapDrawable obtain(Context ctx) {
        if (cached != null) return cached;
        int w = 360;
        int h = 220;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);

        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setShader(new LinearGradient(0, 0, 0, h,
                0xFFB8B8B8, 0xFF050505, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, fill);

        Path path = new Path();
        Paint wave = new Paint(Paint.ANTI_ALIAS_FLAG);
        wave.setStyle(Paint.Style.FILL);

        drawWave(c, path, wave, w, h, 28f, 0.0, 0xFFD4D4D4, 0xFF1A1A1A, 18);
        drawWave(c, path, wave, w, h, 46f, 1.1, 0xFF9A9A9A, 0xFF0A0A0A, 70);
        drawWave(c, path, wave, w, h, 34f, 2.4, 0xFF6E6E6E, 0xFF000000, 120);
        drawWave(c, path, wave, w, h, 22f, 0.7, 0xFF3F3F3F, 0xFF000000, 165);

        Paint crest = new Paint(Paint.ANTI_ALIAS_FLAG);
        crest.setStyle(Paint.Style.STROKE);
        crest.setStrokeWidth(1.6f);
        crest.setColor(0x66E8E8E8);
        for (int i = 0; i < 3; i++) {
            path.reset();
            float base = 40 + i * 55;
            path.moveTo(0, base);
            for (int x = 0; x <= w; x += 4) {
                double t = (x / (double) w) * Math.PI * 2.0 + i * 0.9;
                float y = (float) (base + Math.sin(t) * (16 + i * 6));
                path.lineTo(x, y);
            }
            c.drawPath(path, crest);
        }

        BitmapDrawable d = new BitmapDrawable(ctx.getResources(), bmp);
        d.setTileModeXY(Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        d.setDither(true);
        cached = d;
        return d;
    }

    private static void drawWave(Canvas c, Path path, Paint paint, int w, int h,
                                 float amp, double phase, int topColor, int botColor, float baseY) {
        path.reset();
        path.moveTo(0, h);
        path.lineTo(0, baseY);
        for (int x = 0; x <= w; x += 3) {
            double t = (x / (double) w) * Math.PI * 2.0 + phase;
            float y = (float) (baseY + Math.sin(t) * amp + Math.sin(t * 2.0 + 0.4) * (amp * 0.25));
            path.lineTo(x, y);
        }
        path.lineTo(w, h);
        path.close();
        paint.setShader(new LinearGradient(0, baseY - amp, 0, h,
                topColor, botColor, Shader.TileMode.CLAMP));
        c.drawPath(path, paint);
    }
}
