SkyAssistant - Android

Project:
Native Android voice assistant.
Package: com.sky.assistant

Build:
GitHub Actions builds the debug APK.
Open GitHub repository > Actions > Build APK.
Download the SkyAssistant-debug artifact.

First use:
1. Open the app.
2. Tap Start.
3. Allow microphone permission.
4. Allow Display over other apps.
5. Tap Start again.

Current voice commands:
- Open / launch / go to <app name>
- Search ...
- Send message ...
- Turn on Wi-Fi

Important:
This version is an early voice assistant.
Full AI agent and AccessibilityService features are not implemented yet.

Android 11 device testing:
The following tests have not yet been completed:
1. Launch YouTube, WhatsApp, Chrome, Settings and Gallery.
2. Give consecutive voice commands.
3. Try opening an app that is not installed.
4. Test listening after two minutes of silence.
5. Test internet disconnection and recovery.
6. Test while the phone is locked.
7. Test STOP from the panel and app.

Matcher tests:
javac -d out app/src/main/java/com/sky/assistant/AppMatcher.java tools/MatcherTest.java
java -cp out com.sky.assistant.MatcherTest

Build commands:
./gradlew assembleDebug
./gradlew assembleRelease

Release signing requires:
SIGNING_KEYSTORE_FILE
SIGNING_STORE_PASSWORD
SIGNING_KEY_ALIAS
SIGNING_KEY_PASSWORD

GitHub Actions secrets:
SIGNING_KEYSTORE_BASE64
SIGNING_STORE_PASSWORD
SIGNING_KEY_ALIAS
SIGNING_KEY_PASSWORD

Never commit or share the signing key or its passwords.
Keep a secure offline backup of the signing key.
Reuse the same key for every future release.

Debug and release APKs use different signing keys.
A release APK cannot update an installation signed with a different key.
