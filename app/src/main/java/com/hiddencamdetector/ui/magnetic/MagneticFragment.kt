package com.hiddencamdetector.ui.magnetic

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.hiddencamdetector.R
import com.hiddencamdetector.databinding.FragmentMagneticBinding
import kotlin.math.sqrt

class MagneticFragment : Fragment(), SensorEventListener {

    private var _binding: FragmentMagneticBinding? = null
    private val binding get() = _binding!!

    private var sensorManager: SensorManager? = null
    private var magnetometer: Sensor? = null

    // Low-pass filter state
    private val filtered = FloatArray(3)
    private val alpha     = 0.12f   // smoothing coefficient (0=max smooth, 1=no smooth)

    private var lastAlertMagnitude = 0f
    private var didVibrate = false

    companion object {
        private const val WARN_THRESHOLD   = 65f    // µT
        private const val DANGER_THRESHOLD = 100f   // µT
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMagneticBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        sensorManager = requireContext().getSystemService(Context.SENSOR_SERVICE) as SensorManager
        magnetometer  = sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

        if (magnetometer == null) {
            binding.tvEmfStatus.text = "⚠ No magnetometer on this device"
            binding.tvEmfStatus.setTextColor(
                ContextCompat.getColor(requireContext(), R.color.accent_yellow))
        }
    }

    override fun onResume() {
        super.onResume()
        magnetometer?.let {
            sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    override fun onPause() {
        super.onPause()
        sensorManager?.unregisterListener(this)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    // ── SensorEventListener ───────────────────────────────────────────────────

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_MAGNETIC_FIELD) return

        // Low-pass filter
        filtered[0] = filtered[0] + alpha * (event.values[0] - filtered[0])
        filtered[1] = filtered[1] + alpha * (event.values[1] - filtered[1])
        filtered[2] = filtered[2] + alpha * (event.values[2] - filtered[2])

        val magnitude = sqrt(
            filtered[0] * filtered[0] +
            filtered[1] * filtered[1] +
            filtered[2] * filtered[2]
        )

        updateUi(filtered[0], filtered[1], filtered[2], magnitude)
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) { /* no-op */ }

    // ── UI Update ─────────────────────────────────────────────────────────────

    private fun updateUi(x: Float, y: Float, z: Float, magnitude: Float) {
        val b = _binding ?: return

        b.tvX.text = "%.1f".format(x)
        b.tvY.text = "%.1f".format(y)
        b.tvZ.text = "%.1f".format(z)

        b.tvMagnitude.text = "%.1f µT".format(magnitude)
        b.gaugeView.setMagnitude(magnitude)

        when {
            magnitude >= DANGER_THRESHOLD -> {
                b.tvEmfStatus.text = "⚠  HIGH — Possible hidden device!"
                b.tvEmfStatus.setTextColor(
                    ContextCompat.getColor(requireContext(), R.color.accent_red))
                b.tvMagnitude.setTextColor(
                    ContextCompat.getColor(requireContext(), R.color.accent_red))
                triggerHaptic()
            }
            magnitude >= WARN_THRESHOLD -> {
                b.tvEmfStatus.text = "⚡  Elevated — Investigate further"
                b.tvEmfStatus.setTextColor(
                    ContextCompat.getColor(requireContext(), R.color.accent_yellow))
                b.tvMagnitude.setTextColor(
                    ContextCompat.getColor(requireContext(), R.color.accent_yellow))
                didVibrate = false
            }
            else -> {
                b.tvEmfStatus.text = "✓  Safe Level"
                b.tvEmfStatus.setTextColor(
                    ContextCompat.getColor(requireContext(), R.color.accent_green))
                b.tvMagnitude.setTextColor(
                    ContextCompat.getColor(requireContext(), R.color.text_primary))
                didVibrate = false
            }
        }

        lastAlertMagnitude = magnitude
    }

    /**
     * Short haptic pulse on the first danger-level reading (avoids buzzing constantly).
     */
    private fun triggerHaptic() {
        if (didVibrate) return
        didVibrate = true
        try {
            @Suppress("DEPRECATION")
            val vib = requireContext().getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            vib?.vibrate(VibrationEffect.createOneShot(250, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) { /* vibrator not available */ }
    }
}
