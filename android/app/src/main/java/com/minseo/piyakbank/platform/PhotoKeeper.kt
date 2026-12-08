package com.minseo.piyakbank.platform

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal enum class PhotoResult { SAVED, CANCELLED, FAILED }

/**
 * Writes a print to the document the user picked. Nothing else leaves the app, and the
 * work database is never touched.
 */
internal class PhotoWriter(private val dispatcher: CoroutineDispatcher = Dispatchers.IO) {
    /** `open` is null when the picker was closed without choosing a document. */
    suspend fun write(open: (() -> OutputStream?)?, encode: (OutputStream) -> Boolean): PhotoResult {
        if (open == null) return PhotoResult.CANCELLED
        return try {
            withContext(dispatcher) {
                val stream = open() ?: error("파일을 열지 못했어요.")
                stream.use { output ->
                    currentCoroutineContext().ensureActive()
                    check(encode(output)) { "사진을 쓰지 못했어요." }
                }
                currentCoroutineContext().ensureActive()
            }
            PhotoResult.SAVED
        } catch (cancelled: CancellationException) {
            // Closing the owning ViewModel cancels the write. That is not a failed save.
            throw cancelled
        } catch (_: Exception) {
            PhotoResult.FAILED
        }
    }
}

/** The part of a picture that goes on the print: the largest 4:5 piece about its centre. */
internal data class PhotoCrop(val left: Int, val top: Int, val width: Int, val height: Int) {
    companion object {
        fun of(width: Int, height: Int): PhotoCrop {
            val w = maxOf(1, width); val h = maxOf(1, height)
            // Wider than 4:5 loses its sides; taller loses top and bottom alike.
            return if (w.toLong() * PhotoPrint.HEIGHT >= h.toLong() * PhotoPrint.WIDTH) {
                val cut = maxOf(1, (h.toLong() * PhotoPrint.WIDTH / PhotoPrint.HEIGHT).toInt())
                PhotoCrop((w - cut) / 2, 0, cut, h)
            } else {
                val cut = maxOf(1, (w.toLong() * PhotoPrint.HEIGHT / PhotoPrint.WIDTH).toInt())
                PhotoCrop(0, (h - cut) / 2, w, cut)
            }
        }
    }
}

/** The print of the roof's photo: the picture in a white sticker frame, the place and the day under it. */
internal object PhotoPrint {
    const val WIDTH = 960
    const val HEIGHT = 1200
    private const val MARGIN = 48f
    private const val FOOT = 196f
    private const val INK = 0xFF382C29.toInt()
    val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy년 M월 d일", Locale.KOREAN)

    fun framed(picture: Bitmap, title: String, day: String, typeface: Typeface = Typeface.DEFAULT_BOLD): Bitmap {
        val width = WIDTH + MARGIN * 2
        val height = HEIGHT + MARGIN + FOOT
        val print = Bitmap.createBitmap(width.toInt(), height.toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(print)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val card = RectF(4.5f, 4.5f, width - 4.5f, height - 4.5f)
        paint.style = Paint.Style.FILL; paint.color = Color.WHITE
        canvas.drawRoundRect(card, 72f, 72f, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 9f; paint.color = INK
        canvas.drawRoundRect(card, 72f, 72f, paint)

        val frame = RectF(MARGIN, MARGIN, MARGIN + WIDTH, MARGIN + HEIGHT)
        val crop = PhotoCrop.of(picture.width, picture.height)
        canvas.save()
        canvas.clipPath(Path().apply { addRoundRect(frame, 48f, 48f, Path.Direction.CW) })
        paint.style = Paint.Style.FILL; paint.color = Color.WHITE
        canvas.drawBitmap(picture, Rect(crop.left, crop.top, crop.left + crop.width, crop.top + crop.height), frame, paint)
        canvas.restore()
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 7.5f; paint.color = INK
        canvas.drawRoundRect(frame, 48f, 48f, paint)

        paint.style = Paint.Style.FILL; paint.typeface = typeface
        val line = MARGIN + HEIGHT + 82f
        paint.textAlign = Paint.Align.RIGHT; paint.textSize = 40f; paint.color = 0xFF6F655E.toInt()
        canvas.drawText(day, MARGIN + WIDTH - 12f, line, paint)
        // The place keeps to its side of the day, however long its name.
        val room = WIDTH - 24f - paint.measureText(day) - 36f
        paint.textAlign = Paint.Align.LEFT; paint.textSize = 54f; paint.color = INK
        while (paint.textSize > 30f && paint.measureText(title) > room) paint.textSize -= 2f
        canvas.drawText(title, MARGIN + 12f, line, paint)
        paint.textSize = 36f; paint.color = 0xFFE3A82B.toInt()
        canvas.drawText("삐약뱅크", MARGIN + 12f, line + 62f, paint)
        return print
    }
}

internal data class PhotoStatus(
    /** The print on show, or null when no photo is open. */
    val print: Bitmap? = null,
    val title: String = "",
    val day: LocalDate? = null,
    val writing: Boolean = false,
    val result: PhotoResult? = null,
)

/**
 * Keeps the print and a save in flight while the Activity is recreated. Application-only
 * references: no Activity or view is captured, and a rotation never cancels the write.
 */
internal class PhotoViewModel(application: Application) : AndroidViewModel(application) {
    private val resolver = application.contentResolver
    private val writer = PhotoWriter()
    private val mutable = MutableStateFlow(PhotoStatus())
    val status: StateFlow<PhotoStatus> = mutable

    /** A picture of the place becomes the print on show. Main thread, like every call here. */
    fun develop(picture: Bitmap, title: String, day: LocalDate, typeface: Typeface = Typeface.DEFAULT_BOLD) {
        if (mutable.value.writing) return
        viewModelScope.launch {
            val print = withContext(Dispatchers.Default) { PhotoPrint.framed(picture, title, day.format(PhotoPrint.DAY), typeface) }
            if (!mutable.value.writing) mutable.value = PhotoStatus(print, title, day)
        }
    }

    fun close() { if (!mutable.value.writing) mutable.value = PhotoStatus() }

    /** `uri` is the picked document, or null when the picker was closed. A write in flight is never replaced. */
    fun save(uri: Uri?, using: PhotoWriter = writer): Boolean {
        val current = mutable.value
        val print = current.print ?: return false
        if (current.writing) return false
        if (uri == null) return true
        mutable.value = current.copy(writing = true, result = null)
        viewModelScope.launch {
            try {
                val result = using.write({ resolver.openOutputStream(uri, "wt") }) { print.compress(Bitmap.CompressFormat.PNG, 100, it) }
                mutable.update { it.copy(writing = false, result = result) }
            } catch (cancelled: CancellationException) {
                mutable.update { it.copy(writing = false) }
                throw cancelled
            }
        }
        return true
    }
}
