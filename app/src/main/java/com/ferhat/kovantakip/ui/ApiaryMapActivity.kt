package com.ferhat.kovantakip.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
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
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.Locale

class ApiaryMapActivity : AppCompatActivity(), OnMapReadyCallback {

    private lateinit var binding: ActivityApiaryMapBinding
    private val viewModel: KovanViewModel by viewModels()

    private var googleMap: GoogleMap? = null
    private val hiveMarkers = mutableListOf<Marker>()

    private var pickMode: Boolean = false
    private var focusKovanId: String? = null
    private var tumKovanlar: List<KovanEntity> = emptyList()
    private var manualPinKovan: KovanEntity? = null
    private var selectedKovan: KovanEntity? = null
    private var pickedPoint: LatLng? = null
    private var pickerMarker: Marker? = null
    private var initialCentered: Boolean = false
    private var pendingInitPickPoint: LatLng? = null
    private var pendingCenterGps: Boolean = false

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            enableMyLocationLayerIfPermitted()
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

        setupUiMode()
        setupListeners()
        updateMapTypeButtonLabel(normalizeMapType(viewModel.haritaTuru))

        val mapFragment = supportFragmentManager.findFragmentById(R.id.mapFragment) as? SupportMapFragment
        mapFragment?.getMapAsync(this)

        if (!pickMode) {
            observeHives()
        } else {
            val initLat = intent.getDoubleExtra(EXTRA_INIT_LAT, Double.NaN)
            val initLng = intent.getDoubleExtra(EXTRA_INIT_LNG, Double.NaN)
            if (!initLat.isNaN() && !initLng.isNaN()) {
                pendingInitPickPoint = LatLng(initLat, initLng)
            } else if (LocationHelper.hasLocationPermission(this)) {
                pendingCenterGps = true
            }
        }
    }

    override fun onMapReady(map: GoogleMap) {
        googleMap = map

        val savedType = normalizeMapType(viewModel.haritaTuru)
        applyMapType(savedType, showToast = false)

        map.uiSettings.apply {
            isCompassEnabled = true
            isZoomControlsEnabled = false
            isMyLocationButtonEnabled = false
            isMapToolbarEnabled = false
            isRotateGesturesEnabled = true
            isTiltGesturesEnabled = true
        }

        // Varsayılan Türkiye görünümü (Ankara merkezli)
        map.moveCamera(CameraUpdateFactory.newLatLngZoom(TURKEY_CENTER, 5.8f))
        enableMyLocationLayerIfPermitted()

        map.setOnMapClickListener { latLng ->
            if (pickMode || manualPinKovan != null) {
                setPickedLocation(latLng, animate = false)
            } else {
                binding.cardSelectedHive.visibility = View.GONE
                selectedKovan = null
            }
        }

        map.setOnMapLongClickListener { latLng ->
            if (pickMode || manualPinKovan != null) {
                setPickedLocation(latLng, animate = false)
            }
        }

        map.setOnMarkerClickListener { marker ->
            val kovan = marker.tag as? KovanEntity ?: return@setOnMarkerClickListener false
            if (pickMode || manualPinKovan != null) {
                return@setOnMarkerClickListener false
            }
            val bakimGun = viewModel.bakimAraligiGun
            val uyariVar = kovan.bakimGeciktiMi(bakimGun) || !kovan.anaAriVarMi || kovan.hastalikVarMi
            showSelectedHiveCard(kovan, uyariVar)
            map.animateCamera(CameraUpdateFactory.newLatLng(marker.position))
            true
        }

        if (pickMode) {
            pendingInitPickPoint?.let {
                setPickedLocation(it, animate = true)
                pendingInitPickPoint = null
            }
            if (pendingCenterGps) {
                pendingCenterGps = false
                centerOnCurrentGps()
            }
        } else if (tumKovanlar.isNotEmpty()) {
            renderHiveMarkers(tumKovanlar)
        }
    }

    @SuppressLint("MissingPermission")
    private fun enableMyLocationLayerIfPermitted() {
        val map = googleMap ?: return
        if (LocationHelper.hasLocationPermission(this)) {
            runCatching { map.isMyLocationEnabled = true }
        }
    }

    private fun normalizeMapType(raw: Int): Int = when (raw) {
        GoogleMap.MAP_TYPE_HYBRID -> GoogleMap.MAP_TYPE_HYBRID
        GoogleMap.MAP_TYPE_TERRAIN -> GoogleMap.MAP_TYPE_TERRAIN
        else -> GoogleMap.MAP_TYPE_NORMAL
    }

    private fun applyMapType(type: Int, showToast: Boolean) {
        val normalized = normalizeMapType(type)
        viewModel.haritaTuru = normalized
        val map = googleMap
        if (map != null) {
            map.mapType = normalized
            if (normalized == GoogleMap.MAP_TYPE_NORMAL && viewModel.koyuTemaAcik) {
                runCatching {
                    map.setMapStyle(MapStyleOptions.loadRawResourceStyle(this, R.raw.google_map_dark_style))
                }
            } else {
                map.setMapStyle(null)
            }
        }
        updateMapTypeButtonLabel(normalized)
        if (showToast) {
            val toastLabel = when (normalized) {
                GoogleMap.MAP_TYPE_HYBRID -> "Uydu (Hibrit) görünümü açıldı"
                GoogleMap.MAP_TYPE_TERRAIN -> "Arazi (Topoğrafik) görünümü açıldı"
                else -> "Standart harita görünümü açıldı"
            }
            Toast.makeText(this, toastLabel, Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateMapTypeButtonLabel(type: Int) {
        binding.btnMapType.text = when (type) {
            GoogleMap.MAP_TYPE_HYBRID -> "Uydu"
            GoogleMap.MAP_TYPE_TERRAIN -> "Arazi"
            else -> "Harita"
        }
    }

    private fun setupUiMode() {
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

        binding.btnMapType.setOnClickListener {
            val nextType = when (normalizeMapType(viewModel.haritaTuru)) {
                GoogleMap.MAP_TYPE_NORMAL -> GoogleMap.MAP_TYPE_HYBRID
                GoogleMap.MAP_TYPE_HYBRID -> GoogleMap.MAP_TYPE_TERRAIN
                else -> GoogleMap.MAP_TYPE_NORMAL
            }
            applyMapType(nextType, showToast = true)
        }

        binding.fabMyLocation.setOnClickListener {
            if (LocationHelper.hasLocationPermission(this)) {
                enableMyLocationLayerIfPermitted()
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
            val uri = Uri.parse(
                String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(%s)", lat, lng, lat, lng, label)
            )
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
            setPickedLocation(LatLng(lat, lng), animate = true)
        } else {
            pickerMarker?.remove()
            pickerMarker = null
            pickedPoint = null
            binding.tvPickedCoords.text = "Haritada ${kovan.kovanNoAdi} noktasına dokunun (GPS gerekmez)"
            binding.btnConfirmLocation.isEnabled = false
        }
    }

    private fun exitManualPinMode() {
        pickerMarker?.remove()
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
        val konumluKovanlar = kovanlar.filter { it.konumVarMi() }
        binding.tvMapSubtitle.text = "${konumluKovanlar.size} / ${kovanlar.size} kovan konumlu • Google Haritalar"

        val map = googleMap ?: return

        hiveMarkers.forEach { it.remove() }
        hiveMarkers.clear()

        if (konumluKovanlar.isEmpty()) {
            binding.cardEmptyMap.visibility = View.VISIBLE
            binding.cardSelectedHive.visibility = View.GONE
            return
        }

        binding.cardEmptyMap.visibility = View.GONE
        val bakimGun = viewModel.bakimAraligiGun
        val points = mutableListOf<LatLng>()
        var focusedHive: KovanEntity? = null

        for (kovan in konumluKovanlar) {
            val lat = kovan.enlem ?: continue
            val lng = kovan.boylam ?: continue
            val point = LatLng(lat, lng)
            points.add(point)

            val uyariVar = kovan.bakimGeciktiMi(bakimGun) || !kovan.anaAriVarMi || kovan.hastalikVarMi
            val marker = map.addMarker(
                MarkerOptions()
                    .position(point)
                    .title(kovan.kovanNoAdi)
                    .anchor(0.5f, 0.5f)
                    .icon(
                        createPinBitmapDescriptor(
                            fillColor = ContextCompat.getColor(
                                this,
                                if (uyariVar) R.color.toggle_danger else R.color.toggle_ok
                            ),
                            label = extractShortBadge(kovan.kovanNoAdi)
                        )
                    )
            )
            if (marker != null) {
                marker.tag = kovan
                hiveMarkers.add(marker)
            }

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
                val p = LatLng(targetLat, targetLng)
                map.animateCamera(CameraUpdateFactory.newLatLngZoom(p, 16f))
                val uyari = targetHive.bakimGeciktiMi(bakimGun) || !targetHive.anaAriVarMi || targetHive.hastalikVarMi
                showSelectedHiveCard(targetHive, uyari)
            } else if (points.size == 1) {
                map.animateCamera(CameraUpdateFactory.newLatLngZoom(points.first(), 15.5f))
                val tek = konumluKovanlar.first()
                val uyari = tek.bakimGeciktiMi(bakimGun) || !tek.anaAriVarMi || tek.hastalikVarMi
                showSelectedHiveCard(tek, uyari)
            } else {
                val boundsBuilder = LatLngBounds.Builder()
                points.forEach { boundsBuilder.include(it) }
                val paddingPx = (96 * resources.displayMetrics.density).toInt()
                runCatching {
                    map.animateCamera(CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), paddingPx))
                }
            }
        }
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

    private fun setPickedLocation(point: LatLng, animate: Boolean) {
        pickedPoint = point
        pickerMarker?.remove()

        val map = googleMap
        if (map != null) {
            pickerMarker = map.addMarker(
                MarkerOptions()
                    .position(point)
                    .anchor(0.5f, 0.5f)
                    .title("Seçilen Kovan Konumu")
                    .icon(
                        createPinBitmapDescriptor(
                            fillColor = ContextCompat.getColor(this, R.color.amber_primary),
                            label = "★"
                        )
                    )
            )
            if (animate) {
                map.animateCamera(CameraUpdateFactory.newLatLngZoom(point, 16f))
            }
        }

        binding.tvPickedCoords.text = "GPS: ${LocationHelper.formatCoordinates(point.latitude, point.longitude)}"
        binding.btnConfirmLocation.isEnabled = true
    }

    private fun centerOnCurrentGps() {
        Toast.makeText(this, "GPS konumu alınıyor...", Toast.LENGTH_SHORT).show()
        LocationHelper.fetchCurrentLocation(this) { loc ->
            if (isFinishing || isDestroyed) return@fetchCurrentLocation
            if (loc != null) {
                val point = LatLng(loc.latitude, loc.longitude)
                if (pickMode || manualPinKovan != null) {
                    setPickedLocation(point, animate = true)
                } else {
                    googleMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(point, 15.5f))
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

    private fun createPinBitmapDescriptor(fillColor: Int, label: String): BitmapDescriptor {
        val density = resources.displayMetrics.density
        val size = (40 * density).toInt()
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val cx = size / 2f
        val cy = size / 2f
        val radius = size / 2f - 2f * density

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(75, 0, 0, 0)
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
            textSize = (if (label.length >= 3) 10.5f else 13f) * density
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        val textY = cy - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(label, cx, textY, textPaint)

        return BitmapDescriptorFactory.fromBitmap(bmp)
    }

    companion object {
        private val TURKEY_CENTER = LatLng(39.1000, 35.2433)
        const val EXTRA_PICK_MODE = "extra_pick_mode"
        const val EXTRA_FOCUS_KOVAN_ID = "extra_focus_kovan_id"
        const val EXTRA_INIT_LAT = "extra_init_lat"
        const val EXTRA_INIT_LNG = "extra_init_lng"
        const val RESULT_LAT = "result_lat"
        const val RESULT_LNG = "result_lng"
    }
}
