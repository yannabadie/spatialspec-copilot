# Contour vs real table edges — offset table (final signed APK `816cc69a…`)

Camera solved from the TV SCREEN anchor (centre −0.02, 1.55, −3.87 m; half-sizes 1.030 × 0.585 m) and the table silhouette boundary points, with focal 1287.1 px at 2160 px (emulator 80° FOV); cross-checked against the real `HMD_POSE raw=(0,1.650,z)` log. Anchors and contour are compared in the raw room frame after the SDK conversion `content.localSpatialCoordinateSpace.origin.convertTransformFrom(..., null)` (`COORD_CONVERSION rawOriginContent=(0.000,0.000,-0.256)`, table raw z centre −0.416 → displayed −0.672).

| Capture | Recul (HMD raw z) | Solved camera (x, height, z, f px) | Front z (contour vs table 0.055) | Back z (contour vs table −0.885) | Front error | Back error |
|---|---|---|---|---|---|---|
| `04-step-back.jpg` | +1.811 m | (−0.0085 m, 1.6424 m, +1.8047 m, 1287.1 px) | +0.0467 m | −0.8730 m | **−0.83 cm** | **+1.20 cm** |
| `10-new-scan.jpg` | +1.800 m | (−0.0079 m, 1.6477 m, +1.7997 m, 1287.1 px) | +0.0425 m | −0.8792 m | **−1.25 cm** | **+0.58 cm** |

Both final captures are below the 3 cm requirement: max |front| = 1.25 cm, max |back| = 1.20 cm. Ellipse-fit left/right bounds remain 1.7–4.3 cm off (see the note below); the measured criterion is the front/back edges. Raw JSON: `contour-offset-raw.json`; script: `measure_contour.py` (run with the two full-resolution captures as arguments).

## Note of 28 December 2026: the offset to the left and to the right

The line of the app stands 3.0 to 3.4 cm to the right of its place, as seen from the head. Measured on ten pictures of the [signed v1.1 APK](../submission/APK-RELEASE-NOTES.md#release-notes-11), filmed on 27 and 28 December in the living room, with the head turned from 30° to the right to 9° to the left:

- the shift turns with the head, while an error of place in the app would stay fixed in the room;
- the wood of the table is where the app reads it, within 0.7 cm.

The two captures above show the same shift: the centre of the fitted contour is 3.0 and 3.4 cm to the right of the centre of the table.

We deduce that the emulator draws the room from the middle of the head, and the app from the left eye; we found no PICO document that says so. Nothing was measured on a headset.

This note replaces the reason that this page gave before for the left and right bounds: it was wrong.
