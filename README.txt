Sky Assistant (Android)

Build on a computer: open this folder in Android Studio, then Run.
Build online: upload all files (including the .github folder) to a GitHub repository,
open Actions > Build APK, and download SkyAssistant-apk.

First use: tap Start, allow Microphone, allow "Display over other apps", tap Start again.
Voice commands: "open / launch / go to <app name>", "search ...", "send message ...", "turn on Wi-Fi".
Listening continues until you press STOP. Tap the floating panel to restart it.

Android 11 test checklist (not yet run on a device or emulator):
1. Open YouTube, Open WhatsApp, Launch Chrome, Open Settings, Go to Gallery.
2. Say two commands in a row without tapping anything, also from inside another app.
3. Open an app that is not installed: it should say so.
4. Stay silent for 2 minutes, then give a command.
5. Turn off the internet, then on: listening should recover.
6. Lock the phone and say a command: it should not open the app.
7. Press STOP on the panel and in the app: listening and speech should end.

Matcher test (computer with Java): see tools/MatcherTest.java
  javac -d out app/src/main/java/com/sky/assistant/AppMatcher.java tools/MatcherTest.java
  java -cp out com.sky.assistant.MatcherTest
