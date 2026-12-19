# Shadowkin

**Make a shadow. Meet a friend.**

Shadowkin is a spatial app built natively in Kotlin with the PICO Spatial SDK. Raise a hand between the lamp and the paper screen and make a shadow puppet: a rabbit, a fox, a dog, a duck, a swan or a spider. Hold it still and the shadow comes alive. It peels off the paper as a cut-out of your own hand's shadow, flips through the air, lands on the floor and wanders around you.

## Try it

1. Build, install and start the app (see below). Allow hand tracking when asked.
2. In the PICO emulator, open the **Setting** panel, select **Labs** and check **Hand Tracking**, then hold your hand in front of the PC camera.
3. Make one of the six shapes in the lamplight and hold it for about a second.
4. No camera? Press **Show me**: a ghost hand performs all six shapes and releases each creature.

| Shape | How |
|---|---|
| Rabbit | Point two fingers up in a V and touch your thumb to your ring finger. |
| Fox | Raise your index and little fingers; touch the other two to your thumb. |
| Dog | Fingers forward, thumb up for an ear, drop your little finger for the jaw. |
| Duck | Fingers together and forward, thumb under them like a beak. |
| Swan | Raise your arm, bend your hand down, fingers together, thumb tucked under. |
| Spider | Let your hand hang down and spread all your fingers like legs. |

The panel beside the screen shows which shadows you have found and suggests the next one. **Let them rest** clears the floor; at most eight creatures roam at once.

## Build and run

You need JDK 17 or newer, the Android SDK with API 35, and the PICO emulator 6.2 (or a PICO device). Gradle downloads the PICO Spatial SDK (BOM 6.2.8) from PICO's Maven repository.

```sh
./gradlew :core:test :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n app.shadowkin/.platform.LaunchActivity
```

On Windows, `.\scripts\dev.ps1 build`, `install`, `run` and `log` do the same.

## Tests

`./gradlew :core:test` runs 22 JVM tests on the pure-Kotlin core, no device needed. They check that:

- a real rabbit, recorded from the PICO Emulator's webcam hand tracking (`core/src/test/resources/real/`), is recognised and released once;
- every shape is recognised from synthetic hands, left and right, adult and child size, with 3 mm of jitter, while an open hand or an edge-on palm is not;
- the hold tracker fires once, rides out short tracking dropouts and ignores flicker, and a hand frozen in place (a lost hand the emulator keeps repeating) is dropped;
- shadows project correctly from the lamp, with closed outlines and consistent winding, and all six shapes cast a plausible area;
- the paper cut-out is watertight;
- creatures keep to their ring around you.

## How it works

Every frame (`app/.../theatre/Director.kt`):

1. **Hands.** The 26 tracked joints of each hand come from the SDK's `HandTrackingProvider`.
2. **Shape.** Per-hand features (finger straightness, spread, thumb contacts, pointing direction, palm towards the light) give a fuzzy score per shape (`core/ShapeClassifier.kt`). A shape must be held for 0.7 s, with hysteresis (`core/ShapeTracker.kt`).
3. **Shadow.** Every bone becomes a capsule, projected from the lamp onto the screen plane, written into a distance field on a 12 mm grid and outlined with marching squares (`core/Shadow.kt`, `core/MarchingSquares.kt`): a dark core and a soft rim, rebuilt each frame. The shadow is computed rather than cast by a light because the same silhouette becomes the creature.
4. **Creature.** A held shape is re-cast on a 6 mm grid, extruded into a 4 mm paper cut-out (`core/PaperCutout.kt`) and released with its own gait (`core/Creature.kt`, `app/.../theatre/Flock.kt`).

`core` is plain Kotlin with no Android or PICO dependency, so all the recognition and geometry is tested on the JVM. `app` is the spatial layer.

## Privacy

Shadowkin has no internet permission. Hand data stays on the device and is not saved.

## Troubleshooting: the emulator closes right after booting

With some Windows GPU drivers the PICO emulator 6.2.1 crashes after boot, before any app runs. We saw it with NVIDIA driver 621.47 on an RTX 5050 laptop GPU. `.\scripts\dev.ps1 emulator` starts the emulator on the Intel GPU instead. Shadowkin uses only unlit materials, because physically based materials crashed the emulator on the Intel GPU.

## Built with an AI agent

Shadowkin is built by its author with Claude Code (Anthropic; model Claude Opus 5.5) as the coding agent. The agent wrote the core and its tests and the spatial app, and found the emulator crashes by reading Windows crash reports and minidumps and bisecting the scene.

## License

MIT, see [LICENSE](LICENSE). The PICO Spatial SDK is a separate download under PICO's own terms; nothing from it is in this repository.
