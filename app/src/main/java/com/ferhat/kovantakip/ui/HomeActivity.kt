package com.ferhat.kovantakip.ui

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.LocaleList
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.Toast
import java.io.File
import java.util.Locale
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.ferhat.kovantakip.R
import com.ferhat.kovantakip.data.local.SesliNotManager
import com.ferhat.kovantakip.data.remote.NetworkHelper
import com.ferhat.kovantakip.data.remote.WeatherSeasonHelper
import com.ferhat.kovantakip.data.remote.WeatherSeasonSummary
import com.ferhat.kovantakip.databinding.ActivityHomeBinding
import com.ferhat.kovantakip.model.KovanEntity
import com.ferhat.kovantakip.viewmodel.KovanViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class HomeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHomeBinding
    private val viewModel: KovanViewModel by viewModels()
    private lateinit var adapter: KovanAdapter
    private lateinit var playUpdateHelper: PlayUpdateHelper
    private lateinit var sesliNotManager: SesliNotManager

    private var tumKovanlar: List<KovanEntity> = emptyList()
    private var aramaMetni: String = ""
    private var sadeceUyarilar: Boolean = false
    private var sonBekleyenSayi: Int = 0
    private var suruklemeAktif: Boolean = false
    private var siraDegisti: Boolean = false
    private var sonHavaOzeti: WeatherSeasonSummary? = null
    private var sonHavaKonumAnahtari: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets()

        sesliNotManager = SesliNotManager(this)
        setupRecyclerView()
        setupListeners()
        observeData()
        renderFilterCards()

        playUpdateHelper = PlayUpdateHelper(this, binding.root)
        playUpdateHelper.checkForFlexibleUpdate()
    }

    override fun onResume() {
        super.onResume()
        adapter.bakimAraligiGun = viewModel.bakimAraligiGun
        renderAccountAvatar()
        applyFilterAndRender()
        refreshWeatherSeasonCard(forceRefresh = false)
        playUpdateHelper.onResume()
    }

    override fun onStop() {
        super.onStop()
        if (::sesliNotManager.isInitialized) {
            sesliNotManager.stopPlayback()
            adapter.setPlayingPath(null)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::sesliNotManager.isInitialized) {
            sesliNotManager.release()
        }
        if (::playUpdateHelper.isInitialized) {
            playUpdateHelper.onDestroy()
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        clearFocusOnOutsideTouch(ev)
        return super.dispatchTouchEvent(ev)
    }

    private fun renderAccountAvatar() {
        val path = viewModel.getProfilePhotoPath()
        val file = path?.let { File(it) }
        if (file != null && file.exists()) {
            val bmp = BitmapFactory.decodeFile(file.absolutePath)
            if (bmp != null) {
                binding.imgAccountPhoto.setImageBitmap(bmp)
                binding.imgAccountPhoto.visibility = View.VISIBLE
                binding.imgAccountPlaceholder.visibility = View.GONE
                return
            }
        }
        binding.imgAccountPhoto.setImageDrawable(null)
        binding.imgAccountPhoto.visibility = View.GONE
        binding.imgAccountPlaceholder.visibility = View.VISIBLE
    }

    private fun setupRecyclerView() {
        adapter = KovanAdapter(
            onItemClick = { kovan ->
                sesliNotManager.stopPlayback()
                adapter.setPlayingPath(null)
                val intent = Intent(this, HiveDetailActivity::class.java).apply {
                    putExtra(HiveDetailActivity.EXTRA_KOVAN_ID, kovan.kovanId)
                }
                startActivity(intent)
            },
            onAudioToggle = { audioPath ->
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
            },
            onAudioDelete = { kovan, audioPath ->
                MaterialAlertDialogBuilder(this)
                    .setTitle("Sesli Notu Sil")
                    .setMessage("\"${kovan.kovanNoAdi}\" için kaydedilen bu sesli not silinsin mi? (Bakım kaydı korunur.)")
                    .setNegativeButton("İptal", null)
                    .setPositiveButton("Sil") { _, _ ->
                        if (sesliNotManager.currentlyPlayingPath == audioPath) {
                            sesliNotManager.stopPlayback()
                            adapter.setPlayingPath(null)
                        }
                        viewModel.kovanSesliNotSil(kovan.kovanId, audioPath) {
                            Toast.makeText(this, "Sesli not silindi.", Toast.LENGTH_SHORT).show()
                        }
                    }
                    .show()
            },
            onNoteEdit = { kovan ->
                showEditNoteDialog(kovan)
            },
            onNoteDelete = { kovan ->
                MaterialAlertDialogBuilder(this)
                    .setTitle("Yazılı Notu Sil")
                    .setMessage("\"${kovan.kovanNoAdi}\" kartındaki yazılı bakım notu kaldırılsın mı? (Geçmiş kayıtlarda korunur.)")
                    .setNegativeButton("İptal", null)
                    .setPositiveButton("Sil") { _, _ ->
                        viewModel.kovanYaziliNotSil(kovan.kovanId) {
                            Toast.makeText(this, "Yazılı not kaldırıldı.", Toast.LENGTH_SHORT).show()
                        }
                    }
                    .show()
            }
        )
        adapter.bakimAraligiGun = viewModel.bakimAraligiGun
        binding.rvKovanlar.layoutManager = LinearLayoutManager(this)
        binding.rvKovanlar.adapter = adapter

        val touchCallback = object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN,
            0
        ) {
            override fun isLongPressDragEnabled(): Boolean {
                return !sadeceUyarilar && aramaMetni.isBlank()
            }

            override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(viewHolder, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder != null) {
                    suruklemeAktif = true
                    siraDegisti = false
                    viewHolder.itemView.alpha = 0.90f
                    viewHolder.itemView.scaleX = 1.02f
                    viewHolder.itemView.scaleY = 1.02f
                }
            }

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val from = viewHolder.bindingAdapterPosition
                val to = target.bindingAdapterPosition
                if (from != RecyclerView.NO_POSITION && to != RecyclerView.NO_POSITION) {
                    siraDegisti = true
                    return adapter.moveItem(from, to)
                }
                return false
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                // Kaydırarak silme kapalı (yanlışlıkla silmeyi önlemek için)
            }

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                viewHolder.itemView.alpha = 1.0f
                viewHolder.itemView.scaleX = 1.0f
                viewHolder.itemView.scaleY = 1.0f
                suruklemeAktif = false
                if (siraDegisti) {
                    siraDegisti = false
                    val yeniSira = adapter.currentItems()
                    tumKovanlar = yeniSira
                    viewModel.kovanSiralamasiniKaydet(yeniSira)
                }
            }
        }

        ItemTouchHelper(touchCallback).attachToRecyclerView(binding.rvKovanlar)
    }

    private fun setupListeners() {
        binding.fabAddHive.setOnClickListener {
            startActivity(Intent(this, AddHiveActivity::class.java))
        }

        binding.btnApiaryMap.setOnClickListener {
            startActivity(Intent(this, ApiaryMapActivity::class.java))
        }

        binding.btnAccount.setOnClickListener {
            startActivity(Intent(this, ProfileActivity::class.java))
        }

        binding.btnSyncNow.setOnClickListener {
            viewModel.bulutaYedekle()
        }

        binding.cardWeatherSeason.setOnClickListener {
            showWeatherSeasonDetailDialog()
        }

        binding.cardTotal.setOnClickListener {
            if (sadeceUyarilar) {
                sadeceUyarilar = false
                renderFilterCards()
                applyFilterAndRender()
            }
        }

        binding.cardAlert.setOnClickListener {
            sadeceUyarilar = !sadeceUyarilar
            renderFilterCards()
            applyFilterAndRender()
        }

        binding.etSearch.doAfterTextChanged { text ->
            aramaMetni = text?.toString()?.trim().orEmpty()
            applyFilterAndRender()
        }

        binding.etSearch.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                v.clearFocus()
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.hideSoftInputFromWindow(v.windowToken, 0)
                true
            } else {
                false
            }
        }
    }

    private fun observeData() {
        viewModel.kovanlar.observe(this) { kovanList ->
            tumKovanlar = kovanList
            if (!suruklemeAktif) {
                applyFilterAndRender()
            }
            val ilkKonumlu = kovanList.firstOrNull { it.konumVarMi() }
            val yeniKonumAnahtari = "${viewModel.seciliBolgeKodu}:${ilkKonumlu?.enlem}:${ilkKonumlu?.boylam}"
            if (yeniKonumAnahtari != sonHavaKonumAnahtari) {
                sonHavaKonumAnahtari = yeniKonumAnahtari
                refreshWeatherSeasonCard(forceRefresh = false)
            }
        }

        viewModel.bekleyenYedekSayisi.observe(this) { pendingCount ->
            sonBekleyenSayi = pendingCount ?: 0
            updateSyncLabel()
        }

        viewModel.isSyncing.observe(this) { syncing ->
            binding.btnSyncNow.isEnabled = !syncing
            binding.btnSyncNow.text = if (syncing) "Eşitleniyor..." else "Yedekle"
        }

        viewModel.syncMessage.observe(this) { msg ->
            if (!msg.isNullOrBlank()) {
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                viewModel.clearSyncMessage()
            }
        }
    }

    private fun applyFilterAndRender() {
        val bakimGun = viewModel.bakimAraligiGun
        adapter.bakimAraligiGun = bakimGun

        binding.tvTotalCount.text = tumKovanlar.size.toString()
        val uyariSayisi = tumKovanlar.count {
            it.bakimGeciktiMi(bakimGun) || !it.anaAriVarMi || it.hastalikVarMi
        }
        binding.tvAlertCount.text = uyariSayisi.toString()

        val filtreAktif = sadeceUyarilar || aramaMetni.isNotBlank()
        adapter.dragEnabled = !filtreAktif

        val trLocale = Locale.forLanguageTag("tr-TR")
        val arananKucuk = aramaMetni.lowercase(trLocale)
        val filtrelenmis = tumKovanlar.filter { kovan ->
            val aramaUygun = arananKucuk.isBlank() ||
                kovan.kovanNoAdi.lowercase(trLocale).contains(arananKucuk) ||
                kovan.sonBakimNotu?.lowercase(trLocale)?.contains(arananKucuk) == true ||
                kovan.sonYapilanIslemler?.lowercase(trLocale)?.contains(arananKucuk) == true ||
                kovan.hastalikTuru?.lowercase(trLocale)?.contains(arananKucuk) == true
            val uyariUygun = !sadeceUyarilar ||
                kovan.bakimGeciktiMi(bakimGun) || !kovan.anaAriVarMi || kovan.hastalikVarMi
            aramaUygun && uyariUygun
        }

        adapter.submitList(filtrelenmis)

        binding.tvListHint.text = when {
            sadeceUyarilar && aramaMetni.isNotBlank() ->
                "Filtre: Uyarı Olanlar + \"$aramaMetni\" (${filtrelenmis.size} kovan)"
            sadeceUyarilar ->
                "Filtre: Sadece Uyarı Olan Kovanlar (${filtrelenmis.size}) • Tümünü görmek için Toplam Kovan'a dokunun"
            aramaMetni.isNotBlank() ->
                "Arama sonucu: ${filtrelenmis.size} kovan bulundu"
            tumKovanlar.size > 1 ->
                "Sıralamak için bir kovana basılı tutup yukarı veya aşağı sürükleyin."
            else -> ""
        }
        binding.tvListHint.visibility = if (binding.tvListHint.text.isNullOrBlank()) View.GONE else View.VISIBLE

        val isEmpty = filtrelenmis.isEmpty()
        binding.layoutEmpty.visibility = if (isEmpty) View.VISIBLE else View.GONE
        binding.rvKovanlar.visibility = if (isEmpty) View.GONE else View.VISIBLE

        if (isEmpty) {
            if (tumKovanlar.isEmpty()) {
                binding.tvEmptyTitle.text = "Henüz Kovan Eklenmedi"
                binding.tvEmptySubtitle.text = "Sağ alttaki büyük + butonuna basarak ilk kovanınızı internetsiz olarak kaydedebilirsiniz."
            } else if (sadeceUyarilar) {
                binding.tvEmptyTitle.text = "Uyarı Olan Kovan Yok"
                binding.tvEmptySubtitle.text = "Tüm kovanlarınız sağlıklı görünüyor. Tüm listeye dönmek için Toplam Kovan kartına dokunun."
            } else {
                binding.tvEmptyTitle.text = "Sonuç Bulunamadı"
                binding.tvEmptySubtitle.text = "\"$aramaMetni\" ile eşleşen kovan bulunamadı."
            }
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

    private fun renderFilterCards() {
        val amber = ContextCompat.getColor(this, R.color.amber_primary)
        val danger = ContextCompat.getColor(this, R.color.status_danger)
        val dangerBg = ContextCompat.getColor(this, R.color.status_danger_bg)
        val cardStroke = ContextCompat.getColor(this, R.color.card_stroke)
        val white = ContextCompat.getColor(this, R.color.surface_white)
        val density = resources.displayMetrics.density

        if (sadeceUyarilar) {
            binding.cardAlert.strokeColor = danger
            binding.cardAlert.strokeWidth = (2 * density).toInt()
            binding.cardAlert.setCardBackgroundColor(dangerBg)
            binding.tvAlertCardLabel.text = "Uyarı Olan • AKTİF"

            binding.cardTotal.strokeColor = cardStroke
            binding.cardTotal.strokeWidth = (1.5f * density).toInt()
            binding.cardTotal.setCardBackgroundColor(white)
        } else {
            binding.cardTotal.strokeColor = amber
            binding.cardTotal.strokeWidth = (2 * density).toInt()
            binding.cardTotal.setCardBackgroundColor(white)

            binding.cardAlert.strokeColor = cardStroke
            binding.cardAlert.strokeWidth = (1.5f * density).toInt()
            binding.cardAlert.setCardBackgroundColor(white)
            binding.tvAlertCardLabel.text = "Uyarı Olan (Filtrele)"
        }
    }

    private fun updateSyncLabel() {
        val isGuest = viewModel.isGuest()
        val firebaseReady = viewModel.isFirebaseConfigured()

        binding.btnSyncNow.visibility = if (!isGuest) View.VISIBLE else View.GONE

        when {
            isGuest -> {
                binding.tvSyncStatus.text = "Offline • Misafir Modu (Yalnızca Cihazda)"
                binding.tvSyncStatus.setBackgroundResource(R.drawable.bg_pill_offline)
                binding.tvSyncStatus.setTextColor(ContextCompat.getColor(this, R.color.amber_primary_dark))
            }

            !firebaseReady -> {
                binding.tvSyncStatus.text = "Offline • Yedek Bekliyor ($sonBekleyenSayi kayıt)"
                binding.tvSyncStatus.setBackgroundResource(R.drawable.bg_pill_offline)
                binding.tvSyncStatus.setTextColor(ContextCompat.getColor(this, R.color.amber_primary_dark))
            }

            sonBekleyenSayi > 0 -> {
                binding.tvSyncStatus.text = "Offline • Yedek Bekliyor ($sonBekleyenSayi kayıt)"
                binding.tvSyncStatus.setBackgroundResource(R.drawable.bg_pill_offline)
                binding.tvSyncStatus.setTextColor(ContextCompat.getColor(this, R.color.amber_primary_dark))
            }

            else -> {
                binding.tvSyncStatus.text = "Firebase • Bulutla Eşitlendi"
                binding.tvSyncStatus.setBackgroundResource(R.drawable.bg_badge_ok)
                binding.tvSyncStatus.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
            }
        }
    }

    private fun refreshWeatherSeasonCard(forceRefresh: Boolean) {
        if (!viewModel.havaDurumuOnerisiAcik) {
            binding.cardWeatherSeason.visibility = View.GONE
            return
        }
        binding.cardWeatherSeason.visibility = View.VISIBLE

        val ilkKonumlu = tumKovanlar.firstOrNull { it.konumVarMi() }
        val bolge = viewModel.seciliBolgeKodu

        // Önce anında çevrimdışı özeti çiz (sıfır bekleme, offline kısıtına %100 uyum)
        val offlineSummary = WeatherSeasonHelper.buildOfflineSummary(
            context = this,
            selectedCode = bolge,
            hiveLat = ilkKonumlu?.enlem,
            hiveLng = ilkKonumlu?.boylam
        )
        renderWeatherSeasonSummary(offlineSummary)

        // Yalnızca internet varken isteğe bağlı canlı hava verisini çek
        if (NetworkHelper.isOnline(this)) {
            lifecycleScope.launch {
                val liveSummary = WeatherSeasonHelper.fetchOrBuildSummary(
                    context = this@HomeActivity,
                    selectedCode = bolge,
                    hiveLat = ilkKonumlu?.enlem,
                    hiveLng = ilkKonumlu?.boylam,
                    forceRefresh = forceRefresh
                )
                if (!isFinishing && !isDestroyed) {
                    renderWeatherSeasonSummary(liveSummary)
                }
            }
        }
    }

    private fun renderWeatherSeasonSummary(summary: WeatherSeasonSummary) {
        sonHavaOzeti = summary
        binding.tvWeatherHeadline.text = summary.headline
        binding.tvWeatherAdvice.text = summary.compactAdvice
        binding.tvWeatherBadge.text = summary.badgeText
        if (summary.isOnlineLive) {
            binding.tvWeatherBadge.setBackgroundResource(R.drawable.bg_badge_ok)
            binding.tvWeatherBadge.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
        } else {
            binding.tvWeatherBadge.setBackgroundResource(R.drawable.bg_pill_offline)
            binding.tvWeatherBadge.setTextColor(ContextCompat.getColor(this, R.color.amber_primary_dark))
        }
    }

    private fun showWeatherSeasonDetailDialog() {
        val summary = sonHavaOzeti ?: return
        val w = summary.weather
        val havaBloku = if (w != null) {
            val zaman = DateFormatUtil.formatDateTime(w.fetchedAtMillis)
            val kaynak = if (summary.isOnlineLive) "Canlı (Open-Meteo)" else "Önbellek (Çevrimdışı)"
            "• Durum: ${summary.headline}\n" +
                "• Nem: %${w.humidityPercent}  |  Kaynak: $kaynak ($zaman)\n" +
                "• Saha Kontrolü: ${summary.fieldCheckAdvice}"
        } else {
            "• İnternet bağlantısı yok — çevrimdışı sezon takvimi gösteriliyor.\n" +
                "• Saha Kontrolü: ${summary.fieldCheckAdvice}"
        }

        val mesaj = buildString {
            appendLine("Şehir / Konum: ${summary.cityLabel}")
            appendLine("Arıcılık Bölgesi: ${summary.regionLabel}")
            appendLine()
            appendLine("Hava Koşulları (Şehre Göre, İsteğe Bağlı)")
            appendLine(havaBloku)
            appendLine()
            appendLine("Dönem: ${summary.seasonTitle}")
            appendLine("Bölgesel Bal & Nektar Önerisi:")
            appendLine(summary.nectarAdvice)
            appendLine()
            appendLine("İlaçlama & Varroa Zamanı:")
            append(summary.treatmentAdvice)
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("Saha Hava & Sezon Rehberi")
            .setMessage(mesaj)
            .setPositiveButton("Tamam", null)
            .setNeutralButton("Şehir Seç") { _, _ ->
                showCityPickerDialog()
            }
            .setNegativeButton("Yenile") { _, _ ->
                if (NetworkHelper.isOnline(this)) {
                    Toast.makeText(this, "Hava durumu güncelleniyor...", Toast.LENGTH_SHORT).show()
                    refreshWeatherSeasonCard(forceRefresh = true)
                } else {
                    Toast.makeText(
                        this,
                        "İnternet yok — çevrimdışı sezon rehberi aktif.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .show()
    }

    private fun showCityPickerDialog() {
        val tr = Locale.forLanguageTag("tr-TR")
        val allOptions = buildList {
            add(Pair(WeatherSeasonHelper.CODE_AUTO, "Otomatik (Kovan GPS Konumu)"))
            WeatherSeasonHelper.CITIES.forEach { c ->
                add(Pair(c.code, "${c.name}  •  ${c.regionLabel}"))
            }
        }
        val filtered = allOptions.toMutableList()
        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_list_item_1,
            filtered.map { it.second }.toMutableList()
        )

        val pad = (16 * resources.displayMetrics.density).toInt()
        val searchInput = EditText(this).apply {
            hint = "İl ara (örn: Muğla, Ordu, Erzurum...)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            imeHintLocales = LocaleList.forLanguageTags("tr-TR")
            setSingleLine(true)
        }
        val listView = ListView(this).apply {
            this.adapter = adapter
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (340 * resources.displayMetrics.density).toInt()
            )
        }

        searchInput.doAfterTextChanged { text ->
            val q = text?.toString()?.trim()?.lowercase(tr).orEmpty()
            filtered.clear()
            filtered.addAll(
                if (q.isBlank()) allOptions
                else allOptions.filter { it.second.lowercase(tr).contains(q) }
            )
            adapter.clear()
            adapter.addAll(filtered.map { it.second })
            adapter.notifyDataSetChanged()
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(searchInput)
            addView(listView)
        }

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("Şehir Seçin (81 İl)")
            .setView(container)
            .setNegativeButton("İptal", null)
            .create()

        listView.setOnItemClickListener { _, _, position, _ ->
            val picked = filtered.getOrNull(position) ?: return@setOnItemClickListener
            viewModel.seciliBolgeKodu = picked.first
            sonHavaKonumAnahtari = null
            refreshWeatherSeasonCard(forceRefresh = true)
            Toast.makeText(this, "Seçilen şehir: ${picked.second.substringBefore("  •")}", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }

        dialog.show()
    }
}
