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
import com.ferhat.kovantakip.model.BakimKaydiEntity
import com.ferhat.kovantakip.viewmodel.BakimViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File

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
        adapter = BakimAdapter(
            onItemClick = { kayit ->
                showInspectionDetailDialog(kayit)
            },
            onAudioToggle = { audioPath ->
                toggleAudioPlayback(audioPath)
            },
            onAudioDelete = { kayit ->
                confirmDeleteAudioOnly(kayit)
            }
        )
        binding.rvBakimGecmisi.layoutManager = LinearLayoutManager(this)
        binding.rvBakimGecmisi.adapter = adapter
    }

    private fun toggleAudioPlayback(audioPath: String) {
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

    private fun showInspectionDetailDialog(kayit: BakimKaydiEntity) {
        val islemler = mutableListOf<String>()
        if (kayit.beslemeYapildiMi) islemler.add("Besleme")
        if (kayit.ilaclamaYapildiMi) islemler.add("İlaçlama")
        if (kayit.katIslemiYapildiMi) islemler.add("Kat İşlemi")
        if (!kayit.digerIslem.isNullOrBlank()) islemler.add(kayit.digerIslem.trim())
        val islemlerText = if (islemler.isEmpty()) "Belirtilmedi" else islemler.joinToString(", ")

        val hastalikText = if (kayit.hastalikDurumu) {
            val tur = kayit.hastalikTuru?.trim()
            if (!tur.isNullOrBlank()) "VAR ($tur)" else "VAR (Tür belirtilmedi)"
        } else {
            "YOK"
        }

        val sesYolu = kayit.sesliNotYolu
        val hasAudio = !sesYolu.isNullOrBlank() && File(sesYolu).exists()

        val detayMetni = buildString {
            appendLine("Tarih: ${DateFormatUtil.formatDateTime(kayit.bakimTarihi)}")
            appendLine("Arılı Çerçeve: ${kayit.cerceveSayisi}")
            appendLine("Koloni Gücü: ${kayit.koloniGucu}")
            appendLine("Bal & Polen Stoğu: ${kayit.balPolenDurumu}")
            appendLine("Kraliçe Arı: ${if (kayit.anaAriDurumu) "VAR" else "YOK"}")
            appendLine("Hastalık / Zararlı: $hastalikText")
            appendLine("Oğul Durumu: ${if (kayit.ogulDurumu) "VAR" else "YOK"}")
            appendLine("Yapılan İşlemler: $islemlerText")
            if (!kayit.bakimNotu.isNullOrBlank()) {
                appendLine()
                appendLine("Bakım Notu:")
                appendLine(kayit.bakimNotu)
            }
            appendLine()
            append("Sesli Not: ${if (hasAudio) "Kayıtlı (Dinlenebilir)" else "Yok"}")
            append("\nBulut Durumu: ${if (kayit.senkronizeEdildiMi) "Buluta Yedeklendi" else "Yerel • Yedek Bekliyor"}")
        }

        val builder = MaterialAlertDialogBuilder(this)
            .setTitle("$kovanAdi • Bakım Detayı")
            .setMessage(detayMetni)
            .setPositiveButton("Kapat", null)
            .setNeutralButton("Kaydı Sil") { _, _ ->
                confirmDeleteInspection(kayit)
            }

        if (hasAudio) {
            val isPlaying = sesliNotManager.isPlaying && sesliNotManager.currentlyPlayingPath == sesYolu
            builder.setNegativeButton(if (isPlaying) "Sesi Durdur" else "Sesli Notu Dinle") { _, _ ->
                toggleAudioPlayback(sesYolu!!)
            }
        }

        builder.show()
    }

    private fun confirmDeleteAudioOnly(kayit: BakimKaydiEntity) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Sesli Notu Sil")
            .setMessage("Bu bakım kaydındaki sesli not silinsin mi? (Bakım kaydı korunur.)")
            .setNegativeButton("İptal", null)
            .setPositiveButton("Sil") { _, _ ->
                if (sesliNotManager.currentlyPlayingPath == kayit.sesliNotYolu) {
                    sesliNotManager.stopPlayback()
                    adapter.setPlayingPath(null)
                }
                viewModel.bakimSesliNotSil(kayit) {
                    Toast.makeText(this, "Sesli not silindi.", Toast.LENGTH_SHORT).show()
                }
            }
            .show()
    }

    private fun confirmDeleteInspection(kayit: BakimKaydiEntity) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Bakım Kaydını Sil")
            .setMessage("Bu geçmiş bakım kaydı ve varsa sesli notu cihazdan silinecek. Devam edilsin mi?")
            .setNegativeButton("İptal", null)
            .setPositiveButton("Sil") { _, _ ->
                if (sesliNotManager.currentlyPlayingPath == kayit.sesliNotYolu) {
                    sesliNotManager.stopPlayback()
                    adapter.setPlayingPath(null)
                }
                viewModel.bakimKaydiSil(kayit) {
                    Toast.makeText(this, "Bakım kaydı silindi.", Toast.LENGTH_SHORT).show()
                }
            }
            .show()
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
