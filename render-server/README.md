# SlideAnim Pro — Online FFmpeg Render Server

This folder contains the standalone **FFmpeg Video Render Server** used by the SlideAnim Studio Pro Android app.

## Endpoints
- `GET /health` — Verifies server & `ffmpeg` availability.
- `POST /api/render` — Accepts multipart `project` JSON + `audio` WAV + `slide_0..N` images and starts FFmpeg `libx264` + `aac` rendering.
- `GET /api/render/:jobId/status` — Returns live FFmpeg progress percentage and status.
- `GET /api/render/:jobId/download` — Streams the finished `1280x720` H.264 + Stereo AAC `.mp4` back to the Android app.

## 1-Minute Deploy Options

### Option 1: Render.com (Free / Starter Docker Web Service)
1. Push this project to GitHub.
2. Create a **New Web Service** on Render.com -> select **Docker** -> set **Root Directory** to `render-server`.
3. Optionally set environment variable `RENDER_API_KEY` (and set the same key in AI Studio Secrets).
4. Deploy and copy your live `https://...onrender.com` URL into the **Online FFmpeg Render Server** box in the app's **Export** tab.

### Option 2: Google Cloud Run
```bash
gcloud run deploy slideanim-ffmpeg-server \
  --source ./render-server \
  --region asia-south1 \
  --memory 2Gi \
  --cpu 2 \
  --timeout 600 \
  --allow-unauthenticated
```
Copy the resulting `https://...run.app` URL into the app's **Export** tab (or AI Studio Secrets `RENDER_SERVER_URL`).
