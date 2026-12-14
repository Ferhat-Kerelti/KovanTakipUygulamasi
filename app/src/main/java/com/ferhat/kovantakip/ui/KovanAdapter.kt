package com.ferhat.kovantakip.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.ferhat.kovantakip.databinding.ItemKovanBinding
import com.ferhat.kovantakip.model.KovanEntity
import java.util.Collections

class KovanAdapter(
    private val onItemClick: (KovanEntity) -> Unit
) : RecyclerView.Adapter<KovanAdapter.KovanViewHolder>() {

    private val items = mutableListOf<KovanEntity>()
    var bakimAraligiGun: Int = 14
    var dragEnabled: Boolean = true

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

            val gecikti = kovan.bakimGeciktiMi(bakimAraligiGun)
            val kraliceYok = !kovan.anaAriVarMi
            val hastalikli = kovan.hastalikVarMi
            val uyariVar = gecikti || kraliceYok || hastalikli

            binding.badgeBakimGecikti.visibility = if (gecikti) View.VISIBLE else View.GONE
            binding.badgeAnaYok.visibility = if (kraliceYok) View.VISIBLE else View.GONE
            binding.badgeHastalikli.visibility = if (hastalikli) View.VISIBLE else View.GONE
            binding.badgeSaglikli.visibility = if (!uyariVar) View.VISIBLE else View.GONE

            binding.root.setOnClickListener { onItemClick(kovan) }
        }
    }
}
