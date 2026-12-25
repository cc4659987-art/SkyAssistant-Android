package com.sky.assistant;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.widget.LinearLayout;
import android.widget.TextView;

final class Ui {
    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static GradientDrawable box(Context c, float radius, int stroke, int... colors) {
        GradientDrawable d = new GradientDrawable();
        d.setOrientation(GradientDrawable.Orientation.LEFT_RIGHT);
        if (colors.length == 1) d.setColor(colors[0]); else d.setColors(colors);
        d.setCornerRadius(dp(c, radius));
        if (stroke != 0) d.setStroke(dp(c, 1), stroke);
        return d;
    }

    static TextView text(Context c, CharSequence s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        return t;
    }

    static LinearLayout.LayoutParams lp(Context c, int w, int h, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                w < 0 ? w : dp(c, w), h < 0 ? h : dp(c, h));
        p.topMargin = dp(c, top);
        return p;
    }
}
