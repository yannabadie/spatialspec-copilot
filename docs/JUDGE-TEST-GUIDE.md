# Guide for judges

Once the app is installed, the short way needs no network. Then, if you like: the AI live, and two more rooms. The buttons, the commands and the log lines are in the [reference](REFERENCE.md).

## The short way

You need:

- PICO CLI 1.0.0 or later, on [Node.js](https://nodejs.org) 20 or later: `npm install -g @picoxr/pico-cli@1.0.1`. You can also do [without it](REFERENCE.md#without-pico-cli);
- PICO Emulator 6.3.1, open: [how to start it](REFERENCE.md#start-the-emulator);
- `SpatialSpec-Copilot-v1.2-release.apk`, from the [v1.2 release page](https://github.com/yannabadie/spatialspec-copilot/releases/tag/v1.2): 34,199,722 bytes, SHA-256 `fbf02509be61e20eff210f294a19809f33b1fa6572e5e2db0a0d7fba6c7983cd`.

In the folder of that file:

```bash
pico-cli emulator config set background livingroom_day
pico-cli camera reset
pico-cli app install SpatialSpec-Copilot-v1.2-release.apk --replace
pico-cli app launch com.yannabadie.spatialspeccopilot
```

Two gaps of this module are too small. The cable between the black box and the blue column needs 30 mm to bend, and it has 19.5. To take a part with the mouse, hold the button down on it.

| Do this | You should see |
|---|---|
| Press **Place it on my table**, then **Allow** | A few seconds later, `↓ Look down at your table` |
| Look down, a little to the right: run `pico-cli camera move --text "turn right 12 degrees then look down 50 degrees"`, or use the mouse | The module on the coffee table, under its sign: `2 gaps are too small`. The numbers stand beside the gaps, in red: `19.5 mm` and `5.0 mm` |
| Pull the black box slowly to the left, until its number is green | The number follows your hand. It turns green at 30 mm |
| Press **Start again**: the box goes back. Take the blue column, and slide the whole module to the left until it stops | `The module stops at the edge` |
| Press **Replay a recorded answer**, then **A gloved hand must fit between the black box and the blue column.** | `NOT HERE`. The AI's answer is right for both gaps, but the box would go past the edge of the table. That piece is red, with its length beside it, and **Apply** is grey |
| Slide the whole module the way the white arrow shows | The app measures the same answer again on the way. As soon as it fits, the red goes away: `This answer works` |
| Press **Apply** | The box goes to its frame: `Done. The box has moved.` |
| Press **Start again**, **Replay a recorded answer**, then **Ask for too much: 110 mm** | `This cannot be done`. The card says how far the design goes: `83.0 mm is the most this design allows`. There is no **Apply** |

These answers came from `gemini-4-neon` on 22 and 28 December 2026. The app measures them again each time.

## Ask the AI yourself

This part needs a network. The [privacy policy](../PRIVACY.md) says what is sent, and what is kept. The emulator can start in airplane mode. These commands, with `adb` from the [Android SDK Platform-Tools](https://developer.android.com/tools/releases/platform-tools), put it on the network and show its date:

```bash
adb shell cmd connectivity airplane-mode disable
adb shell svc wifi enable
adb shell date
```

The date must be today's: a wrong one breaks the connection.

1. Press **Close**, then **Ask the AI**. Read what will be sent, and press **Turn on**. If the sentences come at once, the AI is already on, from an earlier use.
2. Press the first sentence again. The answer usually takes about 20 seconds, and your hands stay free.
3. Read its first line, for example `The AI assumed 50 mm for a gloved hand.` Your sentence had no number: the AI chose one, and it can change each time. In our six tests of this sentence, it went from 50 to 100 mm. Each time, the answer worked where the module arrives, and was refused at the left edge of the table.
4. Not enough for your hand? Press **Too tight? Say how much.** Then press the sentence: its number is selected. Type another one, and press **Ask the AI**.

Good to know:

- **The app checks the geometry, not the meaning.** Read what the AI assumed before you press **Apply**. [What can go wrong](LIVE-COPILOT-DEMO.md#what-can-go-wrong).
- **Without a network**, the card says `No network. Nothing was changed.`, and the same sentences replay their recorded answers.
- **Requests are limited**: 5 in 10 minutes and 20 a day for one network address. The testing instructions of the Devpost page give you a private code. To use it, turn on the AI, then press `‹` above the sentences, or **Close** on an answer. Turn on **Engineer's tools**, open **More**, enter it in `Judge code (optional)`, and press **Save**: the limits are then higher.
- **Turn off the AI** is under the sentences.

## Two more rooms

The same module on another table gets another answer.

1. **Bedroom, side table of 32 cm.** Change the room, and open the app again from its start:

   ```bash
   pico-cli emulator config set background bedroom_day
   pico-cli camera reset
   pico-cli app stop com.yannabadie.spatialspeccopilot
   pico-cli app launch com.yannabadie.spatialspeccopilot
   ```

   The card says `Come closer to your table.` Follow the arrow on the floor, or run:

   ```bash
   pico-cli camera move --text "move left 4 meters then move backward 0.5 meters then turn right 25 degrees then look down 29 degrees"
   ```

   The module takes its place by itself. The sign says `This table is too small`, and by how much. Press **Show only the 2 parts in conflict**: `It holds 2 of 5 parts, at 65% of true size`.
2. **Museum, table of 1 m.** The same four commands, with `museum_day`, then:

   ```bash
   pico-cli camera move --text "turn left 35 degrees then move forward 12.1 meters"
   ```

   Here the module fits. Press **Replay a recorded answer**, then the first sentence: `This answer works`.

The switch **Engineer's tools**, at the foot of the card, opens everything else: exploded views, cuts, computed cases, and exactly what was sent to the AI and what came back. The [reference](REFERENCE.md) describes its buttons.

## If something is different

| You see | Do this |
|---|---|
| No module after **Allow** | It is below your eyes: look down |
| `The app cannot find your table.` | You pressed **Don't allow**. Press **Place it on my table** again, then **Allow** |
| The module is already on the table when the app opens | The app already had the permission, from an earlier opening or an earlier version. Go on with the next step |
| `Come closer to your table.` in the living room | Run `pico-cli camera reset` |
| The table of another room, or `The headset no longer sees your table.` | Stop the app, and launch it again |
| `Unknown command: emulator config set background` | PICO CLI is too old: `npm install -g @picoxr/pico-cli@1.0.1`, or [choose the room in the emulator window](REFERENCE.md#without-pico-cli) |
| The install is refused, with `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | A build signed with another key is there, for example a debug build. Remove it, and its data, with `pico-cli app uninstall com.yannabadie.spatialspeccopilot`. Versions 1.0 and 1.1 can stay |

## What the emulator does not prove

- **No headset has run the app.** Depth sensing, optics, hands, comfort and sound through headphones still have to be checked on a real one.
- **The tables are simulated.** The emulator gives the app the shape of each room as data. No real table has been measured.
- **The open hand on the white arrow is a drawing.** It is flat, and shows where to take the module. The app starts no hand tracking of its own.
- **Gemini has been tested on two gaps of one module.** The app checks each answer against the numbers Gemini wrote down, not against what you meant: [the tests and their limits](LIVE-COPILOT-DEMO.md).

What was run, and on which build: the [release notes of 1.2](submission/APK-RELEASE-NOTES.md#release-notes-12), and [19 captures of the scripted walkthrough](evidence/judge-walkthrough/README.md). Then [the honest boundary](REFERENCE.md#6-honest-runtime-boundary-emulator-631-vs-physical-pico-os-6-headset) and the [engineering notes](ENGINEERING-NOTES.md).
