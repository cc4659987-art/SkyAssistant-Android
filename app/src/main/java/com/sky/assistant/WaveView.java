package com.sky.assistant;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** The blue-purple wave on the main screen. */
public class WaveView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    public WaveView(Context c) { super(c); p.setStyle(Paint.Style.STROKE); }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        p.setShader(new LinearGradient(0, 0, w, 0,
                new int[]{0xFF0A6CFF, 0xFF19B8FF, 0xFF7B2CFF}, null, Shader.TileMode.CLAMP));
        p.setStrokeWidth(2);
        for (int i = 0; i < 24; i++) {
            float o = i * h * 0.012f;
            Path path = new Path();
            path.moveTo(0, h * 0.65f - o);
            path.cubicTo(w * 0.3f, -h * 0.05f + o * 2, w * 0.55f, h * 1.05f - o, w, h * 0.3f + o);
            p.setAlpha(150 - i * 5);
            c.drawPath(path, p);
        }
    }
}
