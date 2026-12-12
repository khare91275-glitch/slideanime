'use strict';

const express = require('express');
const multer = require('multer');
const path = require('path');
const fs = require('fs');
const os = require('os');
const crypto = require('crypto');
const { spawn } = require('child_process');
const { createCanvas, loadImage } = require('@napi-rs/canvas');

const PORT = Number(process.env.PORT || 8080);
const RENDER_API_KEY = (process.env.RENDER_API_KEY || '').trim();
const JOBS_ROOT = path.resolve(os.tmpdir(), 'slideanim-ffmpeg-jobs');
fs.mkdirSync(JOBS_ROOT, { recursive: true });

const WIDTH = 1280;
const HEIGHT = 720;
const FPS = 24;
const MAX_SLIDES = 60;
const JOB_TTL_MS = 30 * 60 * 1000;
const UUID_REGEX = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

const jobs = new Map();

function safeResolveInJobsRoot(...segments) {
  const resolved = path.resolve(JOBS_ROOT, ...segments);
  if (resolved !== JOBS_ROOT && !resolved.startsWith(JOBS_ROOT + path.sep)) {
    throw new Error('Invalid file path outside job sandbox');
  }
  return resolved;
}

function timingSafeBearerCheck(req, res, next) {
  if (!RENDER_API_KEY) return next();
  const header = req.headers.authorization || '';
  if (!header.startsWith('Bearer ')) {
    return res.status(401).json({ error: 'Unauthorized: missing Bearer token' });
  }
  const provided = Buffer.from(header.slice(7).trim(), 'utf8');
  const expected = Buffer.from(RENDER_API_KEY, 'utf8');
  if (provided.length !== expected.length || !crypto.timingSafeEqual(provided, expected)) {
    return res.status(403).json({ error: 'Forbidden: invalid RENDER_API_KEY' });
  }
  return next();
}

function checkFfmpegVersion() {
  return new Promise((resolve) => {
    const proc = spawn('ffmpeg', ['-version'], { shell: false });
    let out = '';
    proc.stdout.on('data', (d) => { out += d.toString('utf8'); });
    proc.on('error', () => resolve({ available: false, version: null }));
    proc.on('close', (code) => {
      const firstLine = out.split(/\r?\n/)[0] || '';
      resolve({ available: code === 0, version: firstLine.trim() || null });
    });
  });
}

function clamp(v, lo, hi) {
  return Math.max(lo, Math.min(hi, v));
}

function easeOutCubic(x) {
  const c = clamp(x, 0, 1);
  return 1 - Math.pow(1 - c, 3);
}

function easeOutBack(x) {
  const c = clamp(x, 0, 1);
  const c1 = 1.70158;
  const c3 = c1 + 1;
  return 1 + c3 * Math.pow(c - 1, 3) + c1 * Math.pow(c - 1, 2);
}

function hexToRgba(hex, alpha) {
  const clean = String(hex || '#FACC15').replace('#', '').trim();
  const full = clean.length === 3
    ? clean.split('').map((ch) => ch + ch).join('')
    : clean.padEnd(6, '0').slice(0, 6);
  const r = parseInt(full.slice(0, 2), 16) || 250;
  const g = parseInt(full.slice(2, 4), 16) || 204;
  const b = parseInt(full.slice(4, 6), 16) || 21;
  return `rgba(${r},${g},${b},${clamp(alpha, 0, 1)})`;
}

function roundedRectPath(ctx, x, y, w, h, r) {
  const radius = Math.min(r, w / 2, h / 2);
  ctx.beginPath();
  ctx.moveTo(x + radius, y);
  ctx.lineTo(x + w - radius, y);
  ctx.quadraticCurveTo(x + w, y, x + w, y + radius);
  ctx.lineTo(x + w, y + h - radius);
  ctx.quadraticCurveTo(x + w, y + h, x + w - radius, y + h);
  ctx.lineTo(x + radius, y + h);
  ctx.quadraticCurveTo(x, y + h, x, y + h - radius);
  ctx.lineTo(x, y + radius);
  ctx.quadraticCurveTo(x, y, x + radius, y);
  ctx.closePath();
}

function spawnAnswerSparkles(slide, settings) {
  const ans = (slide.zones || []).find((z) => z.type === 'answer');
  const cx = ans ? (ans.x + ans.w / 2) * WIDTH : WIDTH * 0.75;
  const cy = ans ? (ans.y + ans.h / 2) * HEIGHT : HEIGHT * 0.3;
  const colors = [settings.ansColor || '#10B981', settings.accentColor || '#FACC15', '#FFFFFF', '#38BDF8'];
  const list = [];
  for (let i = 0; i < 42; i++) {
    const angle = (Math.PI * 2 * i) / 42 + (i % 5) * 0.08;
    const speed = 130 + (i % 7) * 45;
    list.push({
      x: cx,
      y: cy,
      vx: Math.cos(angle) * speed,
      vy: Math.sin(angle) * speed - 90,
      size: 4 + (i % 5),
      color: colors[i % colors.length],
      life: 1.0
    });
  }
  return list;
}

function zoneRimColor(zoneType, settings) {
  switch (zoneType) {
    case 'question': return settings.qColor || '#FACC15';
    case 'option': return settings.optColor || '#38BDF8';
    case 'answer': return settings.ansColor || '#10B981';
    case 'explanation': return settings.expColor || '#F97316';
    default: return settings.accentColor || '#FACC15';
  }
}

function drawAnimatedZone(ctx, img, zone, style, progress, t, settings) {
  if (progress <= 0.001) return;
  const zx = zone.x * WIDTH;
  const zy = zone.y * HEIGHT;
  const zw = zone.w * WIDTH;
  const zh = zone.h * HEIGHT;
  const cx = zx + zw / 2;
  const cy = zy + zh / 2;

  const p = easeOutCubic(progress);
  const back = easeOutBack(progress);
  const rimColor = zoneRimColor(zone.type, settings);
  const glow = clamp(Number(settings.glowIntensity || 1.1), 0.3, 2.0);
  const rad = clamp(Number(settings.edgeFeather || 18), 4, 32);

  ctx.save();
  let scale = 1;
  let tx = 0;
  let ty = 0;
  let alpha = p;
  let clipW = zw;

  switch (style) {
    case 'pop':
      scale = 0.72 + 0.28 * back;
      break;
    case 'wipe':
      clipW = zw * p;
      alpha = clamp(p * 1.4, 0, 1);
      break;
    case 'slide':
      tx = (1 - p) * 60;
      break;
    case 'spotlight':
      scale = 0.94 + 0.06 * p;
      break;
    case 'combo':
    default:
      scale = 0.86 + 0.14 * back;
      ty = (1 - p) * 24;
      break;
  }

  ctx.globalAlpha = clamp(alpha, 0, 1);
  ctx.translate(cx + tx, cy + ty);
  ctx.scale(scale, scale);
  ctx.translate(-cx, -cy);

  // Soft outer luminous halo
  if (settings.highContrastRim !== false) {
    const pulse = 0.82 + 0.18 * Math.sin(t * 5.2);
    for (let ring = 3; ring >= 1; ring--) {
      ctx.save();
      roundedRectPath(ctx, zx, zy, clipW, zh, rad);
      ctx.strokeStyle = hexToRgba(rimColor, (0.12 * glow * pulse) / ring);
      ctx.lineWidth = ring * 6;
      ctx.stroke();
      ctx.restore();
    }
  }

  // Clipped crisp slide cutout
  ctx.save();
  roundedRectPath(ctx, zx, zy, clipW, zh, rad);
  ctx.clip();
  ctx.drawImage(img, 0, 0, WIDTH, HEIGHT);
  ctx.restore();

  // Sharp highlight rim
  if (settings.highContrastRim !== false) {
    roundedRectPath(ctx, zx, zy, clipW, zh, rad);
    ctx.strokeStyle = hexToRgba(rimColor, clamp(0.85 * glow, 0.4, 1));
    ctx.lineWidth = 3;
    ctx.stroke();
  }

  ctx.restore();
}

function drawCountdownRing(ctx, secLeft, totalCd, frac, accentColor) {
  const cx = WIDTH - 86;
  const cy = 84;
  const r = 46;

  ctx.save();
  ctx.beginPath();
  ctx.arc(cx, cy, r + 8, 0, Math.PI * 2);
  ctx.fillStyle = 'rgba(6, 9, 19, 0.84)';
  ctx.fill();

  ctx.beginPath();
  ctx.arc(cx, cy, r, 0, Math.PI * 2);
  ctx.strokeStyle = 'rgba(255,255,255,0.16)';
  ctx.lineWidth = 8;
  ctx.stroke();

  const urgent = secLeft <= 2;
  const ringColor = urgent ? '#F43F5E' : (accentColor || '#FACC15');
  ctx.beginPath();
  ctx.arc(cx, cy, r, -Math.PI / 2, -Math.PI / 2 + Math.PI * 2 * clamp(frac, 0, 1));
  ctx.strokeStyle = ringColor;
  ctx.lineWidth = 8;
  ctx.lineCap = 'round';
  ctx.stroke();

  ctx.fillStyle = '#FFFFFF';
  ctx.font = 'bold 36px "DejaVu Sans", sans-serif';
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText(String(secLeft), cx, cy + 2);
  ctx.restore();
}

function drawSlideFrame(ctx, img, slide, settings, t, particles) {
  const duration = Math.max(1, Number(slide.duration || 10));
  const tm = slide.timing || {
    qEnd: 2.2, optStart: 2.3, optStep: 0.9, optsEnd: 6.2,
    timerStart: 6.5, expEnd: 4.5, cd: Number(slide.countdownSec || 0)
  };
  const zones = Array.isArray(slide.zones) ? slide.zones : [];

  // Entrance transform
  const enterP = easeOutCubic(t / 0.45);
  ctx.save();
  ctx.fillStyle = '#060913';
  ctx.fillRect(0, 0, WIDTH, HEIGHT);

  if (slide.transition === 'slideleft') {
    ctx.translate((1 - enterP) * WIDTH * 0.25, 0);
    ctx.globalAlpha = enterP;
  } else if (slide.transition === 'fadezoom') {
    const s = 1.05 - 0.05 * enterP;
    ctx.translate(WIDTH / 2, HEIGHT / 2);
    ctx.scale(s, s);
    ctx.translate(-WIDTH / 2, -HEIGHT / 2);
    ctx.globalAlpha = enterP;
  }

  // Base dimmed backdrop (or full crisp image if no zones)
  if (zones.length === 0) {
    ctx.drawImage(img, 0, 0, WIDTH, HEIGHT);
  } else {
    ctx.save();
    ctx.globalAlpha *= 0.22;
    ctx.drawImage(img, 0, 0, WIDTH, HEIGHT);
    ctx.restore();

    const style = slide.style || 'combo';
    const optZones = zones.filter((z) => z.type === 'option').sort((a, b) => (a.order || 0) - (b.order || 0));
    const optOrderMap = new Map(optZones.map((z, i) => [z.id, i]));

    for (const z of zones) {
      let prog = 0;
      if (z.type === 'image') {
        prog = clamp((t - 0.1) / 0.55, 0, 1);
      } else if (z.type === 'question') {
        prog = clamp((t - 0.25) / 0.55, 0, 1);
      } else if (z.type === 'option') {
        const idx = optOrderMap.get(z.id) || 0;
        const start = tm.optStart + idx * tm.optStep;
        prog = clamp((t - start) / 0.45, 0, 1);
      } else if (z.type === 'answer') {
        prog = clamp((t - 0.2) / 0.5, 0, 1);
      } else if (z.type === 'explanation') {
        prog = clamp((t - 1.1) / 0.65, 0, 1);
      } else {
        prog = clamp((t - 0.2) / 0.5, 0, 1);
      }
      drawAnimatedZone(ctx, img, z, style, prog, t, settings);
    }
  }
  ctx.restore();

  // Countdown badge on Question slides
  if (slide.type === 'Q' && tm.cd > 0 && t >= tm.timerStart && t < tm.timerStart + tm.cd) {
    const remaining = tm.cd - (t - tm.timerStart);
    const secLeft = clamp(Math.ceil(remaining), 1, tm.cd);
    drawCountdownRing(ctx, secLeft, tm.cd, remaining / tm.cd, settings.accentColor);
  }

  // Answer celebration sparkles
  if (particles && particles.length > 0) {
    ctx.save();
    for (const p of particles) {
      ctx.globalAlpha = clamp(p.life, 0, 1);
      ctx.fillStyle = p.color;
      ctx.beginPath();
      ctx.arc(p.x, p.y, p.size, 0, Math.PI * 2);
      ctx.fill();
    }
    ctx.restore();
  }

  // Bottom progress bar
  if (settings.showBottomTimer !== false) {
    const barH = 8;
    ctx.fillStyle = 'rgba(255,255,255,0.16)';
    ctx.fillRect(0, HEIGHT - barH, WIDTH, barH);
    ctx.fillStyle = settings.accentColor || '#FACC15';
    ctx.fillRect(0, HEIGHT - barH, WIDTH * clamp(t / duration, 0, 1), barH);
  }
}

async function runFfmpegRenderJob(job) {
  const { jobDir, project, slideFiles, audioFile, outputFile } = job;
  const slides = Array.isArray(project.slides) ? project.slides : [];
  const settings = project.settings || {};

  if (slides.length === 0 || slides.length > MAX_SLIDES) {
    throw new Error(`Invalid slide count: ${slides.length} (allowed 1..${MAX_SLIDES})`);
  }

  const totalFrames = slides.reduce(
    (sum, s) => sum + Math.max(1, Math.ceil(clamp(Number(s.duration || 10), 1, 60) * FPS)),
    0
  );

  job.status = 'processing';
  job.phase = 'Starting FFmpeg H.264 encoder...';
  job.progress = 2;

  const ffmpegArgs = [
    '-y',
    '-f', 'rawvideo',
    '-pixel_format', 'rgba',
    '-video_size', `${WIDTH}x${HEIGHT}`,
    '-framerate', String(FPS),
    '-i', 'pipe:0',
    '-i', audioFile,
    '-c:v', 'libx264',
    '-preset', 'veryfast',
    '-crf', '20',
    '-pix_fmt', 'yuv420p',
    '-c:a', 'aac',
    '-b:a', '128k',
    '-ar', '44100',
    '-ac', '2',
    '-movflags', '+faststart',
    '-shortest',
    outputFile
  ];

  const ffmpeg = spawn('ffmpeg', ffmpegArgs, { shell: false, stdio: ['pipe', 'ignore', 'pipe'] });
  let stderrTail = '';
  ffmpeg.stderr.on('data', (chunk) => {
    stderrTail = (stderrTail + chunk.toString('utf8')).slice(-2000);
  });

  const ffmpegDone = new Promise((resolve, reject) => {
    ffmpeg.on('error', (err) => reject(new Error(`FFmpeg launch failed: ${err.message}`)));
    ffmpeg.on('close', (code) => {
      if (code === 0) resolve();
      else reject(new Error(`FFmpeg exited with code ${code}: ${stderrTail.slice(-400)}`));
    });
  });

  const canvas = createCanvas(WIDTH, HEIGHT);
  const ctx = canvas.getContext('2d');
  const dt = 1 / FPS;
  let renderedFrames = 0;

  try {
    for (let sIdx = 0; sIdx < slides.length; sIdx++) {
      const slide = slides[sIdx];
      const imgPath = slideFiles.get(slide.imageField);
      if (!imgPath || !fs.existsSync(imgPath)) {
        throw new Error(`Missing uploaded image for slide ${sIdx + 1}`);
      }
      const img = await loadImage(imgPath);
      const slideDur = clamp(Number(slide.duration || 10), 1, 60);
      const slideFrames = Math.max(1, Math.ceil(slideDur * FPS));
      let particles = slide.type === 'A' ? spawnAnswerSparkles(slide, settings) : [];

      job.currentSlide = sIdx + 1;
      job.phase = `FFmpeg rendering Slide ${sIdx + 1}/${slides.length}...`;

      for (let f = 0; f < slideFrames; f++) {
        const t = f * dt;
        drawSlideFrame(ctx, img, slide, settings, t, particles);

        if (particles.length > 0) {
          particles = particles
            .map((p) => ({
              ...p,
              x: p.x + p.vx * dt,
              y: p.y + p.vy * dt,
              vy: p.vy + 300 * dt,
              life: p.life - dt * 0.75
            }))
            .filter((p) => p.life > 0);
        }

        const rawRgba = Buffer.from(ctx.getImageData(0, 0, WIDTH, HEIGHT).data.buffer);
        const canContinue = ffmpeg.stdin.write(rawRgba);
        if (!canContinue) {
          await new Promise((resolve) => ffmpeg.stdin.once('drain', resolve));
        }

        renderedFrames++;
        if (f % 6 === 0 || f === slideFrames - 1) {
          job.progress = clamp(Math.round((renderedFrames / totalFrames) * 94), 3, 94);
        }
      }
    }

    job.phase = 'Finalizing H.264 MP4 container...';
    job.progress = 96;
    ffmpeg.stdin.end();
    await ffmpegDone;

    if (!fs.existsSync(outputFile) || fs.statSync(outputFile).size < 1024) {
      throw new Error('FFmpeg produced an empty MP4 file');
    }

    job.status = 'completed';
    job.progress = 100;
    job.phase = 'Render complete! Ready for download.';
    job.completedAt = Date.now();
  } catch (err) {
    try { ffmpeg.kill('SIGKILL'); } catch (_) { /* ignore */ }
    job.status = 'failed';
    job.error = err.message || 'FFmpeg render failed';
    job.phase = 'Render failed';
    job.completedAt = Date.now();
  } finally {
    // Cleanup source slide & audio files immediately; keep output MP4 until TTL
    for (const p of slideFiles.values()) {
      fs.promises.unlink(p).catch(() => {});
    }
    fs.promises.unlink(audioFile).catch(() => {});
  }
}

const app = express();
app.disable('x-powered-by');

app.get('/health', timingSafeBearerCheck, async (_req, res) => {
  const ff = await checkFfmpegVersion();
  res.json({
    ok: ff.available,
    ffmpegAvailable: ff.available,
    ffmpegVersion: ff.version
  });
});

const upload = multer({
  storage: multer.diskStorage({
    destination: (req, _file, cb) => {
      try {
        if (!req.renderJobId) {
          req.renderJobId = crypto.randomUUID();
          req.renderJobDir = safeResolveInJobsRoot(req.renderJobId);
          fs.mkdirSync(req.renderJobDir, { recursive: true });
        }
        cb(null, req.renderJobDir);
      } catch (e) {
        cb(e);
      }
    },
    filename: (_req, file, cb) => {
      const safeField = String(file.fieldname || 'file').replace(/[^a-zA-Z0-9_-]/g, '').slice(0, 32) || 'file';
      const ext = safeField === 'audio' ? '.wav' : safeField === 'project' ? '.json' : '.jpg';
      cb(null, `${safeField}${ext}`);
    }
  }),
  limits: {
    files: MAX_SLIDES + 2,
    fileSize: 100 * 1024 * 1024 // 100 MB max per file (supports long WAV decks)
  }
});

app.post('/api/render', timingSafeBearerCheck, upload.any(), async (req, res) => {
  try {
    const jobId = req.renderJobId;
    const jobDir = req.renderJobDir;
    if (!jobId || !jobDir) {
      return res.status(400).json({ error: 'Missing multipart upload payload' });
    }

    const files = Array.isArray(req.files) ? req.files : [];
    const projectFile = files.find((f) => f.fieldname === 'project');
    const audioFileObj = files.find((f) => f.fieldname === 'audio');

    let projectRaw = '';
    if (projectFile) {
      projectRaw = fs.readFileSync(projectFile.path, 'utf8');
      fs.promises.unlink(projectFile.path).catch(() => {});
    } else if (typeof req.body?.project === 'string') {
      projectRaw = req.body.project;
    }

    if (!projectRaw) {
      return res.status(400).json({ error: 'Missing project JSON payload' });
    }
    if (!audioFileObj) {
      return res.status(400).json({ error: 'Missing synced master audio WAV file' });
    }

    const project = JSON.parse(projectRaw);
    const slideFiles = new Map();
    for (const f of files) {
      if (f.fieldname.startsWith('slide_')) {
        slideFiles.set(f.fieldname, f.path);
      }
    }

    const outputFile = safeResolveInJobsRoot(jobId, 'output.mp4');
    const safeDownloadName = String(project.outputFileName || `SlideAnim_${jobId.slice(0, 8)}.mp4`)
      .replace(/[^a-zA-Z0-9._-]/g, '_')
      .slice(0, 80);

    const job = {
      jobId,
      jobDir,
      project,
      slideFiles,
      audioFile: audioFileObj.path,
      outputFile,
      outputFileName: safeDownloadName.endsWith('.mp4') ? safeDownloadName : `${safeDownloadName}.mp4`,
      status: 'queued',
      progress: 1,
      currentSlide: 1,
      phase: 'Queued on FFmpeg server...',
      error: null,
      createdAt: Date.now(),
      completedAt: null
    };
    jobs.set(jobId, job);

    // Start async FFmpeg render in background
    setImmediate(() => {
      runFfmpegRenderJob(job).catch((err) => {
        job.status = 'failed';
        job.error = err.message || 'Unexpected render error';
        job.completedAt = Date.now();
      });
    });

    return res.status(202).json({
      jobId,
      status: job.status,
      statusPath: `/api/render/${jobId}/status`,
      downloadPath: `/api/render/${jobId}/download`
    });
  } catch (err) {
    return res.status(400).json({ error: err.message || 'Invalid render request' });
  }
});

app.get('/api/render/:jobId/status', timingSafeBearerCheck, (req, res) => {
  const { jobId } = req.params;
  if (!UUID_REGEX.test(jobId)) {
    return res.status(400).json({ error: 'Invalid jobId' });
  }
  const job = jobs.get(jobId);
  if (!job) {
    return res.status(404).json({ error: 'Render job not found or expired' });
  }
  return res.json({
    jobId: job.jobId,
    status: job.status,
    progress: job.progress,
    currentSlide: job.currentSlide,
    phase: job.phase,
    error: job.error,
    downloadPath: `/api/render/${job.jobId}/download`
  });
});

app.get('/api/render/:jobId/download', timingSafeBearerCheck, (req, res) => {
  const { jobId } = req.params;
  if (!UUID_REGEX.test(jobId)) {
    return res.status(400).json({ error: 'Invalid jobId' });
  }
  const job = jobs.get(jobId);
  if (!job || job.status !== 'completed' || !fs.existsSync(job.outputFile)) {
    return res.status(404).json({ error: 'Rendered MP4 not ready or expired' });
  }
  const stat = fs.statSync(job.outputFile);
  res.setHeader('Content-Type', 'video/mp4');
  res.setHeader('Content-Length', String(stat.size));
  res.setHeader('Content-Disposition', `attachment; filename="${job.outputFileName}"`);
  fs.createReadStream(job.outputFile).pipe(res);
});

// Periodic cleanup of expired job artifacts
setInterval(() => {
  const now = Date.now();
  for (const [id, job] of jobs.entries()) {
    const refTime = job.completedAt || job.createdAt;
    if (now - refTime > JOB_TTL_MS) {
      fs.promises.rm(job.jobDir, { recursive: true, force: true }).catch(() => {});
      jobs.delete(id);
    }
  }
}, 5 * 60 * 1000).unref();

app.listen(PORT, '0.0.0.0', () => {
  console.log(`SlideAnim FFmpeg Render Server listening on port ${PORT}`);
});
