package com.ferhat.kovantakip.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.ferhat.kovantakip.R
import com.ferhat.kovantakip.databinding.ItemKovanBinding
import com.ferhat.kovantakip.model.KovanEntity
import java.io.File
import java.util.Collections

class KovanAdapter(
    private val onItemClick: (KovanEntity) -> Unit,
    private val onAudioToggle: (String) -> Unit,
    private val onAudioDelete: (KovanEntity, String) -> Unit,
    private val onNoteEdit: (KovanEntity) -> Unit,
    private val onNoteDelete: (KovanEntity) -> Unit
) : RecyclerView.Adapter<KovanAdapter.KovanViewHolder>() {

    private val items = mutableListOf<KovanEntity>()
    var bakimAraligiGun: Int = 14
    var dragEnabled: Boolean = true
    private var playingPath: String? = null

    fun setPlayingPath(path: String?) {
        playingPath = path
        notifyDataSetChanged()
    }

    fun submitList(newList: List<KovanEntity>) {
        items.clear()
        items.addAll(newList)
        notifyDataSetChanged()
    }

    fun moveItem(fromPosition: Int, toPosition: Int): Boolean {
        if (fromPosition !in items.indices || toPosition !in items.indices) return false
        Collections.swap(items, fromPosition, toPosition)
        notifyItemMoved(fromPosition, toPosition)
        return true
    }

    fun currentItems(): List<KovanEntity> = items.toList()

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): KovanViewHolder {
        val binding = ItemKovanBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return KovanViewHolder(binding)
    }

    override fun onBindViewHolder(holder: KovanViewHolder, position: Int) {
        holder.bind(items[position])
    }

    inner class KovanViewHolder(
        private val binding: ItemKovanBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(kovan: KovanEntity) {
            binding.ivDragHandle.visibility = if (dragEnabled) View.VISIBLE else View.GONE
            binding.tvKovanAdi.text = kovan.kovanNoAdi
            binding.tvCerceve.text = "${kovan.cerceveSayisi}/${kovan.maksCerceve} Çerçeve"

            val tarih = DateFormatUtil.formatDate(kovan.sonBakimTarihi)
            val gun = DateFormatUtil.daysAgoText(kovan.sonBakimTarihi)
            binding.tvSonBakim.text = "Son Bakım: $tarih ($gun)"

            val ctx = binding.root.context
            val gecikti = kovan.bakimGeciktiMi(bakimAraligiGun)
            val kraliceVar = kovan.anaAriVarMi
            val hastalikli = kovan.hastalikVarMi
            val ogulVar = kovan.sonOgulTarihi != null

            // 1. Kraliçe Arı
            if (kraliceVar) {
                binding.badgeKralice.text = "Kraliçe Var"
                binding.badgeKralice.setBackgroundResource(R.drawable.bg_badge_ok)
                binding.badgeKralice.setTextColor(ContextCompat.getColor(ctx, R.color.status_ok))
            } else {
                binding.badgeKralice.text = "Kraliçe Yok"
                binding.badgeKralice.setBackgroundResource(R.drawable.bg_badge_danger)
                binding.badgeKralice.setTextColor(ContextCompat.getColor(ctx, R.color.status_danger))
            }

            // 2. Hastalık / Sağlık
            if (hastalikli) {
                val tur = kovan.hastalikTuru?.trim()
                binding.badgeHastalik.text = if (!tur.isNullOrBlank()) "Hastalık: $tur" else "Hastalık Var"
                binding.badgeHastalik.setBackgroundResource(R.drawable.bg_badge_danger)
                binding.badgeHastalik.setTextColor(ContextCompat.getColor(ctx, R.color.status_danger))
            } else {
                binding.badgeHastalik.text = "Sağlıklı"
                binding.badgeHastalik.setBackgroundResource(R.drawable.bg_badge_ok)
                binding.badgeHastalik.setTextColor(ContextCompat.getColor(ctx, R.color.status_ok))
            }

            // 3. Oğul Durumu
            if (ogulVar) {
                binding.badgeOgul.text = "Oğul Var"
                binding.badgeOgul.setBackgroundResource(R.drawable.bg_badge_warn)
                binding.badgeOgul.setTextColor(ContextCompat.getColor(ctx, R.color.status_warn))
            } else {
                binding.badgeOgul.text = "Oğul Yok"
                binding.badgeOgul.setBackgroundResource(R.drawable.bg_badge_ok)
                binding.badgeOgul.setTextColor(ContextCompat.getColor(ctx, R.color.status_ok))
            }

            // 4. Koloni Gücü
            binding.badgeKoloni.text = "Koloni: ${kovan.koloniGucu}"
            when (kovan.koloniGucu) {
                "Güçlü" -> {
                    binding.badgeKoloni.setBackgroundResource(R.drawable.bg_badge_ok)
                    binding.badgeKoloni.setTextColor(ContextCompat.getColor(ctx, R.color.status_ok))
                }
                "Zayıf" -> {
                    binding.badgeKoloni.setBackgroundResource(R.drawable.bg_badge_danger)
                    binding.badgeKoloni.setTextColor(ContextCompat.getColor(ctx, R.color.status_danger))
                }
                else -> {
                    binding.badgeKoloni.setBackgroundResource(R.drawable.bg_badge_warn)
                    binding.badgeKoloni.setTextColor(ContextCompat.getColor(ctx, R.color.status_warn))
                }
            }

            // 5. Bal & Polen Stoğu
            binding.badgeStok.text = "Bal/Polen: ${kovan.balPolenDurumu}"
            when (kovan.balPolenDurumu) {
                "Bol" -> {
                    binding.badgeStok.setBackgroundResource(R.drawable.bg_badge_ok)
                    binding.badgeStok.setTextColor(ContextCompat.getColor(ctx, R.color.status_ok))
                }
                "Az" -> {
                    binding.badgeStok.setBackgroundResource(R.drawable.bg_badge_danger)
                    binding.badgeStok.setTextColor(ContextCompat.getColor(ctx, R.color.status_danger))
                }
                else -> {
                    binding.badgeStok.setBackgroundResource(R.drawable.bg_badge_warn)
                    binding.badgeStok.setTextColor(ContextCompat.getColor(ctx, R.color.status_warn))
                }
            }

            // 6. Bakım Gecikti, GPS Konumu ve Hatırlatma
            binding.badgeBakimGecikti.visibility = if (gecikti) View.VISIBLE else View.GONE
            binding.badgeKonum.visibility = if (kovan.konumVarMi()) View.VISIBLE else View.GONE
            if (kovan.hatirlatmaPeriyotGun > 0) {
                binding.badgeHatirlatma.visibility = View.VISIBLE
                binding.badgeHatirlatma.text = "Hatırlatma: ${kovan.hatirlatmaPeriyotGun}g"
            } else {
                binding.badgeHatirlatma.visibility = View.GONE
            }

            // 7. Yazılı Not (Ana ekrandan düzenlenebilir ve silinebilir)
            val yaziliNot = kovan.sonBakimNotu?.trim()
            if (!yaziliNot.isNullOrBlank()) {
                binding.layoutYaziliNot.visibility = View.VISIBLE
                binding.tvYaziliNot.text = "Not: $yaziliNot"
                binding.layoutYaziliNot.setOnClickListener { onNoteEdit(kovan) }
                binding.btnYaziliNotDuzenle.setOnClickListener { onNoteEdit(kovan) }
                binding.btnYaziliNotSil.setOnClickListener { onNoteDelete(kovan) }
            } else {
                binding.layoutYaziliNot.visibility = View.GONE
                binding.layoutYaziliNot.setOnClickListener(null)
                binding.btnYaziliNotDuzenle.setOnClickListener(null)
                binding.btnYaziliNotSil.setOnClickListener(null)
            }

            // 8. Sesli Not (Satır içi oynat + sil)
            val sesYolu = kovan.sonSesliNotYolu
            if (!sesYolu.isNullOrBlank() && File(sesYolu).exists()) {
                binding.layoutSesliNot.visibility = View.VISIBLE
                val isPlayingThis = playingPath == sesYolu
                binding.btnSesliNotDinle.text = if (isPlayingThis) "Sesli Notu Durdur" else "Son Sesli Notu Dinle"
                binding.btnSesliNotDinle.setIconResource(if (isPlayingThis) R.drawable.ic_stop else R.drawable.ic_play)
                binding.btnSesliNotDinle.setOnClickListener { onAudioToggle(sesYolu) }
                binding.btnSesliNotSil.setOnClickListener { onAudioDelete(kovan, sesYolu) }
            } else {
                binding.layoutSesliNot.visibility = View.GONE
                binding.btnSesliNotDinle.setOnClickListener(null)
                binding.btnSesliNotSil.setOnClickListener(null)
            }

            binding.root.setOnClickListener { onItemClick(kovan) }
        }
    }
}
