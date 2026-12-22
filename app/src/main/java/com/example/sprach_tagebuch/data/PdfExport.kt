package com.example.sprach_tagebuch.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.StaticLayout
import android.text.TextPaint
import com.example.sprach_tagebuch.R
import com.example.sprach_tagebuch.text.formatDate
import com.example.sprach_tagebuch.text.formatDuration
import com.example.sprach_tagebuch.text.formatTime
import com.example.sprach_tagebuch.text.localDate
import com.example.sprach_tagebuch.ui.exportNote
import java.io.File
import java.io.OutputStream
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Schreibt Einträge mit Bildern als A4-Seiten. [context] liefert die Texte in der App-Sprache. */
class PdfExport(private val context: Context, private val file: (Attachment) -> File) {
    private val locale = context.resources.configuration.locales[0]

    private val titlePaint = paint(24f, Typeface.create(Typeface.SERIF, Typeface.BOLD))
    private val monthPaint = paint(18f, Typeface.create(Typeface.SERIF, Typeface.BOLD), ACCENT)
    private val datePaint = paint(12f, Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD), ACCENT)
    private val notePaint = paint(9.5f, Typeface.SANS_SERIF, GREY)
    private val textPaint = paint(11f, Typeface.SERIF)

    /**
     * Fassung für eine KI: vorn die Bitte, kleinere Bilder und Standbilder, weil KI-Apps selten Videos annehmen.
     * Videos aus [sentVideos] gehen als eigene Datei mit; statt der Standbilder steht hier nur ihr Dateiname.
     */
    fun writeForAi(
        out: OutputStream,
        title: String,
        request: String,
        entries: List<DiaryEntry>,
        sentVideos: Map<Attachment, String>,
    ) = write(out, title, entries, monthHeadings = false, request, FRAMES_PER_VIDEO, sentVideos, MAX_PIXELS_FOR_AI)

    fun write(
        out: OutputStream,
        title: String,
        entries: List<DiaryEntry>,
        monthHeadings: Boolean,
        intro: String? = null,
        framesPerVideo: Int = 0,
        sentVideos: Map<Attachment, String> = emptyMap(),
        maxPixels: Double = MAX_PIXELS,
    ) {
        val document = PdfDocument()
        try {
            val pages = Pages(document)
            pages.text(title, titlePaint, after = 18f)
            intro?.let { pages.text(it, textPaint, after = 18f) }
            val pictures = entries.sumOf { item ->
                item.images.size + item.videos.count { it !in sentVideos } * framesPerVideo
            }
            val imageEdge = imageEdge(pictures, maxPixels)
            var month: YearMonth? = null
            for (item in entries) {
                val ofItem = YearMonth.from(localDate(item.entry.createdAt))
                if (monthHeadings && ofItem != month) {
                    val name = ofItem.format(DateTimeFormatter.ofPattern("LLLL", locale)).replaceFirstChar { it.uppercaseChar() }
                    pages.text(name, monthPaint, after = 10f, keepWithNext = 80f)
                }
                month = ofItem
                addEntry(pages, item, imageEdge, framesPerVideo, sentVideos)
            }
            pages.finish()
            document.writeTo(out)
        } finally {
            document.close()
        }
    }

    private fun addEntry(
        pages: Pages,
        item: DiaryEntry,
        imageEdge: Int,
        framesPerVideo: Int,
        sentVideos: Map<Attachment, String>,
    ) {
        val time = "${formatDate(item.entry.createdAt, locale)}, ${formatTime(item.entry.createdAt, locale)}"
        pages.text(time, datePaint, after = 3f, keepWithNext = 50f)
        context.exportNote(item)?.let { pages.text(it, notePaint, after = 4f, keepWithNext = 30f) }
        if (item.entry.text.isNotBlank()) pages.text(item.entry.text.trim(), textPaint, after = 8f)
        item.images.forEach { image -> load(file(image), imageEdge)?.let(pages::image) }
        if (framesPerVideo > 0) {
            item.videos.forEach { video ->
                sentVideos[video]?.let {
                    pages.text(context.getString(R.string.video_file, it), notePaint, after = 4f)
                    return@forEach
                }
                val frames = videoFrames(file(video), video.durationMs, framesPerVideo, imageEdge)
                if (frames.isEmpty()) return@forEach
                val label = context.getString(R.string.video_frames, formatDuration(video.durationMs))
                pages.text(label, notePaint, after = 4f, keepWithNext = MAX_IMAGE_HEIGHT)
                frames.forEach(pages::image)
            }
        }
        pages.space(14f)
    }

    /** Alle Bilder liegen bis zum Schluss im Speicher, deshalb werden viele Bilder kleiner. */
    private fun imageEdge(count: Int, maxPixels: Double) =
        min(MAX_IMAGE_EDGE, sqrt(maxPixels / count.coerceAtLeast(1)).roundToInt())

    private fun load(source: File, maxEdge: Int): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.path, options)
        // Erst grob verkleinert laden, dann genau auf die Zielgröße bringen.
        options.inSampleSize = (DiaryRepository.sampleSize(options.outWidth, options.outHeight, maxEdge) / 2).coerceAtLeast(1)
        options.inJustDecodeBounds = false
        val loaded = BitmapFactory.decodeFile(source.path, options) ?: return null
        val scale = maxEdge.toFloat() / maxOf(loaded.width, loaded.height)
        if (scale >= 1f) return loaded
        val width = (loaded.width * scale).roundToInt().coerceAtLeast(1)
        val height = (loaded.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(loaded, width, height, true).also { if (it !== loaded) loaded.recycle() }
    }

    private fun paint(size: Float, face: Typeface, color: Int = BLACK) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        typeface = face
        this.color = color
    }

    /** Verteilt Text und Bilder von oben nach unten auf Seiten. */
    private inner class Pages(private val document: PdfDocument) {
        private var number = 0
        private var page: PdfDocument.Page? = null
        private var y = 0f

        private fun canvas(): Canvas = (page ?: next()).canvas

        private fun next(): PdfDocument.Page {
            finish()
            number++
            y = MARGIN
            return document.startPage(PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, number).create()).also { page = it }
        }

        fun finish() {
            val open = page ?: return
            val label = number.toString()
            open.canvas.drawText(label, (WIDTH - notePaint.measureText(label)) / 2, HEIGHT - MARGIN / 2, notePaint)
            document.finishPage(open)
            page = null
        }

        fun space(height: Float) {
            y += height
        }

        fun text(text: String, paint: TextPaint, after: Float, keepWithNext: Float = 0f) {
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, CONTENT_WIDTH.toInt())
                .setLineSpacing(0f, 1.25f)
                .build()
            canvas()
            if (y + min(layout.height.toFloat(), 40f) + keepWithNext > BOTTOM) next()
            var line = 0
            while (line < layout.lineCount) {
                val top = layout.getLineTop(line)
                var end = line
                while (end < layout.lineCount && y + layout.getLineBottom(end) - top <= BOTTOM) end++
                if (end == line) {
                    next()
                    continue
                }
                val bottom = layout.getLineBottom(end - 1)
                val canvas = canvas()
                canvas.save()
                canvas.translate(MARGIN, y - top)
                canvas.clipRect(0f, top.toFloat(), CONTENT_WIDTH, bottom.toFloat())
                layout.draw(canvas)
                canvas.restore()
                y += bottom - top
                line = end
            }
            y += after
        }

        fun image(bitmap: Bitmap) {
            val scale = min(CONTENT_WIDTH / bitmap.width, MAX_IMAGE_HEIGHT / bitmap.height)
            val width = bitmap.width * scale
            val height = bitmap.height * scale
            canvas()
            if (y + height > BOTTOM) next()
            canvas().drawBitmap(bitmap, null, RectF(MARGIN, y, MARGIN + width, y + height), Paint(Paint.FILTER_BITMAP_FLAG))
            y += height + 8f
        }
    }

    private companion object {
        /** A4 in Punkt, also 1/72 Zoll. */
        const val WIDTH = 595
        const val HEIGHT = 842
        const val MARGIN = 56f
        const val CONTENT_WIDTH = WIDTH - 2 * MARGIN
        const val BOTTOM = HEIGHT - MARGIN
        const val MAX_IMAGE_HEIGHT = 300f
        const val MAX_IMAGE_EDGE = 1200
        const val MAX_PIXELS = 40_000_000.0
        const val MAX_PIXELS_FOR_AI = 15_000_000.0
        const val FRAMES_PER_VIDEO = 3
        const val BLACK = 0xFF22211E.toInt()
        const val GREY = 0xFF59544B.toInt()
        const val ACCENT = 0xFF1F5A54.toInt()
    }
}
