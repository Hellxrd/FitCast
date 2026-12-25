# FitCast — Local Open-Weight AI Outfit Stylist & Widget (Android)

**FitCast** runs **100% locally with zero Google API keys or cloud accounts**:

1. **Multi-Reference ArcFace Neural Face Recognition (`w600k_mbf.onnx`, 13.6 MB)**
   - Enrolls **1–5 reference selfies** from different angles and builds an L2-normalized centroid embedding.
   - Uses exact **5-point Umeyama similarity alignment** (`112×112` canonical ArcFace template) via **ONNX Runtime Android**.
   - Adjustable strictness (`Strict` / `Balanced` / `Relaxed`). Gracefully falls back to an offline landmark descriptor before the model is downloaded.

2. **Person-to-Face Outfit Ownership Verification (`PersonOutfitAttributor`)**
   - Detects **every face** in each gallery photo + full-body 33-landmark **ML Kit Pose Detection** (runs locally).
   - Verifies that **the matched user face is actually the person wearing the foreground outfit** — rejecting tiny background faces and group shots where someone else owns the pose skeleton.
   - Computes anatomically anchored **upper-body / lower-body / footwear / full-look crops** exclusively from the matched user's body, horizontally clamped away from adjacent people.

3. **Local Open-Weight Outfit Tagging (`CLIP ViT-B/32` INT8 ONNX, MIT License)**
   - Precomputes and caches zero-shot fashion label embeddings on-device once (`clip_text_quantized.onnx` + `clip_tokenizer.json`), then classifies each garment crop locally with `clip_vision_quantized.onnx`.
   - Extracts real dominant garment color names & hex codes while filtering out typical human skin-tone HSV ranges.

4. **Local Look Portraits & Optional Self-Hosted Open-Source Server**
   - **Verified Look on You**: Weather-graded `3:4` portrait built directly from your real pose-attributed photo wearing that outfit.
   - **Local Studio Lookboard**: Combines your reference selfie with exact cropped garments extracted from your own body.
   - **Optional LAN SD WebUI / Forge**: Point to your own PC running open-source Stable Diffusion (`--api`) over Wi-Fi — zero Google API keys!

5. **Live Weather + Full-Bleed Portrait Home Screen Widget**
   - Free **Open-Meteo** weather (no API key required).
   - Resizable `2×3` **FitCast Daily Look** home screen widget with morning `WorkManager` refresh and one-tap refresh button.

## Open-Weight Model Provenance (SHA-256 Verified In-App)

Open the **Models** tab in FitCast to download once or import local files:
- `w600k_mbf.onnx` (13.6 MB) — InsightFace Buffalo-S *(personal / non-commercial research weights)*
- `clip_vision_quantized.onnx` (89.1 MB) — OpenAI CLIP ViT-B/32 quantized ONNX *(MIT License)*
- `clip_text_quantized.onnx` (64.0 MB) — OpenAI CLIP ViT-B/32 quantized ONNX *(MIT License)*
- `clip_tokenizer.json` (2.2 MB) — OpenAI CLIP BPE tokenizer *(MIT License)*

## Run in Android Studio

1. Unzip `FitCast.zip` and open the `FitCast` folder in **Android Studio**.
2. Let Gradle sync (install **Android SDK 35** if prompted; use JDK 17 or 21).
3. Click **Run ▶** on your Android phone or emulator.
4. Go to **Models** → tap **Download All Open-Weight Models (~169 MB)** (or import local `.onnx` files).
5. Go to **Scan** → enroll 1–5 clear selfies → tap **Scan Gallery & Verify Outfits**.
6. Go to **Today** → tap **Pin Widget** to place **FitCast Daily Look** on your home screen.
