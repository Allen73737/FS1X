# FS1 X Bluetooth protocol notes

Watch: Fastrack Revoltt FS1 Pro (38086). Firmware V1.18 3103. UI 3103-04.
Captured with nRF Connect on 29 December 2026. The watch's Bluetooth address is left out on purpose.

Confidence labels: **Seen** = read from this watch. **Matched** = documented for a related watch. **Guess** = not yet proven.

## Services

| Service | Role | Confidence |
|---|---|---|
| `c2e6ffb0-e966-1000-8000-bef9c223df6a` | Main watch protocol | Matched |
| `0000d0ff-3c17-d293-8e48-14fe2e4da212` | Realtek OTA information | Matched |
| `00006287-3c17-d293-8e48-14fe2e4da212` | Realtek DFU (updates) | Matched |
| `0x1812` | Human Interface Device | Seen, purpose unknown |

## Main protocol characteristics

| Characteristic | Properties seen | Role in the related watch |
|---|---|---|
| `ffb1` | Write, write no response | Large data to the watch |
| `ffb2` | Notify | Large data from the watch |
| `ffb3` | Write, write no response | Text commands to the watch |
| `ffb4` | Notify | Text replies from the watch |
| `ffb6` | Notify | Live stream |

Captured on `ffb4`: `AT+SUT:1798565253`. As a Unix time this is 29 December 2026, 22:57:33 IST.

Captured on `ffb2`: `FF FF 42 47 01 00 84 01 00 F0 00 00 00 00 00 00 00 FC 02`. Bytes 3 and 4 are ASCII "BG". The rest is not decoded.

## Related watch

The CoreWatch project (github.com/monourhosan/CoreWatch) documents the XINJI-C1 / CORE C1.
It uses the same main service, the same ffb1 to ffb6 layout and the same `AT+SUT` command.
Its version style also matches: firmware `V0.05 4150`, UI `4150-01`.

It is NOT the same hardware. Its screen is 240x280 and its reported chip type is 9.
Commands may differ. Check the project's licence before reusing any code.

### Commands documented there

| Command | Purpose | On this watch |
|---|---|---|
| `AT+GBS?` | Battery | Confirmed. Replies `AT+GBS:93,0` (percent, probably charging flag) |
| `AT+SUT:<seconds>` | Set time | Reply seen, not sent by us |
| `AT+BDQ:<key>` | Bind to an app | Reply `AT+BDQ:1` seen, not sent by us |

### Never send

`AT+RST`, `AT+RES`, `AT+OFF`, any unbind command, or anything whose effect is unknown.

## First FS1 X session, 29 December 2026, 23:13 IST

FS1 X Probe 0.1 connected over the existing pairing. Packet size 247. One command sent: `AT+GBS?`, ending in a zero byte.
The battery reply arrived within a second. FS1 X did not need to bind first, but the watch was already paired and set up with the Fastrack app.

Other replies appeared on `ffb4` that FS1 X did not ask for:

| Reply | Meaning |
|---|---|
| `AT+BDQ:1` | Bind accepted, as in the related watch |
| `AT+MTU:244` | Packet size agreed |
| `AT+CFD:M,1000` | Unknown |
| `AT+CCS:1` | Unknown |
| `AT+FSS:31,1` and `AT+FSS:32,0` | Unknown, possibly settings states |

Likely cause: the Fastrack app reconnected in the background and shared the link. (Guess)
If so, an FS1 X app can watch the watch's replies while the Fastrack app is in use. It cannot see what the Fastrack app sends.

## FS1 X companion app, 30 December 2026

- Battery: FS1 X 1.0 read 80% from the watch with `AT+GBS?`. (Confirmed)
- Notifications: the owner reported that an FS1 X test notification works. FS1 X posts a normal phone notification and Fastrack Smart World passes it on to the watch. (Confirmed by the owner)
- Watch face: a 410x502 PNG of the FS1 X ribbon was installed with Fastrack Smart World (Watch faces, Custom, Select from Gallery). Fastrack adds the live time and date. The owner saw it on the watch. (Confirmed)
- A photo face replaces the downloaded face on the watch. The Bluetooth transfer is described under "Watch face transfer".
- FS1 X sends no notification command itself. Fastrack's command is described under "Notification to the watch".

## Watch face transfer

Recorded on 30 December 2026 while Fastrack Smart World installed one photo face. FS1 X has sent faces the same way since the owner approved it that day.
Seen = present in the recording. Numbers are big-endian.

Order of events (Seen):

1. App sends a `BG` header with type `01` on `ffb1`. The watch answers on `ffb2` with type `81` and device details.
2. App sends `AT+SUM:20` on `ffb3`. The watch repeats it, then sends `AT+FSS:25,1`. (Meaning is a guess: start)
3. App sends 71 blocks on `ffb1`. The watch answers each with the same header and type `83`.
4. The watch sends `AT+FSS:23,<n>` with n rising. (Matched: it reached 100 when FS1 X sent a face)
5. The watch sends `AT+FSS:25,0`. (Matched: it ends every transfer, but it does not prove the face is shown)

Block header, 20 bytes:

| Bytes | Meaning | Confidence |
|---|---|---|
| 0-3 | `FF FF 42 47` | Seen |
| 4-5 | `01 00` | Seen, meaning unknown |
| 6 | Type. `03` = file block, reply has the top bit set | Seen |
| 7 | `F3` | Seen, meaning unknown |
| 8-9 | Length of data plus 2 | Matches all 71 blocks |
| 10-13 | Position in the file, in steps of 2048 | Matches all 71 blocks |
| 14-15 | Number of blocks | Matches all 71 blocks |
| 16-17 | Block number, from 1 | Matches all 71 blocks |
| 18-19 | Inverted 16-bit sum of bytes 0-17 | Matches all 71 blocks |

Block body: up to 2048 bytes of file, then a 2-byte check. The check is the inverted 16-bit sum of the data with the carry added back. It matches all 71 blocks.
The body is split into pieces of up to 242 bytes. Each piece starts with a 2-byte running total of body bytes sent so far.

The file was 144677 bytes and unpacks to 762168 bytes.

### Inside the face file

Worked out on the laptop from one recorded face. Numbers here are little-endian unless noted.
Matched = checked against every part or picture in that one file. Another face could differ.
`tools/unpack_face.py` does the unpacking.

The file is 373 parts. Each part starts with 32 bytes:

| Bytes | Meaning | Confidence |
|---|---|---|
| 0-3 | `PCBL` | Matched |
| 4-15 | Three numbers: 0, 1, 0 | Seen, meaning unknown |
| 16-19 | Full unpacked size | Matched |
| 20-23 | Position of this part in the unpacked file | Matched |
| 24-25 | Number of parts | Matched |
| 26-27 | Part number, from 0 | Matched |
| 28-29 | Unpacked size of this part, up to 2048 | Matched |
| 30-31 | Packed size of this part | Matched |

The packed data is QuickLZ level 3 (first byte `4F`). All 373 parts unpack to exactly the size they state. (Matched)
Packing them again with the Java version's rules (lookup `(f >> 12) ^ f`, 16 places, 4096 slots) gives the same bytes for all 373 parts. (Matched)

Lotus, sent by FS1 X at 23:23 on 30 December 2026, was reported as installed, but the owner did not see it. (Confirmed)
It was packed by an older FS1 X packer and used other digit sizes and places.
A second Lotus, sent at 00:38 on 31 December 2026 with Fastrack's packing, digit sizes and places, had the same result. So those two were not the whole cause. (Confirmed)
A second Fastrack face, recorded on 31 December 2026, showed a likely cause: the check at 0x74E depends on the creation time, and FS1 X always wrote the value from the first face. (Matched)
With that corrected, the owner reported on 31 December 2026 that faces sent from FS1 X work on the watch. (Confirmed, with the tested sizes and places)
In the recording, the watch counts to 80 while blocks arrive and from 80 to 100 afterwards. Fastrack sends no other face command after the last block. (Seen)

Without Fastrack running, the watch closed the link after 60 seconds, status 19. (Seen once)

Unpacked file:

| Position | Content | Confidence |
|---|---|---|
| 0x000 | 512 bytes of settings | Fixed. The app always writes the same bytes |
| 0x200 | Looks like a Realtek image header, first byte 9 | Fixed. Its meaning is a guess |
| 0x400 | Creation time in seconds (4 bytes, largest byte first, unlike the rest), then the layer list | Matched with the app and the recording time |
| 0x70C | One byte pair per layer: what it shows, then how it is drawn | Matched with the app |
| 0x74C | `C8 00`, then a 2-byte check: the inverted sum of the ten bytes 0x400 to 0x409, so it changes with the creation time | Matched in both recorded faces |
| 0x800 | Name `393-2`, and the base for picture positions | Matched |
| 0x840 | 40 picture positions, counted from 0x800 | Matched |
| 0x8E0 | Pictures, back to back | Matched |
| last 16 bytes | Name and creation time again | Matched with the app |

Pictures have no header of their own. Colour is 16-bit RGB565, big-endian. (Matched: they draw correctly.)

| Pictures | Size | Content |
|---|---|---|
| 0 | 300x367 | Preview |
| 1 | 410x502 | Background |
| 2-15 | 40x60 | 0 to 9, colon, dash, dot, slash |
| 16-29 | 70x26 | Weekdays, Chinese then English, Sunday first |
| 30-39 | 19x26 | Small 0 to 9 |

Layers are 48 bytes each from 0x430. Bytes 12-15 are x and y, 20-23 width and height, 24-25 the first picture. (Matched against the preview layout)

| Layer | x, y | First picture | Shows |
|---|---|---|---|
| 0 | 100, 45 | 2 | Hours |
| 1 | 188, 45 | 12 | Colon |
| 2 | 233, 45 | 2 | Minutes |
| 3 | 120, 129 | 16 | Weekday |
| 4 | 253, 129 | 30 | Day of month |

What a layer can show, from the app: 0 year, 1 month, 2 day, 3 hour, 4 minute, 5 second, 6 AM/PM, 7 weekday, 10 blood oxygen, 11 heart rate, 14 and 15 sleep hours and minutes, 17 battery percent, 28 Bluetooth, 127 steps, 255 nothing.
Only 2, 3, 4, 7 and 255 have been seen working on this watch.

There is no checksum inside the face file. `FaceFile.kt` rebuilds the recorded face with all 762168 bytes the same.
`FaceFile.packets` makes the same 707 Bluetooth packets that Fastrack sent for the recorded face, byte for byte.

## Commands found in the Fastrack app

On 30 December 2026 the Fastrack Smart World app (6.51.0) was read on the laptop to learn how it talks to this watch.
It uses the Fission wear SDK (`com.fission.wear.sdk.v2`). Its service IDs, header layout and checksum are the same as in our recording. (Matched)
A command being in the app does not prove this watch supports it. Of these, FS1 X sends only `0102` and `AT+TFD`, approved by the owner on 30 December 2026.

Header bytes 6-7 are the command number. The reply uses the same number plus 0x8000. This corrects the earlier table, which called byte 6 "type".

| Command | Purpose in the app | Confidence |
|---|---|---|
| `0101` | Hardware information | Seen in our recording, with its reply |
| `0102` | Today's readings | Confirmed: this watch answers with 400 bytes |
| `0110` | Daily reports between two times | From the app |
| `0112` | Sleep reports | From the app |
| `0180` | Heart rate history | From the app |
| `0401` | App notification, 240 bytes | Confirmed. A message sent straight from FS1 X showed on the watch (owner, 1 January 2027) |
| `03F3` | Watch face file block | Seen in our recording |
| `AT+TFD` | Find the watch | Confirmed. The watch calls out (owner, 1 January 2027) |

Reading today's values (`0102`), for `ffb1`: `FF FF 42 47 01 00 01 02 00 00 00 00 00 00 00 00 00 00 FD 74`.
The reply comes on `ffb2` as a header, then pieces that each start with a 2-byte running total. (`0101` replies this way. Seen)

Reply body, little-endian. Positions come from the app. Units are not known for certain.
First tests on the watch, 30 December 2026: steps read 0, then 54 eight minutes later. (Matched, to be compared with the watch screen)
Only bytes 0-4, 8, 12 and 20 held anything. Heart rate, oxygen and sleep were empty, so their positions are not checked.
Byte 92 was 0 while `AT+GBS?` said 79, so this watch does not fill in the battery there.

| Bytes | Meaning |
|---|---|
| 4-7 | Steps |
| 8-11 | Calories |
| 12-15 | Distance |
| 26 | Heart rate |
| 28, 29 | Highest and lowest heart rate |
| 62 | Blood oxygen |
| 92 | Battery in the app, empty on this watch |
| 140, 141 | Sleep hours and minutes |

## Realtek information block (`d0ff`)

`FFF1`: `0B 01 1D 00 80 01 00 F7 00 00 00 00 00`. The first byte is probably chip type 0x0B. (Guess)

`FFF3`: `14 00`. Not decoded.

`FFF4` decodes cleanly as nine image IDs with sizes. The column meaning is a guess based on the pattern.
`FFE0` decodes as ten image IDs with four version bytes each.

| Image ID | Size | Version bytes |
|---|---|---|
| 0x2790 | not listed | 01 00 00 00 |
| 0x2791 | 8 KB | 02 30 14 00 |
| 0x2793 | 1536 KB | 40 10 80 66 |
| 0x2794 | 128 KB | 19 01 00 01 |
| 0x2795 | 384 KB | 19 01 00 01 |
| 0x2796 | 8 KB | 01 00 01 1F |
| 0x2797 | 40 KB | 06 3D 68 00 |
| 0x2798 | 200 KB | 01 00 01 1F |
| 0x279C | 104 KB | 02 F0 22 00 |
| 0x279D | 164 KB | 02 60 1A 00 |

Listed total: 2572 KB. Graphics and watch faces may be stored elsewhere.

## Open questions

1. Exact chip model.
2. Whether updates are encrypted or signed on this watch.
3. Whether the original firmware can be backed up and restored.
4. The watch-face format for 410x502.
5. Whether binding to a new app clears data on the watch.

## Safety

Do not write to `FFD1`, `6387` or `6487`. Do not send firmware or faces made for another watch.

## Notification to the watch

Recorded on 31 December 2026 with four made-up notifications sent through Fastrack. The owner approved it for FS1 X that day. FS1 X has not sent it to the real watch yet.

Header on `ffb1`: `FF FF 42 47 01 00 04 01 00 F0`, eight zero bytes, then the check `FC 82`. The watch answers with type `84`. (Seen)
The body is 240 bytes, split into pieces like a face block:

| Bytes | Meaning | Confidence |
|---|---|---|
| 0-3 | Time in seconds, little-endian | Matched in all four |
| 4-17 | Zero in all four | Meaning unknown. One of them may choose the app icon (guess) |
| 18-19 | Text length in bytes, little-endian, 200 when Fastrack cut the text. Only values up to 200 were seen, so byte 19 was always zero | Matched in all four |
| 20-39 | Zero in all four | Meaning unknown |
| 40-239 | Text as UTF-8: title, `: `, a new line, then the message. Fastrack cuts long text and adds `...` | Matched in all four |

Fastrack left out an emoji and Hindi vowel signs, but kept Hindi letters. (Seen once)

## Staying connected

FS1 X sends none of the commands in this section. The owner has not approved them.

- On 31 December 2026 Fastrack sent nothing for over three minutes and the link stayed open, so the watch does not need a regular message. (Seen once)
- On 1 January 2027 FS1 X stayed connected for over ten minutes while Fastrack was running in the background. (Seen once)
- When it connects, Fastrack sends `AT+SPS:AND` (the phone is Android), `AT+GST?`, `AT+BDQ:<key>`, `AT+MTU?` and `AT+MTU:244`. (Seen once)
- The Fastrack app code calls the `BDQ` value the bind key. Here it is eight digits with a comma in the middle. The watch answered with a single digit. (Matched)
- The app sends the saved key again if the watch's answer to one of its questions is not `0`. (Matched)
- The watch probably closes the link after 60 seconds when no key was given. (Guess)
- A different key may pair the watch to a new owner or stop Fastrack working. Only the key already in use should ever be tried. (Guess)

The key is private. Never write it into code, logs or these notes.

## Moving watch faces

The owner approved sending moving faces on 31 December 2026. The first was sent that day, and the watch reported it installed.
The owner reported that the two moving pictures work on the watch. (Confirmed: a seconds layer is redrawn. Its exact rhythm was not measured)
The owner does not want small moving extras. They want the ribbon itself to move.

- The Fastrack app has a video face builder (`getVideoDialBinFile`), but it is in the code for HiSilicon watches. The builder for Realtek watches makes one still background with number, weekday and status layers. (Matched)
- So a video face made by that code must not be sent to this watch.
- The layer list has a value for seconds (5). The watch redraws that layer, so ten small pictures used as its digits move. (Confirmed on 31 December 2026)
- FS1 X no longer makes that face. `FaceFile.checked` refuses it.
- "My layout" in Studio uses other picture sizes and places, within the accepted size. `FaceFile.checked` already allows these. Not seen on the watch yet.

### A moving ribbon

FS1 X can build this face ("Moving" in Studio). The owner approved it on 1 January 2027 after seeing the preview, the new bytes and the risk. It was sent that day, and the watch reported it installed and still answered afterwards. The owner confirmed that it moves on the watch. They also found it small, centred and less smooth than in Studio.

This comes from reading the watch's own program, version V1.18, for the 410x502 screen. The copy was already on the phone, left by the Fastrack app.
It was only read. Never send it to the watch and never add it to git.

- A layer of kind 5 is a loop of pictures. The watch adds a counter to the layer's first picture number. (Matched in the watch program)
- The background is the first layer. Its settings begin at 0x400. (Matched in the watch program and in recorded faces)
- A row of a compact picture is a list of runs. Each run has one byte for how many colours, one byte for how often each is repeated, then the colours. A table of 4-byte row starts comes first. (Matched in the watch program)
- The watch clears its drawing memory before each part of the screen, and skips black in repeated runs. (Matched in the watch program)
- The watch draws layers in order, so the numbers come after the moving background. (Matched in the watch program)
- The watch unpacks a face into 0x180000 bytes, and nothing was found that checks the unpacked size. A bigger face could damage what is stored after it. (Matched in the watch program)
- FS1 X therefore stays within 762168 bytes unpacked, the size already accepted.

- When the first layer is an ordinary background, the watch puts a layer of its own in front and moves the others back. The first pair of "shows" and "kind" bytes stays behind as a copy. (Matched in the watch program)
- So a loop must never be the first layer. The watch would take the length of the loop from its own layer, which is zero, and divide by it. (Matched in the watch program)

The moving face is the accepted still face with one more layer after the background. The number layers and their pairs move back by one place.
The other differences are the picture count, the picture table and the pictures.

| Byte | Value | Meaning |
|---|---|---|
| 0x41F | 01 | The plain background is stored compact |
| 0x444 | 9A 01 F6 01 | The new layer is 410x502 |
| 0x448 | 28 00 00 00 | Its first picture is number 40 |
| 0x44E | 01 01 | The picture is in this face, and stored compact |
| 0x450 | C8 00 | 200 ms for each picture. The watch accepts 200, 250, 500 and 1000 |
| 0x452 | up to 2E 00 | How many pictures are in the loop |
| 0x70E | FF 05 | The new pair: shows nothing, kind is a loop |

The pictures play there and back. Each is stored once, and the table points to it twice.
Whether the watch keeps up with five pictures a second is unknown. (Guess: it does, because its own pictures can use the same compact form)

### Hands

Read from Fastrack's builder `FissionCustomDialUtil.getBigDiaInfoBinDataV2`. Nothing in this part has been sent to the watch.

- How a layer is drawn: 0 not used, 1 still picture, 2 number, 3 text, 4 picture chosen by value, 5 loop, 6 clock pointer, 7 normal pointer. (Matched with the app)
- Faces with hands use kind 6 for hours, minutes and seconds, and set the top bit of byte 0x74B. (Matched with the app)
- A hand is one picture with a centre point, a margin and a background colour. (Matched with the app and the watch program)

More was read from the watch's own program, version V1.18. (All matched in the watch program, none of it seen on the watch yet)

- The first layer of kind 6 is the hour hand, the next is the minute hand and the third is the second hand.
- The hour hand also moves with the minutes, and the minute hand with the seconds.
- The watch turns the picture itself about a centre point. Black is see-through. Each dot is blended with the next dot in the row, so the last column must be black.
- The watch's own program holds two hands in the same form: 20x122 with the tip 115 rows above the centre, and 24x207 with the tip 194 rows above it. Both turn about 205,251.
- The top bit of 0x74B only changes how some numbers are written. FS1 X leaves it alone.

FS1 X can build faces with hands ("Analog" and "Hybrid"). The owner saw the Orbit preview and approved sending a moving face with hands on 1 January 2027 (`FaceFile.HANDS_APPROVED`). It has not been sent yet. Still faces with hands, and still faces with a compact background, stay locked.
Hands come after the number layers. Places are counted from the start of each 48-byte layer.

| Place | Value for an hour hand | Meaning |
|---|---|---|
| +0x00 | C3 00 88 00 | Left and top before turning |
| +0x08 | 14 00 7A 00 | 20x122 |
| +0x0C | number | Its picture |
| +0x10 | 03 00 | Drawn as a turned picture |
| +0x12 | 01 | The picture is in this face |
| +0x14 | CD 00 FB 00 | Turns about 205,251 |
| +0x18 | 14 00 7A 00 | Size of the picture |
| +0x1C | 73 00 | The centre is 115 rows below the tip |
| +0x20 | 00 00 80 3F 00 00 00 00 | Starts upright |
| pair | FF 06 | Shows nothing, kind is a hand |

Still faces with large numbers can also store their background compact (0x41F is 01). The moving face already does this, but a still face with it has not been sent. It is locked with the hands.

On 1 January 2027 a moving Orbit face with three hands was built on the phone. A separate simulator, written from the watch program, accepted the real file. It was not sent.
With a black background the marks are drawn once on the background, because black in a moving picture is see-through. (Matched in the watch program)

### Filling the screen

From 2.4 FS1 X stretches the light to the edges of the 410x502 screen, makes the numbers larger and moves the light less between pictures.
The watch plays at most five pictures a second, so a face on the watch can never be as smooth as Studio. (Matched in the watch program)

## Settings on the watch

Worked out on 2 January 2027 from our two recordings and the Fastrack app's code. On that day the owner approved the three clock commands and the seven questions, and FS1 X 2.8 can send them. Nothing else here is approved. None has been sent by FS1 X yet.

Sent by Fastrack to this watch on 31 December 2026, each repeated back by the watch (Seen):

| Command | Meaning | Confidence |
|---|---|---|
| `AT+STZ:330` | Time zone in minutes ahead of UTC | Seen, name from the app |
| `AT+SUT:<seconds>` | Clock, as Unix time | Seen, name from the app |
| `AT+SHM:24` | 24-hour clock, 12 for the other | 24 seen, 12 from the app |
| `0300`, 80 bytes | Personal details | Seen, name from the app. Not decoded |
| `0350`, 500 bytes | Five quick replies of 100 bytes | Seen, name from the app |

History that Fastrack asked for and the watch answered, with a start and an end time in header bytes 10-17: `0111` hours, `0113` sleep, `0115` workouts, `0117` sleep now, `0119` own measurements, `0180` heart rate, `0182` oxygen, `0187` stress. Only `0180`, `0182` and `0187` came back with data. (Seen)

Questions that only read a setting. The app builds them like `0102`: the header, nothing else. (From the app, never seen on this watch)

| Question | Reads | Header check | Sets it |
|---|---|---|---|
| `0201` | Alarms | `FD 74` | `0301`, 300 bytes, five alarms |
| `0203` | Sitting reminder | `FD 72` | `0303` |
| `0205` | Drink water | `FD 70` | `0305` |
| `0206` | Do not disturb | `FD 6F` | `0306`, 8 bytes: start, end, on |
| `0207` | Heart checks | `FD 6E` | `0307` |
| `0208` | Raise to wake | `FD 6D` | `0308`, 8 bytes: start, end, on |
| `0209` | Goals | `FD 6C` | `0309`, 40 bytes: four switches, steps at 8, calories at 12, distance at 16, time at 20 |

Weather is `0402`, 56 bytes, seven days of 8. There is no question that reads it back. (From the app)

The safe order for any setting: read it, keep the watch's own bytes as a restore point, change one value, read it again and compare.

## Can the watch's own system be replaced?

Checked on 1 January 2027 by reading the update file for V1.18. Nothing was sent to the watch.

- The chip is a Realtek RTL8763E. The program names it. (Matched)
- The update file carries an RSA-2048 signature at 0x210 and the public key at 0x3A0, with 65537 at 0x4A0. The signature decodes to a complete RSA-PSS form: 190 zero bytes, the marker, then a 32-byte salt. Chance can't produce that. (Matched)
- The SHA-256 at 0x310 is exactly that of the file from 0x330 to the end. (Matched)
- Only the holder of the private key can sign a changed program. FS1 X does not have it.
- Whether the chip refuses an unsigned program is unknown. Finding out means writing to the update channel, and a wrong answer could stop the watch for good. (Not tested, and must not be)
- No public kit for this exact chip and watch was found, and no way to back up or restore the original program over Bluetooth is known.

So the system on the watch stays. FS1 X works on top of it: full faces, moving light, messages, find watch and readings.

### What still needs Fastrack

| Job | FS1 X today |
|---|---|
| Faces, still and moving | Yes |
| Messages to the watch | Yes |
| Find watch, battery, steps | Yes |
| Heart, oxygen and sleep | Read, not compared with the watch yet |
| Staying connected without Fastrack | Not yet. Needs the key `AT+BDQ`, which is not approved |
| Setting the clock, alarms, weather and goals on the watch | No. Each needs its own evidence and approval |
| Calls | The watch does these through the phone's own Bluetooth. (Guess) |
| Updating the watch | No, and FS1 X should never do it |
