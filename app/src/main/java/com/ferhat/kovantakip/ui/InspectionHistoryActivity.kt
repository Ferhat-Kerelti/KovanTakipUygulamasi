package com.ferhat.kovantakip.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.ferhat.kovantakip.data.local.SesliNotManager
import com.ferhat.kovantakip.databinding.ActivityInspectionHistoryBinding
import com.ferhat.kovantakip.viewmodel.BakimViewModel

class InspectionHistoryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityInspectionHistoryBinding
    private val viewModel: BakimViewModel by viewModels()
    private lateinit var sesliNotManager: SesliNotManager
    private lateinit var adapter: BakimAdapter

    private var kovanId: String = ""
    private var kovanAdi: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityInspectionHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets()

        kovanId = intent.getStringExtra(EXTRA_KOVAN_ID).orEmpty()
        kovanAdi = intent.getStringExtra(EXTRA_KOVAN_ADI).orEmpty()
        if (kovanId.isBlank()) {
            finish()
            return
        }

        sesliNotManager = SesliNotManager(this)
        binding.tvKovanBaslik.text = kovanAdi.ifBlank { "Kovan" }

        setupRecyclerView()
        setupListeners()
        observeData()
    }

    private fun setupRecyclerView() {
        adapter = BakimAdapter { audioPath ->
            if (sesliNotManager.isPlaying && sesliNotManager.currentlyPlayingPath == audioPath) {
                sesliNotManager.stopPlayback()
                adapter.setPlayingPath(null)
            } else {
                val ok = sesliNotManager.startPlayback(audioPath) {
                    runOnUiThread { adapter.setPlayingPath(null) }
                }
                if (ok) {
                    adapter.setPlayingPath(audioPath)
                } else {
                    Toast.makeText(this, "Ses dosyası oynatılamadı.", Toast.LENGTH_SHORT).show()
                }
            }
        }
        binding.rvBakimGecmisi.layoutManager = LinearLayoutManager(this)
        binding.rvBakimGecmisi.adapter = adapter
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.btnIlkBakimEkle.setOnClickListener {
            val intent = Intent(this, AddInspectionActivity::class.java).apply {
                putExtra(AddInspectionActivity.EXTRA_KOVAN_ID, kovanId)
                putExtra(AddInspectionActivity.EXTRA_KOVAN_ADI, kovanAdi)
            }
            startActivity(intent)
        }
    }

    private fun observeData() {
        viewModel.kovanBakimlariniIzle(kovanId).observe(this) { kayitlar ->
            adapter.submitList(kayitlar)
            val isEmpty = kayitlar.isEmpty()
            binding.layoutEmpty.visibility = if (isEmpty) View.VISIBLE else View.GONE
            binding.rvBakimGecmisi.visibility = if (isEmpty) View.GONE else View.VISIBLE
        }
    }

    override fun onStop() {
        super.onStop()
        sesliNotManager.stopPlayback()
        adapter.setPlayingPath(null)
    }

    override fun onDestroy() {
        super.onDestroy()
        sesliNotManager.release()
    }

    companion object {
        const val EXTRA_KOVAN_ID = "extra_kovan_id"
        const val EXTRA_KOVAN_ADI = "extra_kovan_adi"
    }
}
