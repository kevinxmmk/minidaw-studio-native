package com.vinzzbeatz.studio.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.vinzzbeatz.studio.R
import com.vinzzbeatz.studio.model.Clip
import com.vinzzbeatz.studio.model.Note
import com.vinzzbeatz.studio.model.WaveType
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Piano roll: rentang tampil C3 (48) .. B5 (83), tuts piano kiri 64dp.
 * Tap sel kosong = tambah not, tap not = pilih, drag not = geser,
 * drag kosong = pan, pinch 2 jari = zoom horizontal.
 */
class PianoRollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    lateinit var clip: Clip
    var wave: WaveType = WaveType.SAW
    var onNotesChanged: (() -> Unit)? = null
    var onPreviewNote: ((Int) -> Unit)? = null
    var pxPerBeat: Float = 56f
    var selectedNote: Note? = null

    private val density = context.resources.displayMetrics.density
    private fun dp(value: Float): Float = value * density
    private fun sp(value: Float): Float = value * density

    private val midiTop = 83
    private val midiBottom = 48
    private val rowCount = midiTop - midiBottom + 1 // 36 baris

    private val rowH: Float get() = dp(36f)
    private val keysW: Float get() = dp(64f)

    private val blackKeys = setOf(1, 3, 6, 8, 10) // C#, D#, F#, G#, A#

    private val paintBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.bg)
    }
    private val paintBlackRow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.panel)
    }
    private val paintGrid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.gridLine)
        strokeWidth = 1f
    }
    private val paintBar = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.barLine)
        strokeWidth = 2f
    }
    private val paintWhiteKey = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E8EAED")
        style = Paint.Style.FILL
    }
    private val paintBlackKey = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#141518")
        style = Paint.Style.FILL
    }
    private val paintKeyLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.gridLine)
        strokeWidth = 1f
    }
    private val paintKeyText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#111111")
        textSize = sp(12f)
        textAlign = Paint.Align.CENTER
    }
    private val paintNote = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.orange)
        style = Paint.Style.FILL
    }
    private val paintNoteSelected = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.green)
        style = Paint.Style.FILL
    }

    private val noteRect = RectF()

    // State sentuhan.
    private var dragNote: Note? = null
    private var dragOrigStart = 0f
    private var dragOrigMidi = 60
    private var downX = 0f
    private var downY = 0f
    private var moved = false
    private var panStartX = 0
    private var panStartY = 0
    private var pinching = false
    private var lastPinchDist = 0f

    private fun midiToRow(midi: Int): Int = midiTop - midi
    private fun rowToMidi(row: Int): Int = midiTop - row
    private fun beatToX(beat: Float): Float = keysW + beat * pxPerBeat
    private fun xToBeat(x: Float): Float = (x - keysW) / pxPerBeat
    private fun yToMidi(y: Float): Int {
        val row = (y / rowH).toInt().coerceIn(0, rowCount - 1)
        return rowToMidi(row)
    }

    private fun contentWidth(): Float {
        val beats = if (::clip.isInitialized) clip.lengthBeats else 8f
        return keysW + beats * pxPerBeat
    }

    private fun contentHeight(): Float = rowCount * rowH

    private fun maxScrollX(): Int = max(0, (contentWidth() - width).toInt())
    private fun maxScrollY(): Int = max(0, (contentHeight() - height).toInt())

    private fun hitNote(x: Float, y: Float): Note? {
        if (!::clip.isInitialized) return null
        val midi = yToMidi(y)
        // Cari dari not terakhir (yang digambar paling atas).
        for (note in clip.notes.asReversed()) {
            if (note.midi != midi) continue
            val left = beatToX(note.startBeat)
            val right = left + note.lengthBeats * pxPerBeat
            if (x in left..right) return note
        }
        return null
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val contentW = contentWidth().toInt() + paddingLeft + paddingRight
        val contentH = contentHeight().toInt() + paddingTop + paddingBottom
        val wMode = MeasureSpec.getMode(widthMeasureSpec)
        val wSize = MeasureSpec.getSize(widthMeasureSpec)
        val hMode = MeasureSpec.getMode(heightMeasureSpec)
        val hSize = MeasureSpec.getSize(heightMeasureSpec)
        val w = when (wMode) {
            MeasureSpec.UNSPECIFIED -> contentW
            else -> max(wSize, contentW)
        }
        val h = when (hMode) {
            MeasureSpec.UNSPECIFIED -> contentH
            else -> max(hSize, contentH)
        }
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!::clip.isInitialized) return
        val widthF = width.toFloat()
        val contentW = contentWidth()

        canvas.drawRect(0f, 0f, widthF, contentHeight(), paintBg)

        // Baris tuts hitam sedikit lebih gelap.
        for (row in 0 until rowCount) {
            val midi = rowToMidi(row)
            if (midi % 12 in blackKeys) {
                canvas.drawRect(keysW, row * rowH, contentW, (row + 1) * rowH, paintBlackRow)
            }
        }

        // Grid vertikal: garis bar tiap 4 beat, garis beat tipis.
        val totalBeats = clip.lengthBeats.toInt() + 1
        for (beat in 0..totalBeats) {
            val x = beatToX(beat.toFloat())
            if (beat % 4 == 0) {
                canvas.drawLine(x, 0f, x, contentHeight(), paintBar)
            } else {
                canvas.drawLine(x, 0f, x, contentHeight(), paintGrid)
            }
        }
        // Garis horizontal antar baris.
        for (row in 0..rowCount) {
            val y = row * rowH
            canvas.drawLine(keysW, y, contentW, y, paintGrid)
        }

        // Tuts piano kiri.
        for (row in 0 until rowCount) {
            val midi = rowToMidi(row)
            val top = row * rowH
            val bottom = top + rowH
            val isBlack = midi % 12 in blackKeys
            canvas.drawRect(0f, top, keysW, bottom, if (isBlack) paintBlackKey else paintWhiteKey)
            canvas.drawLine(0f, bottom, keysW, bottom, paintKeyLine)
            if (midi % 12 == 0) {
                val octave = midi / 12 - 1
                canvas.drawText("C$octave", keysW / 2f, top + rowH / 2f + sp(4f), paintKeyText)
            }
        }
        canvas.drawLine(keysW, 0f, keysW, contentHeight(), paintKeyLine)

        // Not.
        for (note in clip.notes) {
            val left = beatToX(note.startBeat)
            val right = left + note.lengthBeats * pxPerBeat
            val top = midiToRow(note.midi) * rowH + dp(2f)
            val bottom = top + rowH - dp(4f)
            noteRect.set(left, top, right, bottom)
            val paint = if (note == selectedNote) paintNoteSelected else paintNote
            canvas.drawRoundRect(noteRect, dp(4f), dp(4f), paint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                moved = false
                pinching = false
                val note = hitNote(event.x, event.y)
                if (note != null) {
                    selectedNote = note
                    dragNote = note
                    dragOrigStart = note.startBeat
                    dragOrigMidi = note.midi
                    invalidate()
                } else {
                    dragNote = null
                    panStartX = scrollX
                    panStartY = scrollY
                }
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.pointerCount == 2) {
                    pinching = true
                    lastPinchDist = pinchDist(event)
                    dragNote = null
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (pinching && event.pointerCount >= 2) {
                    val dist = pinchDist(event)
                    if (lastPinchDist > 0f && dist > 0f) {
                        pxPerBeat = (pxPerBeat * dist / lastPinchDist).coerceIn(20f, 120f)
                        requestLayout()
                        invalidate()
                    }
                    lastPinchDist = dist
                    return true
                }
                val dx = event.x - downX
                val dy = event.y - downY
                if (dx * dx + dy * dy > 64f) moved = true
                val note = dragNote
                if (note != null) {
                    val newStart = ((dragOrigStart + dx / pxPerBeat) / 0.25f).roundToInt() * 0.25f
                    val newMidi = (dragOrigMidi - (dy / rowH).roundToInt()).coerceIn(24, 108)
                    if (newMidi != note.midi) {
                        note.midi = newMidi
                        onPreviewNote?.invoke(newMidi)
                    }
                    note.startBeat = max(0f, newStart)
                    invalidate()
                } else if (moved) {
                    val newX = (panStartX - dx).toInt().coerceIn(0, maxScrollX())
                    val newY = (panStartY - dy).toInt().coerceIn(0, maxScrollY())
                    scrollTo(newX, newY)
                }
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.pointerCount <= 2) {
                    pinching = false
                    // Jari tersisa jadi acuan baru supaya tidak ada lompatan pan.
                    val index = if (event.actionIndex == 0) 1 else 0
                    if (index < event.pointerCount) {
                        downX = event.getX(index)
                        downY = event.getY(index)
                        panStartX = scrollX
                        panStartY = scrollY
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (pinching) {
                    pinching = false
                    return true
                }
                val note = dragNote
                if (note != null) {
                    dragNote = null
                    onNotesChanged?.invoke()
                    invalidate()
                    return true
                }
                if (!moved && event.action == MotionEvent.ACTION_UP) {
                    // Tap sel kosong -> tambah not (bukan di area tuts piano).
                    if (event.x >= keysW && ::clip.isInitialized) {
                        val beat = ((xToBeat(event.x)) / 0.25f).toInt() * 0.25f
                        val midi = yToMidi(event.y)
                        val newNote = Note(
                            startBeat = max(0f, beat),
                            lengthBeats = 0.5f,
                            midi = midi,
                            velocity = 100
                        )
                        clip.notes.add(newNote)
                        selectedNote = newNote
                        onPreviewNote?.invoke(midi)
                        onNotesChanged?.invoke()
                        invalidate()
                    }
                }
                dragNote = null
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun pinchDist(event: MotionEvent): Float {
        val dx = event.getX(0) - event.getX(1)
        val dy = event.getY(0) - event.getY(1)
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }
}
