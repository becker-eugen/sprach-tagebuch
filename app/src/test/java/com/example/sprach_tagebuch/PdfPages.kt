package com.example.sprach_tagebuch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.pdf.PdfDocument
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.util.ReflectionHelpers
import java.io.OutputStream

/** Robolectric kann keine PDF-Dateien schreiben. Hier landen die Seiten stattdessen als Bilder in [pages]. */
@Implements(PdfDocument::class)
class PdfPages {
    companion object {
        val pages = mutableListOf<Bitmap>()

        /**
         * Die Seite des PDF-Dokuments gibt ihre Zeichenfläche selbst frei. Damit das nicht doppelt geschieht
         * und Java abstürzt, bleiben diese hier bis zum Ende der Tests erhalten.
         */
        private val canvases = mutableListOf<Canvas>()

        @JvmStatic
        @Implementation
        fun nativeCreateDocument(): Long {
            pages.clear()
            return 1
        }

        @JvmStatic
        @Implementation
        fun nativeStartPage(document: Long, width: Int, height: Int, left: Int, top: Int, right: Int, bottom: Int): Long {
            val page = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(-1) }
            pages += page
            val canvas = Canvas(page).also { canvases += it }
            return ReflectionHelpers.callInstanceMethod(canvas, "getNativeCanvasWrapper")
        }

        @JvmStatic
        @Implementation
        fun nativeFinishPage(document: Long) = Unit

        @JvmStatic
        @Implementation
        fun nativeWriteTo(document: Long, out: OutputStream, chunk: ByteArray) = out.write("fertig".toByteArray())

        @JvmStatic
        @Implementation
        fun nativeClose(document: Long) = Unit
    }
}
