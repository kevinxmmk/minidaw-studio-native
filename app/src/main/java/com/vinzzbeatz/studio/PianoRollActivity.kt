package com.vinzzbeatz.studio

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.vinzzbeatz.studio.audio.SynthEngine
import com.vinzzbeatz.studio.model.ProjectHolder
import com.vinzzbeatz.studio.ui.PianoRollView

class PianoRollActivity : AppCompatActivity() {

    private lateinit var pianoRoll: PianoRollView
    private lateinit var clipTitle: TextView
    private val engine = SynthEngine()
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_piano_roll)

        val project = ProjectHolder.project
        if (project.tracks.isEmpty()) {
            finish()
            return
        }
        val trackIndex = intent.getIntExtra("track", 0).coerceIn(project.tracks.indices)
        val track = project.tracks[trackIndex]
        if (track.clips.isEmpty()) {
            finish()
            return
        }
        val clipIndex = intent.getIntExtra("clip", 0).coerceIn(track.clips.indices)
        val clip = track.clips[clipIndex]

        clipTitle = findViewById(R.id.clipTitle)
        pianoRoll = findViewById(R.id.pianoRoll)
        pianoRoll.clip = clip
        pianoRoll.wave = track.wave
        clipTitle.text = "${track.name} - ${clip.name}"

        pianoRoll.onPreviewNote = { midi ->
            engine.previewNote(midi, track.wave)
        }
        // Holder sudah live: perubahan not langsung terlihat project.
        pianoRoll.onNotesChanged = { }

        findViewById<Button>(R.id.previewBtn).setOnClickListener { previewClip() }
        findViewById<Button>(R.id.deleteNoteBtn).setOnClickListener {
            pianoRoll.selectedNote?.let { note ->
                clip.notes.remove(note)
                pianoRoll.selectedNote = null
                pianoRoll.invalidate()
            }
        }
        findViewById<Button>(R.id.doneBtn).setOnClickListener { finish() }
    }

    /** Mainkan semua not clip berurutan sesuai posisi startBeat. */
    private fun previewClip() {
        val project = ProjectHolder.project
        val secPerBeat = 60f / project.bpm
        val notes = pianoRoll.clip.notes.sortedBy { it.startBeat }
        for (note in notes) {
            val delayMs = (note.startBeat * secPerBeat * 1000).toLong()
            handler.postDelayed(
                { engine.previewNote(note.midi, pianoRoll.wave, note.velocity) },
                delayMs
            )
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        engine.release()
        super.onDestroy()
    }
}
