package com.ferhat.kovantakip.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.ferhat.kovantakip.R
import com.ferhat.kovantakip.databinding.ActivityProfileBinding
import com.ferhat.kovantakip.viewmodel.KovanViewModel
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class ProfileActivity : AppCompatActivity() {

    private lateinit var binding: ActivityProfileBinding
    private val viewModel: KovanViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityProfileBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets()

        renderAccountHeader()
        renderPreferences()
        setupListeners()
        observeData()
        viewModel.profilBilgisiniYukle()
    }

    private fun renderAccountHeader() {
        val isGuest = viewModel.isGuest()
        if (isGuest) {
            binding.tvAccountTitle.text = "Misafir Arıcı"
            binding.tvAccountBadge.text = "Offline • Yalnızca Cihazda"
            binding.tvAccountBadge.setBackgroundResource(R.drawable.bg_pill_offline)
            binding.tvAccountBadge.setTextColor(ContextCompat.getColor(this, R.color.amber_primary_dark))
            binding.cardCloudActions.visibility = View.GONE
            binding.tvLastSync.text = "Misafir modunda veriler buluta gönderilmez."
        } else {
            binding.tvAccountTitle.text = viewModel.currentEmail() ?: "Kayıtlı Arıcı"
            if (viewModel.isFirebaseConfigured()) {
                binding.tvAccountBadge.text = "Firebase Bulut Hesabı"
                binding.tvAccountBadge.setBackgroundResource(R.drawable.bg_badge_ok)
                binding.tvAccountBadge.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
            } else {
                binding.tvAccountBadge.text = "Yerel Hesap • Firebase Bekleniyor"
                binding.tvAccountBadge.setBackgroundResource(R.drawable.bg_pill_offline)
                binding.tvAccountBadge.setTextColor(ContextCompat.getColor(this, R.color.amber_primary_dark))
            }
            binding.cardCloudActions.visibility = View.VISIBLE
        }
    }

    private fun renderPreferences() {
        binding.switchAutoSync.isChecked = viewModel.otomatikYedeklemeAcik

        val seciliGun = viewModel.bakimAraligiGun
        val gunMap = mapOf(
            7 to binding.btnGun7,
            14 to binding.btnGun14,
            21 to binding.btnGun21,
            30 to binding.btnGun30
        )
        gunMap.forEach { (gun, btn) -> styleOptionButton(btn, gun == seciliGun) }

        val seciliKap = viewModel.varsayilanMaksCerceve
        val kapMap = mapOf(
            8 to binding.btnKap8,
            10 to binding.btnKap10,
            12 to binding.btnKap12
        )
        kapMap.forEach { (kap, btn) -> styleOptionButton(btn, kap == seciliKap) }
    }

    private fun styleOptionButton(button: MaterialButton, selected: Boolean) {
        val amber = ContextCompat.getColor(this, R.color.amber_primary)
        val amberLight = ContextCompat.getColor(this, R.color.amber_light)
        val amberDark = ContextCompat.getColor(this, R.color.amber_primary_dark)
        val stroke = ContextCompat.getColor(this, R.color.neutral_btn_stroke)
        val dark = ContextCompat.getColor(this, R.color.text_dark)
        val white = ContextCompat.getColor(this, R.color.surface_white)

        if (selected) {
            button.backgroundTintList = ColorStateList.valueOf(amberLight)
            button.setTextColor(amberDark)
            button.strokeColor = ColorStateList.valueOf(amber)
        } else {
            button.backgroundTintList = ColorStateList.valueOf(white)
            button.setTextColor(dark)
            button.strokeColor = ColorStateList.valueOf(stroke)
        }
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.btnProfileSync.setOnClickListener {
            viewModel.bulutaYedekle()
        }

        binding.btnResetPassword.setOnClickListener {
            val email = viewModel.currentEmail() ?: return@setOnClickListener
            MaterialAlertDialogBuilder(this)
                .setTitle("Şifre Değiştir / Sıfırla")
                .setMessage("$email adresine Firebase şifre sıfırlama bağlantısı gönderilsin mi?")
                .setNegativeButton("İptal", null)
                .setPositiveButton("Gönder") { _, _ ->
                    viewModel.sifreSifirlamaGonder()
                }
                .show()
        }

        binding.switchAutoSync.setOnCheckedChangeListener { _, isChecked ->
            viewModel.otomatikYedeklemeAcik = isChecked
            val durum = if (isChecked) "Otomatik bulut yedekleme açıldı." else "Otomatik bulut yedekleme kapatıldı."
            Toast.makeText(this, durum, Toast.LENGTH_SHORT).show()
        }

        binding.btnGun7.setOnClickListener { selectBakimGun(7) }
        binding.btnGun14.setOnClickListener { selectBakimGun(14) }
        binding.btnGun21.setOnClickListener { selectBakimGun(21) }
        binding.btnGun30.setOnClickListener { selectBakimGun(30) }

        binding.btnKap8.setOnClickListener { selectKapasite(8) }
        binding.btnKap10.setOnClickListener { selectKapasite(10) }
        binding.btnKap12.setOnClickListener { selectKapasite(12) }

        binding.btnPrivacyPolicy.setOnClickListener {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_POLICY_URL))
            try {
                startActivity(intent)
            } catch (_: Exception) {
                Toast.makeText(this, "Tarayıcı açılamadı.", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnLogout.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("Çıkış Yap")
                .setMessage("Oturumunuz kapatılacak ve giriş ekranına dönülecek. Cihazdaki yerel kayıtlarınız silinmez. Devam edilsin mi?")
                .setNegativeButton("İptal", null)
                .setPositiveButton("Çıkış Yap") { _, _ ->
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

    private fun selectBakimGun(gun: Int) {
        viewModel.bakimAraligiGun = gun
        renderPreferences()
        Toast.makeText(this, "Bakım gecikme uyarısı $gun gün olarak ayarlandı.", Toast.LENGTH_SHORT).show()
    }

    private fun selectKapasite(kapasite: Int) {
        viewModel.varsayilanMaksCerceve = kapasite
        renderPreferences()
        Toast.makeText(this, "Yeni kovan varsayılan kapasitesi $kapasite çerçeve yapıldı.", Toast.LENGTH_SHORT).show()
    }

    private fun observeData() {
        viewModel.kovanlar.observe(this) { liste ->
            binding.tvProfileHiveCount.text = liste.size.toString()
        }

        viewModel.bekleyenYedekSayisi.observe(this) { bekleyen ->
            binding.tvProfilePendingCount.text = (bekleyen ?: 0).toString()
        }

        viewModel.sonSenkronizasyon.observe(this) { zaman ->
            if (!viewModel.isGuest()) {
                binding.tvLastSync.text = if (zaman != null && zaman > 0L) {
                    "Son Bulut Yedeklemesi: ${DateFormatUtil.formatDateTime(zaman)}"
                } else {
                    "Son Bulut Yedeklemesi: Henüz yapılmadı"
                }
            }
        }

        viewModel.isSyncing.observe(this) { syncing ->
            binding.btnProfileSync.isEnabled = !syncing
            binding.btnProfileSync.text = if (syncing) "Yedekleniyor..." else "Şimdi Buluta Yedekle"
        }

        viewModel.syncMessage.observe(this) { msg ->
            if (!msg.isNullOrBlank()) {
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                viewModel.clearSyncMessage()
            }
        }
    }

    companion object {
        private const val PRIVACY_POLICY_URL =
            "https://ferhat-kerelti.github.io/KovanTakipUygulamasi/privacy-policy.html"
    }
}
