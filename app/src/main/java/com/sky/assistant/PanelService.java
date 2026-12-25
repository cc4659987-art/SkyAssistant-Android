package com.sky.assistant;

import android.app.*;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.Locale;

/** Floating panel shown outside the app, plus voice commands. */
public class PanelService extends Service {
    private static final int INK = 0xFF05050F;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager windows;
    private LinearLayout panel;
    private TextView label;
    private Icon indicator;
    private SpeechRecognizer recognizer;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("sky", "Sky Assistant",
                NotificationManager.IMPORTANCE_LOW));
        startForeground(1, new Notification.Builder(this, "sky")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("Sky Assistant").build());
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY; }
        if (panel == null) buildPanel();
        handler.removeCallbacksAndMessages(null);
        listen();
        return START_NOT_STICKY;
    }

    private void buildPanel() {
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setBackground(Ui.box(this, 40, 0x88FFFFFF, 0xF2DCE4FF, 0xF2B9CBFA));
        int pad = Ui.dp(this, 14);
        panel.setPadding(pad, pad, pad, pad);

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(new Icon(this, Icon.DOT, INK), Ui.lp(this, 24, 24, 0));
        label = Ui.text(this, "Ready", 17, INK);
        label.setSingleLine(true);
        label.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 8), 0);
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        View line = new View(this);
        line.setBackgroundColor(0x55303060);
        row.addView(line, Ui.lp(this, 1, 34, 0));
        Icon stop = new Icon(this, Icon.STOP, INK);
        stop.setOnClickListener(v -> stopSelf());
        LinearLayout.LayoutParams sp = Ui.lp(this, 40, 40, 0);
        sp.leftMargin = Ui.dp(this, 14);
        row.addView(stop, sp);
        panel.addView(row, Ui.lp(this, -1, -2, 0));
        indicator = new Icon(this, Icon.BARS, 0xFF0A6CFF);
        panel.addView(indicator, Ui.lp(this, 32, 24, 4));

        // Tap the panel to speak again.
        panel.setOnClickListener(v -> { handler.removeCallbacksAndMessages(null); listen(); });
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(Ui.dp(this, 270), -2,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = Ui.dp(this, 36);
        windows = getSystemService(WindowManager.class);
        windows.addView(panel, lp);
    }

    /** icon < 0 hides the indicator, as in the single-line action pills. */
    private void state(String text, int icon, int color) {
        label.setText(text);
        indicator.setVisibility(icon < 0 ? View.GONE : View.VISIBLE);
        if (icon >= 0) indicator.set(icon, color);
    }

    private void ready() { state("Ready", -1, 0); }

    private void error() {
        state("Error", Icon.WARN, 0xFFE0213C);
        handler.postDelayed(this::ready, 3000);
    }

    private void listen() {
        if (recognizer != null) recognizer.destroy();
        recognizer = null;
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { error(); return; }
        recognizer = SpeechRecognizer.createSpeechRecognizer(this);
        recognizer.setRecognitionListener(new RecognitionListener() {
            public void onReadyForSpeech(Bundle b) { state("Listening", Icon.BARS, 0xFF0A6CFF); }
            public void onEndOfSpeech() { state("Thinking", Icon.DOTS, 0xFF4B22E8); }
            public void onError(int code) { error(); }
            public void onResults(Bundle b) {
                ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (r == null || r.isEmpty()) error(); else run(r.get(0));
            }
            public void onBeginningOfSpeech() {}
            public void onRmsChanged(float v) {}
            public void onBufferReceived(byte[] b) {}
            public void onPartialResults(Bundle b) {}
            public void onEvent(int t, Bundle b) {}
        });
        ready();
        recognizer.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM));
    }

    private void run(String said) {
        SharedPreferences prefs = getSharedPreferences("sky", 0);
        prefs.edit().putString("history", said + "\n" + prefs.getString("history", "")).apply();
        String s = said.toLowerCase(Locale.ROOT);
        String doing;
        Intent action;
        if (s.startsWith("open youtube")) {
            doing = "Opening YouTube...";
            action = view("https://www.youtube.com");
        } else if (s.startsWith("search ")) {
            doing = "Searching...";
            String q = said.substring(7).replaceFirst("(?i)^(on google |google )?(for )?", "");
            action = view("https://www.google.com/search?q=" + Uri.encode(q));
        } else if (s.startsWith("send message")) {
            // Safety: only fills the message. The user picks the contact and presses Send.
            doing = "Sending message...";
            action = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))
                    .putExtra("sms_body", said.substring(12).trim());
        } else if (s.contains("turn on wi-fi") || s.contains("turn on wifi") || s.contains("turn on wi fi")) {
            // Android 10+ does not let apps switch Wi-Fi; the user flips the switch.
            doing = "Turning on Wi-Fi...";
            action = new Intent(Build.VERSION.SDK_INT >= 29
                    ? Settings.Panel.ACTION_WIFI : Settings.ACTION_WIFI_SETTINGS);
        } else {
            error();
            return;
        }
        state(doing, -1, 0);
        handler.postDelayed(() -> state("Working", Icon.ARC, 0xFFF59A23), 900);
        handler.postDelayed(() -> {
            try {
                startActivity(action.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                state("Done", Icon.CHECK, 0xFF12A53A);
                handler.postDelayed(this::ready, 3000);
            } catch (Exception e) {
                error();
            }
        }, 1800);
    }

    private Intent view(String url) { return new Intent(Intent.ACTION_VIEW, Uri.parse(url)); }

    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (recognizer != null) recognizer.destroy();
        if (panel != null) windows.removeView(panel);
        panel = null;
        super.onDestroy();
    }
}
