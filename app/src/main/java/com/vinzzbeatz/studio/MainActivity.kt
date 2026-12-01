package com.vinzzbeatz.studio

import android.content.ContentValues
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import android.view.Menu
import android.view.MenuItem
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import android.widget.ToggleButton
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.vinzzbeatz.studio.audio.MidiExporter
import com.vinzzbeatz.studio.audio.SynthEngine
import com.vinzzbeatz.studio.audio.WavExporter
import com.vinzzbeatz.studio.model.Clip
import com.vinzzbeatz.studio.model.Project
import com.vinzzbeatz.studio.model.ProjectHolder
import com.vinzzbeatz.studio.model.ProjectStore
import com.vinzzbeatz.studio.model.Track
import com.vinzzbeatz.studio.model.WaveType
import com.vinzzbeatz.studio.ui.PlaylistView
import com.vinzzbeatz.studio.ui.TrackAdapter
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var engine: SynthEngine
    private lateinit var adapter: TrackAdapter
    private lateinit var playlist: PlaylistView
    private lateinit var bpmText: TextView

    private var project: Project = ProjectHolder.project

    private val tapTimes = mutableListOf<Long>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        project = ProjectHolder.project
        engine = SynthEngine()

        bpmText = findViewById(R.id.bpmText)
        playlist = findViewById(R.id.playlist)

        // Strip track horizontal.
        val trackList = findViewById<RecyclerView>(R.id.trackList)
        trackList.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        adapter = TrackAdapter(
            tracks = project.tracks,
            selected = ProjectHolder.selectedTrack,
            onSelect = { index ->
                ProjectHolder.selectedTrack = index
                ProjectHolder.selectedClip = 0
                refresh()
            },
            onVolume = { index, volume ->
                project.tracks[index].volume = volume
            },
            onMute = { index, muted ->
                project.tracks[index].muted = muted
            },
            onWave = { index ->
                val track = project.tracks[index]
                track.wave = when (track.wave) {
                    WaveType.SINE -> WaveType.SAW
                    WaveType.SAW -> WaveType.SQUARE
                    WaveType.SQUARE -> WaveType.SINE
                }
                refresh()
                engine.previewNote(69, track.wave)
            }
        )
        trackList.adapter = adapter

        // Playlist.
        playlist.project = project
        playlist.selectedTrack = ProjectHolder.selectedTrack
        playlist.selectedClip = ProjectHolder.selectedClip
        playlist.onClipSelected = { trackIndex, clipIndex ->
            ProjectHolder.selectedTrack = trackIndex
            ProjectHolder.selectedClip = clipIndex
            refresh()
        }
        playlist.onSeek = { beat ->
            if (engine.isPlaying) {
                engine.stop()
                engine.start(project, beat)
            } else {
                playlist.playheadBeat = beat
                playlist.invalidate()
            }
        }
        engine.onPlayhead = { beat ->
            playlist.playheadBeat = beat
            playlist.invalidate()
        }

        // Transport.
        findViewById<Button>(R.id.playBtn).setOnClickListener {
            if (engine.isPlaying) {
                engine.stop()
            } else {
                engine.start(project, playlist.playheadBeat)
            }
        }
        findViewById<Button>(R.id.stopBtn).setOnClickListener {
            engine.stop()
            playlist.playheadBeat = 0f
            playlist.invalidate()
        }

        // BPM.
        findViewById<Button>(R.id.bpmMinus).setOnClickListener { changeBpm(project.bpm - 1f) }
        findViewById<Button>(R.id.bpmPlus).setOnClickListener { changeBpm(project.bpm + 1f) }
        findViewById<Button>(R.id.tapTempo).setOnClickListener { onTapTempo() }
        findViewById<ToggleButton>(R.id.metronomeBtn).setOnCheckedChangeListener { _, checked ->
            engine.metronomeEnabled = checked
        }

        // Aksi bawah.
        findViewById<Button>(R.id.addTrackBtn).setOnClickListener { addTrack() }
        findViewById<Button>(R.id.pianoRollBtn).setOnClickListener { openPianoRoll() }
        findViewById<Button>(R.id.exportWavBtn).setOnClickListener { exportFile(isWav = true) }
        findViewById<Button>(R.id.exportMidiBtn).setOnClickListener { exportFile(isWav = false) }

        refresh()
    }

    override fun onResume() {
        super.onResume()
        project = ProjectHolder.project
        refresh()
    }

    override fun onDestroy() {
        engine.release()
        super.onDestroy()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_save -> {
                saveProject()
                true
            }
            R.id.action_open -> {
                openProject()
                true
            }
            R.id.action_demo -> {
                engine.stop()
                project = ProjectStore.demoSong()
                ProjectHolder.project = project
                ProjectHolder.selectedTrack = 0
                ProjectHolder.selectedClip = 0
                playlist.playheadBeat = 0f
                refresh()
                Toast.makeText(this, "Lagu contoh dimuat", Toast.LENGTH_SHORT).show()
                true
            }
            R.id.action_about -> {
                AlertDialog.Builder(this)
                    .setTitle(R.string.app_name)
                    .setMessage("MiniDAW Studio — DAW native tahap 1 (Kotlin, tanpa WebView).")
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    /** Segarkan adapter, playlist, dan teks BPM dari ProjectHolder. */
    private fun refresh() {
        adapter.refresh(project.tracks, ProjectHolder.selectedTrack)
        playlist.project = project
        playlist.selectedTrack = ProjectHolder.selectedTrack
        playlist.selectedClip = ProjectHolder.selectedClip
        playlist.invalidate()
        bpmText.text = "${project.bpm.toInt()} BPM"
    }

    private fun changeBpm(newBpm: Float) {
        project.bpm = newBpm.coerceIn(40f, 240f)
        bpmText.text = "${project.bpm.toInt()} BPM"
        if (engine.isPlaying) {
            val beat = playlist.playheadBeat
            engine.stop()
            engine.start(project, beat)
        }
    }

    private fun onTapTempo() {
        val now = SystemClock.uptimeMillis()
        if (tapTimes.isNotEmpty() && now - tapTimes.last() > 2000L) {
            tapTimes.clear()
        }
        tapTimes.add(now)
        if (tapTimes.size > 4) tapTimes.removeAt(0)
        if (tapTimes.size >= 2) {
            val intervals = tapTimes.zipWithNext { a, b -> b - a }
            val avg = intervals.average()
            if (avg > 0) {
                project.bpm = (60000f / avg.toFloat()).coerceIn(40f, 240f)
                bpmText.text = "${project.bpm.toInt()} BPM"
                if (engine.isPlaying) {
                    val beat = playlist.playheadBeat
                    engine.stop()
                    engine.start(project, beat)
                }
            }
        }
    }

    private fun addTrack() {
        val number = project.tracks.size + 1
        val track = Track("Track $number", WaveType.SAW)
        track.clips.add(Clip("Clip 1", 0f, 8f, mutableListOf()))
        project.tracks.add(track)
        ProjectHolder.selectedTrack = project.tracks.size - 1
        ProjectHolder.selectedClip = 0
        refresh()
    }

    private fun openPianoRoll() {
        if (project.tracks.isEmpty()) {
            addTrack()
        }
        val trackIndex = ProjectHolder.selectedTrack.coerceIn(project.tracks.indices)
        val track = project.tracks[trackIndex]
        if (track.clips.isEmpty()) {
            track.clips.add(Clip("Clip 1", 0f, 8f, mutableListOf()))
            ProjectHolder.selectedClip = 0
        }
        val clipIndex = ProjectHolder.selectedClip.coerceIn(track.clips.indices)
        val intent = Intent(this, PianoRollActivity::class.java)
        intent.putExtra("track", trackIndex)
        intent.putExtra("clip", clipIndex)
        startActivity(intent)
    }

    private fun saveProject() {
        try {
            File(filesDir, "minidaw-project.json").writeText(ProjectStore.toJson(project))
            Toast.makeText(this, "Project tersimpan", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Gagal menyimpan: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun openProject() {
        val file = File(filesDir, "minidaw-project.json")
        if (!file.exists()) {
            Toast.makeText(this, "Belum ada project tersimpan", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            engine.stop()
            project = ProjectStore.fromJson(file.readText())
            ProjectHolder.project = project
            ProjectHolder.selectedTrack = 0
            ProjectHolder.selectedClip = 0
            playlist.playheadBeat = 0f
            refresh()
            Toast.makeText(this, "Project dibuka", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Gagal membuka project: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun exportFile(isWav: Boolean) {
        Toast.makeText(this, "Mengekspor...", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val fileName = if (isWav) "minidaw-export.wav" else "minidaw-export.mid"
                val mime = if (isWav) "audio/wav" else "audio/midi"
                val tmp = File(cacheDir, fileName)
                if (isWav) {
                    WavExporter.writeWav(project, tmp)
                } else {
                    MidiExporter.writeMidi(project, tmp)
                }
                val savedName = saveToDownloads(tmp, fileName, mime) ?: run {
                    val fallback = File(getExternalFilesDir(null), fileName)
                    tmp.copyTo(fallback, overwrite = true)
                    fallback.name
                }
                runOnUiThread {
                    Toast.makeText(this, "Tersimpan: $savedName", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Gagal ekspor: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    /**
     * Tulis file ke Downloads/MiniDAW Studio via MediaStore (API 29+).
     * Mengembalikan nama file bila berhasil, null bila gagal (pemanggil pakai fallback).
     */
    private fun saveToDownloads(tmp: File, fileName: String, mime: String): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(
                    MediaStore.Downloads.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/MiniDAW Studio"
                )
            }
            val uri = contentResolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, values
            ) ?: return null
            contentResolver.openOutputStream(uri)?.use { out ->
                tmp.inputStream().use { input -> input.copyTo(out) }
            }
            fileName
        } catch (_: Exception) {
            null
        }
    }
}
