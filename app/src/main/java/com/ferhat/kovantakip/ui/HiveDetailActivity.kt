package com.ferhat.kovantakip.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.ferhat.kovantakip.R
import com.ferhat.kovantakip.databinding.ActivityHiveDetailBinding
import com.ferhat.kovantakip.model.KovanEntity
import com.ferhat.kovantakip.viewmodel.KovanViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class HiveDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHiveDetailBinding
    private val viewModel: KovanViewModel by viewModels()

    private var kovanId: String = ""
    private var mevcutKovan: KovanEntity? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHiveDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets()

        kovanId = intent.getStringExtra(EXTRA_KOVAN_ID).orEmpty()
        if (kovanId.isBlank()) {
            finish()
            return
        }

        setupListeners()
        observeKovan()
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.btnBakimEkle.setOnClickListener {
            val kovan = mevcutKovan ?: return@setOnClickListener
            val intent = Intent(this, AddInspectionActivity::class.java).apply {
                putExtra(AddInspectionActivity.EXTRA_KOVAN_ID, kovan.kovanId)
                putExtra(AddInspectionActivity.EXTRA_KOVAN_ADI, kovan.kovanNoAdi)
            }
            startActivity(intent)
        }

        binding.btnGecmis.setOnClickListener {
            val kovan = mevcutKovan ?: return@setOnClickListener
            val intent = Intent(this, InspectionHistoryActivity::class.java).apply {
                putExtra(InspectionHistoryActivity.EXTRA_KOVAN_ID, kovan.kovanId)
                putExtra(InspectionHistoryActivity.EXTRA_KOVAN_ADI, kovan.kovanNoAdi)
            }
            startActivity(intent)
        }

        binding.btnDuzenle.setOnClickListener {
            val kovan = mevcutKovan ?: return@setOnClickListener
            val intent = Intent(this, AddHiveActivity::class.java).apply {
                putExtra(AddHiveActivity.EXTRA_EDIT_KOVAN_ID, kovan.kovanId)
            }
            startActivity(intent)
        }

        binding.btnSil.setOnClickListener {
            val kovan = mevcutKovan ?: return@setOnClickListener
            MaterialAlertDialogBuilder(this)
                .setTitle("Kovanı Sil")
                .setMessage("\"${kovan.kovanNoAdi}\" ve tüm geçmiş bakım kayıtları silinecek. Emin misiniz?")
                .setNegativeButton("İptal", null)
                .setPositiveButton("Sil") { _, _ ->
                    viewModel.kovanSil(kovan) {
                        Toast.makeText(this, "Kovan silindi", Toast.LENGTH_SHORT).show()
                        finish()
                    }
                }
                .show()
        }
    }

    private fun observeKovan() {
        viewModel.kovanIzle(kovanId).observe(this) { kovan ->
            if (kovan == null) {
                return@observe
            }
            mevcutKovan = kovan
            renderKovan(kovan)
        }
    }

    private fun renderKovan(kovan: KovanEntity) {
        binding.tvKovanBaslik.text = kovan.kovanNoAdi
        binding.tvCerceveDeger.text = "${kovan.cerceveSayisi} / ${kovan.maksCerceve}"
        binding.progressCerceve.max = kovan.maksCerceve.coerceAtLeast(1)
        binding.progressCerceve.progress = kovan.cerceveSayisi.coerceIn(0, kovan.maksCerceve)

        // Ana Arı
        if (kovan.anaAriVarMi) {
            binding.tvAnaAriDeger.text = "VAR"
            binding.tvAnaAriDeger.setBackgroundResource(R.drawable.bg_badge_ok)
            binding.tvAnaAriDeger.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
        } else {
            binding.tvAnaAriDeger.text = "YOK"
            binding.tvAnaAriDeger.setBackgroundResource(R.drawable.bg_badge_danger)
            binding.tvAnaAriDeger.setTextColor(ContextCompat.getColor(this, R.color.status_danger))
        }

        // Hastalık
        if (kovan.hastalikVarMi) {
            binding.tvHastalikDeger.text = "VAR (UYARI)"
            binding.tvHastalikDeger.setBackgroundResource(R.drawable.bg_badge_danger)
            binding.tvHastalikDeger.setTextColor(ContextCompat.getColor(this, R.color.status_danger))
        } else {
            binding.tvHastalikDeger.text = "YOK"
            binding.tvHastalikDeger.setBackgroundResource(R.drawable.bg_badge_ok)
            binding.tvHastalikDeger.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
        }

        // Tarihler
        binding.tvSonOgulDeger.text = DateFormatUtil.formatDate(kovan.sonOgulTarihi)
        val sonBakimStr = DateFormatUtil.formatDate(kovan.sonBakimTarihi)
        val gunOnce = DateFormatUtil.daysAgoText(kovan.sonBakimTarihi)
        binding.tvSonBakimDeger.text = "$sonBakimStr ($gunOnce)"

        // Uyarı şeridi
        val bakimGun = viewModel.bakimAraligiGun
        val uyarilar = mutableListOf<String>()
        if (kovan.hastalikVarMi) uyarilar.add("Hastalık tespit edildi")
        if (!kovan.anaAriVarMi) uyarilar.add("Kraliçe arı yok")
        if (kovan.bakimGeciktiMi(bakimGun)) uyarilar.add("Bakım gecikti ($bakimGun+ gün)")

        if (uyarilar.isNotEmpty()) {
            binding.tvAlertBanner.text = "Uyarı: ${uyarilar.joinToString(" • ")}"
            binding.tvAlertBanner.visibility = View.VISIBLE
        } else {
            binding.tvAlertBanner.visibility = View.GONE
        }
    }

    companion object {
        const val EXTRA_KOVAN_ID = "extra_kovan_id"
    }
}
