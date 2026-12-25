package com.sky.assistant;

import android.Manifest;
import android.app.*;
import android.content.pm.PackageManager;
import android.app.KeyguardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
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
    private TextToSpeech voice;
    private boolean voiceReady;
    private boolean active;      // true from START until STOP
    private int session;         // ignores callbacks from old recognizers
    private int failures;        // for slowing down repeated errors
    private Runnable afterSpeech;
    private final Runnable listenTask = this::listen;
    private final Runnable speechDone = this::finishSpeech;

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
        if (voice == null) startVoice();
        active = true;
        restart();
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
        stop.setOnClickListener(v -> { active = false; stopSelf(); });
        LinearLayout.LayoutParams sp = Ui.lp(this, 40, 40, 0);
        sp.leftMargin = Ui.dp(this, 14);
        row.addView(stop, sp);
        panel.addView(row, Ui.lp(this, -1, -2, 0));
        indicator = new Icon(this, Icon.BARS, 0xFF0A6CFF);
        panel.addView(indicator, Ui.lp(this, 32, 24, 4));

        // Tap the panel to speak again.
        panel.setOnClickListener(v -> restart());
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

    private void restart() {
        handler.removeCallbacksAndMessages(null);
        afterSpeech = null;
        if (voice != null) voice.stop();
        failures = 0;
        listen();
    }

    private void listenAfter(long delay) {
        handler.removeCallbacks(listenTask);
        if (active) handler.postDelayed(listenTask, delay);
    }

    private void release() {
        session++;
        if (recognizer != null) recognizer.destroy();
        recognizer = null;
    }

    private void listen() {
        release();
        if (!active) return;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
                || !SpeechRecognizer.isRecognitionAvailable(this)) {
            state("Error", Icon.WARN, 0xFFE0213C);
            return;
        }
        final int mine = session;
        recognizer = SpeechRecognizer.createSpeechRecognizer(this);
        recognizer.setRecognitionListener(new RecognitionListener() {
            public void onReadyForSpeech(Bundle b) {
                if (mine == session) state("Listening", Icon.BARS, 0xFF0A6CFF);
            }
            public void onEndOfSpeech() {
                if (mine == session) state("Thinking", Icon.DOTS, 0xFF4B22E8);
            }
            public void onError(int code) {
                if (mine != session) return;
                release();
                recognitionError(code);
            }
            public void onResults(Bundle b) {
                if (mine != session) return;
                release();
                failures = 0;
                ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (r == null || r.isEmpty()) listenAfter(400); else run(r.get(0));
            }
            public void onBeginningOfSpeech() {}
            public void onRmsChanged(float v) {}
            public void onBufferReceived(byte[] b) {}
            public void onPartialResults(Bundle b) {}
            public void onEvent(int t, Bundle b) {}
        });
        recognizer.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName()));
    }

    private void recognitionError(int code) {
        // Silence is normal in continuous listening: restart quietly.
        if (code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
            failures = 0;
            listenAfter(400);
            return;
        }
        state("Error", Icon.WARN, 0xFFE0213C);
        // A missing permission cannot be fixed by retrying.
        if (code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) return;
        // Network, busy and other errors: wait 1, 2, 4... up to 30 seconds.
        listenAfter(Math.min(30000, 1000L << Math.min(failures++, 5)));
    }

    private void startVoice() {
        voice = new TextToSpeech(this, status -> {
            voiceReady = status == TextToSpeech.SUCCESS;
            if (!voiceReady) return;
            voice.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                public void onStart(String id) {}
                public void onDone(String id) { done(id); }
                public void onError(String id) { done(id); }
                private void done(String id) {
                    handler.post(() -> { if (id.equals("sky" + session)) finishSpeech(); });
                }
            });
        });
    }

    /** Speaks with the microphone closed, so the assistant does not hear itself. */
    private void say(String words, Runnable then) {
        release();
        handler.removeCallbacks(listenTask);
        afterSpeech = then;
        boolean speaking = voiceReady && voice.speak(words, TextToSpeech.QUEUE_FLUSH,
                null, "sky" + session) == TextToSpeech.SUCCESS;
        handler.removeCallbacks(speechDone);
        // The delay is a safety net if the phone never reports that speech finished.
        handler.postDelayed(speechDone, speaking ? 8000 : 1500);
    }

    private void finishSpeech() {
        handler.removeCallbacks(speechDone);
        Runnable then = afterSpeech;
        afterSpeech = null;
        if (then != null && active) then.run();
    }

    private void resume() {
        ready();
        listenAfter(400);
    }

    private void fail(String words) {
        state("Error", Icon.WARN, 0xFFE0213C);
        say(words, this::resume);
    }

    private void launch(String doing, String words, Intent action) {
        KeyguardManager lock = getSystemService(KeyguardManager.class);
        if (lock.isKeyguardLocked()) { fail("Please unlock your phone first"); return; }
        state(doing, -1, 0);
        try {
            startActivity(action.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            fail("I could not open that");
            return;
        }
        handler.postDelayed(() -> {
            state("Done", Icon.CHECK, 0xFF12A53A);
            say(words, this::resume);
        }, 900);
    }

    private void openApp(String name) {
        state("Working", Icon.ARC, 0xFFF59A23);
        AppLauncher.Result app = AppLauncher.find(this, name);
        if (app.intent != null) {
            launch("Opening " + app.name + "...", "Opening " + app.name, app.intent);
        } else if (app.ambiguous) {
            fail("More than one app matches " + name + ". Please say the full name");
        } else if (AppMatcher.squash(name).equals("youtube")) {
            launch("Opening YouTube...", "Opening YouTube on the web", view("https://www.youtube.com"));
        } else {
            fail(name + " is not installed");
        }
    }

    private void run(String said) {
        SharedPreferences prefs = getSharedPreferences("sky", 0);
        prefs.edit().putString("history", said + "\n" + prefs.getString("history", "")).apply();
        String s = said.toLowerCase(Locale.ROOT);
        String name = AppMatcher.appName(said);
        if (name != null) {
            openApp(name);
        } else if (s.startsWith("search ")) {
            String q = said.substring(7).replaceFirst("(?i)^(on google |google )?(for )?", "");
            launch("Searching...", "Searching", view("https://www.google.com/search?q=" + Uri.encode(q)));
        } else if (s.startsWith("send message")) {
            // Safety: only fills the message. The user picks the contact and presses Send.
            launch("Sending message...", "Choose a contact and press send",
                    new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))
                            .putExtra("sms_body", said.substring(12).trim()));
        } else if (s.contains("turn on wi-fi") || s.contains("turn on wifi") || s.contains("turn on wi fi")) {
            // Android 10+ does not let apps switch Wi-Fi; the user flips the switch.
            launch("Turning on Wi-Fi...", "Use the switch to turn on Wi-Fi", new Intent(
                    Build.VERSION.SDK_INT >= 29 ? Settings.Panel.ACTION_WIFI : Settings.ACTION_WIFI_SETTINGS));
        } else {
            // Other speech (background talk) is ignored without interrupting.
            resume();
        }
    }

    private Intent view(String url) { return new Intent(Intent.ACTION_VIEW, Uri.parse(url)); }

    @Override public void onDestroy() {
        active = false;
        handler.removeCallbacksAndMessages(null);
        afterSpeech = null;
        release();
        if (voice != null) voice.shutdown();
        voice = null;
        if (panel != null) windows.removeView(panel);
        panel = null;
        super.onDestroy();
    }
}
