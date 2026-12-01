package com.vinzzbeatz.studio.audio

import com.vinzzbeatz.studio.model.Project
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

object MidiExporter {

    private const val TICKS_PER_QUARTER: Int = 480

    fun writeMidi(project: Project, outFile: File): File {
        val bpm = if (project.bpm > 0f) project.bpm.toDouble() else 128.0
        val microsecondsPerQuarter = (60_000_000.0 / bpm).roundToInt()

        // Kumpulkan track MIDI: satu per track project yang tidak muted dan punya not.
        val midiTracks = mutableListOf<ByteArray>()
        var firstTrack = true
        for ((trackIndex, track) in project.tracks.withIndex()) {
            if (track.muted) continue
            val notes = mutableListOf<Triple<Int, Int, Int>>() // (startTick, midi, velocity)
            val noteDurations = mutableListOf<Int>()
            for (clip in track.clips) {
                for (note in clip.notes) {
                    val startTick = ((clip.startBeat + note.startBeat) * TICKS_PER_QUARTER).roundToInt()
                    val durationTicks = (note.lengthBeats * TICKS_PER_QUARTER).roundToInt().coerceAtLeast(1)
                    if (startTick < 0) continue
                    notes.add(Triple(startTick, note.midi, note.velocity.coerceIn(0, 127)))
                    noteDurations.add(durationTicks)
                }
            }
            if (notes.isEmpty()) continue
            val channel = (trackIndex % 16).coerceIn(0, 15)

            val events = mutableListOf<MidiEvent>()
            for (i in notes.indices) {
                val (startTick, midi, velocity) = notes[i]
                val durationTicks = noteDurations[i]
                events.add(MidiEvent(startTick, true, midi, velocity))
                events.add(MidiEvent(startTick + durationTicks, false, midi, 0))
            }
            // Urutkan berdasarkan tick; note off didahulukan bila tick sama.
            events.sortWith(compareBy<MidiEvent> { it.tick }.thenBy { if (it.isNoteOn) 1 else 0 })

            val trackData = ByteArrayOutputStream()
            val trackOut = DataOutputStream(trackData)
            var lastTick = 0
            if (firstTrack) {
                // Meta tempo + nama di track pertama.
                trackOut.write(0x00) // delta 0
                trackOut.write(0xFF)
                trackOut.write(0x51)
                trackOut.write(0x03)
                trackOut.write(microsecondsPerQuarter shr 16 and 0xFF)
                trackOut.write(microsecondsPerQuarter shr 8 and 0xFF)
                trackOut.write(microsecondsPerQuarter and 0xFF)
                val nameBytes = project.name.toByteArray(Charsets.UTF_8)
                trackOut.write(0x00) // delta 0
                trackOut.write(0xFF)
                trackOut.write(0x03)
                trackOut.writeVlq(nameBytes.size)
                trackOut.write(nameBytes)
                firstTrack = false
            }
            // Nama track.
            val trackNameBytes = track.name.toByteArray(Charsets.UTF_8)
            trackOut.write(0x00) // delta 0
            trackOut.write(0xFF)
            trackOut.write(0x03)
            trackOut.writeVlq(trackNameBytes.size)
            trackOut.write(trackNameBytes)
            for (event in events) {
                val delta = (event.tick - lastTick).coerceAtLeast(0)
                lastTick = event.tick
                trackOut.writeVlq(delta)
                val status = if (event.isNoteOn) 0x90 or channel else 0x80 or channel
                trackOut.write(status)
                trackOut.write(event.midi.coerceIn(0, 127))
                trackOut.write(event.velocity.coerceIn(0, 127))
            }
            // End of track.
            trackOut.write(0x00)
            trackOut.write(0xFF)
            trackOut.write(0x2F)
            trackOut.write(0x00)
            trackOut.flush()
            midiTracks.add(trackData.toByteArray())
        }

        // Bila semua track muted/kosong, tetap tulis satu track berisi tempo + end-of-track.
        if (midiTracks.isEmpty()) {
            val trackData = ByteArrayOutputStream()
            val trackOut = DataOutputStream(trackData)
            trackOut.write(0x00)
            trackOut.write(0xFF)
            trackOut.write(0x51)
            trackOut.write(0x03)
            trackOut.write(microsecondsPerQuarter shr 16 and 0xFF)
            trackOut.write(microsecondsPerQuarter shr 8 and 0xFF)
            trackOut.write(microsecondsPerQuarter and 0xFF)
            trackOut.write(0x00)
            trackOut.write(0xFF)
            trackOut.write(0x2F)
            trackOut.write(0x00)
            trackOut.flush()
            midiTracks.add(trackData.toByteArray())
        }

        DataOutputStream(BufferedOutputStream(FileOutputStream(outFile))).use { out ->
            // Header chunk: MThd, panjang 6, format 1, jumlah track, 480 ticks/quarter.
            out.writeBytes("MThd")
            out.writeInt(6)
            out.writeShort(1)
            out.writeShort(midiTracks.size)
            out.writeShort(TICKS_PER_QUARTER)
            for (trackBytes in midiTracks) {
                out.writeBytes("MTrk")
                out.writeInt(trackBytes.size)
                out.write(trackBytes)
            }
        }
        return outFile
    }

    private class MidiEvent(
        val tick: Int,
        val isNoteOn: Boolean,
        val midi: Int,
        val velocity: Int
    )

    private fun DataOutputStream.writeVlq(value: Int) {
        var v = value.coerceAtLeast(0)
        val bytes = mutableListOf<Int>()
        bytes.add(v and 0x7F)
        v = v shr 7
        while (v > 0) {
            bytes.add(0, v and 0x7F or 0x80)
            v = v shr 7
        }
        for (b in bytes) write(b)
    }
}
