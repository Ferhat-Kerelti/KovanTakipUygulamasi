package com.ferhat.kovantakip.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.ferhat.kovantakip.databinding.ActivityHomeBinding
import com.ferhat.kovantakip.viewmodel.KovanViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class HomeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHomeBinding
    private val viewModel: KovanViewModel by viewModels()
    private lateinit var adapter: KovanAdapter
    private var sonBekleyenSayi = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets()

        setupRecyclerView()
        setupListeners()
        observeData()
    }

    private fun setupRecyclerView() {
        adapter = KovanAdapter { kovan ->
            val intent = Intent(this, HiveDetailActivity::class.java).apply {
                putExtra(HiveDetailActivity.EXTRA_KOVAN_ID, kovan.kovanId)
            }
            startActivity(intent)
        }
        binding.rvKovanlar.layoutManager = LinearLayoutManager(this)
        binding.rvKovanlar.adapter = adapter
    }

    private fun setupListeners() {
        binding.fabAddHive.setOnClickListener {
            startActivity(Intent(this, AddHiveActivity::class.java))
        }

        binding.btnAccount.setOnClickListener {
            showAccountDialog()
        }
    }

    private fun observeData() {
        viewModel.kovanlar.observe(this) { kovanList ->
            adapter.submitList(kovanList)
            val isEmpty = kovanList.isEmpty()
            binding.layoutEmpty.visibility = if (isEmpty) View.VISIBLE else View.GONE
            binding.rvKovanlar.visibility = if (isEmpty) View.GONE else View.VISIBLE

            binding.tvTotalCount.text = kovanList.size.toString()
            val alertCount = kovanList.count {
                it.bakimGeciktiMi() || !it.anaAriVarMi || it.hastalikVarMi
            }
            binding.tvAlertCount.text = alertCount.toString()
        }

        viewModel.bekleyenYedekSayisi.observe(this) { pendingCount ->
            sonBekleyenSayi = pendingCount ?: 0
            updateSyncLabel()
        }
    }

    private fun updateSyncLabel() {
        binding.tvSyncStatus.text = when {
            viewModel.isGuest() -> "Offline • Misafir Modu (Yalnızca Cihazda)"
            sonBekleyenSayi > 0 -> "Offline • Yedek Bekliyor ($sonBekleyenSayi kayıt)"
            else -> "Offline • Yerel Veritabanı Hazır"
        }
    }

    private fun showAccountDialog() {
        val mod = if (viewModel.isGuest()) {
            "Misafir / Offline Modu\n(Veriler yalnızca bu cihazda tutulur)"
        } else {
            "Hesap: ${viewModel.currentEmail() ?: "Kayıtlı Arıcı"}\nYedek bekleyen kayıt: $sonBekleyenSayi\n(Supabase bulut yedeklemesi sonraki sürümde aktif edilecektir.)"
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("Oturum Bilgisi")
            .setMessage(mod)
            .setPositiveButton("Kapat", null)
            .setNegativeButton("Çıkış Yap") { _, _ ->
                viewModel.cikisYap()
                val intent = Intent(this, AuthActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                }
                startActivity(intent)
                finish()
            }
            .show()
    }
}
