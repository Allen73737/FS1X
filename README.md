# FS1 X

An independent Android companion app for the Fastrack Revoltt FS1 Pro smartwatch. It isn't made, approved or supported by Fastrack.

FS1 X runs on the phone and talks to the watch over Bluetooth. It does not replace the software inside the watch.

## What it does with the watch

| Feature | State |
| --- | --- |
| Read the battery | Works on a real watch |
| Read today's steps | Read from a real watch, not yet compared with its own screen |
| Read heart rate, oxygen and sleep | Read, but not yet compared with the watch's own screen |
| Make the watch call out | A real watch accepts the request; the sound or buzz isn't confirmed yet |
| Send a watch face you designed | Works on a real watch |
| Show messages from the phone apps you choose, without Fastrack | Built, not yet tested on a real watch |
| Moving watch faces, such as a flowing ribbon | Built, but sending is locked until it has been checked |

The watch needs to have been set up with the Fastrack app first. If the connection drops after about a minute, open Fastrack Smart World and connect again.

## What it does on the phone

- **Watch faces:** a studio with ready-made designs, your own layouts and faces described in words.
- **Every day:** notes, reminders, lists, countdowns, a journal, a class timetable with warnings, spending with a monthly limit, repeating nudges, habits, focus timer, weather, morning summary, quiet hours and search.
- **Fitness:** workouts, intervals, breathing, step trends and a weekly report.
- **Study and rest:** flashcards that come back when you are due to see them, calm sounds that play with the screen off, and a number puzzle.
- **Tools:** clock, timer, world clock, calculator, unit converter, compass and level, music controls and chance.
- **AI, with your own key:** message summaries, an assistant, a translator, questions about photos, and small apps made from a description. It works with Google Gemini, Groq or OpenRouter.
- **Around the phone:** a home-screen widget, shortcuts on the app icon, a Focus tile for quick settings, sharing text into FS1 X, an optional lock that uses the phone's own screen lock, and a backup file.

The assistant also understands some requests without AI, such as "add milk to my shopping list", "remind me to call home at 6 pm", "5 km to miles" and "find my watch".

## Privacy

- What you save stays on the phone. There is no FS1 X account or server.
- AI keys are encrypted with Android's Keystore.
- Text goes to your AI provider only when you turn on a feature that needs it. Messages that mention codes or passwords are skipped.
- For weather, only a city's name or map position is sent, to Open-Meteo.

## Install

You need an Android phone with Android 8 or newer, and a computer with JDK 17 and the Android SDK (platform 35).

1. Put the SDK's location in `local.properties`, for example `sdk.dir=C\:\\Android\\Sdk`.
2. Build the app: `.\gradlew.bat :app:assembleDebug`
3. Turn on USB debugging on the phone, connect it, then install: `adb install -r app\build\outputs\apk\debug\app-debug.apk`

Run the tests with `.\gradlew.bat :app:testDebugUnitTest`.

## Safety

The app can send only the few commands on a fixed list in `WatchLink.kt`. It never resets or unbinds the watch, never touches its update channels, and never sends firmware. What is known about the watch, and how sure we are of each fact, is in [docs/FS1X_BLE_PROTOCOL.md](docs/FS1X_BLE_PROTOCOL.md).

The bundled fonts are under the SIL Open Font License. See [docs/licenses](docs/licenses).
