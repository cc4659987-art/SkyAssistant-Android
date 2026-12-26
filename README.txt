SkyAssistant 2.0.1 - Android voice assistant with screen control
Package: com.sky.assistant    Android 8.0 or newer (target device: Android 11)

Modes
- AI agent: needs your own AI server (backend/README.txt), Cloud AI allowed, and,
  to read and control screens, Accessibility switched on.
- Basic mode (no server): open apps, "search ...", "send message ..." (you pick the
  contact and press Send), "turn on Wi-Fi" (opens the switch).

First use
1. Install the release APK and open the app.
2. Tap Start. Allow the microphone, then "Display over other apps", then tap Start again.
3. Settings > Screen control (Accessibility): switch on Sky Assistant.
   If Android hides it for an installed APK: App info > three dots > Allow restricted
   settings (newer Android versions only).
4. Settings > AI server address and Device token, then "Cloud AI allowed".
5. Settings > Test voice. Check the status line if you hear nothing.

STOP
Say STOP or CANCEL ("please stop now", "cancel everything", "aapu"), or press STOP on the
panel or in the app. It works without internet. Microphone, speech, the pending AI request,
confirmations and queued actions are all cancelled, and the panel shows "Stopped" (grey
dot). Only Start begins a new session. Nothing already done on the phone is undone, and a
swipe already sent to Android finishes (under half a second).
A sentence that begins with "stop" may stop the session before you finish it.
While it speaks, it listens only for STOP (Settings > Voice STOP while speaking). If
replies sound cut off or quiet, turn that off and use the STOP button.

Panel
Drag it anywhere. When stopped it has a Start button and a close button.

Voice
Speech speed: slow, clear (default) or phone normal. If Telugu voice data is missing, the
panel says so and nothing is read in English instead: use Settings > Install voice data.

Permissions
Microphone, display over other apps, foreground service (microphone), notifications
(Android 13+), internet, set alarm, and the Accessibility service you switch on yourself.
No contacts, SMS or storage permissions.

Privacy
Screen text is sent only after you allow cloud AI, and the panel shows when it is sent.
Passwords, typed field contents and code-like numbers are filtered on the phone, and
apps that look like banking or password apps are blocked. The filter is not perfect.

Limits
- At most 12 actions, 60 seconds and 2 safe retries per task.
- Sending, submitting, sharing, deleting, paying, installing, permission and account or
  security changes, and every alarm, ask for Yes. The phone judges by screen labels plus
  the model's flag, so it can miss cases or ask when not needed. Watch what it does.
- If anything on screen changes while it waits for Yes, the action is cancelled. On video
  or live chat screens this can happen often.
- An alarm is handed to the clock app; check there that it was saved.
- "Screen changed" does not prove the right result happened.
- Protected screens, games and some apps cannot be read or controlled.
- Nothing is done while the phone is locked.
- Realme may block opening apps from the background. If so, allow pop-ups/background
  activity for Sky Assistant in the app's permission settings.
- Speech recognition uses the phone's speech service and may beep or need internet.
- Telugu needs Telugu speech recognition and voice data on the phone.

Android 11 device checklist (none of these has been tested on a device yet)
1. Voice reply is heard after "open YouTube".
2. "Search Salaar", "open first result", "scroll down", "go back" inside YouTube.
3. The same in Telugu.
4. STOP by voice and by button: while listening, speaking, processing and acting.
5. No reaction after STOP until Start is pressed.
6. A send, delete or alarm asks first; "ok" or "maybe" does not count as Yes.
9. Drag the panel; after STOP use its Start button.
10. Telugu voice missing: the panel says so.
7. Airplane mode: clear error, STOP still works.
8. Lock screen, two minutes of silence, battery saver.

Build (GitHub Actions)
Actions > Build APK runs the tests and builds debug and signed release APKs.
To publish the download: Run workflow with "Publish GitHub release v2.0.1" ticked.

Tests
./gradlew testDebugUnitTest
node backend/test.mjs
javac -d out app/src/main/java/com/sky/assistant/AppMatcher.java tools/MatcherTest.java
java -cp out com.sky.assistant.MatcherTest

Release signing uses these GitHub Actions secrets:
SIGNING_KEYSTORE_BASE64, SIGNING_STORE_PASSWORD, SIGNING_KEY_ALIAS, SIGNING_KEY_PASSWORD
Never commit or share the signing key or its passwords. Keep a secure offline backup and
reuse the same key for every release. Debug and release APKs use different keys, so one
cannot update the other.
