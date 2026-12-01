package com.vinzzbeatz.studio.model

import org.json.JSONArray
import org.json.JSONObject

enum class WaveType {
    SINE, SAW, SQUARE
}

data class Note(
    var startBeat: Float,
    var lengthBeats: Float,
    var midi: Int,
    var velocity: Int = 100
)

data class Clip(
    var name: String,
    var startBeat: Float,
    var lengthBeats: Float,
    val notes: MutableList<Note> = mutableListOf()
)

data class Track(
    var name: String,
    var wave: WaveType,
    var volume: Float = 0.8f,
    var muted: Boolean = false,
    val clips: MutableList<Clip> = mutableListOf()
)

data class Project(
    var name: String = "Tanpa Judul",
    var bpm: Float = 128f,
    val tracks: MutableList<Track> = mutableListOf()
) {
    fun lengthBeats(): Float {
        var maxEnd = 16f
        for (track in tracks) {
            for (clip in track.clips) {
                val end = clip.startBeat + clip.lengthBeats
                if (end > maxEnd) maxEnd = end
            }
        }
        return maxEnd
    }
}

object ProjectStore {

    fun toJson(project: Project): String {
        val root = JSONObject()
        root.put("name", project.name)
        root.put("bpm", project.bpm.toDouble())
        val tracksJson = JSONArray()
        for (track in project.tracks) {
            val trackJson = JSONObject()
            trackJson.put("name", track.name)
            trackJson.put("wave", track.wave.name)
            trackJson.put("volume", track.volume.toDouble())
            trackJson.put("muted", track.muted)
            val clipsJson = JSONArray()
            for (clip in track.clips) {
                val clipJson = JSONObject()
                clipJson.put("name", clip.name)
                clipJson.put("startBeat", clip.startBeat.toDouble())
                clipJson.put("lengthBeats", clip.lengthBeats.toDouble())
                val notesJson = JSONArray()
                for (note in clip.notes) {
                    val noteJson = JSONObject()
                    noteJson.put("startBeat", note.startBeat.toDouble())
                    noteJson.put("lengthBeats", note.lengthBeats.toDouble())
                    noteJson.put("midi", note.midi)
                    noteJson.put("velocity", note.velocity)
                    notesJson.put(noteJson)
                }
                clipJson.put("notes", notesJson)
                clipsJson.put(clipJson)
            }
            trackJson.put("clips", clipsJson)
            tracksJson.put(trackJson)
        }
        root.put("tracks", tracksJson)
        return root.toString()
    }

    fun fromJson(json: String): Project {
        val project = Project()
        try {
            val root = JSONObject(json)
            project.name = root.optString("name", "Tanpa Judul")
            project.bpm = root.optDouble("bpm", 128.0).toFloat()
            if (project.bpm <= 0f) project.bpm = 128f
            val tracksJson = root.optJSONArray("tracks") ?: return project
            for (i in 0 until tracksJson.length()) {
                val trackJson = tracksJson.optJSONObject(i) ?: continue
                val waveName = trackJson.optString("wave", "SINE")
                val wave = try {
                    WaveType.valueOf(waveName)
                } catch (e: IllegalArgumentException) {
                    WaveType.SINE
                }
                val track = Track(
                    name = trackJson.optString("name", "Track"),
                    wave = wave,
                    volume = trackJson.optDouble("volume", 0.8).toFloat(),
                    muted = trackJson.optBoolean("muted", false)
                )
                val clipsJson = trackJson.optJSONArray("clips")
                if (clipsJson != null) {
                    for (j in 0 until clipsJson.length()) {
                        val clipJson = clipsJson.optJSONObject(j) ?: continue
                        val clip = Clip(
                            name = clipJson.optString("name", "Clip"),
                            startBeat = clipJson.optDouble("startBeat", 0.0).toFloat(),
                            lengthBeats = clipJson.optDouble("lengthBeats", 4.0).toFloat()
                        )
                        val notesJson = clipJson.optJSONArray("notes")
                        if (notesJson != null) {
                            for (k in 0 until notesJson.length()) {
                                val noteJson = notesJson.optJSONObject(k) ?: continue
                                clip.notes.add(
                                    Note(
                                        startBeat = noteJson.optDouble("startBeat", 0.0).toFloat(),
                                        lengthBeats = noteJson.optDouble("lengthBeats", 1.0).toFloat(),
                                        midi = noteJson.optInt("midi", 60),
                                        velocity = noteJson.optInt("velocity", 100)
                                    )
                                )
                            }
                        }
                        track.clips.add(clip)
                    }
                }
                project.tracks.add(track)
            }
        } catch (e: Exception) {
            // JSON rusak: kembalikan project sebisanya (default aman).
        }
        return project
    }

    fun demoSong(): Project {
        val project = Project(name = "Demo Song", bpm = 128f)

        // DEMO_CHORDS: 8 bar, format [alto, tenor, bass]
        val chords = arrayOf(
            intArrayOf(60, 52, 45),
            intArrayOf(60, 57, 41),
            intArrayOf(64, 55, 48),
            intArrayOf(62, 59, 43),
            intArrayOf(60, 52, 45),
            intArrayOf(60, 57, 41),
            intArrayOf(62, 59, 43),
            intArrayOf(60, 52, 45)
        )

        // DEMO_LEAD per bar, format [start, durasi, midi]
        val lead = arrayOf(
            arrayOf(floatArrayOf(0f, 1.5f, 64f), floatArrayOf(1.5f, 0.5f, 67f), floatArrayOf(2f, 2f, 69f)),
            arrayOf(floatArrayOf(0f, 1f, 69f), floatArrayOf(1f, 1f, 72f), floatArrayOf(2f, 2f, 69f)),
            arrayOf(floatArrayOf(0f, 1.5f, 67f), floatArrayOf(1.5f, 0.5f, 64f), floatArrayOf(2f, 2f, 67f)),
            arrayOf(floatArrayOf(0f, 1f, 67f), floatArrayOf(1f, 1f, 71f), floatArrayOf(2f, 2f, 74f)),
            arrayOf(floatArrayOf(0f, 2f, 69f), floatArrayOf(2f, 2f, 72f)),
            arrayOf(floatArrayOf(0f, 1.5f, 72f), floatArrayOf(1.5f, 0.5f, 69f), floatArrayOf(2f, 2f, 65f)),
            arrayOf(floatArrayOf(0f, 1f, 71f), floatArrayOf(1f, 1f, 74f), floatArrayOf(2f, 2f, 71f)),
            arrayOf(floatArrayOf(0f, 4f, 69f))
        )

        // Lead (SAW): melodi DEMO_LEAD, durasi x 0.95, velocity 100
        val leadTrack = Track(name = "Lead", wave = WaveType.SAW)
        val leadClip = Clip(name = "Lead", startBeat = 0f, lengthBeats = 32f)
        for (bar in 0 until 8) {
            val base = bar * 4f
            for (n in lead[bar]) {
                leadClip.notes.add(
                    Note(
                        startBeat = base + n[0],
                        lengthBeats = n[1] * 0.95f,
                        midi = n[2].toInt(),
                        velocity = 100
                    )
                )
            }
        }
        leadTrack.clips.add(leadClip)

        // Plucked (SINE): satu not panjang per bar pada chord alto, durasi 3.95, velocity 80
        val pluckedTrack = Track(name = "Plucked", wave = WaveType.SINE)
        val pluckedClip = Clip(name = "Plucked", startBeat = 0f, lengthBeats = 32f)
        for (bar in 0 until 8) {
            pluckedClip.notes.add(
                Note(
                    startBeat = bar * 4f,
                    lengthBeats = 3.95f,
                    midi = chords[bar][0],
                    velocity = 80
                )
            )
        }
        pluckedTrack.clips.add(pluckedClip)

        // Bass 01 (SQUARE): dua not per bar pada chord bass
        // (t=base durasi 1.9 v92, dan t=base+2 durasi 1.9 v88)
        val bassTrack = Track(name = "Bass 01", wave = WaveType.SQUARE)
        val bassClip = Clip(name = "Bass 01", startBeat = 0f, lengthBeats = 32f)
        for (bar in 0 until 8) {
            val base = bar * 4f
            val bassMidi = chords[bar][2]
            bassClip.notes.add(Note(startBeat = base, lengthBeats = 1.9f, midi = bassMidi, velocity = 92))
            bassClip.notes.add(Note(startBeat = base + 2f, lengthBeats = 1.9f, midi = bassMidi, velocity = 88))
        }
        bassTrack.clips.add(bassClip)

        project.tracks.add(leadTrack)
        project.tracks.add(pluckedTrack)
        project.tracks.add(bassTrack)
        return project
    }
}

object ProjectHolder {
    var project: Project = ProjectStore.demoSong()
    var selectedTrack: Int = 0
    var selectedClip: Int = 0
}
