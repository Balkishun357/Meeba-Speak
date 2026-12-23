# Meeba AI Coach — Production Blender 4.2+ Specification & Pipeline

> **Important Status Note (Cloud Environment Limitation)**
>
> Manual professional 3D sculpting, quad retopology, UV unwrapping, PBR texturing, facial/body rigging, animation, and rendering **cannot** be performed in this cloud Android build container because it has **no Blender**, **no `bpy`**, **no GPU**, and **no 3D authoring suite**.
>
> Accordingly, **none** of the 6 final production deliverables (`meeba_ai_coach.blend`, `meeba_ai_coach.glb`, `meeba_ai_coach_turntable.mp4`, `meeba_ai_coach_facial_validation.png`, `meeba_ai_coach_viseme_demo.mp4`, `meeba_ai_coach_animation_demo.mp4`) have been fabricated or generated here, and no Android files or legacy avatar assets were modified.

## A. Reference & Character Identity
- Definitive visual reference: `public/assets/aistudio/Meeba_AI_Public_Speaking_Coach_779f30bb.png`
- Character: **Meeba AI Coach** — friendly, patient, confident young adult male mentor with warm South Asian-inspired appearance.
- Key palette (sampled from reference):
  - Skin: `#E3A982` (warm cheek blush `#D88A6B`)
  - Hair & brows: `#3A2419` (subtle warm rim `#5C3B2A`)
  - Eyes: sclera `#F8F7F4`, warm brown iris `#5A3318`, pupil `#120E0D`
  - Lips / oral cavity / teeth / tongue: `#C47768` / `#461B1D` / `#F3EEE6` / `#C96D68`
  - Polo shirt: lagoon teal `#008688`, dark placket/shadow `#006B6E`, crisp white collar & sleeve trim `#F2F2F0`, buttons `#0F4A4C`
  - Chest badge: yellow-to-teal `"M"` mark (`#F2C94C` → `#56C8BE`) above white `"meeba"` / `"AI Coach"` text (baked into shirt PBR albedo)
  - Backdrop: warm cream `#FBF0E1` → `#F5E2CC`

## B. Editable Blender Project Structure (`meeba_ai_coach.blend`)
Organize collections clearly:
1. `01_Reference` (front/3-4/side turnaround planes, excluded from export)
2. `02_Sculpt_HighPoly` (source sculpts, excluded from export)
3. `03_Export_Character` (clean retopologized meshes, UV maps, PBR materials, shape keys, armature — **export collection**)
4. `04_Rig_Controls` (custom bone shapes / control widgets, excluded from export)
5. `05_Studio` (warm cream world, 3-point area lights, portrait + turntable cameras, excluded from export)

## C. Facial Topology Checklist (Gate 2)
- Concentric quad edge loops around left/right eyes and lids.
- Concentric quad edge loops around lips and nasolabial folds.
- Sculpted upper and lower lips meeting cleanly in neutral pose.
- Separate recessed **oral cavity** mesh (dark interior).
- Separate **upper and lower teeth** meshes.
- Separate **tongue** mesh (rigged/deformed for `viseme_L` and `viseme_TH`).
- Articulated **Jaw** bone + clean lower-face skinning.
- Independent **eyeball** (`EyeLeft`/`EyeRight`) and **eyelid** geometry so blinking never clips or collapses.

## D. Mandatory 30 Facial Shape Keys (Gate 2 & Gate 3)
Every shape key below (except optional zero-delta neutral `viseme_sil`) **must** deform real vertices:

- **Core facial controls (19):**
  `jawOpen`, `mouthOpen`, `mouthClose`, `mouthSmileLeft`, `mouthSmileRight`, `mouthFrownLeft`, `mouthFrownRight`, `mouthFunnel`, `mouthPucker`, `mouthStretchLeft`, `mouthStretchRight`, `cheekRaiseLeft`, `cheekRaiseRight`, `eyeBlinkLeft`, `eyeBlinkRight`, `browUpLeft`, `browUpRight`, `browDownLeft`, `browDownRight`
- **Speech visemes (11):**
  `viseme_sil`, `viseme_AA`, `viseme_EE`, `viseme_OH`, `viseme_OO`, `viseme_FV`, `viseme_MBP`, `viseme_L`, `viseme_WQ`, `viseme_TH`, `viseme_CH`

> Test each L/R control individually and inspect combined interactions (`jawOpen + mouthSmileLeft/Right`, `viseme_AA + browUp`, `eyeBlinkLeft/Right + cheekRaiseLeft/Right`) to catch clipping or contradictory double-transforms.

## E. Body Armature (`MeebaCoachRig`, Gate 3)
Max **4 bone influences per vertex**, normalized to sum to `1.0` for Android/Filament GPU skinning.

Required bone names:
- Core: `Root`, `Pelvis`, `Spine`, `Spine1`, `Chest`, `Neck`, `Head`, `Jaw`, `EyeLeft`, `EyeRight`
- Left arm, wrist & 5 fingers: `ClavicleL`, `UpperArmL`, `ForearmL`, `HandL`, `Thumb1L..3L`, `Index1L..3L`, `Middle1L..3L`, `Ring1L..3L`, `Pinky1L..3L`
- Right arm, wrist & 5 fingers: `ClavicleR`, `UpperArmR`, `ForearmR`, `HandR`, `Thumb1R..3R`, `Index1R..3R`, `Middle1R..3R`, `Ring1R..3R`, `Pinky1R..3R`

## F. Six Named Animation Actions (Gate 4)
Author as independent actions pushed to NLA tracks (facial morphs remain independently controllable at runtime):
1. `idle_listen`
2. `talk_calm`
3. `talk_encouraging`
4. `think_brief`
5. `nod_warm`
6. `interrupted`

## G. Running Export, Clean-Scene Round-Trip Check & Rendering All 6 Deliverables (Gates 5–6)
Once `work/meeba_ai_coach_rigged.blend` is sculpted, rigged, textured, and animated in Blender 4.2+:

```bash
blender --background work/meeba_ai_coach_rigged.blend \
  --python tools/coach_v2_pipeline/blender_setup_and_export.py -- \
  --out-dir deliverables/coach_v2 \
  --render-all
```

Produced deliverables in `deliverables/coach_v2/`:
1. `meeba_ai_coach.blend`
2. `meeba_ai_coach.glb` (glTF 2.0, embedded textures, normals + morph targets, 6 NLA clips, no Draco)
3. `meeba_ai_coach_turntable.mp4` (360° studio orbit)
4. `meeba_ai_coach_facial_validation.png` (contact sheet of all 19 controls + 11 visemes)
5. `meeba_ai_coach_viseme_demo.mp4` (sequential visemes + smile/blink/brow transitions)
6. `meeba_ai_coach_animation_demo.mp4` (all 6 animation actions played sequentially)

The script also **clears the Blender scene and re-imports the actual exported `meeba_ai_coach.glb`** to confirm bones, materials, all 30 morph targets, and all 6 actions survived export.

Then run the independent zero-dependency binary check:

```bash
python3 tools/coach_v2_pipeline/validate_production_glb.py \
  deliverables/coach_v2/meeba_ai_coach.glb
```

## H. Quality Gates
1. **Gate 1 — Visual approval:** Side-by-side comparison against the approved reference image.
2. **Gate 2 — Facial topology:** Clean opening/closing/smiling/blinking with oral cavity, teeth, and tongue intact.
3. **Gate 3 — Rigging:** Body & facial controls operate independently; clavicles, shoulders, elbows, wrists, and 5 fingers deform cleanly (≤4 weights/vert).
4. **Gate 4 — Animation:** All 6 actions play naturally without exaggerated bobbing.
5. **Gate 5 — GLB:** Clean-scene re-import + `validate_production_glb.py` pass with zero external dependencies.
6. **Gate 6 — Talking demonstration:** Inspect turntable, facial validation sheet, viseme demo MP4, and animation demo MP4.
7. **Gate 7 — Android readiness:** Only after Gates 1–6 pass should `meeba_ai_coach.glb` be integrated into an isolated Android preview branch.
