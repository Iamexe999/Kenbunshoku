package com.hiddencamdetector.ui.network

import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.hiddencamdetector.databinding.ItemNetworkDeviceBinding

class NetworkDeviceAdapter :
    ListAdapter<NetworkDevice, NetworkDeviceAdapter.ViewHolder>(DIFF) {

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<NetworkDevice>() {
            override fun areItemsTheSame(a: NetworkDevice, b: NetworkDevice) = a.ip == b.ip
            override fun areContentsTheSame(a: NetworkDevice, b: NetworkDevice) = a == b
        }
    }

    inner class ViewHolder(private val binding: ItemNetworkDeviceBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(device: NetworkDevice) {
            binding.tvIp.text          = device.ip
            binding.tvOpenPorts.text   = device.portsDisplay
            binding.tvThreatIcon.text  = device.threat.emoji
            binding.tvThreatLabel.text = device.threat.label
            binding.tvThreatLabel.setTextColor(Color.parseColor(device.threat.colorHex))

            // Highlight high-risk devices with a red-tinted card stroke
            if (device.threat == ThreatLevel.HIGH) {
                binding.root.strokeColor = Color.parseColor("#88FF3B55")
                binding.root.strokeWidth = 2
            } else {
                binding.root.strokeColor = Color.parseColor("#FF374151")
                binding.root.strokeWidth = 1
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemNetworkDeviceBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) =
        holder.bind(getItem(position))
}
