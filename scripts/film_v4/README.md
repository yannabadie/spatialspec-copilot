# Film v4: how to shoot it again

Nine takes, one script each. A take writes its MP4 files, the app log, the camera path and its marks (what happened, when and where) into
one folder. The edit reads the marks: after a new series of takes, nothing has to be retimed by hand.

## What is real, what is added

- Every picture is a recording of the app on the PICO Emulator. None is generated or retouched. The edit writes on them: texts, subtitles, the
  rings below, the orange lines, and the command of shot 12. The command must be the one written in the marks of the take that ran it, word for
  word. « 1 of 17 problems » is checked in `docs/agent-workflow-logs/SUMMARY.md` of the frozen version. The render stops when they differ.
- **The orange lines and the names on the parts are added in the edit** (`drawn.py`). They stand on places of the room: the two gaps as the app
  measures them (`SpatialSpecModels.kt`), the edge of the table and the outline of 17 December (`docs/evidence/measure_contour.py`). The head pose of each
  picture puts them there, so they follow the head.
- **The light ring is added in the edit.** The emulator does not draw its simulated hand, so nothing would show who acts. Each press and
  each pinch is written in the marks with its place in the picture; `render_v4.py` draws a ring there, at that moment, as screen recorders
  do. While a hand pulls, the ring follows the way written in the mark: the distance that the app wrote in its own log for the bay, the
  known way of the hand for the table.
- Presses are made by the simulated hand: the gaze goes to the button, the fingers close, then open. `Show panels` / `Hide panels` and the scroll
  of a panel go through their accessibility node: they get no ring. In shot 9 the hand pulls the slider, and its ring goes with the knob.
- **Some files are cut inside.** Each cut is a comment « not in the film » in the script of the take. They hide work of the script, never
  an answer of the app: reading the exact request before a real call, emptying the request field after the answer (so that its code does not
  come back over the approval), scrolling to `Export Sign-Off`, putting the head back at its start. In shot 3, the app reads the room between `Allow`
  and the table, and a hand then slides the module clear of the bowl: the film cuts from one to the other and does not show that slide.
- **The lines of the app stand 3.2 cm to the right of the table, in every recording.** The emulator draws the room from the middle of the head and the app
  from the left eye. Measured on ten pictures, head turned from 30 degrees to the right to 9 to the left: the shift turns with the head, and the wood of
  the table is where the app read it, within 0.7 cm. So shots 13 and 20 end on the front edge, where the 25.6 cm was measured: a shift to the side
  hardly shows there.
- **Joins between takes.** Shot 5 is made of four files: the way back to the plan, in the take of the pull (a press on `Rev A, moved`, outside the frame); the consent, in a take of its own that leaves
  it open long enough to be read; then the live take of 27 December, and the card of its answer, recorded a few seconds later because that take stopped too
  early. Same plan, same place, same view. Shots 16, 9 and 12 show the approved plan too: there it comes from the recorded answer, off camera. It is the same
  move as the live one (25.5 mm to the side, 25 mm down). No word of the film says that it is the live answer.
- Shot 9 is made of two files: the hand pulls the slider until the table stops the parts, then the same refused view from the left, without the panels. The first
  file is one pull, shown in two frames: the slider from close, then the parts.
- A passage that runs faster or slower says so on the picture, and a wait that is cut says it too. How long Gemini took is on the card of the answer, not in a
  text of the edit: the two do not count the same thing, and readers saw a contradiction.

## Before

1. Only one person uses the simulator at a time: take the lock, then open the emulator on a hidden display.
2. Every take mutes the emulator and checks it. Nothing to do, but listen once.
3. Load average under 12 (`uptime`; `FILM_LOAD` for another limit). A busy Mac halves the frame rate: 38 to 50 pictures per second at load 4 to 7, 24 to 34 at load 12 to 37. Just before
   filming, each take creates the `silence` folder that the other jobs of this Mac look at, and removes it at the end. It waits
   `FILM_PATIENCE` seconds at most for the load to fall (240 by default).
4. Point the scripts at the signed app and load the settings:

```bash
export FILM_APK=/path/to/the/signed.apk
export FILM_TAKES=/path/to/an/empty/folder
. scripts/film_v4/env.sh
"$ADB" start-server        # our own server on port 5040, never 5037; start it after the emulator, or it does not see it
```

5. Read one picture with the text reader before the first take. macOS loads its model then, which takes up to half a minute; every later
   picture takes a quarter of a second: `python3 -c "import filmlib; print(filmlib.read_text('any.png'))"` from this folder.

## Takes, in this order

| Order | Command | Shots | Gemini calls |
|---|---|---|---|
| 1 | `python3 scripts/film_v4/take1_first_launch.py` | 3 | 0 |
| 2 | `python3 scripts/film_v4/take2_plan.py` | 1, 2, 4 and the start of 5 | 0 |
| 3 | `python3 scripts/film_v4/take3_gemini.py` | 5 to 8, 18, with recorded answers | 0 |
| 4 | `python3 scripts/film_v4/take4_no_network.py` | 16 (its second file, `s09`, is not in the film any more) | 0 |
| 5 | `python3 scripts/film_v4/take5_bedroom.py` | 11 | 0 |
| 6 | `python3 scripts/film_v4/take6_agents.py` | 12 | 0 |
| 7 | `python3 scripts/film_v4/take7_outline.py --build old`, then `--build new` | 13, 20 | 0 |
| 8 | `python3 scripts/film_v4/take8_consent.py` | the consent of shot 5 | 0 |
| 9 | `python3 scripts/film_v4/take9_apart.py` | 9 | 0 |
| 10 | `python3 scripts/film_v4/take3_gemini.py --live --name take3-live1` | 5 to 8, 18, live | 2 |

Render the whole edit from takes 1 to 9 first. Only when every view and every text is right, run the live take: same functions, same head
path, so nothing else changes. Then `export FILM_GEMINI=take3-live1` and render again.

Take 3 has four parts, each with its own files: `request`, `approval`, `refusal`, `closing`. When one of them fails, film it again from the app
as it is, without paying for the others: `--live --name take3-live2 --only refusal`. Take 2 has `--only pull`: the pull, then the way back to
the plan. Give every try its own `--name`: a take empties its folder when it starts. The edit takes a list, `FILM_GEMINI=take3-live2,take3-live1`
or `FILM_PLAN=take2-b,take2`, and reads each file in the first folder that has it.

Shots keep the numbers of the scenario; 10 (museum), 14 (log of the lost table), 15 (list of the problems) and 17 (offline zones) are cut. In the edit, 16
and 9 follow the refusal: the same request again, without a network, then the parts pulled apart. 12, 13 and 20 come last: the product first, then how it was
built. Every take erases the app's data on the emulator; take 7 installs the old build, then the signed one.

## What the scripts know about the emulator

- **Buttons are read in the picture**, on this Mac, by the text reader of macOS (`read_text.swift`, built once): no list of places to
  keep, and `Apply`, which moves with the length of Gemini's sentence, is found like the others. A press by hand (`Take.press`) aims there. If the app
  shows no sign of it, the button is pressed by its label and the marks say so: look for « pinch without effect » after a take.
  Letters under fourteen pixels are misread. `Take.small` then looks for the likeliest word around the place where the button should be.
  « OK » is read « 0K »: never aim at a line that ends with it.
- **The module does not always stop at the same place** when the hand slides it: up to ten centimetres apart when the Mac is busy.
  `scenes.find_module` reads the sign, turns the head to the module, and every pose of the film is counted from there (`module.json`).
- **The panels of the app rest.** They stay where they are while the head is within 15 cm of the place where they settled, and glide
  beyond that. `scenes.go` refuses a filmed move of more than 14.5 cm, so nothing glides in the picture. `scenes.at` keeps the module at one
  place of the picture, so the views of the edit stay good from take to take.
- A press by accessibility node takes half a second when the panel has just been read (`Take.learn`), three seconds otherwise. A button
  below the edge of a panel cannot be pressed: `Take.scroll()` first. Nor can the buttons of a hidden panel.
- The hand (`Hand`) needs the `eye_hand` mode before the app starts. PICO OS makes the ray go about 2.4 times as far as the hand, after
  its first four millimetres.
- A simulated hand moves 15 to 20 times a second, whatever the load of the Mac: so does the part it pulls. `Hand` sends the gaze twelve times less often than
  the hand, which gains a quarter.
- The simulated hand aims from the place where the head was at the start. Buttons are pressed with the head at that place, only turned; the
  pull is made from a place on the line to the bay. In the bedroom, four metres away, the hand finds nothing.
- When the fingers open, the emulator sends one last movement, 300 to 460 pixels long. The app drops it. Take 2 reads the gap in the app log
  all the same, throws the file away if the bay jumped, and starts again (`--tries`, six by default).
- **Panels keep their place in the picture**, wherever the head is: card on the left, sign above the module, Gemini's panel on the right. A slider or a button
  of a panel that is put away does not answer. A refused view (red line) ends when the head moves by more than a few centimetres.
- Take 6 hands the head over to PICO CLI: our pose stream stops and leaves its last pose (`Camera.leave`), PICO CLI reads it and moves from there. The take
  compares the two and says so at the end. `slowly` means three seconds; the move starts about 1.8 second after the command, and the picture is saved about
  two seconds after the move. `move right` follows the head's own right.
- A slide of less than one centimetre does nothing: the first four millimetres of the hand are lost.
- A permission given with `pm grant` while the app runs starts the search for the table at once: the module sits down by itself. For the outline
  (take 7) the app floats the module (`Float Stage`), in both builds: the table is then bare, with its outline around it or beside it.
- A change of room that ends late puts the head back at its start. `Take.launch` sends the pose again, and starts the app once more when
  the table is too far.
- The relay sleeps after a quiet hour and then needs 11.5 seconds to answer. The live take wakes it up with one health check; it is not a
  call to Gemini.
- The settings and the home button leave the app active: it gets no « resume » when the person comes back.
- The nod at the start of each file (1.2 degrees, a quarter of a second) is on purpose: the edit finds it and knows the time of
  the first picture.

## Edit

```bash
export FILM_FPS=60                       # 30 when the takes have fewer than 40 pictures per second
python3 scripts/film_v4/voice_v4.py      # one file per sentence, never played; the trial voice of macOS, or another speaker with FILM_TTS
python3 scripts/film_v4/stills.py out.png s6 s6@s06_applied+0.4      # moments of the edit as the film shows them, without rendering
python3 scripts/film_v4/audio_v4.py      # mix, app sounds placed from the app log
python3 scripts/film_v4/render_v4.py     # --overlays keeps the pictures; --shots 5,6 renders these two again
python3 scripts/film_v4/check_v4.py "$FILM_BUILD"/spatialspec-copilot-film-v4-1080p.mp4
```

The final voice is Gemini 3.8 Flash TTS (Vertex AI), one call per sentence, through `FILM_TTS`. **Transcribe every sentence before you use it**, with a model
that runs on this computer. In the first series of 25, three sentences came back partly in French, « part » was heard « pot » and « the » had become « a ».
The word « one » can sound like « Juan ». The French went away once the style said that everything is spoken in English and nothing translated; five takes
of the next 29 still had a doubtful word, and another take was used. Listen to the finished film in the same way, sounds included, and compare it with the subtitles. Each sentence then gets one steady gain (`audio_v4.py`).

The renderer prints what does not fit: a sentence that runs into the next one, a text shown too briefly, a speed-up that is not
written on the picture, a film over 2 min 20 s. `check_v4.py` also says where the picture stays still for more than four seconds.
Tune the views with `stills.py`, and render when they are right.
Then read its pictures one by one: every overlay must be true at its start, middle and end, every ring must fall on its button, and no
picture on which the film stops may show the bay on its way under « PASS ». The views in `v4_plan.py` never stop on the block of code of
Gemini's panel, and a text goes to the right (fourth element, "right") where the subject is on the left: check both again if a panel of the
app has moved.
