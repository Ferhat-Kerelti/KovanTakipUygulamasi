package com.ferhat.kovantakip.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.MotionEvent
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.ferhat.kovantakip.R
import com.ferhat.kovantakip.databinding.ActivityAddHiveBinding
import com.ferhat.kovantakip.model.KovanEntity
import com.ferhat.kovantakip.viewmodel.KovanViewModel
import com.google.android.material.button.MaterialButton

class AddHiveActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAddHiveBinding
    private val viewModel: KovanViewModel by viewModels()

    private var editKovanId: String? = null
    private var duzenlenenKovan: KovanEntity? = null

    private var cerceveSayisi = 8
    private var maksCerceve = 10
    private var kraliceAriVarMi = true
    private var hastalikVarMi = false
    private var ogulVarMi = false
    private var formDurumuYuklendi = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAddHiveBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets()

        editKovanId = intent.getStringExtra(EXTRA_EDIT_KOVAN_ID)

        if (savedInstanceState != null) {
            cerceveSayisi = savedInstanceState.getInt(STATE_CERCEVE, 8)
            maksCerceve = savedInstanceState.getInt(STATE_MAKS_CERCEVE, 10)
            kraliceAriVarMi = savedInstanceState.getBoolean(STATE_KRALICE_ARI, true)
            hastalikVarMi = savedInstanceState.getBoolean(STATE_HASTALIK, false)
            ogulVarMi = savedInstanceState.getBoolean(STATE_OGUL, false)
            formDurumuYuklendi = savedInstanceState.getBoolean(STATE_FORM_YUKLENDI, true)
        } else if (editKovanId == null) {
            maksCerceve = viewModel.varsayilanMaksCerceve
            cerceveSayisi = minOf(8, maksCerceve)
        }

        if (editKovanId != null) {
            binding.tvHeaderTitle.text = "KOVANI DÜZENLE"
            binding.btnOlustur.text = "DEĞİŞİKLİKLERİ KAYDET"
            viewModel.kovanYukle(editKovanId!!)
        } else if (savedInstanceState == null) {
            viewModel.yeniKovanAdiOner()
        }

        setupListeners()
        observeData()
        renderCounters()
        renderAllToggles()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_CERCEVE, cerceveSayisi)
        outState.putInt(STATE_MAKS_CERCEVE, maksCerceve)
        outState.putBoolean(STATE_KRALICE_ARI, kraliceAriVarMi)
        outState.putBoolean(STATE_HASTALIK, hastalikVarMi)
        outState.putBoolean(STATE_OGUL, ogulVarMi)
        outState.putBoolean(STATE_FORM_YUKLENDI, true)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        clearFocusOnOutsideTouch(ev)
        return super.dispatchTouchEvent(ev)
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
            } else if (maksCerceve < 30) {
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
            if (maksCerceve < 30) {
                maksCerceve++
                renderCounters()
            }
        }

        binding.btnAnaAriVar.setOnClickListener {
            kraliceAriVarMi = true
            renderTogglePair(binding.btnAnaAriVar, binding.btnAnaAriYok, true, R.color.toggle_ok, R.color.toggle_danger)
        }
        binding.btnAnaAriYok.setOnClickListener {
            kraliceAriVarMi = false
            renderTogglePair(binding.btnAnaAriVar, binding.btnAnaAriYok, false, R.color.toggle_ok, R.color.toggle_danger)
        }

        binding.btnHastalikVar.setOnClickListener {
            hastalikVarMi = true
            renderTogglePair(binding.btnHastalikVar, binding.btnHastalikYok, true, R.color.toggle_danger, R.color.toggle_ok)
        }
        binding.btnHastalikYok.setOnClickListener {
            hastalikVarMi = false
            renderTogglePair(binding.btnHastalikVar, binding.btnHastalikYok, false, R.color.toggle_danger, R.color.toggle_ok)
        }

        binding.btnOgulVar.setOnClickListener {
            ogulVarMi = true
            renderTogglePair(binding.btnOgulVar, binding.btnOgulYok, true, R.color.toggle_warn, R.color.toggle_ok)
        }
        binding.btnOgulYok.setOnClickListener {
            ogulVarMi = false
            renderTogglePair(binding.btnOgulVar, binding.btnOgulYok, false, R.color.toggle_warn, R.color.toggle_ok)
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
                val guncelOgulTarihi = when {
                    ogulVarMi && mevcut.sonOgulTarihi != null -> mevcut.sonOgulTarihi
                    ogulVarMi -> System.currentTimeMillis()
                    else -> null
                }
                viewModel.kovanGuncelle(
                    mevcut.copy(
                        kovanNoAdi = kovanAdi,
                        cerceveSayisi = cerceveSayisi,
                        maksCerceve = maksCerceve,
                        anaAriVarMi = kraliceAriVarMi,
                        hastalikVarMi = hastalikVarMi,
                        sonOgulTarihi = guncelOgulTarihi
                    )
                )
            } else {
                viewModel.kovanOlustur(
                    kovanNoAdi = kovanAdi,
                    cerceveSayisi = cerceveSayisi,
                    maksCerceve = maksCerceve,
                    anaAriVarMi = kraliceAriVarMi,
                    hastalikVarMi = hastalikVarMi,
                    ogulVarMi = ogulVarMi
                )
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
                if (!formDurumuYuklendi) {
                    formDurumuYuklendi = true
                    binding.etKovanAdi.setText(kovan.kovanNoAdi)
                    cerceveSayisi = kovan.cerceveSayisi
                    maksCerceve = kovan.maksCerceve
                    kraliceAriVarMi = kovan.anaAriVarMi
                    hastalikVarMi = kovan.hastalikVarMi
                    ogulVarMi = kovan.sonOgulTarihi != null
                    renderCounters()
                    renderAllToggles()
                }
            }
        }

        viewModel.islemTamamlandi.observe(this) { bitti ->
            if (bitti) {
                val mesaj = if (editKovanId != null) "Kovan güncellendi" else "Kovan yerel veritabanına kaydedildi"
                Toast.makeText(this, mesaj, Toast.LENGTH_SHORT).show()
                finish()
            }
        }

        viewModel.hataMesaji.observe(this) { hata ->
            if (!hata.isNullOrBlank()) {
                binding.tilKovanAdi.error = hata
                binding.btnOlustur.isEnabled = true
                viewModel.clearHataMesaji()
            }
        }
    }

    private fun renderCounters() {
        binding.tvCerceveSayisi.text = cerceveSayisi.toString()
        binding.tvMaksCerceve.text = maksCerceve.toString()
    }

    private fun renderAllToggles() {
        renderTogglePair(binding.btnAnaAriVar, binding.btnAnaAriYok, kraliceAriVarMi, R.color.toggle_ok, R.color.toggle_danger)
        renderTogglePair(binding.btnHastalikVar, binding.btnHastalikYok, hastalikVarMi, R.color.toggle_danger, R.color.toggle_ok)
        renderTogglePair(binding.btnOgulVar, binding.btnOgulYok, ogulVarMi, R.color.toggle_warn, R.color.toggle_ok)
    }

    private fun renderTogglePair(
        btnVar: MaterialButton,
        btnYok: MaterialButton,
        isVarSelected: Boolean,
        varColorRes: Int,
        yokColorRes: Int
    ) {
        val varColor = ContextCompat.getColor(this, varColorRes)
        val yokColor = ContextCompat.getColor(this, yokColorRes)
        val neutralBg = ContextCompat.getColor(this, R.color.neutral_btn_bg)
        val neutralStroke = ContextCompat.getColor(this, R.color.neutral_btn_stroke)
        val white = ContextCompat.getColor(this, R.color.on_accent)
        val dark = ContextCompat.getColor(this, R.color.text_dark)

        if (isVarSelected) {
            btnVar.backgroundTintList = ColorStateList.valueOf(varColor)
            btnVar.setTextColor(white)
            btnVar.strokeColor = ColorStateList.valueOf(varColor)

            btnYok.backgroundTintList = ColorStateList.valueOf(neutralBg)
            btnYok.setTextColor(dark)
            btnYok.strokeColor = ColorStateList.valueOf(neutralStroke)
        } else {
            btnVar.backgroundTintList = ColorStateList.valueOf(neutralBg)
            btnVar.setTextColor(dark)
            btnVar.strokeColor = ColorStateList.valueOf(neutralStroke)

            btnYok.backgroundTintList = ColorStateList.valueOf(yokColor)
            btnYok.setTextColor(white)
            btnYok.strokeColor = ColorStateList.valueOf(yokColor)
        }
    }

    companion object {
        const val EXTRA_EDIT_KOVAN_ID = "extra_edit_kovan_id"
        private const val STATE_CERCEVE = "state_cerceve"
        private const val STATE_MAKS_CERCEVE = "state_maks_cerceve"
        private const val STATE_KRALICE_ARI = "state_kralice_ari"
        private const val STATE_HASTALIK = "state_hastalik"
        private const val STATE_OGUL = "state_ogul"
        private const val STATE_FORM_YUKLENDI = "state_form_yuklendi"
    }
}
