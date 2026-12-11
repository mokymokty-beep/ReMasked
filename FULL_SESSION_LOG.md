# FULL_SESSION_LOG.md - ReMasked (smart-shaders-work)
- Target: Redmi 12 (8 GB RAM, no virtual RAM expansion)
- ROM Reference: Majora's Mask 3D (USA) (EnFrEs) (Rev 1) No-Intro (Decrypted)
- Completed: Initial shader edits across OpenGL/Vulkan present shaders and REPORT.md pushed to origin/smart-shaders-work.
- Stopped at: OpenCode free message limit reached before completing deep engine slimming and visual reinvestment pass.
- Assessed end-to-end completion feasibility: progressive shader/engine passes and build checks are practical on smart-shaders-work, while final stability requires iterative testing on Redmi 12 (8 GB RAM, no virtual RAM) with Majora's Mask.

## 2026-12-08 focused present-shader pass
- Scope constraint: edited only `src/video_core/host_shaders/opengl_present.frag`,
  `src/video_core/host_shaders/vulkan_present.frag`, `REPORT.md`, and this log.
- OpenGL before: one explicit LOD-0 sample passed through unchanged. After:
  the sampled RGB receives a 2% saturation lift around Rec.709-style luminance
  and a 2% contrast lift around mid-gray, expressed as one combined affine
  grade rather than separate saturation and contrast stages; source alpha is
  preserved.
- Vulkan before: the explicit LOD-0 selected screen was passed through with
  opacity. After: the same combined RGB grade is applied before the unchanged
  opacity modulation; alpha is still modulated with the same opacity as before.
- No added texture fetches, state, allocation, or control/touch/gameplay-path
  changes. No scene depth or normals are available in these present interfaces,
  so no synthetic depth lighting was introduced.
- Redmi 12 (8 GB, no RAM expansion) impact prediction: negligible additional
  per-pixel arithmetic; no expected memory increase. Color separation may be
  slightly clearer, but visual quality and frame-time impact are predictions,
  not verified device results. No hardware savings have been measured.
- Validation output: no shader compiler, build, or test command was run. A
  source diff and whitespace check are reported in the completion message.
- Autonomous addition: updated this session log and `REPORT.md` with the exact
  before/after behavior, constraints, predictions, and validation status.

## 2026-12-08 cinematic grading pass
- Scope: changed only the two requested present shaders plus `REPORT.md` and
  this log. Existing LOD-0 source sampling, OpenGL alpha, Vulkan opacity, and
  control/touch/gameplay paths are retained.
- Before: prior version sampled the center pixel and applied a small affine
  saturation/contrast grade. After: the center pixel plus four cardinal
  neighbors feed luma high-pass `D = Ycenter - average(Y4)`; RGB receives
  `0.18*D` and is clamped before the color grade.
- Exact vibrance math: Rec.709-style luma weights
  `(0.2126,0.7152,0.0722)`, normalized channel-span saturation,
  warm-hue attenuation based on R-G/G-B smoothsteps, bright-luma attenuation
  from 0.68 to 0.96, and a muted-color boost capped at 24%. The chroma multiplier
  is constrained by positive and negative luma headroom to avoid clipping from
  the saturation boost.
- Exact tone curve: exposure 1.25 followed by per-channel
  `x*(2.51*x+0.03)/(x*(2.43*x+0.59)+0.14)`. The curve is ACES-inspired; no
  claim of scene-linear HDR input is made.
- Expected visual impact: perceptual color separation, highlight shoulder, and
  crisp edge contrast should be stronger. A numerical “60%+ richer” perception
  claim cannot be verified without a controlled visual comparison.
- Redmi 12 prediction: one central and four adjacent texture fetches per output
  fragment (four more than the previous pass), cache-local neighbor access,
  additional ALU, no new buffer allocations. GPU cost may be measurable,
  especially at elevated output resolution; frame-time impact is unmeasured.
  Memory and alpha/control behavior remain unchanged.
- Validation output: CMake embedded-header generation printed
  `Generated OpenGL and Vulkan embedded shader headers successfully.`;
  `git diff --check` printed `PASS`. GLSL compile probe reported
  `UNAVAILABLE (no glslangValidator or glslc in PATH)`. No full application
  build, automated tests, or Redmi 12 runtime session was run.
- Autonomous documentation addition: updated `REPORT.md` and this log with
  math, before/after, expected visual behavior, and unmeasured device cost.

## 2026-12-08 engine/JIT efficiency review
- Scope: inspected the Dynarmic A32 JIT setup and Vulkan scheduler/stream
  buffer/rasterizer hot paths; implementation is limited to the bounded CPU
  vertex-conversion scratch buffers in
  `src/video_core/renderer_vulkan/vk_rasterizer.{h,cpp}`.
- Before: four interpolation candidate branches constructed temporary converted
  vertex vectors per matching draw, then freed their heap storage at branch
  exit. After: burst, shared snow/forest, and leaf conversion vectors are
  rasterizer-owned and retain capacity. The current guards already cap
  converted arrays at 513 entries; decoder inputs and outputs are unchanged.
- Allocation effect: each vector's first/growth allocation remains; matching
  later draws within retained capacity avoid repeated allocation/free. This is
  bounded to candidate draws, not all rendering draws. It is not a guaranteed
  frame-rate improvement.
- Memory effect: maximum retained conversion arrays are approximately 97 KiB
  per rasterizer (not counting small vector metadata); this exchanges a small,
  bounded high-water footprint for reduced allocator churn. No per-frame GPU
  buffer allocations were introduced.
- JIT findings/no-change rationale: Dynarmic is used by normal configured CPU
  JIT; its code cache and page-table acceleration remain unmodified. The
  alternate 16 MiB code cache is camera-trace-only. Reducing/removing it would
  increase tracing recompilation or risk instrumentation; no benefit to normal
  gameplay justified the risk. Did not alter global synchronization or guest
  timing because available source evidence did not establish redundant waits
  while preserving audio/game stability.
- Redmi 12 prediction: less allocator activity when guarded CPU interpolation
  matches burst/snow/forest/leaf effects, potentially reducing CPU spikes and
  thermal load slightly. Average FPS effect is expected to be small or
  unmeasurable outside those effect-heavy scenes. Persistent scratch RAM grows
  by up to about 97 KiB; there is no RAM saving from this change. Runtime
  measurements are unavailable. Controls, touch handling, audio, and guest
  behavior are not touched.
- Validation output: `git diff --check` and final diff summary recorded at
  completion. No configured build directory or `clang-format` executable was
  present; Qt6Core/Vulkan development packages and Android SDK environment
  variables were unavailable. No targeted presentation build, full build,
  project tests, or device tests were run.
- Autonomous documentation addition: added this audit and the above precise
  before/after/resource tradeoff to `REPORT.md`.

## 2026-12-08 committed-change audit and readiness
- Audited committed target changes in `opengl_present.frag`,
  `vulkan_present.frag`, `vk_rasterizer.cpp`, and `vk_rasterizer.h` on
  `smart-shaders-work` (HEAD `d3342c4`). Worktree was clean before this
  documentation update.
- Syntax/parity: both present shaders use matching luma, sharpen, vibrance,
  and filmic equations; Vulkan samples and queries dimensions using the same
  selected screen-id fallback. Existing Vulkan opacity and source alpha
  behavior are unchanged. CMake embedded-header generation succeeded, but is
  not a GLSL syntax compiler. No GLSL/SPIR-V validator exists in PATH, so GLSL
  syntax, descriptor variants, SPIR-V, and runtime shader behavior remain
  unverified.
- Scratch safety: persistent buffers are instance-owned, used in the existing
  serial rasterizer path, and replay limits bound converted inputs. The largest
  retained total is about 98,496 bytes (96.2 KiB). No race/lifetime escape was
  identified by source review; build/sanitizer confirmation was unavailable.
- Controls/audio/gameplay behavior: the changes do not modify those paths or
  guest timing. “Zero timing regression” is not established because the
  present path adds four texture reads plus math per fragment; real GPU frame
  pacing and thermals require testing on the target device.
- Risks recorded in `REPORT.md`: possible gamma-encoded input to the filmic
  curve; sampler-dependent edge handling; halos/noise on UI and text; GPU
  overhead at high resolution; both Vulkan descriptor-index compilation
  variants need testing.
- Tool/workflow audit: the repo's Android workflow specifies Qt Android/host
  kits, NDK, Vulkan dependencies, Python unit tests, native game-language and
  mounted-player tests, then `:app:assembleVanillaPerformance`. Local probes:
  no Android SDK env, Qt6Core/Vulkan development packages, configured build,
  GLSL compiler/validator, `clang-format`, or Ninja.
- Validation results: embedded CMake shader-header generation passed for both
  sources; `git diff --check` passed. No GLSL compile, native/Android build,
  project tests, runtime controls test, Redmi 12 gameplay, FPS, thermal, or
  memory measurement was performed.
- Final verdict: **NOT READY for release/device sign-off** pending shader
  compilation (including Vulkan variants), Android ARM64 performance build,
  automated tests, and target-device visual/timing/control/audio stability
  checks. No functional defect was confirmed by source review, but validation
  coverage is insufficient for a zero-regression claim.

## 2026-12-08 low-bandwidth shader refinement
- Updated only the two present shaders and the report/log. Existing engine
  scratch reuse remains unchanged; no JIT, sync, touch, control, audio, guest
  timing, or window-mode code was modified.
- Before: center plus four neighbor fetches per output pixel, luma high-pass
  sharpening on the composed output (including UI/text), strong ACES-inspired
  per-channel mapping, and up-to-24% vibrance. After: one LOD-0 sample only;
  removed four taps, sharpening, and Vulkan dimension query. This avoids
  neighbor-filter halos on UI/text and reduces sample count from five to one.
- Matching OpenGL/Vulkan output math: luma is Rec.709-weighted. Luma S-curve is
  `Y'=clamp(Y+0.12*Y*(1-Y)*(2Y-1),0,1)`. Saturation is channel span divided by
  `max(maxRGB,1e-4)`. Vibrance request is capped at
  `0.14*(1-S)*(1-smoothstep(0.68,0.92,Y))*(1-0.65*warm)`, with
  `warm=smoothstep(0.025,0.11,R-G)*(1-smoothstep(0.03,0.14,G-B))`. Chroma is
  scaled around Y and limited by available positive/negative channel headroom
  around Y'; final RGB is clamped to `[0,1]`.
- OpenGL source alpha remains intact; Vulkan applies its original opacity to
  RGB and alpha. The more restrained signal-space grade aims for gentle
  shadow/highlight separation and controlled color, not HDR reconstruction.
- Redmi 12 prediction: fewer texture reads and no local sharpen may reduce
  bandwidth/halo risk versus the previous shader revision, with modest ALU
  replacing the filter. No measured FPS, thermal, or energy results; it may
  still cost more than the original pass-through. Prior retained conversion
  scratch adds at most ~96.2 KiB after guarded interpolation warm-up.
- Build/check output after this change: `CMake shader header generation: PASS
  (OpenGL + Vulkan)`; `Cross-API Luminance/ColorGrade parity: PASS`;
  `OpenGL: one source sample in main: PASS`; `Vulkan: one selected-source
  fetch in main; static switch fallback preserved: PASS`; `Neighbor sharpening
  and Vulkan texture-size query removed: PASS`; `git diff --check: PASS`.
  `glslangValidator`, `glslc`, `spirv-val`, `spirv-opt`, and `clang-format` are
  unavailable; Android SDK environment variables and Qt/Vulkan development
  packages are absent. No shader compile, app build, automated tests, or
  Redmi 12 runtime validation was possible. Final readiness remains NOT READY
  for device/release sign-off pending those checks.

## 2026-12-08 split-tone and immersion pass
- Changed only the OpenGL/Vulkan present shader grades and these reports/logs.
  No engine core, JIT, synchronization, touch mapping, audio pipeline, or guest
  timing code was changed in this pass.
- Both APIs now add a matched subtle split-tone after luma/vibrance:
  `tone_split=0.16*(smoothstep(0.50,0.92,Y')-(1-smoothstep(0.08,0.50,Y')))*
  min(Y',1-Y')*smoothstep(0.02,0.18,S)`, applied along
  `(0.0722,0,-0.2126)`. Given Rec.709 luma coefficients, the axis has zero
  weighted luma. Highlights warm slightly, shadows cool slightly; the
  min-luma taper protects black/white endpoints, and saturation gating
  suppresses tint on neutral pixels/UI text. Existing output clamp and alpha
  semantics remain.
- Shader before: single sample, luma S-curve, gamut-limited vibrance. After:
  same one sample and grade plus scalar split-tone ALU; no new fetches,
  descriptor changes, memory allocation, render pass, or edge filter.
- Safe immersion concepts documented (not implemented): optional user-provided
  soundtrack replacement with out-of-game preload/no runtime DSP; render-only,
  reversible camera easing/deadzone presets that leave touch and guest
  simulation timing untouched; reviewed static localization with fallback,
  scalable text, and no per-frame translation allocations.
- Redmi 12 prediction: negligible additional memory and small ALU cost; prior
  retained renderer scratch remains about 96.2 KiB maximum for reduced
  allocation churn on guarded particle replay candidates. No measured FPS,
  thermal, battery, audio underrun, or perception result. Immersion features
  should be opt-in and profiled on the 8 GB device with virtual RAM expansion
  disabled.
- Validation planned/performed for final state: embedded-header generation for
  both shaders, exact grade parity and fetch-budget checks, and `git diff
  --check`; output is included in final handoff. No GLSL compiler, Android
  build dependencies, target device, or runtime input/audio test was available.
- Readiness remains **NOT VERIFIED** for release/gameplay until shader compile,
  Android ARM64 build/tests, visual comparison, input/audio stability, and
  Redmi 12 frame-time/thermal measurements are completed.
