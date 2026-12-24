package com.ferhat.kovantakip.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import java.util.Locale
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.ferhat.kovantakip.R
import com.ferhat.kovantakip.data.local.CsvExportHelper
import com.ferhat.kovantakip.data.local.CsvExportResult
import com.ferhat.kovantakip.data.remote.ReauthRequiredException
import com.ferhat.kovantakip.databinding.ActivityProfileBinding
import com.ferhat.kovantakip.viewmodel.KovanViewModel
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.io.FileOutputStream

class ProfileActivity : AppCompatActivity() {

    private lateinit var binding: ActivityProfileBinding
    private val viewModel: KovanViewModel by viewModels()
    private lateinit var playUpdateHelper: PlayUpdateHelper

    private var pendingCsvToSave: CsvExportResult? = null

    private val photoPickerLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            savePickedProfilePhoto(uri)
        }
    }

    private val saveCsvDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { targetUri ->
        val export = pendingCsvToSave
        pendingCsvToSave = null
        if (targetUri != null && export != null) {
            val ok = CsvExportHelper.copyToUri(this, export.file, targetUri)
            val msg = if (ok) {
                "${export.fileName} cihaza kaydedildi."
            } else {
                "Dosya kaydedilemedi."
            }
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityProfileBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets()

        renderAccountHeader()
        renderProfilePhoto()
        renderPreferences()
        setupListeners()
        observeData()
        viewModel.profilBilgisiniYukle()

        playUpdateHelper = PlayUpdateHelper(this, binding.root)
    }

    override fun onResume() {
        super.onResume()
        if (::playUpdateHelper.isInitialized) {
            playUpdateHelper.onResume()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::playUpdateHelper.isInitialized) {
            playUpdateHelper.onDestroy()
        }
    }

    private fun renderAccountHeader() {
        val isGuest = viewModel.isGuest()
        val savedName = viewModel.currentDisplayName()
        val email = viewModel.currentEmail()

        if (isGuest) {
            binding.tvAccountTitle.text = savedName?.takeIf { it.isNotBlank() } ?: "Misafir Arıcı"
            binding.tvAccountEmail.visibility = View.GONE
            binding.tvAccountBadge.text = "Offline • Yalnızca Cihazda"
            binding.tvAccountBadge.setBackgroundResource(R.drawable.bg_pill_offline)
            binding.tvAccountBadge.setTextColor(ContextCompat.getColor(this, R.color.amber_primary_dark))
            binding.cardCloudActions.visibility = View.GONE
            binding.tvLastSync.text = "Misafir modunda veriler buluta gönderilmez."
            binding.btnDeleteAccount.text = "Tüm Yerel Verilerimi Kalıcı Olarak Sil"
        } else {
            val displayName = savedName?.takeIf { it.isNotBlank() }
                ?: formatNameFromEmail(email)
                ?: "Arıcı"
            binding.tvAccountTitle.text = displayName
            if (!email.isNullOrBlank()) {
                binding.tvAccountEmail.text = email
                binding.tvAccountEmail.visibility = View.VISIBLE
            } else {
                binding.tvAccountEmail.visibility = View.GONE
            }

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
            binding.btnDeleteAccount.text = "Hesabımı ve Tüm Verilerimi Kalıcı Olarak Sil"
        }
    }

    private fun formatNameFromEmail(email: String?): String? {
        val local = email?.substringBefore("@")?.trim().orEmpty()
        if (local.isBlank()) return null
        val tr = Locale.forLanguageTag("tr-TR")
        return local.split('.', '_', '-')
            .filter { it.isNotBlank() }
            .joinToString(" ") { part ->
                part.replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase(tr) else ch.toString()
                }
            }
    }

    private fun showEditNameDialog() {
        val currentTitle = binding.tvAccountTitle.text?.toString().orEmpty()
        val input = EditText(this).apply {
            hint = "Adınız ve Soyadınız"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            setText(if (currentTitle == "Misafir Arıcı") "" else currentTitle)
            setSelection(text.length)
        }
        val container = FrameLayout(this).apply {
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("Ad Soyad Düzenle")
            .setMessage("Profilinizde görünecek adınızı girin.")
            .setView(container)
            .setNegativeButton("İptal", null)
            .setPositiveButton("Kaydet") { _, _ ->
                val yeniAd = input.text?.toString().orEmpty()
                viewModel.adSoyadGuncelle(yeniAd) {
                    renderAccountHeader()
                }
            }
            .show()
    }

    private fun renderProfilePhoto() {
        val path = viewModel.getProfilePhotoPath()
        val file = path?.let { File(it) }
        if (file != null && file.exists()) {
            val bitmap = BitmapFactory.decodeFile(file.absolutePath)
            if (bitmap != null) {
                binding.imgProfilePhoto.setImageBitmap(bitmap)
                binding.imgProfilePhoto.visibility = View.VISIBLE
                binding.imgProfilePlaceholder.visibility = View.GONE
                binding.tvChangePhoto.text = "Fotoğrafı Değiştir"
                return
            }
        }
        binding.imgProfilePhoto.setImageDrawable(null)
        binding.imgProfilePhoto.visibility = View.GONE
        binding.imgProfilePlaceholder.visibility = View.VISIBLE
        binding.tvChangePhoto.text = "Fotoğraf Ekle"
    }

    private fun renderPreferences() {
        binding.switchAutoSync.isChecked = viewModel.otomatikYedeklemeAcik

        val koyuTema = viewModel.koyuTemaAcik
        styleOptionButton(binding.btnThemeLight, !koyuTema)
        styleOptionButton(binding.btnThemeDark, koyuTema)

        val seciliGun = viewModel.bakimAraligiGun
        val gunMap = mapOf(
            7 to binding.btnGun7,
            14 to binding.btnGun14,
            21 to binding.btnGun21,
            30 to binding.btnGun30
        )
        gunMap.forEach { (gun, btn) -> styleOptionButton(btn, gun == seciliGun) }

        val seciliKap = viewModel.varsayilanMaksCerceve
        binding.tvVarsayilanKap.text = "$seciliKap Çerçeve"
        binding.btnKapAzalt.isEnabled = seciliKap > 10
        binding.btnKapAzalt.alpha = if (seciliKap > 10) 1.0f else 0.45f

        binding.switchWeatherAdvice.setOnCheckedChangeListener(null)
        binding.switchWeatherAdvice.isChecked = viewModel.havaDurumuOnerisiAcik
        binding.switchWeatherAdvice.setOnCheckedChangeListener { _, isChecked ->
            viewModel.havaDurumuOnerisiAcik = isChecked
            val msg = if (isChecked) {
                "Hava ve sezon önerisi açıldı (yalnızca internet varken canlı hava çeker)."
            } else {
                "Hava ve sezon önerisi kapatıldı."
            }
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }
    }

    private fun styleOptionButton(button: MaterialButton, selected: Boolean) {
        val amber = ContextCompat.getColor(this, R.color.amber_primary)
        val amberLight = ContextCompat.getColor(this, R.color.amber_light)
        val amberDark = ContextCompat.getColor(this, R.color.amber_primary_dark)
        val stroke = ContextCompat.getColor(this, R.color.neutral_btn_stroke)
        val dark = ContextCompat.getColor(this, R.color.text_dark)
        val surface = ContextCompat.getColor(this, R.color.surface_white)

        if (selected) {
            button.backgroundTintList = ColorStateList.valueOf(amberLight)
            button.setTextColor(amberDark)
            button.iconTint = ColorStateList.valueOf(amberDark)
            button.strokeColor = ColorStateList.valueOf(amber)
        } else {
            button.backgroundTintList = ColorStateList.valueOf(surface)
            button.setTextColor(dark)
            button.iconTint = ColorStateList.valueOf(dark)
            button.strokeColor = ColorStateList.valueOf(stroke)
        }
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        val openPhotoActions = View.OnClickListener { onProfilePhotoClicked() }
        binding.layoutAvatarPicker.setOnClickListener(openPhotoActions)
        binding.tvChangePhoto.setOnClickListener(openPhotoActions)

        binding.layoutAccountName.setOnClickListener {
            showEditNameDialog()
        }

        binding.btnThemeLight.setOnClickListener {
            if (viewModel.koyuTemaAcik) {
                viewModel.koyuTemaAcik = false
            }
        }

        binding.btnThemeDark.setOnClickListener {
            if (!viewModel.koyuTemaAcik) {
                viewModel.koyuTemaAcik = true
            }
        }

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

        binding.btnKapAzalt.setOnClickListener {
            val yeni = (viewModel.varsayilanMaksCerceve - 10).coerceAtLeast(10)
            selectKapasite(yeni)
        }
        binding.btnKapArtir.setOnClickListener {
            val yeni = viewModel.varsayilanMaksCerceve + 10
            selectKapasite(yeni)
        }

        binding.btnExportHivesCsv.setOnClickListener {
            binding.btnExportHivesCsv.isEnabled = false
            viewModel.exportHivesCsv { result ->
                if (isFinishing || isDestroyed) return@exportHivesCsv
                binding.btnExportHivesCsv.isEnabled = true
                result.fold(
                    onSuccess = { showCsvExportReadyDialog(it) },
                    onFailure = {
                        Toast.makeText(this, it.message ?: "CSV oluşturulamadı.", Toast.LENGTH_LONG).show()
                    }
                )
            }
        }

        binding.btnExportHistoryCsv.setOnClickListener {
            binding.btnExportHistoryCsv.isEnabled = false
            viewModel.exportHistoryCsv { result ->
                if (isFinishing || isDestroyed) return@exportHistoryCsv
                binding.btnExportHistoryCsv.isEnabled = true
                result.fold(
                    onSuccess = { showCsvExportReadyDialog(it) },
                    onFailure = {
                        Toast.makeText(this, it.message ?: "Bakım geçmişi CSV oluşturulamadı.", Toast.LENGTH_LONG).show()
                    }
                )
            }
        }

        binding.btnCheckUpdate.setOnClickListener {
            binding.btnCheckUpdate.isEnabled = false
            binding.btnCheckUpdate.text = "Kontrol Ediliyor..."
            playUpdateHelper.checkManually { updateStarted, message, offerStoreFallback ->
                if (isFinishing || isDestroyed) return@checkManually
                binding.btnCheckUpdate.isEnabled = true
                binding.btnCheckUpdate.text = "Güncellemeleri Denetle"
                if (updateStarted || !offerStoreFallback) {
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                } else {
                    MaterialAlertDialogBuilder(this)
                        .setTitle("Uygulama Güncellemesi")
                        .setMessage(message)
                        .setNegativeButton("Kapat", null)
                        .setPositiveButton("Play Store'da Aç") { _, _ ->
                            PlayUpdateHelper.openPlayStoreListing(this)
                        }
                        .show()
                }
            }
        }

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

        binding.btnDeleteAccount.setOnClickListener {
            showDeleteAccountConfirmDialog()
        }
    }

    private fun showDeleteAccountConfirmDialog() {
        val isGuest = viewModel.isGuest()
        val title = if (isGuest) "Tüm Yerel Verileri Sil" else "Hesabı Kalıcı Olarak Sil"
        val message = if (isGuest) {
            "Bu cihazdaki tüm kovanlarınız, bakım kayıtlarınız, sesli notlarınız, profil fotoğrafınız ve hatırlatmalarınız kalıcı olarak silinecektir. Bu işlem geri alınamaz!"
        } else {
            "Firebase hesabınız (${viewModel.currentEmail().orEmpty()}), buluttaki tüm yedekleriniz ve bu cihazdaki tüm kovan/bakım kayıtlarınız, sesli notlarınız ve hatırlatmalarınız KALICI olarak silinecektir. Bu işlem geri alınamaz!"
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setMessage(message)
            .setNegativeButton("Vazgeç", null)
            .setPositiveButton("Kalıcı Olarak Sil") { _, _ ->
                executeAccountDeletion(passwordForReauth = null)
            }
            .show()
    }

    private fun showReauthPasswordForDeleteDialog(reason: String) {
        val input = EditText(this).apply {
            hint = "Mevcut şifreniz"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val container = FrameLayout(this).apply {
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Şifre Doğrulaması Gerekli")
            .setMessage(reason)
            .setView(container)
            .setNegativeButton("İptal", null)
            .setPositiveButton("Doğrula ve Sil") { _, _ ->
                val sifre = input.text?.toString().orEmpty()
                if (sifre.isBlank()) {
                    Toast.makeText(this, "Lütfen şifrenizi girin.", Toast.LENGTH_SHORT).show()
                } else {
                    executeAccountDeletion(passwordForReauth = sifre)
                }
            }
            .show()
    }

    private fun executeAccountDeletion(passwordForReauth: String?) {
        binding.btnDeleteAccount.isEnabled = false
        binding.btnLogout.isEnabled = false
        Toast.makeText(this, "Hesap ve veriler siliniyor...", Toast.LENGTH_SHORT).show()

        viewModel.hesabiVeTumVerileriSil(passwordForReauth) { result ->
            if (isFinishing || isDestroyed) return@hesabiVeTumVerileriSil
            binding.btnDeleteAccount.isEnabled = true
            binding.btnLogout.isEnabled = true

            result.fold(
                onSuccess = {
                    Toast.makeText(
                        this,
                        "Hesabınız ve tüm verileriniz kalıcı olarak silindi.",
                        Toast.LENGTH_LONG
                    ).show()
                    val intent = Intent(this, AuthActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    }
                    startActivity(intent)
                    finish()
                },
                onFailure = { error ->
                    if (error is ReauthRequiredException) {
                        showReauthPasswordForDeleteDialog(
                            error.message ?: "Hesabınızı silmek için şifrenizi tekrar girin."
                        )
                    } else {
                        Toast.makeText(
                            this,
                            error.message ?: "Hesap silinemedi. Lütfen tekrar deneyin.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            )
        }
    }

    private fun onProfilePhotoClicked() {
        val currentPath = viewModel.getProfilePhotoPath()
        val hasPhoto = !currentPath.isNullOrBlank() && File(currentPath).exists()
        if (!hasPhoto) {
            launchPhotoPicker()
            return
        }

        val options = arrayOf("Galeriden Yeni Fotoğraf Seç", "Profil Fotoğrafını Kaldır")
        MaterialAlertDialogBuilder(this)
            .setTitle("Profil Fotoğrafı")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> launchPhotoPicker()
                    1 -> removeProfilePhoto()
                }
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun launchPhotoPicker() {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    private fun removeProfilePhoto() {
        val existingPath = viewModel.getProfilePhotoPath()
        if (!existingPath.isNullOrBlank()) {
            runCatching { File(existingPath).delete() }
        }
        viewModel.setProfilePhotoPath(null)
        renderProfilePhoto()
        Toast.makeText(this, "Profil fotoğrafı kaldırıldı.", Toast.LENGTH_SHORT).show()
    }

    private fun savePickedProfilePhoto(uri: Uri) {
        try {
            val rawBitmap = decodeScaledBitmap(uri, 512) ?: run {
                Toast.makeText(this, "Fotoğraf okunamadı.", Toast.LENGTH_SHORT).show()
                return
            }
            val rotated = applyExifRotation(uri, rawBitmap)
            val square = centerCropSquare(rotated)

            val dir = File(filesDir, "profile_photos").apply { mkdirs() }
            val safeId = viewModel.activeUserId().replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val targetFile = File(dir, "avatar_$safeId.jpg")
            FileOutputStream(targetFile).use { out ->
                square.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }

            if (square !== rotated) square.recycle()
            if (rotated !== rawBitmap) rotated.recycle()
            rawBitmap.recycle()

            viewModel.setProfilePhotoPath(targetFile.absolutePath)
            renderProfilePhoto()
            Toast.makeText(this, "Profil fotoğrafı güncellendi.", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(this, "Profil fotoğrafı kaydedilemedi.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun decodeScaledBitmap(uri: Uri, targetSize: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
        val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
        if (maxDim <= 0) return null

        var sampleSize = 1
        while (maxDim / (sampleSize * 2) >= targetSize) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        }
    }

    private fun applyExifRotation(uri: Uri, bitmap: Bitmap): Bitmap {
        val degrees = runCatching {
            contentResolver.openInputStream(uri)?.use { stream ->
                when (ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        }.getOrDefault(0f)

        if (degrees == 0f) return bitmap
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun centerCropSquare(bitmap: Bitmap): Bitmap {
        val size = minOf(bitmap.width, bitmap.height)
        val x = (bitmap.width - size) / 2
        val y = (bitmap.height - size) / 2
        val cropped = Bitmap.createBitmap(bitmap, x, y, size, size)
        return if (size > 512) {
            val scaled = Bitmap.createScaledBitmap(cropped, 512, 512, true)
            if (cropped !== bitmap) cropped.recycle()
            scaled
        } else {
            cropped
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

    private fun showCsvExportReadyDialog(export: CsvExportResult) {
        MaterialAlertDialogBuilder(this)
            .setTitle("${export.reportTitle} Hazır")
            .setMessage(
                "Dosya: ${export.fileName}\n" +
                    "Kayıt sayısı: ${export.rowCount} satır\n\n" +
                    "UTF-8 Excel uyumlu CSV dosyası internetsiz olarak oluşturuldu. Paylaşabilir veya doğrudan telefonunuza kaydedebilirsiniz."
            )
            .setNegativeButton("Kapat", null)
            .setNeutralButton("Telefona Kaydet") { _, _ ->
                pendingCsvToSave = export
                saveCsvDocumentLauncher.launch(export.fileName)
            }
            .setPositiveButton("Paylaş") { _, _ ->
                shareCsvFile(export)
            }
            .show()
    }

    private fun shareCsvFile(export: CsvExportResult) {
        try {
            val uri = CsvExportHelper.getShareUri(this, export.file)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Kovan Takip - ${export.reportTitle}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, "${export.reportTitle} Paylaş"))
        } catch (_: Exception) {
            Toast.makeText(this, "Paylaşım uygulaması bulunamadı. 'Telefona Kaydet' seçeneğini kullanabilirsiniz.", Toast.LENGTH_LONG).show()
        }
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
