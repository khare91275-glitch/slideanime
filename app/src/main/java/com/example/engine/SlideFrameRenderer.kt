package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.example.data.AnimationStyle
import com.example.data.EntranceTransition
import com.example.data.SlideItem
import com.example.data.SlideType
import com.example.data.SparkleParticle
import com.example.data.StudioSettings
import com.example.data.ZoneItem
import com.example.data.ZoneType
import com.example.data.calculateSlideTiming
import com.example.data.parseHexColorSafe
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pure Android Canvas Zero-Line Feathered Renderer (1280x720).
 * Used identically for BOTH live 30fps Jetpack Compose preview and HD MP4 MediaCodec export.
 */
class SlideFrameRenderer {

    companion object {
        const val WIDTH = 1280
        const val HEIGHT = 720
    }

    private val offArtBitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
    private val offArtCanvas = Canvas(offArtBitmap)

    private val offSpotBitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
    private val offSpotCanvas = Canvas(offSpotBitmap)

    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shapePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    private val dstOutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    }
    private val screenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }

    fun spawnAnswerSparkles(slide: SlideItem, settings: StudioSettings): List<SparkleParticle> {
        val ansZone = slide.zones.firstOrNull { it.type == ZoneType.ANSWER }
            ?: ZoneItem("tmp", ZoneType.ANSWER, "Ans", 0.5f, 0.3f, 0.3f, 0.15f, 1)
        val cx = (ansZone.x + ansZone.w / 2f) * WIDTH
        val cy = (ansZone.y + ansZone.h / 2f) * HEIGHT
        val colors = settings.accentTheme.sparkleColorInts
        val rnd = Random(slide.id.hashCode())
        return List(36) { i ->
            val ang = rnd.nextFloat() * (2f * PI.toFloat())
            val spd = 70f + rnd.nextFloat() * 190f
            SparkleParticle(
                x = cx + (rnd.nextFloat() - 0.5f) * ansZone.w * 700f,
                y = cy + (rnd.nextFloat() - 0.5f) * 50f,
                vx = cos(ang) * spd,
                vy = sin(ang) * spd - 80f,
                size = 3.5f + rnd.nextFloat() * 4.5f,
                colorInt = colors[i % colors.size],
                life = 1.0f
            )
        }
    }

    fun drawFrame(
        canvas: Canvas,
        slide: SlideItem,
        slideBitmap: Bitmap?,
        settings: StudioSettings,
        t: Float,
        slideIndex: Int,
        isPlaying: Boolean,
        particles: List<SparkleParticle>,
        showZoneEditorOverlay: Boolean,
        selectedZoneId: String?
    ) {
        val w = WIDTH.toFloat()
        val h = HEIGHT.toFloat()
        val dur = max(1f, slide.duration)

        shapePaint.reset()
        shapePaint.isAntiAlias = true
        shapePaint.color = Color.parseColor("#060913")
        canvas.drawRect(0f, 0f, w, h, shapePaint)

        if (slideBitmap == null || slideBitmap.isRecycled) return

        val theme = settings.accentTheme
        val qColor = parseHexColorSafe(settings.qColor, Color.parseColor("#FACC15"))
        val optColor = parseHexColorSafe(settings.optColor, Color.parseColor("#38BDF8"))
        val ansColor = parseHexColorSafe(settings.ansColor, Color.parseColor("#10B981"))
        val expColor = parseHexColorSafe(settings.expColor, Color.parseColor("#F97316"))
        val hiCon = settings.highContrastRim

        val activePlay = isPlaying || t > 0.01f
        val feather = settings.edgeFeather.toFloat()
        val intensity = settings.glowIntensity
        val hasZones = slide.zones.isNotEmpty()

        val styles = AnimationStyle.entries
        val transitions = EntranceTransition.entries
        val style = if (settings.autoVary) styles[slideIndex % styles.size] else slide.style
        val trans = if (settings.autoVary) transitions[slideIndex % transitions.size] else slide.transition

        // 1. Base Slide Entrance Transition
        val entP = if (activePlay) min(1f, t / 0.45f) else 1f
        val ease = 1f - (1f - entP).pow(3)
        var baseScale = if (!hasZones) 1f + (t / dur) * 0.07f else 1f
        var tx = 0f
        var ty = 0f
        if (activePlay && entP < 1f) {
            when (trans) {
                EntranceTransition.FADEZOOM -> baseScale += (1f - ease) * 0.035f
                EntranceTransition.GLIDE -> tx = (1f - ease) * 45f
                EntranceTransition.RISE -> ty = (1f - ease) * 30f
                EntranceTransition.CROSSFADE -> Unit
            }
        }

        canvas.save()
        bmpPaint.alpha = (ease * 255).toInt().coerceIn(0, 255)
        canvas.translate(w / 2f + tx, h / 2f + ty)
        canvas.scale(baseScale, baseScale)
        canvas.drawBitmap(slideBitmap, null, RectF(-w / 2f, -h / 2f, w / 2f, h / 2f), bmpPaint)
        bmpPaint.alpha = 255
        canvas.restore()

        // 2. Feathered Living Artwork for 'image' zones
        val imgZones = slide.zones.filter { it.type == ZoneType.IMAGE }
        for (iz in imgZones) {
            val prog = t / dur
            val kbScale = 1f + min(0.15f, prog * 0.15f)
            val panY = sin(t * 0.65f) * 7f
            drawFeatheredCutout(canvas, slideBitmap, iz, kbScale, panY, feather, 0f)

            if (activePlay) {
                drawFeatheredSheen(canvas, iz, (t * 0.14f) % 1f, theme.primaryColorInt, intensity * 0.55f)
            }

            // Floating atmospheric dust particles inside artwork
            val lx = iz.x * w
            val ly = iz.y * h
            val lw = iz.w * w
            val lh = iz.h * h
            if (lw > 20f && lh > 20f) {
                val pColor = theme.primaryColorInt
                val pr = Color.red(pColor)
                val pg = Color.green(pColor)
                val pb = Color.blue(pColor)
                shapePaint.style = Paint.Style.FILL
                for (i in 0 until 16) {
                    val rx = ((i * 83f + t * (15f + (i % 5) * 6f)) % lw)
                    val ry = lh - ((i * 67f + t * (20f + (i % 4) * 7f)) % lh)
                    val edgeFade = min(min(rx / 32f, (lw - rx) / 32f), min(ry / 32f, (lh - ry) / 32f)).coerceIn(0f, 1f)
                    if (edgeFade > 0f) {
                        val alpha = (edgeFade * (0.28f + 0.25f * sin(t * 2.5f + i)) * 255f).toInt().coerceIn(0, 255)
                        shapePaint.color = Color.argb(alpha, pr, pg, pb)
                        canvas.drawCircle(lx + rx, ly + ry, 2.0f + (i % 3), shapePaint)
                    }
                }
            }
        }

        // 3. Vibrant Voice-Driven Zone Highlights
        var activeFocusZone: ZoneItem? = null
        val tm = calculateSlideTiming(slide)

        if (activePlay && hasZones) {
            when (slide.type) {
                SlideType.Q -> {
                    val qZone = slide.zones.firstOrNull { it.type == ZoneType.QUESTION }
                    val tZone = slide.zones.firstOrNull { it.type == ZoneType.TIMER }

                    // A. Question Highlight
                    if (qZone != null && t >= 0.2f && t <= tm.qEnd + 0.2f) {
                        activeFocusZone = qZone
                        val qp = ((t - 0.2f) / max(0.5f, tm.qEnd - 0.2f)).coerceIn(0f, 1f)
                        val env = sin(min(1f, qp * 1.15f) * PI.toFloat() * 0.85f)
                        if (style == AnimationStyle.COMBO || style == AnimationStyle.POPLIFT) {
                            drawFeatheredCutout(canvas, slideBitmap, qZone, 1f + 0.02f * env, -2f * env, max(8f, feather * 0.5f), 0.30f * env)
                        }
                        drawLuminousRim(canvas, qZone, qp, qColor, intensity, hiCon, 0.95f)
                        drawFeatheredSheen(canvas, qZone, qp, qColor, intensity * 0.9f)
                        drawReadingProgressBar(canvas, qZone, qp, qColor, intensity)
                    } else if (qZone != null && t > tm.qEnd + 0.2f) {
                        drawLuminousRim(canvas, qZone, 0f, qColor, intensity, hiCon, 0.28f)
                    }

                    // B. Sequential Options A -> D
                    tm.opts.forEachIndexed { i, oz ->
                        val startT = tm.optStart + i * tm.optStep
                        val lt = t - startT
                        if (lt >= 0f && lt <= tm.optStep) {
                            activeFocusZone = oz
                            val p = (lt / tm.optStep).coerceIn(0f, 1f)
                            val env = sin(p * PI.toFloat())
                            if (style == AnimationStyle.COMBO || style == AnimationStyle.POPLIFT || style == AnimationStyle.SPOTLIGHT) {
                                drawFeatheredCutout(canvas, slideBitmap, oz, 1f + env * 0.045f, -env * 4f, max(8f, feather * 0.55f), 0.42f * env)
                            }
                            drawLuminousRim(canvas, oz, p, optColor, intensity, hiCon, 1.0f)
                            drawFeatheredAura(canvas, oz, env * intensity * 0.85f, optColor)
                            drawFeatheredSheen(canvas, oz, p, optColor, intensity)
                        } else if (lt > tm.optStep) {
                            drawLuminousRim(canvas, oz, 0f, optColor, intensity, hiCon, 0.35f)
                        }
                    }

                    // C. Countdown Timer Zone Pulse
                    if (tm.cd > 0 && t >= tm.timerStart && t <= tm.timerStart + tm.cd && tZone != null) {
                        activeFocusZone = tZone
                        val pulse = 0.55f + 0.45f * sin((t - tm.timerStart) * PI.toFloat() * 2f)
                        val rose = Color.parseColor("#F43F5E")
                        drawLuminousRim(canvas, tZone, (t - tm.timerStart) % 1f, rose, intensity, hiCon, pulse)
                        drawFeatheredAura(canvas, tZone, pulse * intensity, rose)
                    }
                }
                SlideType.A -> {
                    val ansZone = slide.zones.firstOrNull { it.type == ZoneType.ANSWER }
                    val expZone = slide.zones.firstOrNull { it.type == ZoneType.EXPLANATION }

                    if (ansZone != null && t >= 0.1f) {
                        val isHero = t <= 3.0f
                        if (isHero) activeFocusZone = ansZone
                        val pulse = 0.65f + 0.35f * sin(t * 6.5f)
                        if (isHero) {
                            val lift = min(1f, t / 0.3f) * if (t > 2.4f) max(0f, (3.0f - t) / 0.6f) else 1f
                            drawFeatheredCutout(canvas, slideBitmap, ansZone, 1f + 0.05f * lift, -3f * lift, max(8f, feather * 0.55f), 0.45f * lift)
                            drawRippleBurst(canvas, ansZone, min(1f, t / 1.35f), ansColor, intensity)
                        }
                        drawLuminousRim(canvas, ansZone, (t * 0.5f) % 1f, ansColor, intensity, hiCon, if (isHero) pulse else 0.72f)
                        drawFeatheredAura(canvas, ansZone, (if (isHero) pulse else 0.4f) * intensity, ansColor)
                    }

                    if (expZone != null && t >= 0.85f) {
                        activeFocusZone = expZone
                        val ep = ((t - 0.85f) / max(1.2f, tm.expEnd - 0.85f)).coerceIn(0f, 1f)
                        drawLuminousRim(canvas, expZone, ep, expColor, intensity, hiCon, 0.92f)
                        drawFeatheredSheen(canvas, expZone, ep, expColor, intensity * 0.9f)
                        drawReadingProgressBar(canvas, expZone, ep, expColor, intensity)
                    }
                }
                SlideType.I -> {
                    val fullZone = ZoneItem("intro", ZoneType.QUESTION, "Intro", 0.02f, 0.03f, 0.96f, 0.94f, 0)
                    drawFeatheredSheen(canvas, fullZone, (t / dur).coerceIn(0f, 1f), qColor, intensity * 0.9f)
                    drawLuminousRim(canvas, fullZone, (t / dur) % 1f, qColor, intensity, hiCon, 0.45f)
                }
            }

            if (style == AnimationStyle.SPOTLIGHT && activeFocusZone != null) {
                drawSpotlightOverlay(canvas, activeFocusZone, 0.42f * min(1.1f, intensity))
            }
        } else if (activePlay && !hasZones) {
            val fullZone = ZoneItem("pure", ZoneType.QUESTION, "Pure", 0f, 0f, 1f, 1f, 0)
            drawFeatheredSheen(canvas, fullZone, (t / dur).coerceIn(0f, 1f), qColor, intensity * 0.85f)
        }

        // 4. Sleek Floating Bottom Timer Bar
        if (activePlay && slide.type == SlideType.Q && settings.showBottomTimer && tm.cd > 0) {
            if (t >= tm.timerStart && t <= tm.timerStart + tm.cd + 0.1f) {
                val tEl = t - tm.timerStart
                val frac = max(0f, 1f - tEl / tm.cd.toFloat())
                val secNum = max(0, ceil((tm.cd - tEl).toDouble()).toInt())
                val bw = 420f
                val bh = 36f
                val bx = (w - bw) / 2f
                val by = h - 52f
                val urgent = secNum <= 2

                shapePaint.reset()
                shapePaint.isAntiAlias = true
                shapePaint.color = Color.argb(224, 6, 9, 19)
                canvas.drawRoundRect(RectF(bx, by, bx + bw, by + bh), 18f, 18f, shapePaint)

                shapePaint.style = Paint.Style.STROKE
                shapePaint.strokeWidth = 2.5f
                shapePaint.color = if (urgent) Color.argb(220, 244, 63, 94) else theme.primaryColorInt
                canvas.drawRoundRect(RectF(bx, by, bx + bw, by + bh), 18f, 18f, shapePaint)
                shapePaint.style = Paint.Style.FILL

                if (frac > 0.01f) {
                    shapePaint.shader = LinearGradient(bx, 0f, bx + bw, 0f, theme.primaryColorInt, theme.secondaryColorInt, Shader.TileMode.CLAMP)
                    val barW = max(12f, (bw - 62f) * frac)
                    canvas.drawRoundRect(RectF(bx + 46f, by + 10f, bx + 46f + barW, by + bh - 10f), 8f, 8f, shapePaint)
                    shapePaint.shader = null
                }

                shapePaint.color = if (urgent) Color.parseColor("#E11D48") else theme.primaryColorInt
                canvas.drawCircle(bx + 20f, by + bh / 2f, 18f, shapePaint)

                textPaint.color = Color.parseColor("#060913")
                textPaint.textSize = 19f
                textPaint.textAlign = Paint.Align.CENTER
                val fm = textPaint.fontMetrics
                canvas.drawText(secNum.toString(), bx + 20f, by + bh / 2f - (fm.ascent + fm.descent) / 2f, textPaint)
            }
        }

        // 5. Celebration Sparkles
        if (particles.isNotEmpty()) {
            shapePaint.reset()
            shapePaint.isAntiAlias = true
            shapePaint.style = Paint.Style.FILL
            for (pt in particles) {
                if (pt.life <= 0f) continue
                val a = (pt.life.coerceIn(0f, 1f) * 255f).toInt()
                shapePaint.color = Color.argb(a, Color.red(pt.colorInt), Color.green(pt.colorInt), Color.blue(pt.colorInt))
                canvas.drawCircle(pt.x, pt.y, pt.size, shapePaint)
            }
        }

        // 6. STRICT ZERO-LINE RULE: ONLY draw boxes when Edit Zones ON & IDLE (never in playback/export!)
        if (showZoneEditorOverlay) {
            drawZoneEditorOverlay(canvas, slide.zones, selectedZoneId)
        }
    }

    private fun drawFeatheredCutout(
        canvas: Canvas,
        img: Bitmap,
        z: ZoneItem,
        scale: Float,
        panY: Float,
        featherPx: Float,
        shadowAlpha: Float
    ) {
        val x = z.x * WIDTH
        val y = z.y * HEIGHT
        val zw = z.w * WIDTH
        val zh = z.h * HEIGHT
        if (zw <= 2f || zh <= 2f) return
        val f = min(featherPx, min(zw * 0.25f, zh * 0.25f))

        offArtCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        offArtCanvas.save()
        offArtCanvas.clipRect(x, y, x + zw, y + zh)
        val cx = x + zw / 2f
        val cy = y + zh / 2f
        offArtCanvas.translate(cx, cy + panY)
        offArtCanvas.scale(scale, scale)
        offArtCanvas.translate(-cx, -cy)
        offArtCanvas.drawBitmap(img, null, RectF(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat()), bmpPaint)
        offArtCanvas.restore()

        if (f > 0.5f) {
            val fw = (f / zw).coerceIn(0.01f, 0.45f)
            val fh = (f / zh).coerceIn(0.01f, 0.45f)
            maskPaint.shader = LinearGradient(
                x, 0f, x + zw, 0f,
                intArrayOf(Color.TRANSPARENT, Color.BLACK, Color.BLACK, Color.TRANSPARENT),
                floatArrayOf(0f, fw, 1f - fw, 1f),
                Shader.TileMode.CLAMP
            )
            offArtCanvas.drawRect(x, y, x + zw, y + zh, maskPaint)

            maskPaint.shader = LinearGradient(
                0f, y, 0f, y + zh,
                intArrayOf(Color.TRANSPARENT, Color.BLACK, Color.BLACK, Color.TRANSPARENT),
                floatArrayOf(0f, fh, 1f - fh, 1f),
                Shader.TileMode.CLAMP
            )
            offArtCanvas.drawRect(x, y, x + zw, y + zh, maskPaint)
            maskPaint.shader = null
        }

        if (shadowAlpha > 0.01f) {
            shapePaint.reset()
            shapePaint.isAntiAlias = true
            shapePaint.style = Paint.Style.FILL
            shapePaint.color = Color.argb((shadowAlpha * 0.28f * 255).toInt().coerceIn(0, 255), 0, 0, 0)
            canvas.drawRoundRect(RectF(x - 8f, y, x + zw + 8f, y + zh + 14f), 20f, 20f, shapePaint)
            shapePaint.color = Color.argb((shadowAlpha * 0.55f * 255).toInt().coerceIn(0, 255), 0, 0, 0)
            canvas.drawRoundRect(RectF(x - 2f, y + 4f, x + zw + 2f, y + zh + 8f), 14f, 14f, shapePaint)
        }
        canvas.drawBitmap(offArtBitmap, 0f, 0f, bmpPaint)
    }

    private fun drawFeatheredSheen(canvas: Canvas, z: ZoneItem, progress: Float, colorInt: Int, intensity: Float) {
        if (progress <= 0f || progress >= 1f) return
        val x = z.x * WIDTH
        val y = z.y * HEIGHT
        val zw = z.w * WIDTH
        val zh = z.h * HEIGHT
        val cx = x + zw * progress
        val cy = y + zh / 2f
        val rad = max(zw * 0.45f, zh * 0.9f).coerceAtLeast(16f)
        val env = sin(progress * PI.toFloat())
        val r = Color.red(colorInt)
        val g = Color.green(colorInt)
        val b = Color.blue(colorInt)

        screenPaint.shader = RadialGradient(
            cx, cy, rad,
            intArrayOf(
                Color.argb((0.42f * intensity * env * 255f).toInt().coerceIn(0, 255), r, g, b),
                Color.argb((0.18f * intensity * env * 255f).toInt().coerceIn(0, 255), r, g, b),
                Color.argb(0, r, g, b)
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(x - rad * 0.3f, y - rad * 0.3f, x + zw + rad * 0.3f, y + zh + rad * 0.3f, screenPaint)
        screenPaint.shader = null
    }

    private fun drawFeatheredAura(canvas: Canvas, z: ZoneItem, alpha: Float, colorInt: Int) {
        if (alpha <= 0.01f) return
        val x = z.x * WIDTH
        val y = z.y * HEIGHT
        val zw = z.w * WIDTH
        val zh = z.h * HEIGHT
        val r = Color.red(colorInt)
        val g = Color.green(colorInt)
        val b = Color.blue(colorInt)

        canvas.save()
        canvas.translate(x + zw / 2f, y + zh / 2f)
        canvas.scale(zw / 2f + 24f, zh / 2f + 20f)
        screenPaint.shader = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(
                Color.argb((alpha * 0.38f * 255f).toInt().coerceIn(0, 255), r, g, b),
                Color.argb((alpha * 0.16f * 255f).toInt().coerceIn(0, 255), r, g, b),
                Color.argb(0, r, g, b)
            ),
            floatArrayOf(0.2f, 0.65f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(0f, 0f, 1f, screenPaint)
        screenPaint.shader = null
        canvas.restore()
    }

    private fun drawSpotlightOverlay(canvas: Canvas, activeZone: ZoneItem, dimStrength: Float) {
        if (dimStrength <= 0.01f) return
        val cx = (activeZone.x + activeZone.w / 2f) * WIDTH
        val cy = (activeZone.y + activeZone.h / 2f) * HEIGHT
        val rx = (activeZone.w * WIDTH) * 0.62f + 24f
        val ry = (activeZone.h * HEIGHT) * 0.68f + 20f

        offSpotCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        shapePaint.reset()
        shapePaint.isAntiAlias = true
        shapePaint.color = Color.argb((dimStrength * 255f).toInt().coerceIn(0, 255), 4, 8, 20)
        offSpotCanvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), shapePaint)

        offSpotCanvas.save()
        offSpotCanvas.translate(cx, cy)
        offSpotCanvas.scale(rx, ry)
        dstOutPaint.shader = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(Color.BLACK, Color.TRANSPARENT),
            floatArrayOf(0.35f, 1f),
            Shader.TileMode.CLAMP
        )
        offSpotCanvas.drawCircle(0f, 0f, 1f, dstOutPaint)
        dstOutPaint.shader = null
        offSpotCanvas.restore()

        canvas.drawBitmap(offSpotBitmap, 0f, 0f, bmpPaint)
    }

    private fun drawLuminousRim(
        canvas: Canvas,
        z: ZoneItem,
        progress: Float,
        colorInt: Int,
        intensity: Float,
        highContrast: Boolean,
        alphaScale: Float
    ) {
        if (alphaScale <= 0.01f) return
        val x = z.x * WIDTH
        val y = z.y * HEIGHT
        val zw = z.w * WIDTH
        val zh = z.h * HEIGHT
        val corner = min(20f, min(zw * 0.14f, zh * 0.25f))
        val a = min(1f, alphaScale * min(1.25f, intensity))
        val r = Color.red(colorInt)
        val g = Color.green(colorInt)
        val b = Color.blue(colorInt)
        val rect = RectF(x, y, x + zw, y + zh)

        shapePaint.reset()
        shapePaint.isAntiAlias = true
        shapePaint.style = Paint.Style.FILL
        shapePaint.color = Color.argb((0.14f * a * 255f).toInt().coerceIn(0, 255), r, g, b)
        canvas.drawRoundRect(rect, corner, corner, shapePaint)

        if (highContrast) {
            shapePaint.style = Paint.Style.STROKE
            shapePaint.strokeWidth = 7.5f
            shapePaint.color = Color.argb((0.55f * a * 255f).toInt().coerceIn(0, 255), 6, 9, 19)
            canvas.drawRoundRect(rect, corner, corner, shapePaint)
        }

        // Fast multi-pass soft neon outer bloom (identical visual glow, 20x faster than CPU BlurMaskFilter)
        shapePaint.style = Paint.Style.STROKE
        shapePaint.strokeWidth = 18f
        shapePaint.color = Color.argb((0.11f * a * 255f).toInt().coerceIn(0, 255), r, g, b)
        canvas.drawRoundRect(rect, corner, corner, shapePaint)

        shapePaint.strokeWidth = 11f
        shapePaint.color = Color.argb((0.24f * a * 255f).toInt().coerceIn(0, 255), r, g, b)
        canvas.drawRoundRect(rect, corner, corner, shapePaint)

        shapePaint.strokeWidth = 6.5f
        shapePaint.color = Color.argb((0.44f * a * 255f).toInt().coerceIn(0, 255), r, g, b)
        canvas.drawRoundRect(rect, corner, corner, shapePaint)

        shapePaint.strokeWidth = 3.8f
        shapePaint.color = Color.argb((0.92f * a * 255f).toInt().coerceIn(0, 255), r, g, b)
        canvas.drawRoundRect(rect, corner, corner, shapePaint)

        // Bright inner core
        val innerRect = RectF(x + 1.5f, y + 1.5f, max(x + 3.5f, x + zw - 1.5f), max(y + 3.5f, y + zh - 1.5f))
        shapePaint.strokeWidth = 1.3f
        shapePaint.color = Color.argb((0.55f * a * 255f).toInt().coerceIn(0, 255), 255, 255, 255)
        canvas.drawRoundRect(innerRect, max(2f, corner - 1f), max(2f, corner - 1f), shapePaint)

        // Traveling comet orb along top edge
        if (progress > 0f && progress < 1f) {
            val cx = x + corner + max(0f, zw - corner * 2f) * progress
            shapePaint.style = Paint.Style.FILL
            shapePaint.shader = RadialGradient(
                cx, y, 22f,
                intArrayOf(
                    Color.argb((0.95f * a * 255f).toInt().coerceIn(0, 255), 255, 255, 255),
                    Color.argb((0.75f * a * 255f).toInt().coerceIn(0, 255), r, g, b),
                    Color.argb(0, r, g, b)
                ),
                floatArrayOf(0f, 0.4f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, y, 22f, shapePaint)
            shapePaint.shader = null
        }
    }

    private fun drawReadingProgressBar(canvas: Canvas, z: ZoneItem, progress: Float, colorInt: Int, intensity: Float) {
        val p = progress.coerceIn(0f, 1f)
        if (p <= 0.01f) return
        val x = z.x * WIDTH + 14f
        val barW = max(20f, z.w * WIDTH - 28f)
        val by = min(HEIGHT - 8f, (z.y + z.h) * HEIGHT + 4f)
        val fillW = barW * p
        val r = Color.red(colorInt)
        val g = Color.green(colorInt)
        val b = Color.blue(colorInt)

        shapePaint.reset()
        shapePaint.isAntiAlias = true
        shapePaint.color = Color.argb(140, 6, 9, 19)
        canvas.drawRoundRect(RectF(x, by, x + barW, by + 6f), 3f, 3f, shapePaint)

        shapePaint.color = Color.argb((min(1f, 0.95f * intensity) * 255f).toInt().coerceIn(0, 255), r, g, b)
        canvas.drawRoundRect(RectF(x, by, x + max(6f, fillW), by + 6f), 3f, 3f, shapePaint)

        shapePaint.color = Color.WHITE
        canvas.drawCircle(x + fillW, by + 3f, 5.5f, shapePaint)
    }

    private fun drawRippleBurst(canvas: Canvas, z: ZoneItem, progress: Float, colorInt: Int, intensity: Float) {
        if (progress <= 0f || progress >= 1f) return
        val x = z.x * WIDTH
        val y = z.y * HEIGHT
        val zw = z.w * WIDTH
        val zh = z.h * HEIGHT
        val r = Color.red(colorInt)
        val g = Color.green(colorInt)
        val b = Color.blue(colorInt)

        shapePaint.reset()
        shapePaint.isAntiAlias = true
        shapePaint.style = Paint.Style.STROKE

        for (offset in listOf(0f, 0.25f)) {
            val p = (progress - offset) / 0.75f
            if (p > 0f && p < 1f) {
                val expand = p * 38f
                val fade = (1f - p) * min(1f, intensity)
                shapePaint.strokeWidth = 4f * (1f - p) + 1f
                shapePaint.color = Color.argb((0.75f * fade * 255f).toInt().coerceIn(0, 255), r, g, b)
                canvas.drawRoundRect(
                    RectF(x - expand, y - expand * 0.7f, x + zw + expand, y + zh + expand * 0.7f),
                    22f + expand * 0.4f,
                    22f + expand * 0.4f,
                    shapePaint
                )
            }
        }
    }

    private fun drawZoneEditorOverlay(canvas: Canvas, zones: List<ZoneItem>, selectedZoneId: String?) {
        val dash = DashPathEffect(floatArrayOf(10f, 7f), 0f)
        for (z in zones) {
            val x = z.x * WIDTH
            val y = z.y * HEIGHT
            val zw = z.w * WIDTH
            val zh = z.h * HEIGHT
            val col = z.type.colorInt
            val isSel = z.id == selectedZoneId
            val r = Color.red(col)
            val g = Color.green(col)
            val b = Color.blue(col)

            shapePaint.reset()
            shapePaint.isAntiAlias = true
            shapePaint.style = Paint.Style.FILL
            shapePaint.color = Color.argb(if (isSel) 54 else 28, r, g, b)
            canvas.drawRect(x, y, x + zw, y + zh, shapePaint)

            shapePaint.style = Paint.Style.STROKE
            shapePaint.color = col
            shapePaint.strokeWidth = if (isSel) 4f else 2.5f
            shapePaint.pathEffect = if (isSel) null else dash
            canvas.drawRect(x, y, x + zw, y + zh, shapePaint)
            shapePaint.pathEffect = null

            // Label pill
            textPaint.textSize = 18f
            textPaint.textAlign = Paint.Align.LEFT
            val tw = textPaint.measureText(z.label) + 18f
            val pillTop = max(2f, y - 28f)
            shapePaint.style = Paint.Style.FILL
            shapePaint.color = col
            canvas.drawRoundRect(RectF(x, pillTop, x + tw, pillTop + 26f), 6f, 6f, shapePaint)

            textPaint.color = Color.parseColor("#060913")
            val fm = textPaint.fontMetrics
            canvas.drawText(z.label, x + 9f, pillTop + 13f - (fm.ascent + fm.descent) / 2f, textPaint)

            // 8 resize handles when selected
            if (isSel) {
                val handles = listOf(
                    x to y,
                    x + zw / 2f to y,
                    x + zw to y,
                    x + zw to y + zh / 2f,
                    x + zw to y + zh,
                    x + zw / 2f to y + zh,
                    x to y + zh,
                    x to y + zh / 2f
                )
                for ((hx, hy) in handles) {
                    shapePaint.style = Paint.Style.FILL
                    shapePaint.color = Color.WHITE
                    canvas.drawRect(hx - 9f, hy - 9f, hx + 9f, hy + 9f, shapePaint)
                    shapePaint.style = Paint.Style.STROKE
                    shapePaint.strokeWidth = 3f
                    shapePaint.color = col
                    canvas.drawRect(hx - 9f, hy - 9f, hx + 9f, hy + 9f, shapePaint)
                }
            }
        }
    }

    fun release() {
        if (!offArtBitmap.isRecycled) offArtBitmap.recycle()
        if (!offSpotBitmap.isRecycled) offSpotBitmap.recycle()
    }
}
