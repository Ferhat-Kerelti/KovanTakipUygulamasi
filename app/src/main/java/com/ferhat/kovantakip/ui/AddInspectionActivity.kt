package com.ferhat.kovantakip.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.ferhat.kovantakip.R
import com.ferhat.kovantakip.data.local.SesliNotManager
import com.ferhat.kovantakip.databinding.ActivityAddInspectionBinding
import com.ferhat.kovantakip.viewmodel.BakimViewModel
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.util.Locale

class AddInspectionActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAddInspectionBinding
    private val viewModel: BakimViewModel by viewModels()
    private lateinit var sesliNotManager: SesliNotManager

    private var kovanId: String = ""
    private var ogulDurumu = false
    private var beslemeYapildiMi = false
    private var ilaclamaYapildiMi = false
    private var katIslemiYapildiMi = false
    private var kaydedilenSesYolu: String? = null
    private var varsayilanYuklendi = false
    private var kayitTamamlandi = false

    private val timerHandler = Handler(Looper.getMainLooper())
    private var recordingStartTime = 0L
    private val timerRunnable = object : Runnable {
        override fun run() {
            if (sesliNotManager.isRecording) {
                val elapsedSec = ((System.currentTimeMillis() - recordingStartTime) / 1000L).toInt()
                val min = elapsedSec / 60
                val sec = elapsedSec % 60
                binding.btnSesliNot.text = String.format(Locale.getDefault(), "KAYIT %02d:%02d • DURDUR", min, sec)
                timerHandler.postDelayed(this, 500L)
            }
        }
    }

    private val audioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startVoiceRecording()
        } else {
            val canAskAgain = ActivityCompat.shouldShowRequestPermissionRationale(
                this,
                Manifest.permission.RECORD_AUDIO
            )
            if (canAskAgain) {
                showPermissionRationaleDialog()
            } else {
                showPermissionSettingsDialog()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAddInspectionBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets()

        kovanId = intent.getStringExtra(EXTRA_KOVAN_ID).orEmpty()
        val kovanAdi = intent.getStringExtra(EXTRA_KOVAN_ADI).orEmpty()
        if (kovanId.isBlank()) {
            finish()
            return
        }

        sesliNotManager = SesliNotManager(this)
        binding.tvKovanSubtitle.text = kovanAdi.ifBlank { "Kovan Bakımı" }

        if (savedInstanceState != null) {
            ogulDurumu = savedInstanceState.getBoolean(STATE_OGUL, false)
            beslemeYapildiMi = savedInstanceState.getBoolean(STATE_BESLEME, false)
            ilaclamaYapildiMi = savedInstanceState.getBoolean(STATE_ILACLAMA, false)
            katIslemiYapildiMi = savedInstanceState.getBoolean(STATE_KAT, false)
            varsayilanYuklendi = savedInstanceState.getBoolean(STATE_VARSAYILAN_YUKLENDI, true)
            val savedAudio = savedInstanceState.getString(STATE_SES_YOLU)
            if (!savedAudio.isNullOrBlank() && File(savedAudio).exists()) {
                kaydedilenSesYolu = savedAudio
                binding.btnSesliNot.text = "YENİDEN KAYDET"
                binding.layoutRecordedAudio.visibility = View.VISIBLE
            }
        }

        setupListeners()
        observeData()
        viewModel.kovanBilgisiniYukle(kovanId)
        renderAllStates()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        clearFocusOnOutsideTouch(ev)
        return super.dispatchTouchEvent(ev)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (sesliNotManager.isRecording) {
            stopVoiceRecording()
        }
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_OGUL, ogulDurumu)
        outState.putBoolean(STATE_BESLEME, beslemeYapildiMi)
        outState.putBoolean(STATE_ILACLAMA, ilaclamaYapildiMi)
        outState.putBoolean(STATE_KAT, katIslemiYapildiMi)
        outState.putBoolean(STATE_VARSAYILAN_YUKLENDI, varsayilanYuklendi)
        outState.putString(STATE_SES_YOLU, kaydedilenSesYolu)
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener {
            cleanupUnsavedAudio()
            finish()
        }

        binding.btnOgulVar.setOnClickListener {
            ogulDurumu = true
            renderTogglePair(binding.btnOgulVar, binding.btnOgulYok, true, R.color.toggle_warn, R.color.toggle_ok)
        }
        binding.btnOgulYok.setOnClickListener {
            ogulDurumu = false
            renderTogglePair(binding.btnOgulVar, binding.btnOgulYok, false, R.color.toggle_warn, R.color.toggle_ok)
        }

        binding.btnIslemBesleme.setOnClickListener {
            beslemeYapildiMi = !beslemeYapildiMi
            renderActions()
        }
        binding.btnIslemIlaclama.setOnClickListener {
            ilaclamaYapildiMi = !ilaclamaYapildiMi
            renderActions()
        }
        binding.btnIslemKat.setOnClickListener {
            katIslemiYapildiMi = !katIslemiYapildiMi
            renderActions()
        }

        binding.btnSesliNot.setOnClickListener {
            if (sesliNotManager.isRecording) {
                stopVoiceRecording()
            } else {
                checkPermissionAndRecord()
            }
        }

        binding.btnPlayPreview.setOnClickListener {
            val path = kaydedilenSesYolu ?: return@setOnClickListener
            if (sesliNotManager.isPlaying) {
                sesliNotManager.stopPlayback()
                binding.btnPlayPreview.text = "Kaydı Dinle"
                binding.btnPlayPreview.setIconResource(R.drawable.ic_play)
            } else {
                val started = sesliNotManager.startPlayback(path) {
                    runOnUiThread {
                        binding.btnPlayPreview.text = "Kaydı Dinle"
                        binding.btnPlayPreview.setIconResource(R.drawable.ic_play)
                    }
                }
                if (started) {
                    binding.btnPlayPreview.text = "Durdur"
                    binding.btnPlayPreview.setIconResource(R.drawable.ic_stop)
                } else {
                    Toast.makeText(this, "Ses kaydı oynatılamadı.", Toast.LENGTH_SHORT).show()
                }
            }
        }

        binding.btnDeleteAudio.setOnClickListener {
            sesliNotManager.deleteFile(kaydedilenSesYolu)
            kaydedilenSesYolu = null
            binding.layoutRecordedAudio.visibility = View.GONE
            binding.btnSesliNot.text = "SESLİ NOT KAYDET"
        }

        binding.btnKaydet.setOnClickListener {
            if (sesliNotManager.isRecording) {
                stopVoiceRecording()
            }
            sesliNotManager.stopPlayback()
            binding.btnKaydet.isEnabled = false

            val digerIslem = binding.etDigerIslem.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            val bakimNotu = binding.etBakimNotu.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }

            viewModel.bakimKaydet(
                kovanId = kovanId,
                ogulDurumu = ogulDurumu,
                beslemeYapildiMi = beslemeYapildiMi,
                ilaclamaYapildiMi = ilaclamaYapildiMi,
                katIslemiYapildiMi = katIslemiYapildiMi,
                digerIslem = digerIslem,
                bakimNotu = bakimNotu,
                sesliNotYolu = kaydedilenSesYolu
            )
        }
    }

    private fun observeData() {
        viewModel.kovan.observe(this) { kovan ->
            if (kovan != null && !varsayilanYuklendi) {
                varsayilanYuklendi = true
                binding.tvKovanSubtitle.text = kovan.kovanNoAdi
                ogulDurumu = kovan.sonOgulTarihi != null
                renderAllStates()
            }
        }

        viewModel.kayitBasarili.observe(this) { ok ->
            if (ok) {
                kayitTamamlandi = true
                Toast.makeText(this, "Bakım kaydı cihaz veritabanına eklendi.", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    private fun checkPermissionAndRecord() {
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            startVoiceRecording()
        } else {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun showPermissionRationaleDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Mikrofon İzni Gerekli")
            .setMessage("Arazide eldivenle yazı yazmadan sesli bakım notu kaydedebilmek için mikrofon izni vermeniz gerekir. Ses kayıtları yalnızca cihazınızda saklanır.")
            .setNegativeButton("Vazgeç", null)
            .setPositiveButton("İzin Ver") { _, _ ->
                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
            .show()
    }

    private fun showPermissionSettingsDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Mikrofon İzni Kalıcı Olarak Kapalı")
            .setMessage("Sesli not kaydedebilmek için uygulama ayarlarından Mikrofon iznini açmanız gerekiyor. Mikrofon izni olmadan da bakım kaydınızı normal şekilde kaydedebilirsiniz.")
            .setNegativeButton("Kapat", null)
            .setPositiveButton("Ayarları Aç") { _, _ ->
                val settingsIntent = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", packageName, null)
                )
                startActivity(settingsIntent)
            }
            .show()
    }

    private fun startVoiceRecording() {
        if (kaydedilenSesYolu != null) {
            sesliNotManager.deleteFile(kaydedilenSesYolu)
            kaydedilenSesYolu = null
            binding.layoutRecordedAudio.visibility = View.GONE
        }

        val path = sesliNotManager.startRecording()
        if (path != null) {
            recordingStartTime = System.currentTimeMillis()
            binding.btnSesliNot.backgroundTintList =
                ColorStateList.valueOf(ContextCompat.getColor(this, R.color.toggle_danger))
            binding.btnSesliNot.setIconResource(R.drawable.ic_stop)
            binding.btnSesliNot.text = "KAYIT 00:00 • DURDUR"
            timerHandler.post(timerRunnable)
        } else {
            Toast.makeText(this, "Ses kaydı başlatılamadı.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun stopVoiceRecording() {
        timerHandler.removeCallbacks(timerRunnable)
        val savedPath = sesliNotManager.stopRecording()
        binding.btnSesliNot.backgroundTintList =
            ColorStateList.valueOf(ContextCompat.getColor(this, R.color.voice_btn_bg))
        binding.btnSesliNot.setIconResource(R.drawable.ic_mic)

        if (savedPath != null) {
            kaydedilenSesYolu = savedPath
            binding.btnSesliNot.text = "YENİDEN KAYDET"
            binding.layoutRecordedAudio.visibility = View.VISIBLE
            binding.btnPlayPreview.text = "Kaydı Dinle"
            binding.btnPlayPreview.setIconResource(R.drawable.ic_play)
            Toast.makeText(this, "Sesli not kaydedildi.", Toast.LENGTH_SHORT).show()
        } else {
            binding.btnSesliNot.text = "SESLİ NOT KAYDET"
            binding.layoutRecordedAudio.visibility = View.GONE
            Toast.makeText(this, "Kayıt çok kısa oldu; sesli not için en az 1 saniye konuşun.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun renderAllStates() {
        renderTogglePair(binding.btnOgulVar, binding.btnOgulYok, ogulDurumu, R.color.toggle_warn, R.color.toggle_ok)
        renderActions()
    }

    private fun renderActions() {
        styleChoiceButton(binding.btnIslemBesleme, beslemeYapildiMi, R.color.amber_light, R.color.amber_primary_dark)
        styleChoiceButton(binding.btnIslemIlaclama, ilaclamaYapildiMi, R.color.status_danger_bg, R.color.status_danger)
        styleChoiceButton(binding.btnIslemKat, katIslemiYapildiMi, R.color.status_ok_bg, R.color.status_ok)
    }

    private fun styleChoiceButton(
        button: MaterialButton,
        selected: Boolean,
        selectedBgRes: Int,
        selectedColorRes: Int
    ) {
        val neutralBg = ContextCompat.getColor(this, R.color.neutral_btn_bg)
        val neutralStroke = ContextCompat.getColor(this, R.color.neutral_btn_stroke)
        val dark = ContextCompat.getColor(this, R.color.text_dark)

        if (selected) {
            val bg = ContextCompat.getColor(this, selectedBgRes)
            val fg = ContextCompat.getColor(this, selectedColorRes)
            button.backgroundTintList = ColorStateList.valueOf(bg)
            button.setTextColor(fg)
            button.strokeColor = ColorStateList.valueOf(fg)
        } else {
            button.backgroundTintList = ColorStateList.valueOf(neutralBg)
            button.setTextColor(dark)
            button.strokeColor = ColorStateList.valueOf(neutralStroke)
        }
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

    private fun cleanupUnsavedAudio() {
        timerHandler.removeCallbacks(timerRunnable)
        sesliNotManager.stopPlayback()
        if (!kayitTamamlandi) {
            if (sesliNotManager.isRecording) {
                sesliNotManager.cancelRecording()
            }
            if (kaydedilenSesYolu != null) {
                sesliNotManager.deleteFile(kaydedilenSesYolu)
                kaydedilenSesYolu = null
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        timerHandler.removeCallbacks(timerRunnable)
        if (isFinishing) {
            cleanupUnsavedAudio()
        } else {
            sesliNotManager.stopPlayback()
        }
    }

    companion object {
        const val EXTRA_KOVAN_ID = "extra_kovan_id"
        const val EXTRA_KOVAN_ADI = "extra_kovan_adi"
        private const val STATE_OGUL = "state_ogul"
        private const val STATE_BESLEME = "state_besleme"
        private const val STATE_ILACLAMA = "state_ilaclama"
        private const val STATE_KAT = "state_kat"
        private const val STATE_VARSAYILAN_YUKLENDI = "state_varsayilan_yuklendi"
        private const val STATE_SES_YOLU = "state_ses_yolu"
    }
}
