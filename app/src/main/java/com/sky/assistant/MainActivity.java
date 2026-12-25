package com.sky.assistant;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

public class MainActivity extends Activity {
    private static final int WHITE = 0xFFFFFFFF, CYAN = 0xFF22CCFF, GREY = 0xFFAAB0DD;
    private FrameLayout content;
    private LinearLayout nav;
    private int tab = 0;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = column();
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF050B2A, 0xFF02041A, 0xFF070B30});
        root.setBackground(bg);
        root.setFitsSystemWindows(true);
        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        nav = new LinearLayout(this);
        nav.setBackground(Ui.box(this, 26, 0xFF2A2F66, 0xFF0A0E30));
        root.addView(nav, Ui.lp(this, -1, 68, 0));
        setContentView(root);
        show(0);
    }

    @Override protected void onResume() { super.onResume(); show(tab); }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private void show(int which) {
        tab = which;
        content.removeAllViews();
        content.addView(which == 0 ? home() : which == 1 ? history() : settings());
        nav.removeAllViews();
        String[] names = {"Home", "History", "Settings"};
        int[] icons = {Icon.HOME, Icon.CHART, Icon.GEAR};
        for (int i = 0; i < 3; i++) {
            final int n = i;
            int color = i == which ? CYAN : GREY;
            LinearLayout item = column();
            item.setGravity(Gravity.CENTER);
            item.addView(new Icon(this, icons[i], color), Ui.lp(this, 24, 24, 0));
            item.addView(Ui.text(this, names[i], 12, color), Ui.lp(this, -2, -2, 2));
            item.setOnClickListener(v -> show(n));
            nav.addView(item, new LinearLayout.LayoutParams(0, -1, 1));
        }
    }

    private View home() {
        LinearLayout l = column();
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = Ui.dp(this, 28);
        l.setPadding(pad, Ui.dp(this, 16), pad, pad);

        FrameLayout top = new FrameLayout(this);
        top.addView(new Icon(this, Icon.SPARK, 0xFF2A8CFF),
                new FrameLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32), Gravity.START));
        Icon gear = new Icon(this, Icon.GEAR, WHITE);
        gear.setOnClickListener(v -> show(2));
        top.addView(gear, new FrameLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 30), Gravity.END));
        l.addView(top, Ui.lp(this, -1, -2, 0));

        SpannableString title = new SpannableString("Sky Assistant");
        title.setSpan(new ForegroundColorSpan(0xFF5BB8FF), 4, title.length(), 0);
        TextView h = Ui.text(this, title, 38, WHITE);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        l.addView(h, Ui.lp(this, -2, -2, 44));
        l.addView(Ui.text(this, "Your AI Phone Agent", 18, WHITE), Ui.lp(this, -2, -2, 6));
        l.addView(new WaveView(this), new LinearLayout.LayoutParams(-1, 0, 1));

        View start = button(Icon.PLAY, "Start", Ui.box(this, 40, 0, 0xFF14C8FF, 0xFF1550FF, 0xFF7A1FFF));
        start.setOnClickListener(v -> start());
        l.addView(start, Ui.lp(this, -1, 80, 8));
        View stop = button(Icon.SQUARE, "Stop", Ui.box(this, 36, 0xFF34386A, 0xFF0B0E2C));
        stop.setOnClickListener(v -> stopService(new Intent(this, PanelService.class)));
        l.addView(stop, Ui.lp(this, -1, 66, 18));

        LinearLayout hint = new LinearLayout(this);
        hint.setGravity(Gravity.CENTER_VERTICAL);
        hint.setPadding(Ui.dp(this, 24), 0, Ui.dp(this, 16), 0);
        hint.setBackground(Ui.box(this, 22, 0xFF34386A, 0xFF12163C));
        hint.addView(new Icon(this, Icon.SPARK, 0xFF2A8CFF), Ui.lp(this, 34, 34, 0));
        TextView words = Ui.text(this, "Tap Start and\nspeak naturally...", 16, WHITE);
        words.setPadding(Ui.dp(this, 20), 0, 0, 0);
        hint.addView(words);
        l.addView(hint, Ui.lp(this, -1, 82, 22));
        return l;
    }

    private View button(int icon, String label, GradientDrawable bg) {
        LinearLayout b = new LinearLayout(this);
        b.setGravity(Gravity.CENTER);
        b.setBackground(bg);
        b.addView(new Icon(this, icon, WHITE), Ui.lp(this, 28, 28, 0));
        TextView t = Ui.text(this, label, 24, WHITE);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(Ui.dp(this, 20), 0, 0, 0);
        b.addView(t);
        return b;
    }

    private View page(String heading, LinearLayout body) {
        int pad = Ui.dp(this, 24);
        body.setPadding(pad, pad, pad, pad);
        body.addView(Ui.text(this, heading, 26, WHITE), 0);
        ScrollView s = new ScrollView(this);
        s.addView(body);
        return s;
    }

    private View card(String s) {
        TextView t = Ui.text(this, s, 16, WHITE);
        int pad = Ui.dp(this, 18);
        t.setPadding(pad, pad, pad, pad);
        t.setBackground(Ui.box(this, 18, 0xFF34386A, 0xFF12163C));
        return t;
    }

    private View history() {
        LinearLayout l = column();
        String saved = getSharedPreferences("sky", 0).getString("history", "");
        if (saved.isEmpty()) l.addView(card("No commands yet"), Ui.lp(this, -1, -2, 16));
        else for (String line : saved.split("\n")) l.addView(card(line), Ui.lp(this, -1, -2, 12));
        return page("History", l);
    }

    private View settings() {
        LinearLayout l = column();
        View overlay = card("Floating panel permission: " + (Settings.canDrawOverlays(this) ? "On" : "Off"));
        overlay.setOnClickListener(v -> askOverlay());
        l.addView(overlay, Ui.lp(this, -1, -2, 16));
        View mic = card("Microphone permission: " + (hasMic() ? "On" : "Off"));
        mic.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName()))));
        l.addView(mic, Ui.lp(this, -1, -2, 12));
        return page("Settings", l);
    }

    private boolean hasMic() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private void askOverlay() {
        startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getPackageName())));
    }

    private void start() {
        if (!hasMic()) {
            String[] wanted = Build.VERSION.SDK_INT >= 33
                    ? new String[]{Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS}
                    : new String[]{Manifest.permission.RECORD_AUDIO};
            requestPermissions(wanted, 1);
        } else if (!Settings.canDrawOverlays(this)) {
            askOverlay();
        } else {
            startForegroundService(new Intent(this, PanelService.class));
            moveTaskToBack(true);
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        if (hasMic()) start();
    }
}
