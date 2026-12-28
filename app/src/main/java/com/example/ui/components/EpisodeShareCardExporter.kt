package com.example.ui.components

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.example.data.media.AdaptiveImagePolicy
import com.example.ui.design.NovaImagePipeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class EpisodeShareCardPayload(
    val workTitle: String,
    val displayLabel: String,
    val hookTitle: String,
    val pulseLines: List<String>,
    val rating10: Int? = null,
    val reactionTag: String? = null,
    val isSpoilerMasked: Boolean = false,
    val stillUrl: String? = null
)

/**
 * Generates a sleek 1080×1350 dark-luxury story card JPEG from the cached raw disk master
 * (never makes a blocking network request; gracefully renders an obsidian gradient offline).
 * Strictly applies real box-blur spoiler masking when [EpisodeShareCardPayload.isSpoilerMasked] is true.
 */
object EpisodeShareCardExporter {
    private const val CARD_W = 1080
    private const val CARD_H = 1350

    suspend fun exportCard(
        context: Context,
        payload: EpisodeShareCardPayload
    ): File = withContext(Dispatchers.IO) {
        val outDir = File(context.cacheDir, "shared_cards").apply { mkdirs() }
        val safeName = payload.workTitle
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(28)
            .ifBlank { "nova" }
        val safeEp = payload.displayLabel
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(18)
            .ifBlank { "card" }
        val outFile = File(outDir, "nova_ep_${safeName}_${safeEp}.jpg")

        val bitmap = Bitmap.createBitmap(CARD_W, CARD_H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // 1. Base obsidian background
        canvas.drawColor(Color.rgb(5, 6, 10))
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                CARD_W * 0.5f, CARD_H * 0.16f, CARD_W * 0.78f,
                intArrayOf(Color.argb(65, 230, 200, 138), Color.argb(28, 77, 227, 255), Color.TRANSPARENT),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, CARD_W.toFloat(), CARD_H.toFloat(), glowPaint)

        // 2. Top 16:9 hero still from cached raw disk master (zero network calls)
        val heroHeight = 608
        val cachedFile = NovaImagePipeline.openCachedMasterFile(context, payload.stillUrl)
        val rawStill: Bitmap? = cachedFile?.let { file ->
            runCatching { decodeSampledBitmap(file, CARD_W, heroHeight) }.getOrNull()
        }
        if (rawStill != null) {
            val drawBmp = if (payload.isSpoilerMasked) {
                AdaptiveImagePolicy.createSpoilerBlurredBitmap(rawStill, targetWidth = 40, radius = 4)
            } else {
                rawStill
            }
            drawCenterCrop(canvas, drawBmp, Rect(0, 0, CARD_W, heroHeight))
            if (drawBmp !== rawStill) drawBmp.recycle()
            rawStill.recycle()
        }

        // Seamless bottom fade into VoidBlack
        val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, heroHeight * 0.28f, 0f, heroHeight.toFloat() + 18f,
                intArrayOf(Color.TRANSPARENT, Color.argb(170, 5, 6, 10), Color.rgb(5, 6, 10)),
                floatArrayOf(0f, 0.7f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, CARD_W.toFloat(), heroHeight.toFloat() + 24f, scrimPaint)

        // 3. Spoiler-safe seal if masked
        if (payload.isSpoilerMasked) {
            val sealPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(200, 12, 13, 20)
            }
            val sealBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(120, 230, 200, 138)
                style = Paint.Style.STROKE
                strokeWidth = 2f
            }
            val rect = RectF(CARD_W / 2f - 170f, heroHeight / 2f - 32f, CARD_W / 2f + 170f, heroHeight / 2f + 32f)
            canvas.drawRoundRect(rect, 32f, 32f, sealPaint)
            canvas.drawRoundRect(rect, 32f, 32f, sealBorder)
            val txtPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(230, 200, 138)
                textSize = 26f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
                letterSpacing = 0.08f
            }
            canvas.drawText("SPOILER-MASKED", CARD_W / 2f, heroHeight / 2f + 10f, txtPaint)
        }

        val leftX = 72f
        val contentW = CARD_W - 144

        // 4. Display badge + Rating chip
        var cursorY = heroHeight.toFloat() - 28f
        val badgePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(230, 200, 138)
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.14f
        }
        canvas.drawText(payload.displayLabel.uppercase(), leftX, cursorY, badgePaint)

        if (payload.rating10 != null) {
            val ratingText = "★ ${payload.rating10}/10"
            val rPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(77, 227, 255)
                textSize = 28f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.RIGHT
            }
            canvas.drawText(ratingText, CARD_W - leftX, cursorY, rPaint)
        }

        cursorY += 46f
        val showPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(180, 234, 234, 234)
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        canvas.drawText(payload.workTitle, leftX, cursorY, showPaint)

        // 5. Hook title
        cursorY += 36f
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 54f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titleLayout = StaticLayout.Builder
            .obtain(payload.hookTitle.ifBlank { payload.displayLabel }, 0, payload.hookTitle.ifBlank { payload.displayLabel }.length, titlePaint, contentW)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(6f, 1.0f)
            .setMaxLines(2)
            .build()
        canvas.save()
        canvas.translate(leftX, cursorY)
        titleLayout.draw(canvas)
        canvas.restore()
        cursorY += titleLayout.height + 42f

        // 6. Glass 10-SECOND PULSE card
        val pulseText = payload.pulseLines.take(2).joinToString("\n").ifBlank { "Captured in my personal journal." }
        val pulsePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(235, 234, 234, 234)
            textSize = 31f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val pulseLayout = StaticLayout.Builder
            .obtain(pulseText, 0, pulseText.length, pulsePaint, contentW - 72)
            .setLineSpacing(10f, 1.0f)
            .setMaxLines(5)
            .build()
        val boxRect = RectF(leftX, cursorY, CARD_W - leftX, cursorY + pulseLayout.height + 108f)
        canvas.drawRoundRect(
            boxRect,
            32f,
            32f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(210, 18, 19, 27) }
        )
        canvas.drawRoundRect(
            boxRect,
            32f,
            32f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(38, 255, 255, 255)
                style = Paint.Style.STROKE
                strokeWidth = 2f
            }
        )
        val pulseLabelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(145, 234, 234, 234)
            textSize = 22f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.14f
        }
        canvas.drawText("10-SECOND PULSE", leftX + 36f, cursorY + 46f, pulseLabelPaint)
        canvas.save()
        canvas.translate(leftX + 36f, cursorY + 68f)
        pulseLayout.draw(canvas)
        canvas.restore()

        // 7. Footer stamp
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, 234, 234, 234)
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.18f
        }
        canvas.drawText("ANIME TRACKER NOVA", leftX, CARD_H - 64f, footerPaint)
        if (!payload.reactionTag.isNullOrBlank()) {
            val tagPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(230, 200, 138)
                textSize = 24f
                textAlign = Paint.Align.RIGHT
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText(payload.reactionTag.uppercase(), CARD_W - leftX, CARD_H - 64f, tagPaint)
        }

        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, fos)
        }
        bitmap.recycle()
        outFile
    }

    fun launchShareSheet(context: Context, cardFile: File, title: String) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cardFile)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, title)
                clipData = ClipData.newRawUri(title, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share Episode Card"))
        }
    }

    private fun decodeSampledBitmap(file: File, reqW: Int, reqH: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= reqW && bounds.outHeight / (sample * 2) >= reqH) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(file.absolutePath, opts)
    }

    private fun drawCenterCrop(canvas: Canvas, src: Bitmap, dest: Rect) {
        val srcRatio = src.width.toFloat() / src.height.coerceAtLeast(1)
        val dstRatio = dest.width().toFloat() / dest.height().coerceAtLeast(1)
        val srcRect = if (srcRatio > dstRatio) {
            val cropW = (src.height * dstRatio).toInt()
            val x = (src.width - cropW) / 2
            Rect(x, 0, x + cropW, src.height)
        } else {
            val cropH = (src.width / dstRatio).toInt()
            val y = (src.height - cropH) / 2
            Rect(0, y, src.width, y + cropH)
        }
        canvas.drawBitmap(src, srcRect, dest, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    }
}
