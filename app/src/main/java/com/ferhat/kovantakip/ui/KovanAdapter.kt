package com.ferhat.kovantakip.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ferhat.kovantakip.databinding.ItemKovanBinding
import com.ferhat.kovantakip.model.KovanEntity

class KovanAdapter(
    private val onItemClick: (KovanEntity) -> Unit
) : ListAdapter<KovanEntity, KovanAdapter.KovanViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): KovanViewHolder {
        val binding = ItemKovanBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return KovanViewHolder(binding)
    }

    override fun onBindViewHolder(holder: KovanViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class KovanViewHolder(
        private val binding: ItemKovanBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(kovan: KovanEntity) {
            binding.tvKovanAdi.text = kovan.kovanNoAdi
            binding.tvCerceve.text = "${kovan.cerceveSayisi}/${kovan.maksCerceve} Çerçeve"

            val tarih = DateFormatUtil.formatDate(kovan.sonBakimTarihi)
            val gun = DateFormatUtil.daysAgoText(kovan.sonBakimTarihi)
            binding.tvSonBakim.text = "Son Bakım: $tarih ($gun)"

            val gecikti = kovan.bakimGeciktiMi()
            val anaYok = !kovan.anaAriVarMi
            val hastalikli = kovan.hastalikVarMi
            val uyariVar = gecikti || anaYok || hastalikli

            binding.badgeBakimGecikti.visibility = if (gecikti) View.VISIBLE else View.GONE
            binding.badgeAnaYok.visibility = if (anaYok) View.VISIBLE else View.GONE
            binding.badgeHastalikli.visibility = if (hastalikli) View.VISIBLE else View.GONE
            binding.badgeSaglikli.visibility = if (!uyariVar) View.VISIBLE else View.GONE

            binding.root.setOnClickListener { onItemClick(kovan) }
        }
    }

    companion object {
        private val DiffCallback = object : DiffUtil.ItemCallback<KovanEntity>() {
            override fun areItemsTheSame(oldItem: KovanEntity, newItem: KovanEntity): Boolean {
                return oldItem.kovanId == newItem.kovanId
            }

            override fun areContentsTheSame(oldItem: KovanEntity, newItem: KovanEntity): Boolean {
                return oldItem == newItem
            }
        }
    }
}
