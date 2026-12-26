package com.ferhat.kovantakip.ui

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.ferhat.kovantakip.R
import com.ferhat.kovantakip.databinding.ActivityApiaryMapBinding
import com.ferhat.kovantakip.model.KovanEntity
import com.ferhat.kovantakip.viewmodel.KovanViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import java.util.Locale

class ApiaryMapActivity : AppCompatActivity() {

    private lateinit var binding: ActivityApiaryMapBinding
    private val viewModel: KovanViewModel by viewModels()

    private var pickMode: Boolean = false
    private var focusKovanId: String? = null
    private var tumKovanlar: List<KovanEntity> = emptyList()
    private var manualPinKovan: KovanEntity? = null
    private var selectedKovan: KovanEntity? = null
    private var pickedPoint: GeoPoint? = null
    private var pickerMarker: Marker? = null
    private var initialCentered: Boolean = false

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            centerOnCurrentGps()
        } else {
            val permanentlyDenied = !ActivityCompat.shouldShowRequestPermissionRationale(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
            handleGpsUnavailable(
                reason = "Konum izni verilmedi. GPS olmadan da haritada istediğiniz noktaya dokunarak kovanlarınızı elle pinleyebilirsiniz.",
                showAppSettings = permanentlyDenied
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityApiaryMapBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets()

        pickMode = intent.getBooleanExtra(EXTRA_PICK_MODE, false)
        focusKovanId = intent.getStringExtra(EXTRA_FOCUS_KOVAN_ID)

        setupMap()
        setupUiMode()
        setupListeners()

        if (!pickMode) {
            observeHives()
        } else {
            val initLat = intent.getDoubleExtra(EXTRA_INIT_LAT, Double.NaN)
            val initLng = intent.getDoubleExtra(EXTRA_INIT_LNG, Double.NaN)
            if (!initLat.isNaN() && !initLng.isNaN()) {
                val point = GeoPoint(initLat, initLng)
                setPickedLocation(point, animate = true)
            } else if (LocationHelper.hasLocationPermission(this)) {
                centerOnCurrentGps()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        binding.mapView.onResume()
    }

    override fun onPause() {
        super.onPause()
        binding.mapView.onPause()
    }

    private fun setupMap() {
        binding.mapView.setTileSource(TileSourceFactory.MAPNIK)
        binding.mapView.setMultiTouchControls(true)
        binding.mapView.controller.setZoom(6.2)
        // Türkiye varsayılan merkez koordinatı (Ankara)
        binding.mapView.controller.setCenter(GeoPoint(39.9334, 32.8597))
    }

    private fun setupUiMode() {
        val eventsOverlay = MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                if (pickMode || manualPinKovan != null) {
                    if (p != null) {
                        setPickedLocation(p, animate = false)
                    }
                    return true
                }
                binding.cardSelectedHive.visibility = View.GONE
                selectedKovan = null
                return false
            }

            override fun longPressHelper(p: GeoPoint?): Boolean {
                if ((pickMode || manualPinKovan != null) && p != null) {
                    setPickedLocation(p, animate = false)
                    return true
                }
                return false
            }
        })
        binding.mapView.overlays.add(0, eventsOverlay)

        if (pickMode) {
            binding.tvMapTitle.text = "KOVAN KONUMU SEÇ"
            binding.tvMapSubtitle.text = "Haritada dokunun (GPS gerekmez) veya sağ üstten GPS alın"
            binding.btnManualPinTop.visibility = View.GONE
            binding.cardLegend.visibility = View.GONE
            binding.cardSelectedHive.visibility = View.GONE
            binding.cardEmptyMap.visibility = View.GONE
            binding.cardPickerPanel.visibility = View.VISIBLE
            binding.btnCancelManualPin.visibility = View.GONE
            binding.tvPickerTitle.text = "Seçilen Kovan Konumu"
            binding.btnConfirmLocation.text = "BU KONUMU SEÇ"
        } else {
            binding.tvMapTitle.text = "ARILIK HARİTASI"
            binding.btnManualPinTop.visibility = View.VISIBLE
            binding.cardLegend.visibility = View.VISIBLE
            binding.cardPickerPanel.visibility = View.GONE
        }
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener {
            if (manualPinKovan != null) {
                exitManualPinMode()
            } else {
                finish()
            }
        }

        binding.btnManualPinTop.setOnClickListener {
            showSelectHiveToManualPinDialog()
        }

        binding.btnEmptyManualPin.setOnClickListener {
            showSelectHiveToManualPinDialog()
        }

        binding.btnCancelManualPin.setOnClickListener {
            exitManualPinMode()
        }

        binding.fabMyLocation.setOnClickListener {
            if (LocationHelper.hasLocationPermission(this)) {
                centerOnCurrentGps()
            } else {
                locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            }
        }

        binding.btnOpenHiveDetail.setOnClickListener {
            val kovan = selectedKovan ?: return@setOnClickListener
            startActivity(
                Intent(this, HiveDetailActivity::class.java).apply {
                    putExtra(HiveDetailActivity.EXTRA_KOVAN_ID, kovan.kovanId)
                }
            )
        }

        binding.btnNavigateHive.setOnClickListener {
            val kovan = selectedKovan ?: return@setOnClickListener
            val lat = kovan.enlem ?: return@setOnClickListener
            val lng = kovan.boylam ?: return@setOnClickListener
            val label = Uri.encode(kovan.kovanNoAdi)
            val uri = Uri.parse(String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(%s)", lat, lng, lat, lng, label))
            val mapIntent = Intent(Intent.ACTION_VIEW, uri)
            try {
                startActivity(mapIntent)
            } catch (_: Exception) {
                Toast.makeText(this, "Cihazda harita/navigasyon uygulaması bulunamadı.", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnConfirmLocation.setOnClickListener {
            val point = pickedPoint ?: return@setOnClickListener
            if (pickMode) {
                setResult(
                    RESULT_OK,
                    Intent().apply {
                        putExtra(RESULT_LAT, point.latitude)
                        putExtra(RESULT_LNG, point.longitude)
                    }
                )
                finish()
            } else {
                val target = manualPinKovan ?: return@setOnClickListener
                binding.btnConfirmLocation.isEnabled = false
                viewModel.kovanKonumGuncelle(target.kovanId, point.latitude, point.longitude) {
                    if (isFinishing || isDestroyed) return@kovanKonumGuncelle
                    focusKovanId = target.kovanId
                    initialCentered = false
                    exitManualPinMode()
                    Toast.makeText(
                        this,
                        "${target.kovanNoAdi} konumu haritadan elle kaydedildi.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    private fun observeHives() {
        viewModel.kovanlar.observe(this) { kovanList ->
            tumKovanlar = kovanList
            if (manualPinKovan == null) {
                renderHiveMarkers(kovanList)
            }
        }
    }

    private fun showSelectHiveToManualPinDialog() {
        if (tumKovanlar.isEmpty()) {
            Toast.makeText(this, "Henüz kovan yok. Önce ana sayfadan bir kovan ekleyin.", Toast.LENGTH_LONG).show()
            return
        }
        val sirali = tumKovanlar.sortedBy { if (it.konumVarMi()) 1 else 0 }
        val etiketler = sirali.map { kovan ->
            if (kovan.konumVarMi()) {
                "${kovan.kovanNoAdi}  (Konumlu • Güncelle)"
            } else {
                "${kovan.kovanNoAdi}  (Konumsuz)"
            }
        }.toTypedArray()

        MaterialAlertDialogBuilder(this)
            .setTitle("Haritadan Elle Pinle")
            .setItems(etiketler) { _, index ->
                enterManualPinMode(sirali[index])
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun enterManualPinMode(kovan: KovanEntity) {
        manualPinKovan = kovan
        selectedKovan = null
        binding.btnManualPinTop.visibility = View.GONE
        binding.cardEmptyMap.visibility = View.GONE
        binding.cardSelectedHive.visibility = View.GONE
        binding.cardPickerPanel.visibility = View.VISIBLE
        binding.btnCancelManualPin.visibility = View.VISIBLE

        binding.tvMapTitle.text = "HARİTADAN ELLE PİNLE"
        binding.tvMapSubtitle.text = "${kovan.kovanNoAdi} için haritada dokunun (GPS gerekmez)"
        binding.tvPickerTitle.text = "${kovan.kovanNoAdi} • Elle Konum Pinle"
        binding.btnConfirmLocation.text = "KONUMU KAYDET"

        val lat = kovan.enlem
        val lng = kovan.boylam
        if (lat != null && lng != null) {
            setPickedLocation(GeoPoint(lat, lng), animate = true)
        } else {
            pickerMarker?.let { binding.mapView.overlays.remove(it) }
            pickerMarker = null
            pickedPoint = null
            binding.tvPickedCoords.text = "Haritada ${kovan.kovanNoAdi} noktasına dokunun (GPS gerekmez)"
            binding.btnConfirmLocation.isEnabled = false
            binding.mapView.invalidate()
        }
    }

    private fun exitManualPinMode() {
        pickerMarker?.let { binding.mapView.overlays.remove(it) }
        pickerMarker = null
        pickedPoint = null
        manualPinKovan = null

        binding.cardPickerPanel.visibility = View.GONE
        binding.btnCancelManualPin.visibility = View.GONE
        binding.btnManualPinTop.visibility = View.VISIBLE
        binding.tvMapTitle.text = "ARILIK HARİTASI"
        renderHiveMarkers(tumKovanlar)
    }

    private fun handleGpsUnavailable(reason: String, showAppSettings: Boolean) {
        if (pickMode || manualPinKovan != null) {
            Toast.makeText(this, reason, Toast.LENGTH_LONG).show()
            return
        }
        val builder = MaterialAlertDialogBuilder(this)
            .setTitle("GPS Kapalı veya İzin Yok")
            .setMessage(reason)
            .setNegativeButton("Kapat", null)
            .setPositiveButton("Haritadan Elle Pinle") { _, _ ->
                showSelectHiveToManualPinDialog()
            }
        if (showAppSettings) {
            builder.setNeutralButton("Ayarlara Git") { _, _ ->
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", packageName, null)
                    }
                )
            }
        }
        builder.show()
    }

    private fun renderHiveMarkers(kovanlar: List<KovanEntity>) {
        // Sadece eski Marker'ları temizle, MapEventsOverlay'i koru
        binding.mapView.overlays.removeAll { it is Marker }

        val konumluKovanlar = kovanlar.filter { it.konumVarMi() }
        binding.tvMapSubtitle.text = "${konumluKovanlar.size} / ${kovanlar.size} kovan konumlu • Çevrimdışı Önbellek"

        if (konumluKovanlar.isEmpty()) {
            binding.cardEmptyMap.visibility = View.VISIBLE
            binding.cardSelectedHive.visibility = View.GONE
            binding.mapView.invalidate()
            return
        }

        binding.cardEmptyMap.visibility = View.GONE
        val bakimGun = viewModel.bakimAraligiGun
        val points = mutableListOf<GeoPoint>()
        var focusedHive: KovanEntity? = null

        for (kovan in konumluKovanlar) {
            val lat = kovan.enlem ?: continue
            val lng = kovan.boylam ?: continue
            val point = GeoPoint(lat, lng)
            points.add(point)

            val uyariVar = kovan.bakimGeciktiMi(bakimGun) || !kovan.anaAriVarMi || kovan.hastalikVarMi
            val marker = Marker(binding.mapView).apply {
                position = point
                title = kovan.kovanNoAdi
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = createPinDrawable(
                    fillColor = ContextCompat.getColor(
                        this@ApiaryMapActivity,
                        if (uyariVar) R.color.toggle_danger else R.color.toggle_ok
                    ),
                    label = extractShortBadge(kovan.kovanNoAdi)
                )
                setOnMarkerClickListener { _, _ ->
                    showSelectedHiveCard(kovan, uyariVar)
                    binding.mapView.controller.animateTo(point)
                    true
                }
            }
            binding.mapView.overlays.add(marker)

            if (kovan.kovanId == focusKovanId) {
                focusedHive = kovan
            }
        }

        if (!initialCentered) {
            initialCentered = true
            val targetHive = focusedHive
            val targetLat = targetHive?.enlem
            val targetLng = targetHive?.boylam
            if (targetHive != null && targetLat != null && targetLng != null) {
                val p = GeoPoint(targetLat, targetLng)
                binding.mapView.controller.setZoom(16.0)
                binding.mapView.controller.setCenter(p)
                val uyari = targetHive.bakimGeciktiMi(bakimGun) || !targetHive.anaAriVarMi || targetHive.hastalikVarMi
                showSelectedHiveCard(targetHive, uyari)
            } else if (points.size == 1) {
                binding.mapView.controller.setZoom(15.5)
                binding.mapView.controller.setCenter(points.first())
                val tek = konumluKovanlar.first()
                val uyari = tek.bakimGeciktiMi(bakimGun) || !tek.anaAriVarMi || tek.hastalikVarMi
                showSelectedHiveCard(tek, uyari)
            } else {
                binding.mapView.post {
                    runCatching {
                        val box = BoundingBox.fromGeoPoints(points)
                        binding.mapView.zoomToBoundingBox(box, true, 120)
                    }
                }
            }
        }

        binding.mapView.invalidate()
    }

    private fun showSelectedHiveCard(kovan: KovanEntity, uyariVar: Boolean) {
        selectedKovan = kovan
        binding.cardSelectedHive.visibility = View.VISIBLE
        binding.tvSelectedHiveName.text = kovan.kovanNoAdi

        val kralice = if (kovan.anaAriVarMi) "Kraliçe Var" else "Kraliçe Yok"
        val saglik = if (kovan.hastalikVarMi) {
            val tur = kovan.hastalikTuru?.trim()
            if (!tur.isNullOrBlank()) "Hastalık: $tur" else "Hastalık Var"
        } else {
            "Sağlıklı"
        }
        binding.tvSelectedHiveMeta.text = "${kovan.cerceveSayisi}/${kovan.maksCerceve} Çerçeve • $kralice • $saglik"

        val lat = kovan.enlem ?: 0.0
        val lng = kovan.boylam ?: 0.0
        binding.tvSelectedHiveCoords.text = "GPS: ${LocationHelper.formatCoordinates(lat, lng)}"

        if (uyariVar) {
            binding.tvSelectedHiveStatus.text = "Uyarı"
            binding.tvSelectedHiveStatus.setBackgroundResource(R.drawable.bg_badge_danger)
            binding.tvSelectedHiveStatus.setTextColor(ContextCompat.getColor(this, R.color.status_danger))
        } else {
            binding.tvSelectedHiveStatus.text = "Sağlıklı"
            binding.tvSelectedHiveStatus.setBackgroundResource(R.drawable.bg_badge_ok)
            binding.tvSelectedHiveStatus.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
        }
    }

    private fun setPickedLocation(point: GeoPoint, animate: Boolean) {
        pickedPoint = point
        pickerMarker?.let { binding.mapView.overlays.remove(it) }

        val marker = Marker(binding.mapView).apply {
            position = point
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            icon = createPinDrawable(
                fillColor = ContextCompat.getColor(this@ApiaryMapActivity, R.color.amber_primary),
                label = "★"
            )
            title = "Seçilen Kovan Konumu"
        }
        pickerMarker = marker
        binding.mapView.overlays.add(marker)

        if (animate) {
            binding.mapView.controller.setZoom(16.0)
            binding.mapView.controller.animateTo(point)
        }
        binding.mapView.invalidate()

        binding.tvPickedCoords.text = "GPS: ${LocationHelper.formatCoordinates(point.latitude, point.longitude)}"
        binding.btnConfirmLocation.isEnabled = true
    }

    private fun centerOnCurrentGps() {
        Toast.makeText(this, "GPS konumu alınıyor...", Toast.LENGTH_SHORT).show()
        LocationHelper.fetchCurrentLocation(this) { loc ->
            if (isFinishing || isDestroyed) return@fetchCurrentLocation
            if (loc != null) {
                val gp = GeoPoint(loc.latitude, loc.longitude)
                if (pickMode || manualPinKovan != null) {
                    setPickedLocation(gp, animate = true)
                } else {
                    binding.mapView.controller.setZoom(15.5)
                    binding.mapView.controller.animateTo(gp)
                }
            } else {
                handleGpsUnavailable(
                    reason = "GPS sinyali alınamadı veya konum servisi kapalı. Haritadan istediğiniz noktaya dokunarak kovanınızı elle pinleyebilirsiniz.",
                    showAppSettings = false
                )
            }
        }
    }

    private fun extractShortBadge(kovanAdi: String): String {
        val num = Regex("\\d+").find(kovanAdi)?.value
        return when {
            num != null && num.length <= 3 -> num
            kovanAdi.isNotBlank() -> kovanAdi.take(2).uppercase(Locale.forLanguageTag("tr-TR"))
            else -> "K"
        }
    }

    private fun createPinDrawable(fillColor: Int, label: String): Drawable {
        val density = resources.displayMetrics.density
        val size = (38 * density).toInt()
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val cx = size / 2f
        val cy = size / 2f
        val radius = size / 2f - 2f * density

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(70, 0, 0, 0)
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy + 1.5f * density, radius, shadowPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy, radius, borderPaint)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fillColor
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy, radius - 2.5f * density, fillPaint)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = (if (label.length >= 3) 10.5f else 12.5f) * density
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        val textY = cy - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(label, cx, textY, textPaint)

        return BitmapDrawable(resources, bmp)
    }

    companion object {
        const val EXTRA_PICK_MODE = "extra_pick_mode"
        const val EXTRA_FOCUS_KOVAN_ID = "extra_focus_kovan_id"
        const val EXTRA_INIT_LAT = "extra_init_lat"
        const val EXTRA_INIT_LNG = "extra_init_lng"
        const val RESULT_LAT = "result_lat"
        const val RESULT_LNG = "result_lng"
    }
}
