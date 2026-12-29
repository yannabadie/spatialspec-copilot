"""Edit plan of the v4 film: 15 shots, a little over two minutes, 1920 x 1080. Twelfth edit, 28 December: the final voice, and
two changes from the last reading (what Gemini says of its 83 mm, the frame of the refusal). From the sign-off on, it is the plan chosen on 26 December (« plan X »).

Shots keep the numbers of the scenario. 10 (museum), 14 (test log), 15 (list of the 17 problems) and 17 (offline zones) are cut, as is 19 (the clamp of
the sixth edit). No network (16) follows the refusal, then the parts pulled apart (9) with the network still off. How the app was built (12, 13, and 20,
the same outline after the correction) comes last, after the product's own story.

Everything is placed on marks of the takes, never on time codes: a new series of takes needs no change here.
- A clip is a run of one file: `at` and `to` are ("mark", offset). Two clips in a row that do not follow each other are a cut.
- A time is a number (seconds from the start of the shot) or ("mark", offset): the overlay then follows the real event. An event that falls
  in a part left out is where the next clip starts.
- A view is (x, y, width) in the 2160 x 2158 source; its height follows from the frame it fills. A change of view of 0 second is a cut.
- A text is at the foot of the picture, on the left, always; "right" after it puts it on the other side, "top" at the head, when the subject is there.
- The voice is a list of sentences: one that names an event starts on it, so that nothing is said before it is seen. A negative number starts it before its shot.
- `gauges` and `names` are drawn on places of the room (drawn.py): they follow the head. `left`: a column without a picture, for the agents' shot;
  `jobs` are its words, one of them with what that agent found, in plain words, `command` the command as the take ran it, word for word, or the render stops.
  `traced`: the words of the public logs of the frozen version that say it; without them, the render stops too.
Picture: 1920 x 960 on top, 120-pixel subtitle band below, as in the v3.1 film.

Gemini's two answers are live (27 December, requests a761748d and 12d695a5).
"""
import json, os
from pathlib import Path

HERE = Path(__file__).resolve().parent
BUILD = Path(os.environ.get("FILM_BUILD", HERE.parents[2] / "lot-film-v4-logs/edit")).resolve()
TAKES = Path(os.environ.get("FILM_TAKES", HERE / "takes")).resolve()
FPS = int(os.environ.get("FILM_FPS", "60"))
W, H, BAND = 1920, 960, 120
LONGEST = 140.0
AUDIO = HERE.parents[1] / "app/src/main/assets/audio"
FROZEN = "1043b68"          # the version of the app in the film
TITLE = "SpatialSpec Copilot, film v4"
COMMENT = os.environ.get("FILM_COMMENT", "Real captures of the PICO Emulator 6.3.1, no headset: the signed app (commit 1043b68) and, for the outline before its correction, an earlier build "
                         "(commit c124756). Both answers of Gemini are live, their wait is shortened. The voice is synthetic: Gemini 3.8 Flash TTS.")

# One take, or several that share its files, for example take3-live1,take3-live2: a part filmed again is in a folder of its own.
GEMINI = os.environ.get("FILM_GEMINI", "take3-live-final-s05,take3-live-final-p2,take3-live-final-ans").split(",")          # shots 5 to 8 and 18
PLAN = os.environ.get("FILM_PLAN", "opening-s01,opening,take2").split(",")              # shots 1, 2, 4 and the start of 5


def facts(take):
    f = TAKES / take / "marks.json"; return json.loads(f.read_text()).get("facts", {}) if f.exists() else {}


def first(takes, file):
    """The first of these takes that has this file."""
    return next((t for t in takes if (TAKES / t / f"{file}.mp4").exists()), takes[0])


def gemini(file): return first(GEMINI, file)
def plan(file): return first(PLAN, file)


# Views in the living room. The head keeps the module at one place of the picture (scenes.at), so a view stays good from take to take.
# At READ: sign x 745 to 1438, y 650 to 843; module x 794 to 1311, y 866 to 1404; Gemini's panel x 1475 to 2032, y 650 to 1560.
OPEN = [(0.0, (60, 600, 1820), 0.0), (0.3, (90, 556, 1760), 8.4)]          # shot 1: the table around the module, then the sign, the module and the two gaps
CLOSE = (40, 605, 1780)                 # shots 2 and 4, from closer: the module is larger, the view a little wider
PRESS = (628, 742, 896)                 # first launch: the quick start card, no word cut on its right, and as little as possible of the panels around it
WINDOW = (700, 858, 890)                # the permission window, without the two plans behind it
TURN = (60, 556, 1900)                  # the whole table
RETURN = (702, 645, 780)                # the sign and the top of the bay, no panel: the plan comes back, then both gaps pass
CONSENT = (1482, 707, 490)              # the request, and under it the first sentence of the consent, whole, nothing under it
AGREE = (1500, 1178, 440)               # `Turn on` and `Keep offline`, not the two plans under them
SENTENCE = (1450, 655, 620)             # the request and `GEMINI ON`, never the code under them
ASK = (1500, 709, 464)                  # `Ask Gemini` beside the request it sends
COUNTER = (1440, 665, 680)              # the request, then the app's own counter while Gemini answers
SENTENCE_2 = (1450, 640, 600)           # shot 8: the request is one line shorter, everything under it is higher
ASK_2 = (1516, 713, 452)
COUNTER_2 = (1440, 643, 680)
ANSWER = (1452, 908, 600)               # the card: LIVE, VERIFIED, the move, the two measures
FRAME = (750, 912, 700)                 # shot 6: the bay and the green frame, from close
GHOST = (600, 622, 1500)                # shot 6, wide: the whole sign with its two gaps, module, green frame, the card with VERIFIED; the text on the free table
CHECK = (774, 862, 1192)                # the bay, its green frame and the two measures; the panel stops above `Rev A` and `Rev B`; the text under the module
APPROVE = (740, 852, 900)               # the same from closer, down to `Apply`: the press and the move in one picture
MOVED = (715, 905, 770)                 # the bay at its new place, no panel; the sign comes next
CLEAR = (1500, 1232, 500)               # « 5 of 5 parts clear » and `Export Sign-Off`
SIGNED = (640, 600, 920)                # the sign-off card, large
REFUSAL = (1376, 938, 764)              # the check when it is refused: 5.0 → 83.0, asked 110, NOT MET
NO_NETWORK = (1440, 660, 672)           # shot 16: the head of the panel, the request and what the app answers, never the code under them; then the answer from closer
MESSAGE = (1514, 766, 452)
RED = (750, 655, 1400)                  # the red sign, the red frames and the card; never the panel of the part on the left, which still shows the approved plan
SLIDER = (1497, 1296, 515)              # shot 9: the slider that the hand pulls and its value, from close
SPREAD = (674, 905, 790)                # then the parts, from close, without the panel
STOPPED = (230, 672, 1840)              # then, from the left, the line around the table
SMALL = [(0.0, (440, 515, 1640), 0.0), (0.2, (340, 425, 1800), 5.5)]          # shot 11: sign, module and the small table
TURNED = (552, 395, 1300)               # shot 12: the module crosses the frame when the head moves; the right part of the frame
OUTLINE = (190, 716, 1880)              # shot 13: the bare table and the wrong outline
EDGE = (690, 1180, 1000)                # then, in 13 and 20, the edge where the distance is measured: the same frame on both builds
CLOSING = (0, 622, 1500)                # the card on the left covers nothing


def say(text, *lines, at=0.25):
    """One sentence of the voice: when it starts, what is said, and its subtitles (the same words, cut in lines)."""
    return at, text, list(lines) or [text]


HOW = "How it was built"
SLOW = {"s05_agree", "s06_applied"}          # the presses where a person decides: their ring takes a second, the others half of it

SHOTS = [
    dict(n=1, dur=9, voice=[say("This docking module fits on your table. But inside, a cable needs thirty millimetres to bend, and it gets nineteen and a half.",
                                "This docking module fits on your table.", "But inside, a cable needs 30 millimetres to bend,", "and it gets 19.5.")],
         clips=[dict(take=plan("s01"), file="s01", at=("s01", 0.2))], views=OPEN,
         texts=[(0.0, 2.8, "A docking module at true size"), (3.0, 9, r"Inside, a cable needs 30 mm\Nto bend. It gets 19.5.")],
         gauges=[dict(draw="cable", at=(0, 9), put=(8, 40, 50), size=40, label=r"cable gap {\1c&HFFFFFF&}19.5 mm")],
         names=[dict(at=(0, 9), text="core", on=(0.0, 0.012, 0.07)), dict(at=(0, 9), text=r"avionics\Nbay", on=(-0.166, 0.07, 0.034))]),
    dict(n=2, dur=5, voice=[say("SpatialSpec Copilot checks the plan in your room.")],
         clips=[dict(take=plan("s02"), file="s02", at=("s02", 0.4))], views=[(0.0, CLOSE, 0.0), (0.0, (20, 560, 1860), 5.0)],
         tags=[(0.0, 5, r"{\fs44}SpatialSpec Copilot\N{\fs28\b0\1c&HFFFFFF&}Filmed on the PICO Emulator")], texts=[(0.2, 5, r"For the engineer\Nwho must make it fit")]),
    # The hand that slides the module clear of the bowl is not shown any more: five readers of eight did not know why it did.
    dict(n=3, voice=[say("One tap, then I allow access.", at=0.7), say("The app finds the table, and sets the model down at true size.", "The app finds the table,", "and sets the model down at true size.", at=("s03_free", 1.5))],
         clips=[dict(take="take1", file="s03", at=("s03", 0.1), to=("allow", 0.30)), dict(take="take1", file="s03", at=("s03_free", 1.4), len=4.2)],
         views=[(0.0, PRESS, 0.0), (("s03_window", 0.62), WINDOW, 0.0), (("s03_free", 1.4), TURN, 0.0)],
         texts=[(0.1, ("s03_window", 0.95), "First launch: one tap, then Allow"), (("s03_free", 1.5), 99, r"At true size,\Non the table")]),
    dict(n=4, voice=[say("Grab the avionics bay and pull. The number follows."), say("The cable gap passes. The LiDAR gap is still short.", at=("s04_result", 0.0))],
         clips=[dict(take=plan("s04"), file="s04", at=("s04", 0.2), to=("s04_result", 3.85))], views=[(0.0, CLOSE, 0.0), (("s04_result", 0.2), (170, 595, 1600), 2.6)],
         texts=[(0.3, ("s04_result", 0.0), r"Pull the avionics bay:\Nthe cable gap follows"), (("s04_result", 0.1), 99, r"Cable gap: 19.5 → {cable} mm.\NLiDAR gap: still short.")],
         gauges=[dict(draw="lidar", at=(("s04_result", 1.5), 99), points=(-0.014,), put=(6, -14, 10), size=40, label=r"LiDAR gap {\1c&HFFFFFF&}5 mm")], names=[dict(at=(("s04_result", 1.5), 99), text="LiDAR", on=(0.0, 0.196, 0.03))]),
    # The person puts the plan back, in the same take as the pull: the sign goes on from the number of shot 4. Gemini and the check start from this plan in any case
    # (ProposalVerifier.kt). Then the consent, in a take of its own, long enough to be read, and the take where Gemini answers: same plan, same place, same view.
    dict(n=5, voice=[say("Now I ask Gemini for both, with margin. It starts from the original plan.", "Now I ask Gemini for both, with margin.", "It starts from the original plan.", at=0.05),
                     say("Gemini stays off until I agree. No picture of my room leaves.", "Gemini stays off until I agree.", "No picture of my room leaves.", at=("s05_on", 4.02)),
                     say("It gets the sizes and the rules, and must find the move itself.", "It gets the sizes and the rules,", "and must find the move itself.", at=("s05_agree", 1.6))],
         clips=[dict(take=plan("back"), file="back", at=("back_press", -0.05), to=("back_press", 2.3)),
                dict(take="consent", file="consent", at=("s05_on", 1.52), to=("s05_agree", 2.3)),
                dict(take=gemini("s05"), file="s05", at=("s05_ready", 0.0), to=("asked_1", 1.1)), dict(take=gemini("s05"), file="s05", at=("asked_1", 1.1), to=("asked_1", 4.7), speed=2),
                dict(take=gemini("s05_ans"), file="s05_ans", at=("s05_ans", 0.4), to=("s05_ans", 0.9))],
         views=[(0.0, RETURN, 0.0), (("s05_on", 1.52), CONSENT, 0.0), (("s05_on", 1.6), (1487, 709, 484), 3.8), (("s05_agree", -1.3), AGREE, 0.0), (("s05_agree", 0.31), SENTENCE, 0.0), (("s05_ready", 0.0), ASK, 0.0), (("asked_1", 0.4), COUNTER, 0.0), (("s05_ans", 0.4), ANSWER, 0.0)],
         texts=[(("back_press", 0.22), ("s05_on", 1.52), r"Each request starts again\Nfrom the original plan"), (("asked_1", 1.1), ("s05_ans", 0.9), "The wait: ×2 speed, then a cut")]),
    dict(n=6, voice=[say("Gemini proposes a move.", at=0.2), say("The green frame shows where the bay would go. The app measures it: both gaps would pass.", "The green frame shows where the bay would go.", "The app measures it: both gaps would pass.", at=("s05_ans", 2.9)), say("The AI proposes. The ruler decides.", at=("s06", 5.1)), say("I approve, and the part moves.", at=("s06_applied", -0.15))],
         clips=[dict(take=gemini("s05_ans"), file="s05_ans", at=("s05_ans", 0.9), to=("s05_ans", 3.0)), dict(take=gemini("s06"), file="s06", at=("s06", 0.0), to=("s06_applied", 0.0)),
                dict(take=gemini("s06"), file="s06", at=("s06_applied", 0.0), to=("s06_applied", 0.8), speed=0.5), dict(take=gemini("s06"), file="s06", at=("s06_applied", 0.8), to=("s06_applied", 3.9))],
         views=[(0.0, ANSWER, 0.0), (("s06", 0.0), FRAME, 0.0), (("s06", 2.35), GHOST, 0.0), (("s06", 4.75), CHECK, 1.2), (("s06_applied", -1.9), APPROVE, 1.1), (("s06_applied", 1.2), MOVED, 1.0)],
         tags=[(("s06_applied", 0.0), ("s06_applied", 0.8), "×½ speed")],
         texts=[(("s06", 2.45), ("s06", 4.75), r"Green frame:\Nwhere Gemini would\Nmove the bay"), (("s06", 4.9), ("s06_applied", -0.6), r"The AI proposes.\NThe ruler decides."),
                (("s06_applied", -0.4), ("s06_applied", 1.35), "I approve: the bay moves"), (("s06_applied", 1.6), 99, "Moved. Cable gap: 19.5 → 45.0 mm")]),
    dict(n=7, voice=[say("Both gaps pass: five parts of five are clear. I export the sign-off, for the engineer who will build it.", "Both gaps pass: five parts of five are clear.", "I export the sign-off,", "for the engineer who will build it.", at=-0.6)],
         clips=[dict(take=gemini("s06"), file="s06", at=("s07", 0.0), to=("s07_end", 0.1))], views=[(0.0, RETURN, 0.0), (1.3, CLEAR, 0.0), (("s07_open", 0.42), SIGNED, 0.0)]),
    dict(n=8, voice=[say("From the original plan again, I ask for a hundred and ten millimetres above the avionics bay, more than the design allows.", "From the original plan again, I ask for 110 millimetres", "above the avionics bay, more than the design allows."),
                     say("Gemini reaches eighty-three at best, and says so. The app measures the same. Nothing to apply.", "Gemini reaches 83 at best, and says so.", "The app measures the same. Nothing to apply.", at=("answer_2", 0.2))],
         clips=[dict(take=gemini("s08"), file="s08", at=("s08", 0.0), to=("asked_2", 1.2)), dict(take=gemini("s08"), file="s08", at=("asked_2", 1.2), to=("answer_2", -0.5), speed=5),
                dict(take=gemini("s08"), file="s08", at=("answer_2", -0.5), to=("answer_2", 7.6))],
         views=[(0.0, SENTENCE_2, 0.0), (0.2, (1458, 652, 560), 4.4), (("asked_2", -0.6), ASK_2, 0.0), (("asked_2", 0.4), COUNTER_2, 0.0), (("answer_2", 0.11), REFUSAL, 0.0), (("answer_2", 4.3), RED, 0.0)],
         texts=[(("asked_2", 1.2), ("answer_2", 0.1), "The wait: ×5 speed"), (("answer_2", 0.35), ("answer_2", 4.3), "Asked 110 mm. Best: 83.", "right"), (("answer_2", 4.4), 99, "83.0 mm at best, not 110")]),
    # The same state goes on: the approved plan, the refused request in the field. The network stays off through both shots.
    dict(n=16, voice=[say("No network? Everything but live Gemini keeps working.", "No network?", "Everything but live Gemini keeps working.", at=0.2)],
         clips=[dict(take="take4", file="s16", at=("s16_message", -1.7), to=("s16_message", 3.0))], views=[(0.0, ASK_2, 0.0), (("s16_message", 0.25), NO_NETWORK, 0.0), (("s16_message", 0.9), MESSAGE, 1.4)],
         texts=[(0.0, ("s16_message", 0.0), r"Network off.\NI ask again.")]),
    dict(n=9, voice=[say("Pull the parts apart: the edge of the table stops them.")],
         clips=[dict(take="apart", file="apart", at=("apart_pull", 0.55), to=("apart_edge", 0.55)), dict(take="apart", file="edge", at=("edge", 0.5), len=3.0)],
         views=[(0.0, SLIDER, 0.0), (("apart_pull", 1.95), SPREAD, 0.0), (("edge", 0.5), STOPPED, 0.0)],
         tags=[(("apart_pull", 1.95), ("edge", 0.5), "Network still off", "low")], texts=[(("edge", 0.6), 99, "Stopped by the table")]),
    dict(n=11, voice=[say("Same module, smaller table: too wide. A flat screen would never know.", "Same module, smaller table: too wide.", "A flat screen would never know.")],
         clips=[dict(take="take5", file="s11", at=("s11", 0.1), len=5.9)], views=SMALL, texts=[(0.2, 99, r"Another room:\Na 32 cm table")]),
    # How it was built. One take, not cut: the command, the head that moves along the table when the voice says « drives », the picture it saves.
    dict(n=12, left=768, voice=[say("AI agents built this app in a loop:", at=0.15), say("one writes, one tries to prove it wrong, one drives the emulator through PICO C L I.", "one writes, one tries to prove it wrong,", "one drives the emulator through PICO CLI.", at=2.95)],
         clips=[dict(take="take6", file="s12", at=("s12_enter", -3.64), to=("s12_shot", 1.0))], views=[(0.0, TURNED, 0.0)],
         tags=[(0.0, 99, r"{\fs44}" + HOW)], jobs=[(2.95, "WRITES"), (3.85, "CHECKS", "Told “do not apply”, the app", "applied it. Caught and fixed."), (5.45, "DRIVES")],
         traced=[dict(source="docs/agent-workflow-logs/SUMMARY.md", has="\"Do not apply Rev B\" executed Rev B")],
         command=(("s12_enter", 0.0), 99, ["pico-cli camera move", '  --text "slowly move', '  right 0.3 meters"', "  --screenshot table.png"]), photo=[dict(at=(("s12_shot", 0.0), 99), text="table.png saved")]),
    # The wrong outline stays while the voice says why; the right one comes on « Fixed ».
    dict(n=13, voice=[say("Every test was green. Then one agent checked a screenshot against the room's own data: the outline was twenty-five point six centimetres off.",
                          "Every test was green. Then one agent checked a screenshot", "against the room's own data:", "the outline was 25.6 centimetres off."), say("The code measured from the wrong origin.", at=8.45)],
         clips=[dict(take="take7-old", file="s13", at=("s13", 0.4), len=10.6)], views=[(0.0, OUTLINE, 0.0), (7.2, EDGE, 1.8)],
         tags=[(0.0, 99, r"{\fs44}" + HOW + r"\N{\fs30\b0\1c&HFFFFFF&}earlier build, 17 December")], texts=[(0.3, 99, r"The app drew its outline\Nbeside the table")],
         gauges=[dict(draw="apart", frame="room", at=(0.3, 99), points=((0.1206, 0.545, 0.0477), (0.1206, 0.548, 0.3037)), label="25.6 cm", put=(4, 64, 0), size=60)]),
    dict(n=20, fade_out=0.3, voice=[say("Fixed.", at=0.15)],
         clips=[dict(take="take7-new", file="s13", at=("s13", 8.4), len=3.9)], views=[(0.0, EDGE, 0.0)],
         tags=[(0.0, 99, r"{\fs44}" + HOW + r"\N{\fs30\b0\1c&HFFFFFF&}this build")], texts=[(0.0, 99, r"Fixed\N{\fs32\b0\1c&H47B5FF&}1 of 17 problems the agents caught, each with its trace")],
         one_of=dict(source="docs/agent-workflow-logs/SUMMARY.md", count=17, row=1, starts="Table contour drawn 25.6 cm too close to the viewer")),
    dict(n=18, dur=5.8, voice=[say("Recorded on the PICO emulator, without a headset. Your room is part of the spec.", "Recorded on the PICO Emulator, without a headset.", "Your room is part of the spec.", at=0.15)], fade_in=0.3,
         clips=[dict(take=gemini("s18"), file="s18", at=("s18", 0.3))], views=[(0.0, CLOSING, 0.0)],
         card=["SpatialSpec Copilot v1.1", "github.com/yannabadie/spatialspec-copilot", "Recorded on the PICO Emulator 6.3.1, no headset", "Live model: gemini-4-neon", "White rings and orange lines: drawn in the edit", "Synthetic voice: gemini-3.8-flash-tts"]),
]

assert [s["n"] for s in SHOTS] == [*range(1, 9), 16, 9, 11, 12, 13, 20, 18]
