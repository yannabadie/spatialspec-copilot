# Contour vs real table edges — offset table (final signed APK `816cc69a…`)

Camera solved from the TV SCREEN anchor (centre −0.02, 1.55, −3.87 m; half-sizes 1.030 × 0.585 m) and the table silhouette boundary points, with focal 1287.1 px at 2160 px (emulator 80° FOV); cross-checked against the real `HMD_POSE raw=(0,1.650,z)` log. Anchors and contour are compared in the raw room frame after the SDK conversion `content.localSpatialCoordinateSpace.origin.convertTransformFrom(..., null)` (`COORD_CONVERSION rawOriginContent=(0.000,0.000,-0.256)`, table raw z centre −0.416 → displayed −0.672).

| Capture | Recul (HMD raw z) | Solved camera (x, height, z, f px) | Front z (contour vs table 0.055) | Back z (contour vs table −0.885) | Front error | Back error |
|---|---|---|---|---|---|---|
| `04-step-back.jpg` | +1.811 m | (−0.0085 m, 1.6424 m, +1.8047 m, 1287.1 px) | +0.0467 m | −0.8730 m | **−0.83 cm** | **+1.20 cm** |
| `10-new-scan.jpg` | +1.800 m | (−0.0079 m, 1.6477 m, +1.7997 m, 1287.1 px) | +0.0425 m | −0.8792 m | **−1.25 cm** | **+0.58 cm** |

Both final captures are below the 3 cm requirement: max |front| = 1.25 cm, max |back| = 1.20 cm. Ellipse-fit left/right bounds remain 1.7–4.3 cm off because the side arcs are occluded and the contour footprint (1.56 × 0.93 m) differs slightly from the plane-anchor width (1.58 × 0.95 m); the measured criterion is the front/back edges. Raw JSON: `contour-offset-raw.json`; script: `measure_contour.py` (run with the two full-resolution captures as arguments).
