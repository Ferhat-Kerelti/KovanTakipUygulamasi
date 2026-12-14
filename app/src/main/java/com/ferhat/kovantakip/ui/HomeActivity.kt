package com.ferhat.kovantakip.ui

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import java.io.File
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.ferhat.kovantakip.R
import com.ferhat.kovantakip.databinding.ActivityHomeBinding
import com.ferhat.kovantakip.model.KovanEntity
import com.ferhat.kovantakip.viewmodel.KovanViewModel

class HomeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHomeBinding
    private val viewModel: KovanViewModel by viewModels()
    private lateinit var adapter: KovanAdapter
    private lateinit var playUpdateHelper: PlayUpdateHelper

    private var tumKovanlar: List<KovanEntity> = emptyList()
    private var aramaMetni: String = ""
    private var sadeceUyarilar: Boolean = false
    private var sonBekleyenSayi: Int = 0
    private var suruklemeAktif: Boolean = false
    private var siraDegisti: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets()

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
        playUpdateHelper.onResume()
    }

    override fun onDestroy() {
        super.onDestroy()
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
        adapter = KovanAdapter { kovan ->
            val intent = Intent(this, HiveDetailActivity::class.java).apply {
                putExtra(HiveDetailActivity.EXTRA_KOVAN_ID, kovan.kovanId)
            }
            startActivity(intent)
        }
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

        binding.btnAccount.setOnClickListener {
            startActivity(Intent(this, ProfileActivity::class.java))
        }

        binding.btnSyncNow.setOnClickListener {
            viewModel.bulutaYedekle()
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

        val filtrelenmis = tumKovanlar.filter { kovan ->
            val aramaUygun = aramaMetni.isBlank() ||
                kovan.kovanNoAdi.contains(aramaMetni, ignoreCase = true)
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
}
