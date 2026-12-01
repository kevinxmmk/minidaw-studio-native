package com.vinzzbeatz.studio.audio

import com.vinzzbeatz.studio.model.Project
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream

object WavExporter {

    fun writeWav(project: Project, outFile: File): File {
        val engine = SynthEngine()
        val pcm = engine.renderToPcm(project)
        val sampleRate = 44100
        val numChannels = 1
        val bitsPerSample = 16
        val byteRate = sampleRate * numChannels * bitsPerSample / 8
        val blockAlign = numChannels * bitsPerSample / 8
        val dataSize = pcm.size * 2
        val chunkSize = 36 + dataSize

        DataOutputStream(BufferedOutputStream(FileOutputStream(outFile))).use { out ->
            // RIFF chunk
            out.writeBytes("RIFF")
            out.writeIntLE(chunkSize)
            out.writeBytes("WAVE")
            // fmt subchunk
            out.writeBytes("fmt ")
            out.writeIntLE(16) // ukuran subchunk fmt (PCM)
            out.writeShortLE(1) // format audio: 1 = PCM
            out.writeShortLE(numChannels)
            out.writeIntLE(sampleRate)
            out.writeIntLE(byteRate)
            out.writeShortLE(blockAlign)
            out.writeShortLE(bitsPerSample)
            // data subchunk
            out.writeBytes("data")
            out.writeIntLE(dataSize)
            for (sample in pcm) {
                out.writeShortLE(sample.toInt())
            }
        }
        return outFile
    }

    private fun DataOutputStream.writeIntLE(value: Int) {
        write(value and 0xFF)
        write(value shr 8 and 0xFF)
        write(value shr 16 and 0xFF)
        write(value shr 24 and 0xFF)
    }

    private fun DataOutputStream.writeShortLE(value: Int) {
        write(value and 0xFF)
        write(value shr 8 and 0xFF)
    }
}
