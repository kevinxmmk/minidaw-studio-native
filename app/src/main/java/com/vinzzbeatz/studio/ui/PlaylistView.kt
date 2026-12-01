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
import com.vinzzbeatz.studio.model.Project
import com.vinzzbeatz.studio.model.ProjectStore
import kotlin.math.max

/**
 * Playlist: satu lane per track (64dp), clip sebagai rounded rect berwarna,
 * garis bar/beat, playhead merah. Tap clip = pilih, tap kosong = seek.
 */
class PlaylistView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var project: Project = ProjectStore.demoSong()
    var playheadBeat: Float = 0f
    var selectedTrack: Int = 0
    var selectedClip: Int = 0
    var onClipSelected: ((Int, Int) -> Unit)? = null
    var onSeek: ((Float) -> Unit)? = null
    var pxPerBeat: Float = 48f

    private val density = context.resources.displayMetrics.density
    private fun dp(value: Float): Float = value * density
    private fun sp(value: Float): Float = value * density

    private val laneH: Float get() = dp(64f)

    private val paintPanel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.panel)
    }
    private val paintPanel2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.panel2)
    }
    private val paintLaneBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.gridLine)
        strokeWidth = 1f
    }
    private val paintGrid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.gridLine)
        strokeWidth = 1f
    }
    private val paintBar = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.barLine)
        strokeWidth = 2f
    }
    private val paintBarText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.muted)
        textSize = sp(11f)
    }
    private val paintClip = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val paintNoteTick = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(150, 0, 0, 0)
        style = Paint.Style.FILL
    }
    private val paintClipText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#111111")
        textSize = sp(12f)
    }
    private val paintSelected = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.green)
        style = Paint.Style.STROKE
        strokeWidth = dp(3f)
    }
    private val paintPlayhead = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.red)
        strokeWidth = dp(2f)
    }

    private val clipColors = intArrayOf(
        context.getColor(R.color.orange),
        context.getColor(R.color.green),
        context.getColor(R.color.clipBlue),
        context.getColor(R.color.clipMagenta),
        context.getColor(R.color.clipYellow)
    )

    private val clipRect = RectF()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val contentW = (project.lengthBeats() * pxPerBeat).toInt() + paddingLeft + paddingRight
        val contentH = (max(project.tracks.size, 1) * laneH).toInt() + paddingTop + paddingBottom
        val wMode = MeasureSpec.getMode(widthMeasureSpec)
        val wSize = MeasureSpec.getSize(widthMeasureSpec)
        val hMode = MeasureSpec.getMode(heightMeasureSpec)
        val hSize = MeasureSpec.getSize(heightMeasureSpec)
        val w = when (wMode) {
            MeasureSpec.UNSPECIFIED -> contentW
            else -> max(wSize, contentW)
        }
        val h = when (hMode) {
            MeasureSpec.EXACTLY -> hSize
            MeasureSpec.AT_MOST -> max(contentH, hSize)
            else -> contentH
        }
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val widthF = width.toFloat()
        val heightF = height.toFloat()

        // Lane: background selang-seling + garis batas bawah.
        val laneCount = max(project.tracks.size, 1)
        for (i in 0 until laneCount) {
            val top = i * laneH
            canvas.drawRect(0f, top, widthF, top + laneH, if (i % 2 == 0) paintPanel else paintPanel2)
            canvas.drawLine(0f, top + laneH, widthF, top + laneH, paintLaneBorder)
        }

        // Garis beat tipis + garis bar tiap 4 beat (dengan nomor bar).
        val totalBeats = (widthF / pxPerBeat).toInt() + 1
        for (beat in 0..totalBeats) {
            val x = beat * pxPerBeat
            if (beat % 4 == 0) {
                canvas.drawLine(x, 0f, x, heightF, paintBar)
                canvas.drawText("${beat / 4 + 1}", x + dp(4f), dp(14f), paintBarText)
            } else {
                canvas.drawLine(x, 0f, x, heightF, paintGrid)
            }
        }

        // Clip.
        for ((trackIndex, track) in project.tracks.withIndex()) {
            val top = trackIndex * laneH + dp(4f)
            val bottom = (trackIndex + 1) * laneH - dp(4f)
            paintClip.color = clipColors[trackIndex % clipColors.size]
            for ((clipIndex, clip) in track.clips.withIndex()) {
                val left = clip.startBeat * pxPerBeat
                val right = (clip.startBeat + clip.lengthBeats) * pxPerBeat
                clipRect.set(left, top, right, bottom)
                canvas.drawRoundRect(clipRect, dp(6f), dp(6f), paintClip)
                // Garis-garis kecil not di dalam clip.
                for (note in clip.notes) {
                    val noteLeft = left + note.startBeat * pxPerBeat
                    val noteRight = noteLeft + max(note.lengthBeats * pxPerBeat, dp(2f))
                    canvas.drawRect(noteLeft, top + dp(6f), noteRight, bottom - dp(6f), paintNoteTick)
                }
                canvas.drawText(clip.name, left + dp(6f), top + dp(16f), paintClipText)
                // Outline hijau untuk clip terpilih.
                if (trackIndex == selectedTrack && clipIndex == selectedClip) {
                    canvas.drawRoundRect(clipRect, dp(6f), dp(6f), paintSelected)
                }
            }
        }

        // Playhead merah.
        val playheadX = playheadBeat * pxPerBeat
        canvas.drawLine(playheadX, 0f, playheadX, heightF, paintPlayhead)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) {
            val beat = event.x / pxPerBeat
            val trackIndex = (event.y / laneH).toInt()
            if (trackIndex in project.tracks.indices) {
                val clips = project.tracks[trackIndex].clips
                val clipIndex = clips.indexOfFirst { clip ->
                    beat >= clip.startBeat && beat < clip.startBeat + clip.lengthBeats
                }
                if (clipIndex >= 0) {
                    onClipSelected?.invoke(trackIndex, clipIndex)
                    invalidate()
                    return true
                }
            }
            onSeek?.invoke(max(0f, beat))
            return true
        }
        return super.onTouchEvent(event)
    }
}
