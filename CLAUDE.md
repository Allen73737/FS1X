# FS1 X

An independent Android companion app for the Fastrack Revoltt FS1 Pro smartwatch (Realtek chip).
The owner is learning. Explain steps in plain language and do one step at a time.

Read first: `docs/FS1X_BLE_PROTOCOL.md` (what is known about the watch) and `docs/FS1X_Project_Overview.txt` (the plan).
`design/prototype.html` is the visual target for the interface.

## State

- `app/` is the FS1 X companion app (Kotlin, Jetpack Compose, package `dev.fs1x.companion`). Phone features: battery, AI summaries, assistant, notes, reminders, focus, briefing, translator, photo questions, face studio, clock, music controls, breathing, step trends, calculator, workouts, habits, world clock, daily reminders, home-screen widget, backup file, small apps made by AI (`Mini.kt`), weather forecast with an offline city list (`Sky.kt`), lists, countdowns and journal (`Plan.kt`), intervals, compass, converter and chance (`Kit.kt`), and in `More.kt`: search, morning summary, quiet hours, text shared from other apps, icon shortcuts, watch battery history and the first-start welcome. Added in 2.2: timetable and flashcards (`Study.kt`), money, nudges and weekly report (`Life.kt`), calm sounds made in code (`Sound.kt`), the Merge puzzle (`Merge.kt`), the app lock and the Focus quick settings tile (`Gate.kt`). Added in 2.5, in `Mind.kt`: promises, people, look back, missions, quests, practice, prompter, way out and year in light. In `Coach.kt`: the coach (timed messages to the wrist) and the Right now stack on Home.
- Alarm ids: 1 focus, 2 morning summary, 3 next class, 5 way out, 6 coach, 10 to 29 nudges, 30 to 39 routines, 100 and up reminders.
- The interface follows the prototype: one living light behind every screen (`LivingLight` in `Design.kt`), black, coloured by the chosen face. Shared pieces are in `Design.kt`, the launcher and small apps in `Apps.kt`.
- Faces sent from FS1 X work on the watch (owner, 31 December 2026). The owner does not want small moving extras, only the design's own light moving. FS1 X builds that as a loop of pictures ("Moving" in Studio). The owner approved sending it on 1 January 2027 (`FaceFile.MOVING_APPROVED`). The owner confirmed it moves, but found it small and wants analog and hybrid faces too.
- Version 2.4 fills the watch screen, uses smaller steps and can build Analog and Hybrid faces. The owner approved sending the moving analog Orbit face on 1 January 2027 (`FaceFile.HANDS_APPROVED`); it has not been sent yet. Still faces with hands, and still faces with a compact background, stay locked.
- Version 2.5 was installed on 1 January 2027: 41 apps opened without a crash. Version 2.6 adds photo faces (Studio, still only) and wrist rules (`Rules.kt`: calls, words that always or never reach the watch). Neither is tried on the watch yet.
- Version 2.7 adds `Os.kt`, the parts that stand in for the phone's system: FS1 X as the home screen (the `.PhoneHome` alias in the manifest, off until the owner turns it on in Settings), phone apps, Inbox (all notifications, read only while it is open, never saved or sent), Controls, Screen time, and the Ask FS1 X and Messages to watch tiles. It can also be the phone's assistant, and it takes text selected in other apps. None of this sends new commands to the watch. Not tried on the phone yet.
- Installable files of every version since 2.1 are in `../FS1X-versions`, outside git, and versions from 2.3.1 have a git tag (`v2.7`). Add both for each new version. Going back: `adb install -r -d <file>`; save a backup in Settings first.
- The owner wants FS1 X to replace Fastrack fully (2 January 2027). The evidence for the clock and settings commands is in the protocol notes under "Settings on the watch". Approved on 2 January 2027 and added in 2.8 (`WatchSettings.kt`): the clock and the seven read-only questions. Changing settings, weather and the key are not approved. Not tried on the watch yet.
- Version 2.9 adds `Aide.kt`: steps an AI answer may offer (`Act`, a fixed list; nothing runs until the owner taps or says yes, and calls and messages only open the phone's own app), About me, Routines, Plan my day, hands-free talk, and more spoken commands. It sends no new commands to the watch. Not tried on the phone yet.
- Version 2.8 also adds Live apps (`WristLive.kt`): short cards from the ongoing notification of chosen apps, such as Google Maps directions, and AI answers on the wrist. Both use the approved `0401` message. Apps can't be started or answered from the watch. Not tried yet.
- The watch's own system can't be replaced: its updates are signed by the maker. See the protocol notes.
- Wallpapers and moving designs are for the watch only (owner, 31 December 2026). FS1 X must never offer or set a wallpaper on the phone.
- The `AT+BDQ` pairing key is not approved. See "Staying connected" in the protocol notes.
- `probe/` is the original small Java battery test (package `dev.fs1x.probe`). Version 0.2 was confirmed on the real watch on 30 December 2026. Keep it as a known-good reference.
- The command allowlist is `WatchProtocol` in `app/src/main/java/dev/fs1x/companion/WatchLink.kt`, with tests in `LogicTest.kt`.
- Steps are read from the watch. Heart rate, oxygen and sleep use the same reply but are not checked yet. It must never show invented readings.
- Version 2.3 was opened on the real phone on 1 January 2027: 30 apps opened without a crash. Find watch and messages sent straight to the watch (`0401`) are confirmed by the owner. Not tried yet: the app lock, the Focus tile, the widget, backup and restore, and the buttons on reminder notifications.
- From 2.3.1 FS1 X joins the watch when it is opened and again after a lost link, only while it is on the screen (`WatchLink.shown`, `Store.keepLink`). Disconnect turns this off. Joining on opening was tested on 1 January 2027. Coming back into range, and turning Bluetooth back on (2.3.2), were not.
- Bundled fonts are under the SIL Open Font License. See `docs/licenses/`.

## Build on Windows 11, without Android Studio

- Needs JDK 17 and the Android command-line tools with platform-tools, platform 35 and matching build tools.
- Check what is already installed first. Ask the owner before installing anything or accepting licences.
- Put the SDK path in `local.properties`.
- Build: `.\gradlew.bat :app:assembleDebug`
- Test: `.\gradlew.bat :app:testDebugUnitTest`
- Install: `adb install -r app\build\outputs\apk\debug\app-debug.apk`

## Watch safety rules

These protect the owner's only watch. Do not relax them without the owner's clear agreement.

1. Send only commands on an explicit allowlist in the code. Today that is `AT+GBS?` the read-only readings question `0102`, `AT+TFD` (find watch), and `AT+SUM:20` with the `03F3` face blocks that `FaceFile.checked` allows, all approved by the owner on 30 December 2026, moving faces (a kind 5 loop layer) approved on 1 January 2027, and the `0401` message command built by `WatchProtocol.notice`, approved on 31 December 2026. On 2 January 2027 the owner approved the clock (`AT+STZ`, `AT+SUT`, `AT+SHM`, built by `WatchProtocol.clock`) and seven questions that only read settings (`WatchProtocol.question`).
2. Before adding a command, show the owner the exact bytes, the evidence for what it does, and the risk. Wait for a yes.
3. Never send `AT+RST`, `AT+RES`, `AT+OFF`, an unbind command, or a guessed command. Never try commands in bulk.
4. Never write to `FFD1`, `6387` or `6487`. Those are the Realtek update channels.
5. Never send firmware or watch faces made for another watch.
6. Mark facts in the protocol notes as confirmed, matched or guess.

## Privacy rules

- Bluetooth recordings can hold private messages and contacts. Keep them in `captures/`, which git ignores.
- Never write the watch's Bluetooth address, API keys or message text into code, logs or notes.
- Keep AI keys on the phone in secure storage.

## Next steps

1. Get a clean build and install it.
2. Record Bluetooth traffic while the Fastrack app sends a fake test notification, then find that command.
3. Decode steps, heart rate and sleep.
4. Build the real companion app with AI summaries.
