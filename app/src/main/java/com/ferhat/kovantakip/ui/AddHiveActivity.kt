package com.ferhat.kovantakip.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.ferhat.kovantakip.R
import com.ferhat.kovantakip.data.local.EncryptedCoord
import com.ferhat.kovantakip.databinding.ActivityAddHiveBinding
import com.ferhat.kovantakip.model.KovanEntity
import com.ferhat.kovantakip.viewmodel.KovanViewModel
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class AddHiveActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAddHiveBinding
    private val viewModel: KovanViewModel by viewModels()

    private var editKovanId: String? = null
    private var duzenlenenKovan: KovanEntity? = null

    private var cerceveSayisi = 8
    private var maksCerceve = 10
    private var kraliceAriVarMi = true
    private var hastalikVarMi = false
    private var koloniGucu = "Orta"
    private var balPolenDurumu = "Normal"
    private var enlem: Double? = null
    private var boylam: Double? = null
    private var hatirlatmaPeriyotGun: Int = 0
    private var formDurumuYuklendi = false

    private val mapPickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val data = result.data ?: return@registerForActivityResult
            val lat = data.getDoubleExtra(ApiaryMapActivity.RESULT_LAT, Double.NaN)
            val lng = data.getDoubleExtra(ApiaryMapActivity.RESULT_LNG, Double.NaN)
            if (!lat.isNaN() && !lng.isNaN()) {
                enlem = lat
                boylam = lng
                renderLocationState()
                Toast.makeText(this, "Kovan konumu seçildi.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            fetchGpsNow()
        } else {
            val permanentlyDenied = !ActivityCompat.shouldShowRequestPermissionRationale(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
            val dialog = MaterialAlertDialogBuilder(this)
                .setTitle("GPS İzni Olmadan da Pinleyebilirsiniz")
                .setMessage("Konum izni vermeden veya GPS kapalıyken haritada kovanın yerini dokunarak elle seçebilirsiniz.")
                .setNegativeButton("İptal", null)
                .setPositiveButton("Haritadan Elle Pinle") { _, _ ->
                    val intent = Intent(this, ApiaryMapActivity::class.java).apply {
                        putExtra(ApiaryMapActivity.EXTRA_PICK_MODE, true)
                        enlem?.let { putExtra(ApiaryMapActivity.EXTRA_INIT_LAT, it) }
                        boylam?.let { putExtra(ApiaryMapActivity.EXTRA_INIT_LNG, it) }
                    }
                    mapPickerLauncher.launch(intent)
                }
            if (permanentlyDenied) {
                dialog.setNeutralButton("Ayarlara Git") { _, _ ->
                    startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", packageName, null)
                        }
                    )
                }
            }
            dialog.show()
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            Toast.makeText(
                this,
                "Bildirim izni verilmedi. Hatırlatma kaydedildi ancak bildirim görünmesi için izni açmanız gerekir.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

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
            koloniGucu = savedInstanceState.getString(STATE_KOLONI_GUCU, "Orta")
            balPolenDurumu = savedInstanceState.getString(STATE_BAL_POLEN, "Normal")
            if (savedInstanceState.getBoolean(STATE_HAS_LOCATION, false)) {
                enlem = savedInstanceState.getDouble(STATE_ENLEM)
                boylam = savedInstanceState.getDouble(STATE_BOYLAM)
            }
            hatirlatmaPeriyotGun = savedInstanceState.getInt(STATE_HATIRLATMA_GUN, 0)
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
        outState.putString(STATE_KOLONI_GUCU, koloniGucu)
        outState.putString(STATE_BAL_POLEN, balPolenDurumu)
        val hasLoc = enlem != null && boylam != null
        outState.putBoolean(STATE_HAS_LOCATION, hasLoc)
        if (hasLoc) {
            outState.putDouble(STATE_ENLEM, enlem!!)
            outState.putDouble(STATE_BOYLAM, boylam!!)
        }
        outState.putInt(STATE_HATIRLATMA_GUN, hatirlatmaPeriyotGun)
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
            } else {
                maksCerceve = ((maksCerceve / 10) + 1) * 10
                cerceveSayisi++
            }
            renderCounters()
        }

        binding.btnMaksAzalt.setOnClickListener {
            if (maksCerceve > 10) {
                maksCerceve = ((maksCerceve - 1) / 10) * 10
                if (maksCerceve < 10) maksCerceve = 10
                if (cerceveSayisi > maksCerceve) cerceveSayisi = maksCerceve
                renderCounters()
            }
        }

        binding.btnMaksArtir.setOnClickListener {
            maksCerceve = ((maksCerceve / 10) + 1) * 10
            renderCounters()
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
            renderHastalikTuruSection()
        }
        binding.btnHastalikYok.setOnClickListener {
            hastalikVarMi = false
            renderTogglePair(binding.btnHastalikVar, binding.btnHastalikYok, false, R.color.toggle_danger, R.color.toggle_ok)
            renderHastalikTuruSection()
        }

        binding.chipVarroa.setOnClickListener { appendHastalikTuru("Varroa") }
        binding.chipNosema.setOnClickListener { appendHastalikTuru("Nosema") }
        binding.chipKirec.setOnClickListener { appendHastalikTuru("Kireç Hastalığı") }
        binding.chipYavruCuruklugu.setOnClickListener { appendHastalikTuru("Yavru Çürüklüğü") }

        // Koloni Gücü
        binding.btnGucZayif.setOnClickListener { koloniGucu = "Zayıf"; renderColonyAndStock() }
        binding.btnGucOrta.setOnClickListener { koloniGucu = "Orta"; renderColonyAndStock() }
        binding.btnGucGuclu.setOnClickListener { koloniGucu = "Güçlü"; renderColonyAndStock() }

        // Bal & Polen Stoğu
        binding.btnStokAz.setOnClickListener { balPolenDurumu = "Az"; renderColonyAndStock() }
        binding.btnStokNormal.setOnClickListener { balPolenDurumu = "Normal"; renderColonyAndStock() }
        binding.btnStokBol.setOnClickListener { balPolenDurumu = "Bol"; renderColonyAndStock() }

        // GPS Konumu
        binding.btnGpsAl.setOnClickListener {
            if (LocationHelper.hasLocationPermission(this)) {
                fetchGpsNow()
            } else {
                locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            }
        }

        binding.btnHaritadanSec.setOnClickListener {
            val intent = Intent(this, ApiaryMapActivity::class.java).apply {
                putExtra(ApiaryMapActivity.EXTRA_PICK_MODE, true)
                enlem?.let { putExtra(ApiaryMapActivity.EXTRA_INIT_LAT, it) }
                boylam?.let { putExtra(ApiaryMapActivity.EXTRA_INIT_LNG, it) }
            }
            mapPickerLauncher.launch(intent)
        }

        binding.btnKonumTemizle.setOnClickListener {
            enlem = null
            boylam = null
            renderLocationState()
        }

        // Bakım Hatırlatma Periyodu
        binding.btnHatirlatmaKapali.setOnClickListener { selectReminderPeriod(0) }
        binding.btnHatirlatma3.setOnClickListener { selectReminderPeriod(3) }
        binding.btnHatirlatma7.setOnClickListener { selectReminderPeriod(7) }
        binding.btnHatirlatma14.setOnClickListener { selectReminderPeriod(14) }
        binding.btnHatirlatmaOzel.setOnClickListener { showCustomReminderDialog() }

        binding.btnOlustur.setOnClickListener {
            val kovanAdi = binding.etKovanAdi.text?.toString()?.trim().orEmpty()
            if (kovanAdi.isEmpty()) {
                binding.tilKovanAdi.error = "Lütfen kovan numarası veya adı girin"
                return@setOnClickListener
            }
            binding.tilKovanAdi.error = null
            binding.btnOlustur.isEnabled = false

            val hastalikTuru = if (hastalikVarMi) {
                binding.etHastalikTuru.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            } else {
                null
            }

            val mevcut = duzenlenenKovan
            if (mevcut != null) {
                viewModel.kovanGuncelle(
                    mevcut.copy(
                        kovanNoAdi = kovanAdi,
                        cerceveSayisi = cerceveSayisi,
                        maksCerceve = maksCerceve,
                        anaAriVarMi = kraliceAriVarMi,
                        hastalikVarMi = hastalikVarMi,
                        hastalikTuru = hastalikTuru,
                        koloniGucu = koloniGucu,
                        balPolenDurumu = balPolenDurumu,
                        enlemSifreli = EncryptedCoord.of(enlem),
                        boylamSifreli = EncryptedCoord.of(boylam),
                        hatirlatmaPeriyotGun = hatirlatmaPeriyotGun
                    )
                )
            } else {
                viewModel.kovanOlustur(
                    kovanNoAdi = kovanAdi,
                    cerceveSayisi = cerceveSayisi,
                    maksCerceve = maksCerceve,
                    anaAriVarMi = kraliceAriVarMi,
                    hastalikVarMi = hastalikVarMi,
                    hastalikTuru = hastalikTuru,
                    koloniGucu = koloniGucu,
                    balPolenDurumu = balPolenDurumu,
                    enlem = enlem,
                    boylam = boylam,
                    hatirlatmaPeriyotGun = hatirlatmaPeriyotGun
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
                    binding.etHastalikTuru.setText(kovan.hastalikTuru.orEmpty())
                    koloniGucu = kovan.koloniGucu
                    balPolenDurumu = kovan.balPolenDurumu
                    enlem = kovan.enlem
                    boylam = kovan.boylam
                    hatirlatmaPeriyotGun = kovan.hatirlatmaPeriyotGun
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
        binding.btnMaksAzalt.isEnabled = maksCerceve > 10
        binding.btnMaksAzalt.alpha = if (maksCerceve > 10) 1.0f else 0.45f
    }

    private fun renderAllToggles() {
        renderTogglePair(binding.btnAnaAriVar, binding.btnAnaAriYok, kraliceAriVarMi, R.color.toggle_ok, R.color.toggle_danger)
        renderTogglePair(binding.btnHastalikVar, binding.btnHastalikYok, hastalikVarMi, R.color.toggle_danger, R.color.toggle_ok)
        renderHastalikTuruSection()
        renderColonyAndStock()
        renderLocationState()
        renderReminderState()
    }

    private fun fetchGpsNow() {
        binding.btnGpsAl.isEnabled = false
        binding.btnGpsAl.text = "Alınıyor..."
        LocationHelper.fetchCurrentLocation(this) { loc ->
            if (isFinishing || isDestroyed) return@fetchCurrentLocation
            binding.btnGpsAl.isEnabled = true
            binding.btnGpsAl.text = "GPS ile Al"
            if (loc != null) {
                enlem = loc.latitude
                boylam = loc.longitude
                renderLocationState()
                Toast.makeText(this, "GPS konumu alındı.", Toast.LENGTH_SHORT).show()
            } else {
                MaterialAlertDialogBuilder(this)
                    .setTitle("GPS Sinyali Alınamadı")
                    .setMessage("Konum servisi kapalı veya uydu sinyali zayıf. Kovanınızı haritaya dokunarak elle pinlemek ister misiniz?")
                    .setNegativeButton("Kapat", null)
                    .setPositiveButton("Haritadan Elle Pinle") { _, _ ->
                        val intent = Intent(this, ApiaryMapActivity::class.java).apply {
                            putExtra(ApiaryMapActivity.EXTRA_PICK_MODE, true)
                            enlem?.let { putExtra(ApiaryMapActivity.EXTRA_INIT_LAT, it) }
                            boylam?.let { putExtra(ApiaryMapActivity.EXTRA_INIT_LNG, it) }
                        }
                        mapPickerLauncher.launch(intent)
                    }
                    .show()
            }
        }
    }

    private fun renderLocationState() {
        val lat = enlem
        val lng = boylam
        if (lat != null && lng != null) {
            binding.tvKonumDurum.text = "Kayıtlı GPS: ${LocationHelper.formatCoordinates(lat, lng)}"
            binding.tvKonumDurum.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
            binding.btnKonumTemizle.visibility = View.VISIBLE
        } else {
            binding.tvKonumDurum.text = "Konum eklenmedi (isteğe bağlı, internetsiz GPS ile alınabilir)"
            binding.tvKonumDurum.setTextColor(ContextCompat.getColor(this, R.color.text_muted))
            binding.btnKonumTemizle.visibility = View.GONE
        }
    }

    private fun selectReminderPeriod(gun: Int) {
        hatirlatmaPeriyotGun = gun.coerceAtLeast(0)
        renderReminderState()
        if (hatirlatmaPeriyotGun > 0) {
            requestNotificationPermissionIfNeeded()
        }
    }

    private fun showCustomReminderDialog() {
        val input = EditText(this).apply {
            hint = "Gün sayısı (örn: 10)"
            inputType = InputType.TYPE_CLASS_NUMBER
            if (hatirlatmaPeriyotGun > 0) {
                setText(hatirlatmaPeriyotGun.toString())
                setSelection(text.length)
            }
        }
        val container = FrameLayout(this).apply {
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Özel Hatırlatma Periyodu")
            .setMessage("Kaç günde bir bakım hatırlatma bildirimi gelsin? (1–90 gün)")
            .setView(container)
            .setNegativeButton("İptal", null)
            .setPositiveButton("Ayarla") { _, _ ->
                val gun = input.text?.toString()?.trim()?.toIntOrNull()
                if (gun != null && gun in 1..90) {
                    selectReminderPeriod(gun)
                } else {
                    Toast.makeText(this, "Lütfen 1 ile 90 arasında bir gün sayısı girin.", Toast.LENGTH_SHORT).show()
                }
            }
            .show()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun renderReminderState() {
        val isCustom = hatirlatmaPeriyotGun > 0 && hatirlatmaPeriyotGun !in listOf(3, 7, 14)
        styleChoiceButton(binding.btnHatirlatmaKapali, hatirlatmaPeriyotGun == 0, R.color.neutral_btn_bg, R.color.text_dark)
        styleChoiceButton(binding.btnHatirlatma3, hatirlatmaPeriyotGun == 3, R.color.amber_light, R.color.amber_primary_dark)
        styleChoiceButton(binding.btnHatirlatma7, hatirlatmaPeriyotGun == 7, R.color.amber_light, R.color.amber_primary_dark)
        styleChoiceButton(binding.btnHatirlatma14, hatirlatmaPeriyotGun == 14, R.color.amber_light, R.color.amber_primary_dark)
        styleChoiceButton(binding.btnHatirlatmaOzel, isCustom, R.color.amber_light, R.color.amber_primary_dark)
        binding.btnHatirlatmaOzel.text = if (isCustom) "${hatirlatmaPeriyotGun}g" else "Özel"

        if (hatirlatmaPeriyotGun > 0) {
            binding.tvHatirlatmaOzet.text = "Aktif • Her $hatirlatmaPeriyotGun günde bir internetsiz bildirim gönderilir"
            binding.tvHatirlatmaOzet.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
        } else {
            binding.tvHatirlatmaOzet.text = "Kapalı • İnternetsiz (AlarmManager) periyodik hatırlatma seçin"
            binding.tvHatirlatmaOzet.setTextColor(ContextCompat.getColor(this, R.color.text_muted))
        }
    }

    private fun renderColonyAndStock() {
        styleChoiceButton(binding.btnGucZayif, koloniGucu == "Zayıf", R.color.status_danger_bg, R.color.status_danger)
        styleChoiceButton(binding.btnGucOrta, koloniGucu == "Orta", R.color.amber_light, R.color.amber_primary_dark)
        styleChoiceButton(binding.btnGucGuclu, koloniGucu == "Güçlü", R.color.status_ok_bg, R.color.status_ok)

        styleChoiceButton(binding.btnStokAz, balPolenDurumu == "Az", R.color.status_danger_bg, R.color.status_danger)
        styleChoiceButton(binding.btnStokNormal, balPolenDurumu == "Normal", R.color.amber_light, R.color.amber_primary_dark)
        styleChoiceButton(binding.btnStokBol, balPolenDurumu == "Bol", R.color.status_ok_bg, R.color.status_ok)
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

    private fun renderHastalikTuruSection() {
        binding.layoutHastalikTuru.visibility = if (hastalikVarMi) View.VISIBLE else View.GONE
    }

    private fun appendHastalikTuru(secim: String) {
        val mevcut = binding.etHastalikTuru.text?.toString()?.trim().orEmpty()
        val yeni = when {
            mevcut.isBlank() -> secim
            mevcut.contains(secim, ignoreCase = true) -> mevcut
            else -> "$mevcut, $secim"
        }
        binding.etHastalikTuru.setText(yeni)
        binding.etHastalikTuru.setSelection(yeni.length)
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
        private const val STATE_KOLONI_GUCU = "state_koloni_gucu"
        private const val STATE_BAL_POLEN = "state_bal_polen"
        private const val STATE_HAS_LOCATION = "state_has_location"
        private const val STATE_ENLEM = "state_enlem"
        private const val STATE_BOYLAM = "state_boylam"
        private const val STATE_HATIRLATMA_GUN = "state_hatirlatma_gun"
        private const val STATE_FORM_YUKLENDI = "state_form_yuklendi"
    }
}
