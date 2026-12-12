package com.example.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.io.File
import java.io.FileOutputStream

object DemoSlideGenerator {

    fun createDemoSlides(slidesDir: File): List<SlideItem> {
        slidesDir.mkdirs()

        val qFile = File(slidesDir, "demo_1.jpg")
        val aFile = File(slidesDir, "demo_2.jpg")
        saveBitmapJpeg(renderDemoQuestionBitmap(), qFile)
        saveBitmapJpeg(renderDemoAnswerBitmap(), aFile)

        return listOf(
            SlideItem(
                id = "demo_1",
                name = "Demo Q1 (Left Art + Vert)",
                imagePath = qFile.absolutePath,
                type = SlideType.Q,
                style = AnimationStyle.COMBO,
                transition = EntranceTransition.FADEZOOM,
                duration = 12f,
                countdownSec = 5,
                locked = false,
                notes = "प्रश्न 1: 'आँखों देखा गदर' पाठ के मूल लेखक कौन हैं?",
                voiceSpeed = 1.06f,
                zones = listOf(
                    ZoneItem("z1", ZoneType.QUESTION, "Question", 0.02f, 0.015f, 0.96f, 0.135f, 1),
                    ZoneItem("z2", ZoneType.IMAGE, "Artwork", 0.036f, 0.185f, 0.422f, 0.745f, 0),
                    ZoneItem("z3", ZoneType.OPTION, "Option A", 0.50f, 0.20f, 0.468f, 0.125f, 2),
                    ZoneItem("z4", ZoneType.OPTION, "Option B", 0.50f, 0.355f, 0.468f, 0.125f, 3),
                    ZoneItem("z5", ZoneType.OPTION, "Option C", 0.50f, 0.51f, 0.468f, 0.125f, 4),
                    ZoneItem("z6", ZoneType.OPTION, "Option D", 0.50f, 0.665f, 0.468f, 0.125f, 5),
                    ZoneItem("z7", ZoneType.TIMER, "Timer", 0.785f, 0.87f, 0.182f, 0.07f, 6)
                )
            ),
            SlideItem(
                id = "demo_2",
                name = "Demo Ans 1 (Right Art + 2x2)",
                imagePath = aFile.absolutePath,
                type = SlideType.A,
                style = AnimationStyle.SPOTLIGHT,
                transition = EntranceTransition.GLIDE,
                duration = 8f,
                countdownSec = 0,
                locked = false,
                notes = "सही उत्तर है ऑप्शन B, पंडित विष्णुभट गोडसे वरसईकर। वे एक विद्वान पुरोहित थे जिन्होंने 1857 का गदर अपनी आँखों से देखा।",
                voiceSpeed = 1.06f,
                zones = listOf(
                    ZoneItem("z8", ZoneType.IMAGE, "Right Art", 0.563f, 0.178f, 0.405f, 0.76f, 0),
                    ZoneItem("z9", ZoneType.ANSWER, "Correct (B)", 0.287f, 0.197f, 0.246f, 0.156f, 1),
                    ZoneItem("z10", ZoneType.EXPLANATION, "Explanation", 0.028f, 0.588f, 0.505f, 0.348f, 2)
                )
            )
        )
    }

    private fun saveBitmapJpeg(bitmap: Bitmap, outFile: File) {
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, fos)
        }
        bitmap.recycle()
    }

    private fun renderDemoQuestionBitmap(): Bitmap {
        val w = 1280
        val h = 720
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Background gradient
        p.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), Color.parseColor("#0B1636"), Color.parseColor("#050A1A"), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null

        // Top header strip
        p.color = Color.parseColor("#112252")
        c.drawRect(0f, 0f, w.toFloat(), 108f, p)
        p.color = Color.parseColor("#D4AF37")
        c.drawRect(0f, 104f, w.toFloat(), 108f, p)

        // Question badge pill
        p.color = Color.parseColor("#FACC15")
        c.drawRoundRect(RectF(26f, 26f, 181f, 74f), 24f, 24f, p)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            color = Color.parseColor("#0B1636")
            textSize = 22f
            textAlign = Paint.Align.CENTER
        }
        drawCenteredText(c, "प्रश्न 1 / 10", 103.5f, 50f, textPaint)

        textPaint.color = Color.WHITE
        textPaint.textSize = 31f
        textPaint.textAlign = Paint.Align.LEFT
        drawCenteredText(c, "प्रश्न: 'आँखों देखा गदर' पाठ के मूल लेखक कौन हैं?", 205f, 52f, textPaint)

        // Left artwork frame
        val artRect = RectF(44f, 132f, 588f, 672f)
        p.shader = LinearGradient(
            artRect.left, artRect.top, artRect.left, artRect.bottom,
            intArrayOf(Color.parseColor("#D97706"), Color.parseColor("#78350F"), Color.parseColor("#1C1208")),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawRoundRect(artRect, 18f, 18f, p)
        p.shader = null

        // Subtle golden sun & heritage arch artwork inside the frame
        p.color = Color.argb(55, 254, 243, 199)
        c.drawCircle(artRect.centerX(), artRect.top + 225f, 128f, p)
        p.color = Color.argb(95, 251, 191, 36)
        c.drawCircle(artRect.centerX(), artRect.top + 225f, 84f, p)

        p.style = Paint.Style.STROKE
        p.strokeWidth = 5f
        p.color = Color.parseColor("#D4AF37")
        c.drawRoundRect(artRect, 18f, 18f, p)
        p.style = Paint.Style.FILL

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 96f
        textPaint.color = Color.parseColor("#FEF3C7")
        drawCenteredText(c, "1857", artRect.centerX(), artRect.top + 228f, textPaint)

        textPaint.textSize = 26f
        textPaint.color = Color.parseColor("#FEF3C7")
        drawCenteredText(c, "पं० विष्णुभट गोडसे (1857)", artRect.centerX(), artRect.top + 420f, textPaint)
        textPaint.textSize = 19f
        textPaint.color = Color.parseColor("#FDE68A")
        drawCenteredText(c, "आँखों देखा गदर — ऐतिहासिक स्मृतियाँ", artRect.centerX(), artRect.top + 462f, textPaint)

        // 4 Options on right
        val opts = listOf(
            "(A) आचार्य रामचंद्र शुक्ल",
            "(B) पं० विष्णुभट गोडसे वरसईकर",
            "(C) हरिशंकर परसाई",
            "(D) मुंशी प्रेमचंद"
        )
        opts.forEachIndexed { i, txt ->
            val oy = 144f + i * 112f
            val r = RectF(642f, oy, 1238f, oy + 90f)
            p.color = Color.parseColor("#152B63")
            c.drawRoundRect(r, 18f, 18f, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2f
            p.color = Color.parseColor("#3B5998")
            c.drawRoundRect(r, 18f, 18f, p)
            p.style = Paint.Style.FILL

            textPaint.color = Color.parseColor("#F8FAFC")
            textPaint.textSize = 27f
            textPaint.textAlign = Paint.Align.LEFT
            drawCenteredText(c, txt, 672f, oy + 45f, textPaint)
        }

        // Bottom-right timer pill
        val timerRect = RectF(1005f, 626f, 1237f, 674f)
        p.color = Color.parseColor("#F59E0B")
        c.drawRoundRect(timerRect, 24f, 24f, p)
        textPaint.color = Color.parseColor("#070B14")
        textPaint.textSize = 21f
        textPaint.textAlign = Paint.Align.CENTER
        drawCenteredText(c, "5 सेकंड सोचें...", timerRect.centerX(), timerRect.centerY(), textPaint)

        return bmp
    }

    private fun renderDemoAnswerBitmap(): Bitmap {
        val w = 1280
        val h = 720
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        p.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), Color.parseColor("#F3E5C8"), Color.parseColor("#DFC596"), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null

        p.color = Color.parseColor("#5C111B")
        c.drawRect(0f, 0f, w.toFloat(), 102f, p)
        p.color = Color.parseColor("#D4AF37")
        c.drawRect(0f, 98f, w.toFloat(), 102f, p)

        p.color = Color.parseColor("#FACC15")
        c.drawRoundRect(RectF(26f, 24f, 181f, 70f), 23f, 23f, p)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            color = Color.parseColor("#5C111B")
            textSize = 22f
            textAlign = Paint.Align.CENTER
        }
        drawCenteredText(c, "उत्तर 1 / 10", 103.5f, 47f, textPaint)

        textPaint.color = Color.WHITE
        textPaint.textSize = 30f
        textPaint.textAlign = Paint.Align.LEFT
        drawCenteredText(c, "सही उत्तर एवं परीक्षा मंत्र — 'आँखों देखा गदर'", 205f, 49f, textPaint)

        // Right artwork
        val artRect = RectF(720f, 128f, 1240f, 678f)
        p.shader = LinearGradient(
            artRect.left, artRect.top, artRect.left, artRect.bottom,
            intArrayOf(Color.parseColor("#991B1B"), Color.parseColor("#451A03"), Color.parseColor("#1C1917")),
            floatArrayOf(0f, 0.6f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawRoundRect(artRect, 18f, 18f, p)
        p.shader = null

        p.color = Color.argb(48, 253, 230, 138)
        c.drawCircle(artRect.centerX(), artRect.top + 235f, 120f, p)

        p.style = Paint.Style.STROKE
        p.strokeWidth = 5f
        p.color = Color.parseColor("#B8860B")
        c.drawRoundRect(artRect, 18f, 18f, p)
        p.style = Paint.Style.FILL

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 86f
        textPaint.color = Color.parseColor("#FDE68A")
        drawCenteredText(c, "इतिहास", artRect.centerX(), artRect.top + 235f, textPaint)

        textPaint.textSize = 24f
        textPaint.color = Color.parseColor("#FDE68A")
        drawCenteredText(c, "1857 का प्रत्यक्ष इतिहास", artRect.centerX(), artRect.top + 430f, textPaint)

        // 2x2 Options
        val opts = listOf(
            "(A) रामचंद्र शुक्ल",
            "(B) विष्णुभट गोडसे",
            "(C) हरिशंकर परसाई",
            "(D) मुंशी प्रेमचंद"
        )
        val coords = listOf(36f to 142f, 368f to 142f, 36f to 274f, 368f to 274f)
        opts.forEachIndexed { i, txt ->
            val (ox, oy) = coords[i]
            val isCorrect = i == 1
            val r = RectF(ox, oy, ox + 314f, oy + 112f)
            p.color = if (isCorrect) Color.parseColor("#047857") else Color.parseColor("#1E293B")
            c.drawRoundRect(r, 16f, 16f, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = if (isCorrect) 4f else 2f
            p.color = if (isCorrect) Color.parseColor("#34D399") else Color.parseColor("#64748B")
            c.drawRoundRect(r, 16f, 16f, p)
            p.style = Paint.Style.FILL

            textPaint.color = if (isCorrect) Color.WHITE else Color.parseColor("#CBD5E1")
            textPaint.textSize = 22f
            textPaint.textAlign = Paint.Align.CENTER
            drawCenteredText(c, txt, r.centerX(), r.centerY(), textPaint)
        }

        // Explanation card
        val expRect = RectF(36f, 424f, 682f, 674f)
        p.color = Color.parseColor("#1C1917")
        c.drawRoundRect(expRect, 20f, 20f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 3f
        p.color = Color.parseColor("#D4AF37")
        c.drawRoundRect(expRect, 20f, 20f, p)
        p.style = Paint.Style.FILL

        textPaint.color = Color.parseColor("#FBBF24")
        textPaint.textSize = 23f
        textPaint.textAlign = Paint.Align.CENTER
        drawCenteredText(c, "परीक्षा मंत्र / व्याख्या", expRect.centerX(), 466f, textPaint)

        textPaint.color = Color.parseColor("#F8FAFC")
        textPaint.textSize = 21f
        drawCenteredText(c, "पं० विष्णुभट गोडसे कोई पेशेवर लेखक नहीं, बल्कि एक विद्वान", expRect.centerX(), 534f, textPaint)
        drawCenteredText(c, "पुरोहित थे जिन्होंने 1857 के गदर को अपनी आँखों से देखा।", expRect.centerX(), 578f, textPaint)

        return bmp
    }

    private fun drawCenteredText(canvas: Canvas, text: String, x: Float, centerY: Float, paint: Paint) {
        val fm = paint.fontMetrics
        val baseline = centerY - (fm.ascent + fm.descent) / 2f
        canvas.drawText(text, x, baseline, paint)
    }
}
