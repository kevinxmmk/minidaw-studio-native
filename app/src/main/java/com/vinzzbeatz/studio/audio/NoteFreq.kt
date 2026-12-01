package com.vinzzbeatz.studio.audio

import kotlin.math.pow

object NoteFreq {
    fun midiToFreq(midi: Int): Double {
        return 440.0 * 2.0.pow((midi - 69) / 12.0)
    }
}
