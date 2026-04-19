package com.hiddencamdetector.ui.ir

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.hiddencamdetector.databinding.FragmentIrScannerBinding
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class IrScannerFragment : Fragment() {

    private var _binding: FragmentIrScannerBinding? = null
    private val binding get() = _binding!!

    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var torchOn = false
    private var detectionCount = 0

    private lateinit var cameraExecutor: ExecutorService

    // ── Permission launcher ───────────────────────────────────────────────────

    private val requestPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showCamera()
            startCamera()
        } else {
            binding.permissionOverlay.visibility = View.VISIBLE
        }
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentIrScannerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        cameraExecutor = Executors.newSingleThreadExecutor()

        binding.btnGrantPermission.setOnClickListener {
            requestPermission.launch(Manifest.permission.CAMERA)
        }

        binding.btnToggleTorch.setOnClickListener {
            torchOn = !torchOn
            camera?.cameraControl?.enableTorch(torchOn)
            binding.btnToggleTorch.text = if (torchOn)
                "🔦  Torch ON — scanning for lens glints"
            else
                "🔦  Toggle Torch  (Recommended ON)"
        }

        when {
            hasCameraPermission() -> {
                showCamera()
                startCamera()
            }
            else -> requestPermission.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        cameraProvider?.unbindAll()
        cameraExecutor.shutdown()
        _binding = null
    }

    // ── Camera setup ──────────────────────────────────────────────────────────

    private fun hasCameraPermission() = ContextCompat.checkSelfPermission(
        requireContext(), Manifest.permission.CAMERA
    ) == PackageManager.PERMISSION_GRANTED

    private fun showCamera() {
        binding.permissionOverlay.visibility = View.GONE
    }

    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(requireContext())
        providerFuture.addListener({
            cameraProvider = providerFuture.get()
            bindCameraUseCases(cameraProvider!!)
        }, ContextCompat.getMainExecutor(requireContext()))
    }

    private fun bindCameraUseCases(provider: ProcessCameraProvider) {
        val preview = Preview.Builder()
            .build()
            .also { it.setSurfaceProvider(binding.previewView.surfaceProvider) }

        val analyzer = IrFrameAnalyzer { spots ->
            // Called on the camera executor thread – post UI updates to main thread
            val activity = activity ?: return@IrFrameAnalyzer
            activity.runOnUiThread {
                val binding = _binding ?: return@runOnUiThread
                binding.overlayView.updateSpots(spots)
                updateDetectionUi(spots.size)
            }
        }

        val imageAnalysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .also { it.setAnalyzer(cameraExecutor, analyzer) }

        val selector = CameraSelector.DEFAULT_BACK_CAMERA

        try {
            provider.unbindAll()
            camera = provider.bindToLifecycle(
                viewLifecycleOwner, selector, preview, imageAnalysis
            )
        } catch (e: Exception) {
            android.util.Log.e("IrScanner", "CameraX bind failed", e)
        }
    }

    // ── UI updates ────────────────────────────────────────────────────────────

    private fun updateDetectionUi(count: Int) {
        val binding = _binding ?: return
        if (count == 0) {
            binding.tvStatus.text      = "● SCANNING"
            binding.tvStatus.setTextColor(
                ContextCompat.getColor(requireContext(), com.hiddencamdetector.R.color.text_primary))
            binding.tvDetectionCount.text = "No suspicious IR sources detected"
            binding.tvDetectionCount.setTextColor(
                ContextCompat.getColor(requireContext(), com.hiddencamdetector.R.color.accent_green))
        } else {
            binding.tvStatus.text = "⚠ DETECTED"
            binding.tvStatus.setTextColor(
                ContextCompat.getColor(requireContext(), com.hiddencamdetector.R.color.accent_red))
            binding.tvDetectionCount.text = "⚠  $count suspicious source${if (count > 1) "s" else ""} detected!"
            binding.tvDetectionCount.setTextColor(
                ContextCompat.getColor(requireContext(), com.hiddencamdetector.R.color.accent_red))
        }
    }
}
