#!/usr/bin/env python3
"""The voice of the edit: one file per sentence, written by macOS `say -o`, or by another speaker. Nothing is played.

    python3 scripts/film_v4/voice_v4.py                       # trial voice
    FILM_TTS='speaker --text {text} --out {out}' FILM_VOICE=its-name python3 scripts/film_v4/voice_v4.py        # one call for each sentence that has changed

`{text}` is the sentence and `{out}` the WAV file to write. A sentence already spoken by the same voice is kept: a change in the plan costs one sentence, not all
of them. The rate is the same for the whole film; the renderer reports a sentence that does not fit, it is never sped up in silence.
"""
import hashlib, json, os, re, shlex, subprocess
from pathlib import Path
import v4_plan as P

FF = os.environ.get("FF", str(Path.home() / ".local/bin/ffmpeg"))
VOICE, RATE, TTS = os.environ.get("FILM_VOICE", "Samantha"), int(os.environ.get("FILM_VOICE_RATE", "178")), os.environ.get("FILM_TTS", "")


def seconds(path):
    err = subprocess.run([FF, "-hide_banner", "-i", str(path), "-f", "null", "-"], capture_output=True, text=True).stderr
    h, m, s = re.findall(r"time=(\d+):(\d+):([\d.]+)", err)[-1]; return int(h) * 3600 + int(m) * 60 + float(s)


def speak(text, raw):
    """The sentence as the voice gives it."""
    if TTS: subprocess.run([w.replace("{text}", text).replace("{out}", str(raw)) for w in shlex.split(TTS)], check=True, stdout=subprocess.DEVNULL)
    else: subprocess.run(["say", "-v", VOICE, "-r", str(RATE), "-o", str(raw), text], check=True)


def main():
    out = P.BUILD / "voice"; kept = P.BUILD / "voice-raw"; out.mkdir(parents=True, exist_ok=True); kept.mkdir(exist_ok=True); lengths = {}; words = asked = 0
    for old in out.glob("s??*.wav"): old.unlink()
    for shot in P.SHOTS:
        lengths[shot["n"]] = []
        for i, (_, text, _) in enumerate(shot["voice"], 1):
            wav = out / f"s{shot['n']:02d}-{i}.wav"; raw = kept / (hashlib.sha256(f"{VOICE}|{RATE if not TTS else TTS}|{text}".encode()).hexdigest()[:16] + (".wav" if TTS else ".aiff"))
            if not raw.exists(): speak(text, raw); asked += 1
            subprocess.run([FF, "-hide_banner", "-loglevel", "error", "-y", "-i", str(raw), "-af",
                            "silenceremove=start_periods=1:start_threshold=-50dB,areverse,silenceremove=start_periods=1:start_threshold=-50dB,areverse",
                            "-ar", "48000", "-ac", "1", str(wav)], check=True)
            lengths[shot["n"]].append(round(seconds(wav), 2)); words += len(text.split())
        print(f"shot {shot['n']:2d}  voice", " + ".join(f"{x:.2f}" for x in lengths[shot["n"]]), "s")
    (out / "voice.json").write_text(json.dumps(dict(voice=VOICE, rate=None if TTS else RATE, words=words, seconds=lengths), indent=1) + "\n")
    print(words, "words ·", round(sum(map(sum, lengths.values())), 1), "s of voice ·", asked, "sentences spoken now")


if __name__ == "__main__":
    main()
