package com.ferhat.kovantakip.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ferhat.kovantakip.R
import com.ferhat.kovantakip.databinding.ItemBakimKaydiBinding
import com.ferhat.kovantakip.model.BakimKaydiEntity
import java.io.File

class BakimAdapter(
    private val onItemClick: (BakimKaydiEntity) -> Unit,
    private val onAudioToggle: (String) -> Unit,
    private val onAudioDelete: (BakimKaydiEntity) -> Unit
) : ListAdapter<BakimKaydiEntity, BakimAdapter.BakimViewHolder>(DiffCallback) {

    private var playingPath: String? = null

    fun setPlayingPath(path: String?) {
        playingPath = path
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): BakimViewHolder {
        val binding = ItemBakimKaydiBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return BakimViewHolder(binding)
    }

    override fun onBindViewHolder(holder: BakimViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class BakimViewHolder(
        private val binding: ItemBakimKaydiBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(kayit: BakimKaydiEntity) {
            binding.tvTarih.text = DateFormatUtil.formatDateTime(kayit.bakimTarihi)
            binding.tvCerceve.text = "${kayit.cerceveSayisi} Çerçeve"

            val kraliceStr = if (kayit.anaAriDurumu) "Var" else "Yok"
            binding.tvOzet.text =
                "Kraliçe: $kraliceStr • Koloni: ${kayit.koloniGucu} • Stok: ${kayit.balPolenDurumu}"

            val extraParts = mutableListOf<String>()
            val islemler = mutableListOf<String>()
            if (kayit.beslemeYapildiMi) islemler.add("Besleme")
            if (kayit.ilaclamaYapildiMi) islemler.add("İlaçlama")
            if (kayit.katIslemiYapildiMi) islemler.add("Kat İşlemi")
            if (!kayit.digerIslem.isNullOrBlank()) islemler.add(kayit.digerIslem.trim())
            if (islemler.isNotEmpty()) {
                extraParts.add("İşlemler: ${islemler.joinToString(", ")}")
            }
            if (!kayit.bakimNotu.isNullOrBlank()) {
                extraParts.add("Not: ${kayit.bakimNotu}")
            }
            if (extraParts.isNotEmpty()) {
                binding.tvIslemlerVeNot.text = extraParts.joinToString(" • ")
                binding.tvIslemlerVeNot.visibility = View.VISIBLE
            } else {
                binding.tvIslemlerVeNot.visibility = View.GONE
            }

            val anaYok = !kayit.anaAriDurumu
            val hastalik = kayit.hastalikDurumu
            val ogul = kayit.ogulDurumu
            binding.badgeAnaYok.visibility = if (anaYok) View.VISIBLE else View.GONE
            binding.badgeHastalik.visibility = if (hastalik) View.VISIBLE else View.GONE
            if (hastalik) {
                val tur = kayit.hastalikTuru?.trim()
                binding.badgeHastalik.text = if (!tur.isNullOrBlank()) "Hastalık: $tur" else "Hastalıklı"
            }
            binding.badgeOgul.visibility = if (ogul) View.VISIBLE else View.GONE
            binding.layoutBadges.visibility = if (anaYok || hastalik || ogul) View.VISIBLE else View.GONE

            val sesYolu = kayit.sesliNotYolu
            if (!sesYolu.isNullOrBlank() && File(sesYolu).exists()) {
                binding.layoutSesliNot.visibility = View.VISIBLE
                val isPlayingThis = playingPath == sesYolu
                binding.btnSesliNotDinle.text = if (isPlayingThis) "Sesli Notu Durdur" else "Sesli Notu Dinle"
                binding.btnSesliNotDinle.setIconResource(if (isPlayingThis) R.drawable.ic_stop else R.drawable.ic_play)
                binding.btnSesliNotDinle.setOnClickListener { onAudioToggle(sesYolu) }
                binding.btnSesliNotSil.setOnClickListener { onAudioDelete(kayit) }
            } else {
                binding.layoutSesliNot.visibility = View.GONE
                binding.btnSesliNotDinle.setOnClickListener(null)
                binding.btnSesliNotSil.setOnClickListener(null)
            }

            binding.tvSyncDurum.text = if (kayit.senkronizeEdildiMi) {
                "Buluta Yedeklendi"
            } else {
                "Yerel • Yedek Bekliyor"
            }

            binding.root.setOnClickListener { onItemClick(kayit) }
        }
    }

    companion object {
        private val DiffCallback = object : DiffUtil.ItemCallback<BakimKaydiEntity>() {
            override fun areItemsTheSame(oldItem: BakimKaydiEntity, newItem: BakimKaydiEntity): Boolean {
                return oldItem.kayitId == newItem.kayitId
            }

            override fun areContentsTheSame(oldItem: BakimKaydiEntity, newItem: BakimKaydiEntity): Boolean {
                return oldItem == newItem
            }
        }
    }
}
