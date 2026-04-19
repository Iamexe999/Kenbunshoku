package com.hiddencamdetector.ui.network

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.hiddencamdetector.databinding.FragmentNetworkScannerBinding
import kotlinx.coroutines.*
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Collections

class NetworkScannerFragment : Fragment() {

    private var _binding: FragmentNetworkScannerBinding? = null
    private val binding get() = _binding!!

    private val adapter = NetworkDeviceAdapter()
    private var scanJob: Job? = null

    companion object {
        private const val PORT_TIMEOUT_MS = 600
        private const val MAX_PARALLEL    = 64   // concurrent socket probes
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentNetworkScannerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.rvDevices.layoutManager = LinearLayoutManager(requireContext())
        binding.rvDevices.adapter = adapter

        showNetworkInfo()

        binding.btnScan.setOnClickListener {
            if (scanJob?.isActive == true) {
                cancelScan()
            } else {
                startScan()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        scanJob?.cancel()
        _binding = null
    }

    // ── Network info ──────────────────────────────────────────────────────────

    private fun showNetworkInfo() {
        val ssid  = getWifiSsid()
        val myIp  = getLocalIp()
        binding.tvNetworkInfo.text = when {
            ssid != null && myIp != null -> "\"$ssid\"  ·  $myIp"
            myIp != null -> myIp
            else -> "No WiFi connection"
        }
    }

    @Suppress("DEPRECATION")
    private fun getWifiSsid(): String? {
        return try {
            val wm = requireContext().applicationContext
                .getSystemService(Context.WIFI_SERVICE) as WifiManager
            val raw = wm.connectionInfo?.ssid ?: return null
            if (raw == "<unknown ssid>" || raw.isEmpty()) null
            else raw.trim('"')
        } catch (_: Exception) { null }
    }

    private fun getLocalIp(): String? {
        return try {
            val wm = requireContext().applicationContext
                .getSystemService(Context.WIFI_SERVICE) as WifiManager
            val ip = wm.connectionInfo?.ipAddress ?: return null
            if (ip == 0) return null
            String.format(
                "%d.%d.%d.%d",
                ip and 0xFF, (ip shr 8) and 0xFF,
                (ip shr 16) and 0xFF, (ip shr 24) and 0xFF
            )
        } catch (_: Exception) { null }
    }

    private fun getSubnetBase(): String? {
        val ip = getLocalIp() ?: return null
        val parts = ip.split(".")
        return if (parts.size == 4) "${parts[0]}.${parts[1]}.${parts[2]}." else null
    }

    // ── Scan control ──────────────────────────────────────────────────────────

    private fun startScan() {
        val base = getSubnetBase()
        if (base == null) {
            binding.tvScanStatus.text = "Not connected to WiFi"
            return
        }

        adapter.submitList(emptyList())
        val found = Collections.synchronizedList(mutableListOf<NetworkDevice>())
        var scanned = 0

        binding.btnScan.text      = "Stop"
        binding.tvScanStatus.text = "Scanning 254 hosts…"
        binding.progressBar.apply {
            max        = 254
            progress   = 0
            visibility = View.VISIBLE
        }
        binding.rvDevices.visibility     = View.VISIBLE
        binding.emptyState.visibility    = View.GONE
        binding.tvDevicesHeader.visibility = View.VISIBLE

        scanJob = lifecycleScope.launch(Dispatchers.IO) {
            val semaphore = kotlinx.coroutines.sync.Semaphore(MAX_PARALLEL)

            val jobs = (1..254).map { host ->
                async {
                    semaphore.acquire()
                    try {
                        val ip    = "$base$host"
                        val open  = probeHost(ip)
                        val count = synchronized(found) {
                            scanned++
                            if (open.isNotEmpty()) {
                                val device = NetworkDevice(
                                    ip        = ip,
                                    openPorts = open,
                                    threat    = ThreatClassifier.classify(open)
                                )
                                found.add(device)
                                // Sort: high threats first
                                found.sortByDescending { it.threat.ordinal.inv() }
                            }
                            scanned to found.toList()
                        }
                        withContext(Dispatchers.Main) {
                            val b = _binding ?: return@withContext
                            b.progressBar.progress = count.first
                            b.tvScanStatus.text = "Scanning… (${count.first}/254)"
                            if (open.isNotEmpty()) adapter.submitList(count.second)
                        }
                    } finally {
                        semaphore.release()
                    }
                }
            }

            jobs.awaitAll()

            withContext(Dispatchers.Main) {
                val b = _binding ?: return@withContext
                val list = synchronized(found) { found.toList() }
                b.progressBar.visibility = View.INVISIBLE
                b.btnScan.text           = "Scan Again"
                b.tvScanStatus.text      = when {
                    list.isEmpty()                               -> "No suspicious devices found ✓"
                    list.any { it.threat == ThreatLevel.HIGH }  -> "⚠ HIGH RISK devices found!"
                    else                                         -> "${list.size} device${if(list.size>1)"s" else ""} detected"
                }
                b.tvScanStatus.setTextColor(
                    if (list.any { it.threat == ThreatLevel.HIGH })
                        android.graphics.Color.parseColor("#FFFF3B55")
                    else
                        android.graphics.Color.parseColor("#FF9CA3AF")
                )
                if (list.isEmpty()) {
                    b.rvDevices.visibility  = View.GONE
                    b.emptyState.visibility = View.VISIBLE
                    (b.emptyState.getChildAt(1) as? android.widget.TextView)?.text =
                        "No suspicious devices found on this network ✓"
                } else {
                    adapter.submitList(list)
                }
            }
        }
    }

    private fun cancelScan() {
        scanJob?.cancel()
        _binding?.btnScan?.text      = "Scan Network"
        _binding?.tvScanStatus?.text = "Scan cancelled"
        _binding?.progressBar?.visibility = View.INVISIBLE
    }

    // ── TCP Port probing ──────────────────────────────────────────────────────

    /**
     * Attempts a TCP connection to each port in [ThreatClassifier.SCAN_PORTS].
     * Returns the list of ports that accepted the connection within [PORT_TIMEOUT_MS].
     */
    private fun probeHost(ip: String): List<Int> {
        val open = mutableListOf<Int>()
        for (port in ThreatClassifier.SCAN_PORTS) {
            try {
                Socket().use { sock ->
                    sock.connect(InetSocketAddress(ip, port), PORT_TIMEOUT_MS)
                    open.add(port)
                }
            } catch (_: Exception) { /* host didn't respond on this port */ }
        }
        return open
    }
}
