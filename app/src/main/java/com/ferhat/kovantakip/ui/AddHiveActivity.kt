package com.ferhat.kovantakip.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.ferhat.kovantakip.R
import com.ferhat.kovantakip.databinding.ActivityAddHiveBinding
import com.ferhat.kovantakip.model.KovanEntity
import com.ferhat.kovantakip.viewmodel.KovanViewModel

class AddHiveActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAddHiveBinding
    private val viewModel: KovanViewModel by viewModels()

    private var editKovanId: String? = null
    private var duzenlenenKovan: KovanEntity? = null

    private var cerceveSayisi = 8
    private var maksCerceve = 10
    private var anaAriVarMi = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAddHiveBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets()

        editKovanId = intent.getStringExtra(EXTRA_EDIT_KOVAN_ID)

        if (editKovanId != null) {
            binding.tvHeaderTitle.text = "KOVANI DÜZENLE"
            binding.btnOlustur.text = "DEĞİŞİKLİKLERİ KAYDET"
            viewModel.kovanYukle(editKovanId!!)
        } else {
            viewModel.yeniKovanAdiOner()
        }

        setupListeners()
        observeData()
        renderCounters()
        renderAnaAriButtons()
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.btnCerceveAzalt.setOnClickListener {
            if (cerceveSayisi > 0) {
                cerceveSayisi--
                renderCounters()
            }
        }

        binding.btnCerceveArtir.setOnClickListener {
            if (cerceveSayisi < maksCerceve) {
                cerceveSayisi++
            } else if (maksCerceve < 20) {
                maksCerceve++
                cerceveSayisi++
            }
            renderCounters()
        }

        binding.btnMaksAzalt.setOnClickListener {
            if (maksCerceve > 1) {
                maksCerceve--
                if (cerceveSayisi > maksCerceve) cerceveSayisi = maksCerceve
                renderCounters()
            }
        }

        binding.btnMaksArtir.setOnClickListener {
            if (maksCerceve < 20) {
                maksCerceve++
                renderCounters()
            }
        }

        binding.btnAnaAriVar.setOnClickListener {
            anaAriVarMi = true
            renderAnaAriButtons()
        }

        binding.btnAnaAriYok.setOnClickListener {
            anaAriVarMi = false
            renderAnaAriButtons()
        }

        binding.btnOlustur.setOnClickListener {
            val kovanAdi = binding.etKovanAdi.text?.toString()?.trim().orEmpty()
            if (kovanAdi.isEmpty()) {
                binding.tilKovanAdi.error = "Lütfen kovan numarası veya adı girin"
                return@setOnClickListener
            }
            binding.tilKovanAdi.error = null
            binding.btnOlustur.isEnabled = false

            val mevcut = duzenlenenKovan
            if (mevcut != null) {
                viewModel.kovanGuncelle(
                    mevcut.copy(
                        kovanNoAdi = kovanAdi,
                        cerceveSayisi = cerceveSayisi,
                        maksCerceve = maksCerceve,
                        anaAriVarMi = anaAriVarMi
                    )
                )
            } else {
                viewModel.kovanOlustur(kovanAdi, cerceveSayisi, maksCerceve, anaAriVarMi)
            }
        }
    }

    private fun observeData() {
        viewModel.onerilenKovanAdi.observe(this) { oneri ->
            if (editKovanId == null && binding.etKovanAdi.text.isNullOrBlank()) {
                binding.etKovanAdi.setText(oneri)
                binding.etKovanAdi.setSelection(oneri.length)
            }
        }

        viewModel.seciliKovan.observe(this) { kovan ->
            if (kovan != null && duzenlenenKovan == null) {
                duzenlenenKovan = kovan
                binding.etKovanAdi.setText(kovan.kovanNoAdi)
                cerceveSayisi = kovan.cerceveSayisi
                maksCerceve = kovan.maksCerceve
                anaAriVarMi = kovan.anaAriVarMi
                renderCounters()
                renderAnaAriButtons()
            }
        }

        viewModel.islemTamamlandi.observe(this) { bitti ->
            if (bitti) {
                val mesaj = if (editKovanId != null) "Kovan güncellendi" else "Kovan yerel veritabanına kaydedildi"
                Toast.makeText(this, mesaj, Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    private fun renderCounters() {
        binding.tvCerceveSayisi.text = cerceveSayisi.toString()
        binding.tvMaksCerceve.text = maksCerceve.toString()
    }

    private fun renderAnaAriButtons() {
        val okBg = ContextCompat.getColor(this, R.color.status_ok)
        val dangerBg = ContextCompat.getColor(this, R.color.status_danger)
        val neutralBg = ContextCompat.getColor(this, R.color.neutral_btn_bg)
        val neutralStroke = ContextCompat.getColor(this, R.color.neutral_btn_stroke)
        val white = ContextCompat.getColor(this, R.color.surface_white)
        val dark = ContextCompat.getColor(this, R.color.text_dark)

        if (anaAriVarMi) {
            binding.btnAnaAriVar.backgroundTintList = ColorStateList.valueOf(okBg)
            binding.btnAnaAriVar.setTextColor(white)
            binding.btnAnaAriVar.strokeColor = ColorStateList.valueOf(okBg)

            binding.btnAnaAriYok.backgroundTintList = ColorStateList.valueOf(neutralBg)
            binding.btnAnaAriYok.setTextColor(dark)
            binding.btnAnaAriYok.strokeColor = ColorStateList.valueOf(neutralStroke)
        } else {
            binding.btnAnaAriVar.backgroundTintList = ColorStateList.valueOf(neutralBg)
            binding.btnAnaAriVar.setTextColor(dark)
            binding.btnAnaAriVar.strokeColor = ColorStateList.valueOf(neutralStroke)

            binding.btnAnaAriYok.backgroundTintList = ColorStateList.valueOf(dangerBg)
            binding.btnAnaAriYok.setTextColor(white)
            binding.btnAnaAriYok.strokeColor = ColorStateList.valueOf(dangerBg)
        }
    }

    companion object {
        const val EXTRA_EDIT_KOVAN_ID = "extra_edit_kovan_id"
    }
}
