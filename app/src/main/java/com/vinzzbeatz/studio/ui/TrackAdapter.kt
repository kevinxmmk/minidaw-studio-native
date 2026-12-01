package com.vinzzbeatz.studio.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import android.widget.ToggleButton
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.vinzzbeatz.studio.R
import com.vinzzbeatz.studio.model.Track

class TrackAdapter(
    var tracks: MutableList<Track>,
    var selected: Int,
    var onSelect: (Int) -> Unit,
    var onVolume: (Int, Float) -> Unit,
    var onMute: (Int, Boolean) -> Unit,
    var onWave: (Int) -> Unit
) : RecyclerView.Adapter<TrackAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val trackName: TextView = view.findViewById(R.id.trackName)
        val waveBtn: Button = view.findViewById(R.id.waveBtn)
        val volumeBar: SeekBar = view.findViewById(R.id.volumeBar)
        val muteBtn: ToggleButton = view.findViewById(R.id.muteBtn)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_track, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val track = tracks[position]
        holder.trackName.text = track.name
        holder.waveBtn.text = track.wave.name
        holder.volumeBar.progress = (track.volume * 100).toInt()
        holder.muteBtn.isChecked = track.muted
        holder.itemView.setBackgroundColor(
            ContextCompat.getColor(
                holder.itemView.context,
                if (position == selected) R.color.panel2 else R.color.panel
            )
        )
        holder.itemView.setOnClickListener { onSelect(position) }
        holder.waveBtn.setOnClickListener { onWave(position) }
        holder.muteBtn.setOnClickListener { onMute(position, holder.muteBtn.isChecked) }
        holder.volumeBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) onVolume(position, progress / 100f)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
    }

    override fun getItemCount(): Int = tracks.size

    fun refresh(tracks: MutableList<Track>, selected: Int) {
        this.tracks = tracks
        this.selected = selected
        notifyDataSetChanged()
    }
}
