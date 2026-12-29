#!/usr/bin/env python3
"""Sound track of the edit: voice, app ambience, app sounds placed where the app log says they were played. About -14 LUFS.

Nothing is played: files in, one file out. Adapted from build_room_spec_audio_v2.py.
"""
import json, math, re, subprocess
import takes as T, timing, v4_plan as P

FF = T.FF
VOICE = "highpass=f=70,acompressor=threshold=-22dB:ratio=2.5:attack=8:release=140"          # the same light treatment for every sentence, then one level
VOICE_LUFS = -16.0


def measure(path, chain=""):
    err = subprocess.run([FF, "-hide_banner", "-nostats", "-i", str(path), "-filter_complex", f"{chain}{',' if chain else ''}ebur128=peak=true", "-f", "null", "-"], capture_output=True, text=True, check=True).stderr
    tail = err[err.rfind("Summary:"):]; get = lambda p: float(re.search(p, tail).group(1))
    return dict(integrated_lufs=get(r"I:\s*([-\d.]+) LUFS"), true_peak_dbfs=get(r"Peak:\s*([-\d.]+) dBFS"))


def app_sounds(shots):
    """[(film second, file, level in dB)]. A piece that runs faster keeps no sound: there would be too many of them. In a slower one each
    sound starts with its picture and is heard as it was."""
    out = []
    for s in shots:
        for p in s["pieces"]:
            if p["speed"] > 1: continue
            for at, name, gain in T.sounds(p["take"], p["file"], p["src"], p["dur"] * p["speed"]): out.append((round(p["at"] + at / p["speed"], 3), name, round(20 * math.log10(max(gain, 0.05)) - 9, 1)))
    return out


def main():
    shots = timing.build(); total = shots[-1].end; cues = app_sounds(shots); inputs = []; graph = []; labels = []; gains = []
    def add(options, name, chain): inputs.extend([*options, "-i", str(name)]); i = len(labels); graph.append(f"[{i}:a]aresample=48000,aformat=sample_fmts=fltp:channel_layouts=stereo,{chain}[a{i}]"); labels.append(f"[a{i}]")
    for s, i, t, *_ in timing.voices(shots, timing.spoken()):          # one gain for a whole sentence: its level does not move while it is said
        ms = round(t * 1000); wav = P.BUILD / f"voice/s{s['n']:02d}-{i + 1}.wav"; gain = VOICE_LUFS - measure(wav, VOICE)["integrated_lufs"]; gains.append(round(gain, 1))
        add([], wav, f"{VOICE},volume={gain:.2f}dB,alimiter=limit=0.63:level=disabled,adelay={ms}|{ms}")
    add(["-stream_loop", "-1", "-t", f"{total + 1.0:.3f}"], P.AUDIO / "amb_orbital_lab_loop.wav", f"atrim=0:{total:.3f},asetpts=PTS-STARTPTS,volume=-15dB,afade=t=in:d=1.2,afade=t=out:st={total - 1.6:.2f}:d=1.6")
    for t, name, level in cues: ms = round(t * 1000); add([], P.AUDIO / name, f"volume={level}dB,adelay={ms}|{ms}")
    graph.append("".join(labels) + f"amix=inputs={len(labels)}:normalize=0:dropout_transition=0:duration=longest,atrim=0:{total:.3f},asetpts=PTS-STARTPTS[mix]"); raw = P.BUILD / "mix-raw.wav"; final = P.BUILD / "final-mix.wav"
    subprocess.run([FF, "-hide_banner", "-loglevel", "error", "-y", *inputs, "-filter_complex", ";".join(graph), "-map", "[mix]", "-t", f"{total:.3f}", "-ar", "48000", "-ac", "2", "-c:a", "pcm_s24le", str(raw)], check=True)
    before = measure(raw); gain = -14.0 - before["integrated_lufs"]
    subprocess.run([FF, "-hide_banner", "-loglevel", "error", "-y", "-i", str(raw), "-af", f"volume={gain:.2f}dB,alimiter=limit=0.84:level=disabled,aresample=48000", "-ar", "48000", "-ac", "2", "-c:a", "pcm_s24le", str(final)], check=True)
    after = measure(final); (P.BUILD / "audio-mix.json").write_text(json.dumps(dict(seconds=total, voice_gains_db=gains, app_sounds=cues, raw=before, gain_db=round(gain, 2), final=after), indent=1) + "\n")
    print(len(cues), "app sounds · voice gains", min(gains), "to", max(gains), "dB ·", after)


if __name__ == "__main__":
    main()
