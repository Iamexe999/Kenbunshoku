package com.hiddencamdetector.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.hiddencamdetector.R
import com.hiddencamdetector.databinding.FragmentHomeBinding

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.cardIr.setOnClickListener {
            findNavController().navigate(R.id.action_home_to_ir)
        }

        binding.cardNetwork.setOnClickListener {
            findNavController().navigate(R.id.action_home_to_network)
        }

        binding.cardEmf.setOnClickListener {
            findNavController().navigate(R.id.action_home_to_magnetic)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
