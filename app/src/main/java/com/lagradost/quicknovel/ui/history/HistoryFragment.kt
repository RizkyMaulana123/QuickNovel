package com.lagradost.quicknovel.ui.history

import android.content.res.Configuration
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import com.lagradost.quicknovel.R
import com.lagradost.quicknovel.databinding.FragmentHistoryBinding
import com.lagradost.quicknovel.mvvm.observe
import com.lagradost.quicknovel.util.UIHelper.fixPaddingStatusbar
import com.lagradost.quicknovel.util.UIHelper.popupMenu

class HistoryFragment : Fragment() {

    lateinit var binding: FragmentHistoryBinding
    private val viewModel: HistoryViewModel by viewModels()

    // Inisialisasi Firebase
    private val database = FirebaseDatabase.getInstance().reference
    private val userId = FirebaseAuth.getInstance().currentUser?.uid ?: "guest"

    private fun setupGridView() {
        val compactView = true
        val spanCountLandscape = if (compactView) 2 else 6
        val spanCountPortrait = if (compactView) 1 else 3
        val orientation = resources.configuration.orientation

        if (orientation == Configuration.ORIENTATION_LANDSCAPE) {
            binding.historyCardSpace.spanCount = spanCountLandscape
        } else {
            binding.historyCardSpace.spanCount = spanCountPortrait
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        setupGridView()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        binding = FragmentHistoryBinding.inflate(inflater)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        activity?.fixPaddingStatusbar(binding.historyToolbar)
        setupGridView()

        val historyAdapter = HistoryAdapter2(viewModel)

        binding.historyCardSpace.adapter = historyAdapter

        // Observe data dari ViewModel
        observe(viewModel.cards) { cards ->
            historyAdapter.submitList(cards)
            binding.historyNothingHolder.isVisible = cards.isEmpty()

            // Simpan history ke Firebase (nama novel saja)
            saveHistoryToFirebase(cards.mapNotNull { it.name })
        }

        binding.historyToolbar.setOnMenuItemClickListener { menuItem ->
            when (menuItem.itemId) {
                R.id.action_history_more -> {
                    binding.historyToolbar.findViewById<View>(R.id.action_history_more)
                        .popupMenu(listOf(1 to R.string.clear_history)) {
                            if (itemId == 1) {
                                viewModel.deleteAllAlert()
                                clearFirebaseHistory()
                            }
                        }
                }
            }
            true
        }
    }

    // Simpan list nama novel ke Firebase
    private fun saveHistoryToFirebase(novelNames: List<String>) {
        if (novelNames.isEmpty()) return
        val historyRef = database.child("history").child(userId)
        historyRef.removeValue() // clear dulu biar tidak double
        novelNames.forEach { name ->
            val historyData = mapOf("name" to name)
            historyRef.push().setValue(historyData)
                .addOnSuccessListener {
                    Log.d("Firebase", "Berhasil simpan history: $name")
                }
                .addOnFailureListener {
                    Log.e("Firebase", "Gagal simpan history: $name", it)
                }
        }
    }

    // Hapus history dari Firebase
    private fun clearFirebaseHistory() {
        val historyRef = database.child("history").child(userId)
        historyRef.removeValue()
            .addOnSuccessListener {
                Log.d("Firebase", "Semua history dihapus dari Firebase")
            }
            .addOnFailureListener {
                Log.e("Firebase", "Gagal menghapus history di Firebase", it)
            }
    }
}
