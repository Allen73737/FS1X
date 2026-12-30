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
- FS1 X sends no notification command itself. The Bluetooth command Fastrack uses is still unknown.

## Watch face transfer

Recorded on 30 December 2026 while Fastrack Smart World installed one photo face. FS1 X has never sent any of this.
Seen = present in the recording. Numbers are big-endian.

Order of events (Seen):

1. App sends a `BG` header with type `01` on `ffb1`. The watch answers on `ffb2` with type `81` and device details.
2. App sends `AT+SUM:20` on `ffb3`. The watch repeats it, then sends `AT+FSS:25,1`. (Meaning is a guess: start)
3. App sends 71 blocks on `ffb1`. The watch answers each with the same header and type `83`.
4. The watch sends `AT+FSS:23,<n>` with n rising. (Guess: progress in percent)
5. The watch sends `AT+FSS:25,0`. (Guess: finished)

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

The file was 144677 bytes and starts with `PCBL`. It holds many smaller `PCBL` parts, probably digits and the background. (Guess)
The layout and compression inside `PCBL` are not decoded, so FS1 X cannot build a valid file yet.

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
