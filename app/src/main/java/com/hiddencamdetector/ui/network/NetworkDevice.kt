package com.hiddencamdetector.ui.network

/**
 * Threat classification for a discovered network device.
 */
enum class ThreatLevel(val label: String, val emoji: String, val colorHex: String) {
    HIGH("HIGH RISK",  "🔴", "#FFFF3B55"),
    MEDIUM("SUSPECT",  "🟡", "#FFFFD700"),
    LOW("DEVICE",      "🟢", "#FF00FF88")
}

/**
 * A live device discovered during a network scan.
 *
 * @param ip         e.g. "192.168.1.105"
 * @param openPorts  list of TCP ports that responded within timeout
 * @param threat     inferred threat classification
 */
data class NetworkDevice(
    val ip: String,
    val openPorts: List<Int>,
    val threat: ThreatLevel
) {
    val portsDisplay: String get() =
        if (openPorts.isEmpty()) "No camera ports open"
        else "Open: " + openPorts.joinToString(", ")
}

/**
 * Pure-function logic for deciding how suspicious a device is, based on which
 * ports are open.
 *
 * Port reference:
 *  554, 8554        – RTSP (real-time streaming protocol, nearly always a camera)
 *  37777, 34567     – Dahua / Hikvision proprietary DVR ports
 *  9000             – Often used by generic IP-cam firmware
 *  7000             – Some wireless camera brands
 *  80, 8080         – HTTP web UI (many IP cameras expose this)
 */
object ThreatClassifier {

    private val HIGH_RISK_PORTS    = setOf(554, 8554, 37777, 34567)
    private val MEDIUM_RISK_PORTS  = setOf(9000, 7000)
    // 80 / 8080 alone are too common to be HIGH, but bump to MEDIUM if present with others

    fun classify(openPorts: List<Int>): ThreatLevel {
        val portSet = openPorts.toSet()
        return when {
            portSet.intersect(HIGH_RISK_PORTS).isNotEmpty() -> ThreatLevel.HIGH
            portSet.intersect(MEDIUM_RISK_PORTS).isNotEmpty() -> ThreatLevel.MEDIUM
            portSet.contains(8080) -> ThreatLevel.MEDIUM  // non-standard HTTP = more suspicious
            else -> ThreatLevel.LOW
        }
    }

    /** Ports to probe on every host. */
    val SCAN_PORTS = listOf(80, 8080, 554, 8554, 37777, 34567, 9000, 7000)
}
