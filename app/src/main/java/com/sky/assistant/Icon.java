package com.sky.assistant;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** All icons and state animations, drawn in code. */
public class Icon extends View {
    public static final int SPARK = 0, GEAR = 1, PLAY = 2, SQUARE = 3, HOME = 4, CHART = 5,
            DOT = 6, STOP = 7, BARS = 8, DOTS = 9, ARC = 10, CHECK = 11, WARN = 12;
    private int type, color;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    public Icon(Context c, int type, int color) { super(c); this.type = type; this.color = color; }
    public void set(int type, int color) { this.type = type; this.color = color; invalidate(); }

    @Override protected void onDraw(Canvas c) {
        float s = Math.min(getWidth(), getHeight());
        c.translate((getWidth() - s) / 2f, (getHeight() - s) / 2f);
        c.scale(s / 100f, s / 100f);
        p.setColor(color);
        p.setStyle(Paint.Style.FILL);
        float t = (System.currentTimeMillis() % 1200) / 1200f;
        Path path = new Path();
        switch (type) {
            case SPARK:
                path.moveTo(50, 2); path.quadTo(57, 43, 98, 50); path.quadTo(57, 57, 50, 98);
                path.quadTo(43, 57, 2, 50); path.quadTo(43, 43, 50, 2);
                c.drawPath(path, p); break;
            case GEAR:
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(9);
                c.drawCircle(50, 50, 28, p); c.drawCircle(50, 50, 10, p);
                p.setStrokeWidth(14);
                for (int i = 0; i < 8; i++) { c.drawLine(50, 8, 50, 20, p); c.rotate(45, 50, 50); }
                break;
            case PLAY:
                path.moveTo(18, 8); path.lineTo(92, 50); path.lineTo(18, 92); path.close();
                c.drawPath(path, p); break;
            case SQUARE: c.drawRoundRect(12, 12, 88, 88, 10, 10, p); break;
            case HOME:
                path.moveTo(50, 8); path.lineTo(95, 48); path.lineTo(82, 48); path.lineTo(82, 92);
                path.lineTo(60, 92); path.lineTo(60, 64); path.lineTo(40, 64); path.lineTo(40, 92);
                path.lineTo(18, 92); path.lineTo(18, 48); path.lineTo(5, 48); path.close();
                c.drawPath(path, p); break;
            case CHART:
                c.drawRect(10, 45, 28, 90, p); c.drawRect(41, 10, 59, 90, p); c.drawRect(72, 30, 90, 90, p);
                break;
            case DOT: c.drawCircle(50, 50, 40, p); break;
            case STOP:
                c.drawCircle(50, 50, 50, p); p.setColor(Color.WHITE);
                c.drawRoundRect(31, 31, 69, 69, 6, 6, p); break;
            case BARS:
                p.setStrokeWidth(9); p.setStrokeCap(Paint.Cap.ROUND);
                for (int i = 0; i < 5; i++) {
                    float h = 14 + 26 * (float) Math.abs(Math.sin(Math.PI * (t + i * 0.22f)));
                    c.drawLine(14 + i * 18, 50 - h, 14 + i * 18, 50 + h, p);
                }
                break;
            case DOTS:
                for (int i = 0; i < 3; i++) {
                    p.setAlpha(((int) (t * 3) == i) ? 255 : 150);
                    c.drawCircle(16 + i * 34, 50, 12, p);
                }
                break;
            case ARC:
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(12); p.setStrokeCap(Paint.Cap.ROUND);
                c.drawArc(12, 12, 88, 88, 180 + t * 360, 180, false, p); break;
            case CHECK:
                c.drawCircle(50, 50, 48, p);
                p.setColor(Color.WHITE); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(11);
                path.moveTo(28, 51); path.lineTo(44, 67); path.lineTo(73, 36);
                c.drawPath(path, p); break;
            case WARN:
                path.moveTo(50, 4); path.lineTo(98, 90); path.lineTo(2, 90); path.close();
                c.drawPath(path, p);
                p.setColor(Color.WHITE);
                c.drawRoundRect(45, 34, 55, 66, 5, 5, p); c.drawCircle(50, 77, 6, p); break;
        }
        p.setAlpha(255);
        if (type >= BARS && type <= ARC) postInvalidateOnAnimation();
    }
}
