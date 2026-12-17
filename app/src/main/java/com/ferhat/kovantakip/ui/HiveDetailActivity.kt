package com.ferhat.kovantakip.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.ferhat.kovantakip.R
import com.ferhat.kovantakip.data.local.SesliNotManager
import com.ferhat.kovantakip.databinding.ActivityHiveDetailBinding
import com.ferhat.kovantakip.model.KovanEntity
import com.ferhat.kovantakip.notification.BakimHatirlatmaScheduler
import com.ferhat.kovantakip.viewmodel.KovanViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.util.Locale

class HiveDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHiveDetailBinding
    private val viewModel: KovanViewModel by viewModels()
    private lateinit var sesliNotManager: SesliNotManager

    private var kovanId: String = ""
    private var mevcutKovan: KovanEntity? = null
    private var pendingTestReminder: Boolean = false

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && pendingTestReminder) {
            pendingTestReminder = false
            mevcutKovan?.let { triggerTestNotification(it) }
        } else if (!granted) {
            pendingTestReminder = false
            Toast.makeText(
                this,
                "Bildirim izni verilmedi. Hatırlatma bildirimi için uygulama bildirim iznini açın.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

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

        sesliNotManager = SesliNotManager(this)
        setupListeners()
        observeKovan()
    }

    override fun onStop() {
        super.onStop()
        if (::sesliNotManager.isInitialized) {
            sesliNotManager.stopPlayback()
            renderAudioButtonState()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::sesliNotManager.isInitialized) {
            sesliNotManager.release()
        }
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

        binding.btnHaritadaGor.setOnClickListener {
            val kovan = mevcutKovan ?: return@setOnClickListener
            if (kovan.konumVarMi()) {
                startActivity(
                    Intent(this, ApiaryMapActivity::class.java).apply {
                        putExtra(ApiaryMapActivity.EXTRA_FOCUS_KOVAN_ID, kovan.kovanId)
                    }
                )
            } else {
                startActivity(
                    Intent(this, AddHiveActivity::class.java).apply {
                        putExtra(AddHiveActivity.EXTRA_EDIT_KOVAN_ID, kovan.kovanId)
                    }
                )
            }
        }

        binding.btnYolTarifi.setOnClickListener {
            val kovan = mevcutKovan ?: return@setOnClickListener
            val lat = kovan.enlem ?: return@setOnClickListener
            val lng = kovan.boylam ?: return@setOnClickListener
            val label = Uri.encode(kovan.kovanNoAdi)
            val uri = Uri.parse(String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(%s)", lat, lng, lat, lng, label))
            try {
                startActivity(Intent(Intent.ACTION_VIEW, uri))
            } catch (_: Exception) {
                Toast.makeText(this, "Cihazda navigasyon uygulaması bulunamadı.", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnHatirlatmaAyarla.setOnClickListener {
            val kovan = mevcutKovan ?: return@setOnClickListener
            showReminderDialog(kovan)
        }

        binding.btnHatirlatmaTest.setOnClickListener {
            val kovan = mevcutKovan ?: return@setOnClickListener
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                pendingTestReminder = true
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                triggerTestNotification(kovan)
            }
        }

        binding.btnSonSesliNot.setOnClickListener {
            val path = mevcutKovan?.sonSesliNotYolu ?: return@setOnClickListener
            if (sesliNotManager.isPlaying && sesliNotManager.currentlyPlayingPath == path) {
                sesliNotManager.stopPlayback()
                renderAudioButtonState()
            } else {
                val ok = sesliNotManager.startPlayback(path) {
                    runOnUiThread { renderAudioButtonState() }
                }
                if (ok) {
                    renderAudioButtonState()
                } else {
                    Toast.makeText(this, "Ses dosyası oynatılamadı.", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val openNoteEdit = View.OnClickListener {
            val kovan = mevcutKovan ?: return@OnClickListener
            showEditNoteDialog(kovan)
        }
        binding.layoutSonYaziliNot.setOnClickListener(openNoteEdit)
        binding.btnSonYaziliNotDuzenle.setOnClickListener(openNoteEdit)

        binding.btnSonYaziliNotSil.setOnClickListener {
            val kovan = mevcutKovan ?: return@setOnClickListener
            MaterialAlertDialogBuilder(this)
                .setTitle("Yazılı Notu Sil")
                .setMessage("Bu kovanın son yazılı notu kaldırılsın mı? (Geçmiş kayıtlarda korunur.)")
                .setNegativeButton("İptal", null)
                .setPositiveButton("Sil") { _, _ ->
                    viewModel.kovanYaziliNotSil(kovan.kovanId) {
                        Toast.makeText(this, "Yazılı not kaldırıldı.", Toast.LENGTH_SHORT).show()
                    }
                }
                .show()
        }

        binding.btnSonSesliNotSil.setOnClickListener {
            val kovan = mevcutKovan ?: return@setOnClickListener
            val path = kovan.sonSesliNotYolu ?: return@setOnClickListener
            MaterialAlertDialogBuilder(this)
                .setTitle("Sesli Notu Sil")
                .setMessage("Bu sesli not silinsin mi? (Bakım kaydı korunur.)")
                .setNegativeButton("İptal", null)
                .setPositiveButton("Sil") { _, _ ->
                    if (sesliNotManager.currentlyPlayingPath == path) {
                        sesliNotManager.stopPlayback()
                    }
                    viewModel.kovanSesliNotSil(kovan.kovanId, path) {
                        Toast.makeText(this, "Sesli not silindi.", Toast.LENGTH_SHORT).show()
                    }
                }
                .show()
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

        // Kraliçe Arı
        if (kovan.anaAriVarMi) {
            binding.tvAnaAriDeger.text = "VAR"
            binding.tvAnaAriDeger.setBackgroundResource(R.drawable.bg_badge_ok)
            binding.tvAnaAriDeger.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
        } else {
            binding.tvAnaAriDeger.text = "YOK"
            binding.tvAnaAriDeger.setBackgroundResource(R.drawable.bg_badge_danger)
            binding.tvAnaAriDeger.setTextColor(ContextCompat.getColor(this, R.color.status_danger))
        }

        // Hastalık + Hastalık Türü
        if (kovan.hastalikVarMi) {
            val tur = kovan.hastalikTuru?.trim()
            binding.tvHastalikDeger.text = if (!tur.isNullOrBlank()) "VAR • $tur" else "VAR (UYARI)"
            binding.tvHastalikDeger.setBackgroundResource(R.drawable.bg_badge_danger)
            binding.tvHastalikDeger.setTextColor(ContextCompat.getColor(this, R.color.status_danger))
        } else {
            binding.tvHastalikDeger.text = "YOK"
            binding.tvHastalikDeger.setBackgroundResource(R.drawable.bg_badge_ok)
            binding.tvHastalikDeger.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
        }

        // Koloni Gücü & Bal/Polen Stoğu
        binding.tvKoloniGucuDeger.text = kovan.koloniGucu
        binding.tvBalPolenDeger.text = kovan.balPolenDurumu

        // Tarihler
        binding.tvSonOgulDeger.text = DateFormatUtil.formatDate(kovan.sonOgulTarihi)
        val sonBakimStr = DateFormatUtil.formatDate(kovan.sonBakimTarihi)
        val gunOnce = DateFormatUtil.daysAgoText(kovan.sonBakimTarihi)
        binding.tvSonBakimDeger.text = "$sonBakimStr ($gunOnce)"

        // Son yapılan işlemler
        val sonIslem = kovan.sonYapilanIslemler?.trim()
        if (!sonIslem.isNullOrBlank()) {
            binding.dividerSonIslem.visibility = View.VISIBLE
            binding.layoutSonIslem.visibility = View.VISIBLE
            binding.tvSonIslemDeger.text = sonIslem
        } else {
            binding.dividerSonIslem.visibility = View.GONE
            binding.layoutSonIslem.visibility = View.GONE
        }

        // Son yazılı not
        val yaziliNot = kovan.sonBakimNotu?.trim()
        if (!yaziliNot.isNullOrBlank()) {
            binding.layoutSonYaziliNot.visibility = View.VISIBLE
            binding.tvSonYaziliNot.text = "Not: $yaziliNot"
        } else {
            binding.layoutSonYaziliNot.visibility = View.GONE
        }

        // Son sesli not
        val sesYolu = kovan.sonSesliNotYolu
        if (!sesYolu.isNullOrBlank() && File(sesYolu).exists()) {
            binding.layoutSonSesliNot.visibility = View.VISIBLE
            renderAudioButtonState()
        } else {
            binding.layoutSonSesliNot.visibility = View.GONE
        }

        // GPS Konumu
        if (kovan.konumVarMi()) {
            val lat = kovan.enlem!!
            val lng = kovan.boylam!!
            binding.tvKonumDeger.text = LocationHelper.formatCoordinates(lat, lng)
            binding.tvKonumDeger.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
            binding.btnHaritadaGor.text = "Haritada Gör"
            binding.btnYolTarifi.visibility = View.VISIBLE
        } else {
            binding.tvKonumDeger.text = "Konum eklenmedi"
            binding.tvKonumDeger.setTextColor(ContextCompat.getColor(this, R.color.text_muted))
            binding.btnHaritadaGor.text = "Konum Ekle"
            binding.btnYolTarifi.visibility = View.GONE
        }

        // Bakım Hatırlatması
        if (kovan.hatirlatmaPeriyotGun > 0) {
            val sonrakiMetin = kovan.sonrakiHatirlatmaTarihi?.let { DateFormatUtil.formatDate(it) } ?: "Planlandı"
            binding.tvHatirlatmaDeger.text = "Her ${kovan.hatirlatmaPeriyotGun} günde bir • Sonraki: $sonrakiMetin"
            binding.tvHatirlatmaDeger.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
        } else {
            binding.tvHatirlatmaDeger.text = "Kapalı"
            binding.tvHatirlatmaDeger.setTextColor(ContextCompat.getColor(this, R.color.text_muted))
        }

        // Uyarı şeridi
        val bakimGun = viewModel.bakimAraligiGun
        val uyarilar = mutableListOf<String>()
        if (kovan.hastalikVarMi) {
            val tur = kovan.hastalikTuru?.trim()
            uyarilar.add(if (!tur.isNullOrBlank()) "Hastalık: $tur" else "Hastalık tespit edildi")
        }
        if (!kovan.anaAriVarMi) uyarilar.add("Kraliçe arı yok")
        if (kovan.bakimGeciktiMi(bakimGun)) uyarilar.add("Bakım gecikti ($bakimGun+ gün)")

        if (uyarilar.isNotEmpty()) {
            binding.tvAlertBanner.text = "Uyarı: ${uyarilar.joinToString(" • ")}"
            binding.tvAlertBanner.visibility = View.VISIBLE
        } else {
            binding.tvAlertBanner.visibility = View.GONE
        }
    }

    private fun showEditNoteDialog(kovan: KovanEntity) {
        val input = EditText(this).apply {
            hint = "Yazılı bakım notunuz"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 2
            maxLines = 4
            imeHintLocales = LocaleList.forLanguageTags("tr-TR")
            setText(kovan.sonBakimNotu.orEmpty())
            setSelection(text.length)
        }
        val container = FrameLayout(this).apply {
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("${kovan.kovanNoAdi} • Yazılı Notu Düzenle")
            .setView(container)
            .setNegativeButton("İptal", null)
            .setPositiveButton("Kaydet") { _, _ ->
                val yeniNot = input.text?.toString().orEmpty()
                viewModel.kovanYaziliNotGuncelle(kovan.kovanId, yeniNot) {
                    val mesaj = if (yeniNot.trim().isEmpty()) "Yazılı not temizlendi." else "Yazılı not güncellendi."
                    Toast.makeText(this, mesaj, Toast.LENGTH_SHORT).show()
                }
            }
            .show()
    }

    private fun showReminderDialog(kovan: KovanEntity) {
        val secenekler = arrayOf(
            "Kapalı",
            "Her 3 günde bir",
            "Her 7 günde bir (Haftalık)",
            "Her 10 günde bir",
            "Her 14 günde bir",
            "Özel gün sayısı gir..."
        )
        val gunDegerleri = intArrayOf(0, 3, 7, 10, 14, -1)
        val seciliIndex = when (kovan.hatirlatmaPeriyotGun) {
            0 -> 0
            3 -> 1
            7 -> 2
            10 -> 3
            14 -> 4
            else -> 5
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("${kovan.kovanNoAdi} • Bakım Hatırlatması")
            .setSingleChoiceItems(secenekler, seciliIndex) { dialog, which ->
                dialog.dismiss()
                val gun = gunDegerleri[which]
                if (gun == -1) {
                    showCustomReminderInputDialog(kovan)
                } else {
                    applyReminderChange(kovan, gun)
                }
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun showCustomReminderInputDialog(kovan: KovanEntity) {
        val input = EditText(this).apply {
            hint = "Gün sayısı (1-90)"
            inputType = InputType.TYPE_CLASS_NUMBER
            if (kovan.hatirlatmaPeriyotGun > 0) {
                setText(kovan.hatirlatmaPeriyotGun.toString())
                setSelection(text.length)
            }
        }
        val container = FrameLayout(this).apply {
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Özel Periyot (Gün)")
            .setView(container)
            .setNegativeButton("İptal", null)
            .setPositiveButton("Kaydet") { _, _ ->
                val gun = input.text?.toString()?.trim()?.toIntOrNull()
                if (gun != null && gun in 1..90) {
                    applyReminderChange(kovan, gun)
                } else {
                    Toast.makeText(this, "Lütfen 1 ile 90 arasında bir gün sayısı girin.", Toast.LENGTH_SHORT).show()
                }
            }
            .show()
    }

    private fun applyReminderChange(kovan: KovanEntity, periyotGun: Int) {
        if (periyotGun > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingTestReminder = false
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        viewModel.kovanHatirlatmaGuncelle(kovan.kovanId, periyotGun) {
            val mesaj = if (periyotGun > 0) {
                "İnternetsiz hatırlatma kuruldu: Her $periyotGun günde bir."
            } else {
                "Bakım hatırlatması kapatıldı."
            }
            Toast.makeText(this, mesaj, Toast.LENGTH_SHORT).show()
        }
    }

    private fun triggerTestNotification(kovan: KovanEntity) {
        BakimHatirlatmaScheduler.planlaTestBildirimi(this, kovan, gecikmeSaniye = 10)
        Toast.makeText(
            this,
            "10 saniye içinde \"${kovan.kovanNoAdi} kontrol zamanı\" bildirimi gelecek (internetsiz).",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun renderAudioButtonState() {
        val path = mevcutKovan?.sonSesliNotYolu
        val playingThis = path != null && sesliNotManager.isPlaying && sesliNotManager.currentlyPlayingPath == path
        binding.btnSonSesliNot.text = if (playingThis) "Sesli Notu Durdur" else "Son Sesli Notu Dinle"
        binding.btnSonSesliNot.setIconResource(if (playingThis) R.drawable.ic_stop else R.drawable.ic_play)
    }

    companion object {
        const val EXTRA_KOVAN_ID = "extra_kovan_id"
    }
}
