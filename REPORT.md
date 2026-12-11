# Engine Efficiency Report (Batch 1)

## Final audit / readiness verdict (2026-12-08)
- **Verdict: NOT READY for release or Redmi 12 gameplay sign-off.** This review
  has been updated after a follow-up shader refinement: it now removes the
  prior sharpening taps/halos and reduces both present paths to one source
  sample per output fragment. Source review found no direct control/touch code
  change, obvious out-of-range scratch access, or mismatch between OpenGL and
  Vulkan grade equations. GLSL compilation, Android/Vulkan build, automated
  tests, and on-device timing/gameplay remain unavailable, so syntax validity
  and zero timing regression are not established.
- **Current present-shader before/after:** before this refinement, each path
  performed a center fetch plus four adjacent luma fetches, then sharpened
  composed output (including UI/text), applied up-to-24% vibrance, and used an
  exposure-1.25 ACES-inspired per-channel curve. After: exactly one LOD-0
  center sample remains; neighboring-pixel sharpening and Vulkan texture-size
  query are removed. A restrained luminance S-curve adjusts luma by
  `0.12*Y*(1-Y)*(2Y-1)`, then adjusts chroma with at most 14% muted-color
  vibrance, attenuated for warm hues and high luminance. Positive/negative
  chroma headroom caps saturation against the graded luma. Alpha and Vulkan
  opacity behavior remain unchanged.
- **Visual trade-off:** removal of the local high-pass filter avoids its
  sharpening halos and prevents extra processing from exaggerating UI/text
  edges. The new S-curve is much gentler than the prior ACES-inspired remap;
  expect subtle shadow separation/highlight emphasis and cleaner color, not an
  unverified “cinematic leap.” Because the source is normalized display RGB,
  this is signal-space grading, not physically linear HDR tone mapping.
- **Shader syntax checks:** GLSL 4.30 supports `textureSize`, `textureLod`,
  integer texture dimensions, vector arithmetic, and the functions used in
  `opengl_present.frag`; Vulkan GLSL 4.50 supports the same operations and the
  existing descriptor-array switch/dynamic-index variants. The shader embed
  CMake command passes for both shaders, but this validates string/header
  generation only, not GLSL parsing, SPIR-V validation, descriptors, or runtime
  behavior. `glslangValidator`, `glslc`, `spirv-val`, and `spirv-opt` are absent.
- **Cross-API parity:** both shaders use identical Rec.709-style luma weights,
  luma S-curve, warm/bright vibrance attenuation, headroom limit, and 14% cap.
  Vulkan samples its existing selected screen id through the dynamic-index or
  constant-index fallback. OpenGL preserves source alpha; Vulkan still
  multiplies the full result by its existing opacity. Driver precision/format
  behavior and actual image parity remain runtime checks.
- **Memory safety:** the three new scratch vectors are instance-owned under
  `ENABLE_MM3D_PRESENTATION`; they are touched only in the serial Vulkan
  rasterizer draw path, use bounded input sizes from the existing branches,
  are fully overwritten for the elements consumed, and are not retained by
  decoder outputs. High-water capacity is about 98,496 bytes (96.2 KiB), not
  97 KiB exactly; first-use/growth allocation remains. No unchecked guest index
  or new asynchronous reference was introduced in these edits. A build/sanitizer
  run was unavailable.
- **Controls/gameplay timing:** no input, touch, audio, guest CPU/JIT, or timing
  code is modified. Present shader reads are reduced from five to one per
  output pixel compared with the immediately preceding shader revision,
  recovering four samples and one texture-size query while keeping additional
  grading ALU. Relative to the pre-enhancement baseline, grading still adds
  ALU; absolute GPU cost/FPS/thermal effect is unmeasured. The 96.2 KiB retained
  CPU scratch is bounded and only grows when guarded interpolation paths run.
- **Edge-case risks:** (1) signal-space grading is not linear-light color
  management and may change colors compared with a reference display pipeline;
  check skin, dark scenes, and highlights on captures. (2) Headroom limits
  guard vibrance, but final luma/chroma reconstruction can still differ by
  floating-point precision and channel clipping at extremes. (3) Vulkan shader
  array compilation must cover both `ARRAY_DYNAMIC_INDEX` and switch fallback
  variants. No neighboring taps means no added border sampling or local
  sharpening halos.
- **Repository validation path:** `.github/workflows/mm3d-android-release.yml`
  provisions Android NDK, Qt Android/host kits, Vulkan dependencies, and invokes
  `:app:assembleVanillaPerformance`; its tests include Python unittest
  discovery and native MM3D game-language/mounted-player tests. This workspace
  has no Android SDK environment, Qt6Core/Vulkan pkg-config packages, configured
  build directory, GLSL compiler/validator, `clang-format`, or Ninja. The
  workflow itself was inspected, not run.
- **Executed validation output:** embedded shader-header generation passed for
  both files; committed patch whitespace check passed. GLSL compile tools were
  unavailable; no native/Android build, CI workflow, automated gameplay/input
  tests, GPU capture, or Redmi 12 FPS/thermal/RAM measurement was run.

## Follow-up: single-sample cinematic grade (2026-12-08)
- Removed the four neighbor `textureLod` calls, the detail high-pass/sharpen
  clamp, and Vulkan `GetScreenSize`; both shaders now have one source texture
  fetch per output fragment. This removes the prior causes of UI/text halos
  and extra neighbor bandwidth.
- Replaced the strong ACES-inspired curve with the same mild luma-domain
  contrast illusion in both APIs:
  `Y' = clamp(Y + 0.12*Y*(1-Y)*(2Y-1), 0, 1)`. It preserves endpoints and the
  midpoint while darkening below-midpoint values slightly and lifting
  above-midpoint values slightly.
- Perceptual vibrance is capped at `0.14*(1-S)`, with highlight attenuation
  `1-smoothstep(0.68,0.92,Y)` and warm-color attenuation
  `1-0.65*smoothstep(0.025,0.11,R-G)*(1-smoothstep(0.03,0.14,G-B))`.
  Chroma is reconstructed around luma and its multiplier is capped by the
  positive/negative channel headroom at `Y'`, then output is clamped to `[0,1]`.
- Engine-side change in this working tree remains the prior guarded Vulkan
  interpolation scratch reuse (three retained vectors, about 96.2 KiB maximum).
  No further JIT, synchronization, input, audio, or window-mode changes were
  made; speculative tuning would risk timing/gameplay or add unverified
  renderer state.
- Redmi 12 prediction: four fewer fragment samples than the previous shader
  revision should lower present-pass texture bandwidth and remove the former
  edge-sharpen overhead, while replacing it with modest arithmetic. Net
  frame-time/thermal gain is unknown; grading ALU could still cost more than a
  plain pass-through. Scratch retention remains a small bounded RAM trade-off.
- Verification output: `CMake shader header generation: PASS (OpenGL + Vulkan)`;
  `Cross-API Luminance/ColorGrade parity: PASS`; one selected source sample in
  each API's `main`: PASS; `git diff --check: PASS`. `glslangValidator`,
  `glslc`, `spirv-val`, `spirv-opt`, and `clang-format` are unavailable.
  Android SDK environment variables and Qt/Vulkan development packages are
  absent; no configured build directory exists. Compilation and device
  behavior remain unverified.

## Follow-up: restrained split-tone and immersion plan (2026-12-08)
- **Shader addition:** both `ColorGrade` functions now add the same small
  luma-neutral split tone after the existing single-sample luma curve and
  gamut-bounded vibrance. Warm highlights and cool shadows are blended with
  `tone_split = 0.16 * (smoothstep(0.50,0.92,Y') -
  (1-smoothstep(0.08,0.50,Y'))) * min(Y',1-Y') *
  smoothstep(0.02,0.18,S)`. The RGB axis `(0.0722,0,-0.2126)` has zero
  Rec.709-weighted luminance, so it shifts hue without intentionally changing
  brightness. The endpoint taper protects near-black and near-white values;
  saturation gating leaves neutral UI/text and grayscale areas essentially
  untouched. Existing per-channel clamp is retained.
- **Before/after and cost:** prior grade had only luma curve plus muted-color
  vibrance. The new grade adds two `smoothstep` weight evaluations, a small
  scalar/vector multiply-add, and no texture samples, buffers, or passes. It
  maintains one screen sample in OpenGL and one selected-screen sample in
  Vulkan. Mood improvement is intentionally subtle; on-device color accuracy,
  skin-tone response, and perception are not measured. The extra ALU is small
  relative to a fragment texture fetch, but no GPU timing was captured.
- **UI and stability:** no edge sharpening, spatial filter, extra resolution
  query, or alpha edit was added. Neutral text/backgrounds receive no meaningful
  split-tone because `S` is near zero; saturated UI artwork can receive a faint
  hue shift, so verify menus and subtitle legibility on screenshots. Vulkan
  continues to apply the existing opacity to all output channels.
- **Engine efficiency retained:** Vulkan CPU-interpolation conversion vectors
  remain instance-local, retained-capacity buffers for bounded burst,
  snow/forest, and leaf candidate paths. They eliminate repeated heap churn
  after capacity warm-up at the cost of roughly 96.2 KiB maximum persistent
  scratch. No JIT cache, guest scheduler, stream-buffer waits, audio timing, or
  touch/input sampling was changed; no wider engine change was justified
  without profiling and a regression harness.
- **Safe immersion ideas (not implemented):**
  - Orchestral/audio polish: offer an optional, user-installed soundtrack
    replacement using correctly licensed assets and the existing audio path;
    predecode/prebuffer outside gameplay and preserve original gain, channels,
    loop points, and latency. Avoid per-frame resampling, convolution/reverb,
    or always-on DSP on Redmi 12. Verify audio underruns and memory budget.
  - Movement/camera feel: expose conservative, reversible camera acceleration/
    smoothing presets and separate camera deadzone from movement deadzone.
    Keep touch mappings and raw input polling intact; apply visual camera easing
    only in presentation/render interpolation, not guest movement or game
    simulation time. Compare input latency and frame pacing.
  - Localization/text clarity: use reviewed native-language strings, fallback
    to the game's original text, and offer UI scale/line-wrap/contrast options.
    Keep changes in static resources; avoid runtime translation parsing,
    per-frame string creation, and font-atlas duplication. Test text clipping,
    touch hit regions, and save/menu terminology per locale.
- **Redmi 12 impact prediction:** split-tone should add negligible memory and
  modest ALU only; the engine scratch reuse trades ~96.2 KiB for fewer
  candidate-draw allocations. Suggested immersion work should be opt-in and
  avoid extra DSP/render passes. No numeric FPS, battery, thermal, or RAM
  improvement is claimed; measure on the actual 8 GB device with virtual RAM
  expansion disabled.
- **Verification:** final shader header generation, API math parity/sampling
  checks, and whitespace check are recorded in the session log. GLSL/SPIR-V
  compilers, Android SDK, Qt/Vulkan development packages, and device hardware
  are unavailable here. This remains source-level readiness, not release or
  gameplay sign-off.

## Vulkan CPU interpolation scratch reuse
- Scope: `src/video_core/renderer_vulkan/vk_rasterizer.cpp` and
  `vk_rasterizer.h`, under `ENABLE_MM3D_PRESENTATION`.
- Before: burst, snow, forest, and leaf replay each constructed a local
  `std::vector` of converted vertices when their strict draw/material guards
  matched. Destruction at the end of each draw released that storage, so later
  matching draws repeated heap allocation and release.
- After: three rasterizer-owned vectors retain capacity for converted burst,
  shared snow/forest, and leaf vertices. The existing typed limits cap their
  sizes at 513 entries. Snow and forest use the same vertex type and are handled
  sequentially in one draw, so they safely share scratch storage. `resize()`
  grows only when needed and reuses capacity on later matches. Decoder inputs
  remain unchanged and no scratch references escape their draw.
- Memory tradeoff: at the maximum input size, retained conversion scratch is
  approximately 97 KiB (burst 5x4 floats, common 3x4 floats, leaf 4x4 floats,
  plus vector overhead). This is a bounded high-water allocation per Vulkan
  rasterizer, in exchange for eliminating repeated allocations for these
  candidate draw types after warm-up. No particle output buffers, guest inputs,
  controls, audio, or emulator state were changed.
- Redmi 12 impact prediction: reduced allocator calls/jitter and slight CPU
  time/thermal benefit in scenes that hit these CPU interpolation candidates.
  Expected average FPS gain is likely small or unmeasurable because these are
  guarded effect draws rather than every draw; no numeric gain is justified
  without device profiling. Persistent RAM rises by at most about 97 KiB for
  converted input scratch (not a RAM saving), small relative to 8 GiB but
  relevant without virtual-RAM expansion.
- Core/JIT audit: guest ARM code uses Dynarmic JIT when the existing CPU-JIT
  setting is enabled. Its normal code cache and page-table selection were left
  unchanged. The separate 16 MiB cache is only selected while optional camera
  tracing is active; shrinking it risks trace behavior and does not benefit
  ordinary gameplay. No synchronization policy was changed because no safe
  unnecessary wait was established from source inspection alone.
- Validation: `git diff --check` passed. No configured build directory or
  `clang-format` executable was present. Qt6Core/Vulkan development packages
  were unavailable, preventing a targeted presentation build; no project
  tests or device run were performed. Device FPS, temperatures, and RAM are
  unmeasured.

## Previous shader report (Batch 3)

## Cinematic present grading and micro-detail
- Scope: `src/video_core/host_shaders/opengl_present.frag`,
  `src/video_core/host_shaders/vulkan_present.frag`, and this report/log.
- Both present paths now use the same math. After the existing LOD-0 center
  sample, four neighboring samples at one source texel in the cardinal
  directions provide luma `Y = dot(rgb, (0.2126, 0.7152, 0.0722))`.
  The high-frequency detail signal is `D = Ycenter - 0.25 *
  (Yleft + Yright + Yup + Ydown)`. The shader adds `0.18 * D` equally to RGB
  and clamps the sharpened input to `[0,1]`, giving a restrained single-pass
  edge emphasis without extra render targets or passes.
- Perceptual vibrance then computes channel span saturation
  `S = (max(rgb)-min(rgb))/max(max(rgb), 1e-4)`. It estimates warm-color
  protection from `smoothstep(0.025,0.11,R-G) *
  (1-smoothstep(0.03,0.14,G-B))`, attenuates the lift for warm hues and
  luminance above `0.68..0.96`, and requests a boost of at most
  `0.24*(1-S)`. Chroma is measured around luma and its scale is capped by
  available positive/negative channel headroom, avoiding vibrance-induced
  gamut clipping.
- Filmic output uses exposure `1.25` and the ACES-inspired rational curve,
  applied per RGB channel:
  `x*(2.51*x+0.03)/(x*(2.43*x+0.59)+0.14)`. This adds shoulder roll-off and
  lifts midtones; it is an SDR display grade, not scene-linear HDR recovery.
- Alpha is preserved exactly in OpenGL. Vulkan retains the existing final
  `* opacity` on the entire output, including alpha. No input, touch, or
  gameplay code paths were changed.
- Redmi 12 GPU-cost prediction: five LOD-0 source reads per output fragment
  (one center plus four nearby taps), one texture-size query in Vulkan, and
  additional luma/chroma/curve ALU. Neighboring taps are cache-local, but
  effective bandwidth and frame-time impact depend on resolution, GPU driver,
  and scene; no on-device measurements are available. RAM/buffer use is
  unchanged. This may cost GPU time rather than save it, and the 60%+ perceived
  improvement target cannot be confirmed objectively without controlled
  screenshots/user evaluation.
- Validation: generated embedded shader headers with the repository's CMake
  header-generation script:
  `cmake -P src/video_core/host_shaders/StringShaderHeader.cmake <shader> <temporary-header> src/video_core/host_shaders/source_shader.h.in`
  succeeded for both files. `git diff --check` passed. GLSL compilation reported
  unavailable because neither `glslangValidator` nor `glslc` is installed in
  PATH; full build, automated tests, and Redmi 12 gameplay validation were not
  run.

## Previous shader work (Batch 2)

## Redmi 12 present-pass update
- Scope was restricted to `src/video_core/host_shaders/opengl_present.frag`,
  `src/video_core/host_shaders/vulkan_present.frag`, and this report/log.
- Both present shaders now apply a subtle 2% saturation and contrast adjustment
  after the existing explicit LOD-0 screen sample. The two affine grading
  stages are algebraically combined into one RGB expression to avoid
  intermediate work. Alpha remains source alpha;
  Vulkan opacity modulation remains after grading, preserving the existing
  compositing order and touch/control behavior.
- Expected Redmi 12 impact: negligible extra fragment arithmetic per output
  pixel, with no added texture reads, buffers, or allocations. The small
  contrast/saturation lift is intended to clarify midtone separation and color;
  actual perceptual impact and frame-time change are unmeasured pending device
  testing.
- The final present shaders do not receive scene normals or linear depth, so
  fabricated lighting/depth effects were not added. No CPU/GPU/memory savings
  were measured to reinvest; the change is intentionally limited to a restrained
  output grade rather than claiming an optimization.
- Validation: source-level diff/whitespace review only. Shader compilation,
  builds, automated tests, and Redmi 12 gameplay were not run in this
  environment.

## Previous shader work (Batch 1)

## Scope / constraints
- Inspected shader sources under `src/video_core/host_shaders/`, renderer shader loading/compilation (`src/video_core/renderer_opengl/*`, `src/video_core/renderer_vulkan/*`), and the host-shader embed/build path (`src/video_core/host_shaders/CMakeLists.txt`, `StringShaderHeader.cmake`).
- No build/test runner scripts were present beyond CI/build helpers; this environment does not have a preconfigured CMake build directory and full emulator dependencies may be unavailable. Validation focused on the shader-header generation path that the build system uses, plus repository status/diff checks.
- Constraint honored: **no visual-quality weakening, no lighting/color-detail reduction, no post-filter/color remap changes**.

## Concise improvement plan (applied as first clean batch)
1. **Present-pass sampling explicitness (OpenGL + Vulkan present shaders):** use `textureLod(..., 0.0)` for screen present/composition samples.
   - Why: present shaders sample already-resolved screen textures; explicit LOD 0 makes the no-mip pass-through intent clear and avoids implicit-LOD ambiguity across drivers/paths.
   - Visual quality: unchanged (same source texels/colors; no filtering, no color math changes).
2. **Vulkan fallback consistency:** keep dynamic-index path, but make non-dynamic `GetScreen` use the same LOD-0 sampling and include a defensive default for screen id 2.
   - Why: consistency/clarity only; valid ids remain 0-2.
3. **Dead uniform cleanup (OpenGL anaglyph only):** remove unused `uniform vec4 resolution;`.
   - Why: not referenced by shader or set by renderer (renderer uses `i_resolution`/`o_resolution` names elsewhere). Removes dead state without affecting output.
4. **Preserve compositing semantics:** Vulkan present keeps `* opacity` modulation exactly as before; anaglyph/interlaced paths keep existing color/alpha math (anaglyph clamps result to valid range without changing hue intent).

## Files changed

### `src/video_core/host_shaders/opengl_present.frag`
- Changed `texture(...)` to `textureLod(..., 0.0)` in the pass-through present shader.
- Added a short comment documenting pass-through intent.
- **Visual-quality preservation:** no color transform, no contrast/lighting changes, same sampled source.

### `src/video_core/host_shaders/opengl_present_anaglyph.frag`
- Removed unused `uniform vec4 resolution;` (dead/unset).
- Switched both eye samples to `textureLod(..., 0.0)`.
- Added `clamp(..., 0.0, 1.0)` around the Dubois matrix result before output.
- **Visual-quality preservation:** Dubois matrices and alpha source (`color_tex_l.a`) are unchanged. Clamp only prevents out-of-range float blowup from malformed inputs/drivers; normal in-gamut colors are unaffected.

### `src/video_core/host_shaders/opengl_present_interlaced.frag`
- Switched eye samples to `textureLod(..., 0.0)`.
- Added a short comment clarifying row selection.
- **Visual-quality preservation:** same row-selection logic and same source textures; no color changes.

### `src/video_core/host_shaders/vulkan_present.frag`
- Switched `GetScreen` sampling to `textureLod(..., 0.0)` for dynamic and non-dynamic paths.
- Added defensive `default` branch returning screen texture 2 (matches existing valid-id domain).
- Kept `color = GetScreen(screen_id_l) * opacity;` exactly.
- **Visual-quality preservation:** identical opacity compositing and RGB pass-through; no filtering/color remap.

### `src/video_core/host_shaders/vulkan_present_anaglyph.frag`
- Switched eye samples to `textureLod(..., 0.0)` in both dynamic/non-dynamic paths.
- Added defensive default branch.
- Added `clamp(..., 0.0, 1.0)` around the Dubois matrix result.
- **Visual-quality preservation:** same Dubois matrices/alpha; clamp protects range only.

### `src/video_core/host_shaders/vulkan_present_interlaced.frag`
- Switched eye samples to `textureLod(..., 0.0)` in both dynamic/non-dynamic paths.
- Added defensive default branch and clarifying comment.
- **Visual-quality preservation:** same interlace selection logic and source values.

## Validation performed
- Generated embedded shader headers for all 6 modified shaders using the repository's `StringShaderHeader.cmake` + `source_shader.h.in` pipeline (the same mechanism used by `src/video_core/host_shaders/CMakeLists.txt`). All commands completed successfully.
- Attempted CMake configure for a build directory; it could not complete in this environment because required packages/dependencies were not installed (see command output). No shader compile/runtime regressions were observed in the packaging step that is directly affected by this batch.

## Notes / next safe batches (not applied)
- Audit other present/utility shaders for explicit LOD where 1:1 sampling is intended (only when semantics are confirmed).
- Consider aligning OpenGL/Vulkan present shader interface comments/unused uniform handling after confirming no external tooling depends on uniform names.
- Add a lightweight shader-header generation check script/CI target so shader-only changes get fast validation without a full emulator build.
