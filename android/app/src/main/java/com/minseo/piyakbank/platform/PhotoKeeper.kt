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
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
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
    /** PB.C.line and PB.C.ink. */
    private const val INK = 0xFF2B2A3F.toInt()
    /** The ink at 60 % over the white card. */
    private const val DAY_INK = 0xFF807F8C.toInt()
    /** iOS footnote semibold: the system sans at weight 600 where the platform has weights, else its medium face. */
    private val DAY_FACE: Typeface by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Typeface.create(Typeface.DEFAULT, 600, false)
        else Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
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

        // As the iPhone's print at three times its size: the day in the system font, semibold, ink at 60 % on the white card.
        paint.style = Paint.Style.FILL
        val line = MARGIN + HEIGHT + 82f
        paint.typeface = DAY_FACE; paint.fontFeatureSettings = "tnum"
        paint.textAlign = Paint.Align.RIGHT; paint.textSize = 39f; paint.color = DAY_INK
        canvas.drawText(day, MARGIN + WIDTH - 12f, line, paint)
        // The place keeps to its side of the day, however long its name.
        val room = WIDTH - 24f - paint.measureText(day) - 36f
        paint.typeface = typeface; paint.fontFeatureSettings = null
        paint.textAlign = Paint.Align.LEFT; paint.textSize = 60f; paint.color = INK
        while (paint.textSize > 30f && paint.measureText(title) > room) paint.textSize -= 2f
        canvas.drawText(title, MARGIN + 12f, line, paint)
        paint.textSize = 39f; paint.color = 0xFFE3A82B.toInt()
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

    /**
     * A picture of the place becomes the print on show. Main thread, like every call here.
     * `revealAfterMillis`: the print shows no sooner than this after the call, so the pose and
     * the flash are seen first (0.7 s on iPhone). Kept here so a rotation does not lose the photo.
     */
    fun develop(picture: Bitmap, title: String, day: LocalDate, typeface: Typeface = Typeface.DEFAULT_BOLD, revealAfterMillis: Long = 0L) {
        if (mutable.value.writing) return
        val asked = System.nanoTime()
        viewModelScope.launch {
            val print = withContext(Dispatchers.Default) { PhotoPrint.framed(picture, title, day.format(PhotoPrint.DAY), typeface) }
            val left = revealAfterMillis - (System.nanoTime() - asked) / 1_000_000
            if (left > 0) delay(left)
            if (!mutable.value.writing) mutable.value = PhotoStatus(print, title, day)
        }
    }

    /** The failed save was seen: its alert closes and the print stays open to try again. */
    fun dismissFailure() = mutable.update { if (it.result == PhotoResult.FAILED) it.copy(result = null) else it }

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
