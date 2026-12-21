# Shadowkin

**Make a shadow. Meet a friend.**

> *"The world's oldest screen was a wall, a lamp and a hand. PICO made it spatial."*

Shadowkin is a hands-only spatial computing app built natively in Kotlin with the **PICO Spatial SDK 6.2.8** for **PICO OS 6**. Raise a hand between the glowing paper lantern and the lamp-lit washi screen and cast a shadow puppet—a rabbit, fox, dog, duck, swan, spider, or **any custom shape you invent**. Hold it still and an eye blinks open on the paper, golden sparks burst around your silhouette, and your own hand's shadow peels off in 3D, lands on the illuminated walnut stage deck, and wanders around you with 3D spatial sound.

<p align="center">
  <img src="docs/images/night-theatre.png" alt="Shadowkin Night Theatre — paper dog peeling off the parchment while rabbit and fox roam in the golden lamplight pool" width="48%" />
  <img src="docs/images/stage-flock.png" alt="Shadowkin Daylight Mixed Reality — paper creatures with blinking eyes strolling on the walnut stage deck" width="48%" />
</p>

---

## Innovation

- **Hands as the content, not just pointers:** No controllers and no menu-heavy UI. Every creature is extruded directly from the exact silhouette your hand just cast, so no two creatures are identical.
- **Offline Freeform "Imagine" mode:** Hold *any* expressive non-recipe silhouette steady for 1.35 s and Shadowkin analyzes its geometry (wingspan, solidity, upper peaks/horns) completely offline to name it (*Little Dragon*, *Night Moth*, *Horned Sprite*, *Sky Dancer*, *Tower Kin*, *Shadow Crab*, *Pebble Critter*), match a gait and color, and bring your custom shadow to life.
- **Living paper craft:** Each shadow awakens with a blinking eye guaranteed inside the silhouette (`ShadowEye`), a playful 0.42 s wiggle and golden spark burst, textured handmade-paper faces with shaded 4 mm cut edges, and dynamic floor contact shadows.

## Spatial Experience Design

- **Handcrafted Kamishibai Theatre + Illuminated Stage Deck:** A lamp-lit washi parchment screen in a walnut wood-grain frame with brass corner pins stands above a warm golden stage apron at eye-level and arm's reach, surrounded by drifting lamplight dust motes and a flickering lantern behind your right shoulder.
- **Night Theatre Mode:** One tap smoothly dims the surrounding room into a cozy midnight-velvet veil with 22 twinkling 3D twilight fireflies and a dramatic golden lamplight pool on the stage.
- **Shared Space Volumetric Diorama:** Tap **Shared Space** to fold Shadowkin into a compact `Form.Volumetric` window (`ShadowkinDiorama`) that coexists alongside other PICO OS 6 apps—carrying the exact extruded paper silhouettes you made today to stroll around a miniature lantern.
- **Zero-reading onboarding & direct hand play:**
  - Tap any of the 6 silhouette chips on the panel to watch a 4-second single-shape ghost-hand preview, or press **Show me** for all six.
  - Reach toward a roaming creature to **pet it** (joyful double-hop, sparks, happy chirp), hold an open hand low to **beckon** the nearest friend over (`Wander.goTo`), or wave quickly to **scatter** the flock playfully.
- **3D Spatial Audio:** Synthesized rights-clean mono PCM clips spatialized via PICO's `ObjectAudioComponent` on the lantern (match strike + gentle hum), screen (rising hold shimmer), and each creature (celesta eye-pop + paper-peel whoosh, landing pat, species-distinct 3D voices, and pet chirps).

| Shape | How |
|---|---|
| **Rabbit** | Point two fingers up in a V and touch your thumb to your ring finger. |
| **Fox** | Raise your index and little fingers; touch the other two to your thumb. |
| **Dog** | Fingers forward, thumb up for an ear, drop your little finger for the jaw. |
| **Duck** | Fingers together and forward, thumb under them like a beak. |
| **Swan** | Raise your arm, bend your hand down, fingers together, thumb tucked under. |
| **Spider** | Let your hand hang down and spread all your fingers like legs. |
| **Imagine** | Hold *any* custom shadow shape steady for 1.35 s to invent your own Shadowkin. |

## Technical Implementation

- **Native Kotlin on PICO Spatial SDK 6.2.8:** `DefaultStage` (Full Space) + `WindowContainer` (`Form.Volumetric` Shared Space), ECS custom meshes with UV0, procedural `Bitmap` → `TextureResource` on `UnlitMaterial`, `ObjectAudioComponent`, Jetpack Compose attachment panel, and `HandTrackingProvider` (26 joints per hand, both hands rendered).
- **Shadow & Cut-Out Engine (`core/`):**
  - Every bone capsule projects from the shoulder lamp onto the paper plane into a 12 mm signed distance field outlined via marching squares (`Shadow.kt`, `MarchingSquares.kt`) every frame with a dark core and golden-charged penumbra rim.
  - Held shapes re-cast at 6 mm resolution, extrude into watertight 4 mm 3D paper cutouts with two-zone paper/cut-edge UVs (`PaperCutout.kt`), and snap a blinking eye into the silhouette's interior (`ShadowEye`).
- **Pose Recognition & Interaction (`core/`):**
  - Scale-invariant per-hand features (`HandFeatures.kt`), fuzzy pose scoring (`ShapeClassifier.kt`), hysteresis hold tracker (`ShapeTracker.kt`), frozen-hand filter (`StaleHands`), offline freeform silhouette persona engine (`FreeformShadow.kt`), and creature hand-interaction detector (`HandInteract.kt`).
- **Pure-Kotlin Test Suite (33 JVM tests):** `core` has zero Android or PICO dependencies so geometry, classification, webcam-noise calibration, sound synthesis, freeform personas, and hand interactions run in seconds via `./gradlew :core:test`.

## Polish

- Custom shadow-puppet rabbit layered 3D PICO launcher icon, unclipped panel with custom Compose `Canvas` silhouette glyphs and live hold progress bar, procedural unlit textures that run smoothly on integrated GPUs without PBR crashes, and one-command Windows developer workflow (`scripts/dev.ps1`).

---

## Build, Run & Record Real-Hand Fixtures

Requirements: JDK 17+, Android SDK API 35, and PICO Emulator 6.2 (or a PICO OS 6 device). Gradle resolves the PICO Spatial SDK (BOM 6.2.8) from PICO's Maven repository.

```sh
./gradlew :core:test :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n app.shadowkin/.platform.LaunchActivity
```

On Windows PowerShell:

```powershell
.\scripts\dev.ps1 build          # runs all 33 :core:test JVM tests + builds debug APK
.\scripts\dev.ps1 emulator       # launches PICO emulator 6.2 on Intel iGPU (avoids NVIDIA Vulkan crash)
.\scripts\dev.ps1 install        # installs APK to emulator/device
.\scripts\dev.ps1 run            # launches Shadowkin
.\scripts\dev.ps1 log            # views Shadowkin + Spatial Audio logcat
.\scripts\dev.ps1 record fox     # captures 6 s of live webcam 26-joint frames into core/src/test/resources/real/
```

### Tests (`./gradlew :core:test` — 33 JVM tests)

- Real webcam fixture replay (`core/src/test/resources/real/`, auto-discovered per shape) plus 6-shape webcam-noise stress & negative-pose calibration (`WebcamCalibrationTest.kt`).
- Synthetic left/right and adult/child hands with 3 mm jitter, edge-on rejection, and open-hand rejection.
- Hold tracker hysteresis, dropout tolerance, and frozen-hand filtering.
- Shadow projection, closed outlines, counter-clockwise winding, watertight 3D extrusion with valid UVs, and guaranteed interior eye placement for all 6 shapes.
- Procedural WAV RIFF header + audible peak verification for all 12 synthesized sound clips.
- Freeform silhouette hold/persona classification and creature petting, beckoning, and wave-scatter gestures.

## Privacy

Shadowkin requests no internet permission. All hand tracking, silhouette analysis, and audio synthesis run 100% locally on the device.

## Troubleshooting: Emulator Closes After Boot

With some Windows GPU drivers (seen with NVIDIA driver 621.47 on an RTX 5050 laptop GPU), PICO Emulator 6.2.1 crashes on Vulkan init. Use `.\scripts\dev.ps1 emulator` to route the emulator through the Intel iGPU; Shadowkin uses textured `UnlitMaterial` exclusively so every visual effect runs reliably on integrated graphics.

## Built with AI Agents

Shadowkin is built by one teacher collaborating with AI coding agents (Claude Code / Opus and Antigravity / Gemini) across architecture, pure-Kotlin core + 33 unit tests, Windows GPU crash minidump diagnosis, real-webcam classifier calibration, procedural textures & 3D spatial audio synthesis, and live emulator visual verification.

## License

MIT, see [LICENSE](LICENSE). The PICO Spatial SDK is a separate download under PICO's own terms; nothing from it is bundled in this repository.
