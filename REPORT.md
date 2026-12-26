# SkyAssistant 2.0.1: build and test report (26 Dec 2026)

## What was run
| Check | Result |
|---|---|
| Agent, safety and STOP tests (AgentTest) | passed |
| Voice rules tests (VoiceTest) | passed |
| AgentTest + VoiceTest together | 50 of 50 |
| App matcher tests | 18 of 18 |
| Backend tests (Node, fake model provider) | passed |
| Kotlin and Java compiled against the Android 14 (API 34) library | passed |
| git diff --check | clean |

The unit tests ran with the Kotlin compiler and JUnit directly, not through Gradle.

## Not done
- No Gradle build, so no debug or release APK, no package/version/signature check of an APK,
  and no GitHub release. GitHub Actions does these after the code is pushed.
- No test on the Realme RMX2103 or any device or emulator.
- ScreenService, PanelService, FloatingPanel, Speaker's Android adapter and MainActivity
  have no automated tests.
- The backend is not deployed and has not talked to a real model.

## Changed since 2.0.0
- core/Session.kt (new): one session token; pending gesture callbacks
- core/Voice.kt (new): speech rate, missing voice, errors, timeout, stop
- core/Agent.kt: session checks, local confirmation, result checks, search stays in the app
- core/Safety.kt: STOP phrases, wider confirmation rules, stricter Yes
- ScreenService.kt: no coordinate taps, session and lock checks, gesture invalidation
- AndroidDevice.kt: alarm not silent, launch checks, session
- PanelService.kt, FloatingPanel.kt (new): draggable panel with a stopped state
- Speaker.kt, MainActivity.kt, Prefs.kt, HttpLlm.kt: voice settings and session
- AgentTest.kt, VoiceTest.kt (new), backend/worker.js, backend/test.mjs
- app/build.gradle (2.0.1, code 5), build.yml (tag v2.0.1), README.txt

## Choices you may want to change
- After STOP the panel shows "Assistant stopped" but does not speak it.
- "Please stop" style phrases are matched; "stop the music" goes to the assistant.
- "ok" and "sare" are no longer accepted as Yes.

## Limitations
- A swipe already handed to Android cannot be recalled (under half a second). Nothing
  already done is undone.
- A sentence beginning with "stop" may stop the session before it is finished.
- Listening while speaking may cut or quieten replies on some phones (can be turned off).
- Confirmation and privacy filters rely on labels and patterns and are not complete.
- A confirmed action is cancelled if anything on screen changed, common on video screens.
- Protected screens, games and some apps cannot be read or controlled.
- AI mode needs your own backend and a model provider whose age rules and terms you meet.
