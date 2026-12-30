# FS1 X

An independent Android companion app for the Fastrack Revoltt FS1 Pro smartwatch (Realtek chip).
The owner is learning. Explain steps in plain language and do one step at a time.

Read first: `docs/FS1X_BLE_PROTOCOL.md` (what is known about the watch) and `docs/FS1X_Project_Overview.txt` (the plan).
`design/prototype.html` is the visual target for the interface.

## State

- `app/` is a small Java app using only the Android framework. It connects to the paired watch and reads its battery.
- An equivalent build was confirmed on the real watch: `AT+GBS?` returned `AT+GBS:93,0`.
- The Gradle files here have not been built yet. Get a clean build before changing any features.

## Build on Windows 11, without Android Studio

- Needs JDK 17 and the Android command-line tools with platform-tools, platform 35 and matching build tools.
- Check what is already installed first. Ask the owner before installing anything or accepting licences.
- Put the SDK path in `local.properties`.
- Build: `.\gradlew.bat assembleDebug`
- Install: `adb install -r app\build\outputs\apk\debug\app-debug.apk`

## Watch safety rules

These protect the owner's only watch. Do not relax them without the owner's clear agreement.

1. Send only commands on an explicit allowlist in the code. Today that is `AT+GBS?` alone.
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
