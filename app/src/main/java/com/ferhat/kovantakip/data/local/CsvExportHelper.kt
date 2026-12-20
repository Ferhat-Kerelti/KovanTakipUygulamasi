package com.ferhat.kovantakip.data.local

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.ferhat.kovantakip.model.BakimKaydiEntity
import com.ferhat.kovantakip.model.KovanEntity
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CsvExportResult(
    val file: File,
    val fileName: String,
    val rowCount: Int,
    val reportTitle: String
)

/**
 * İnternetsiz (Offline-First) CSV / Excel dışa aktarma yardımcısı.
 * UTF-8 BOM + noktalı virgül (;) ayırıcı kullanarak Türkçe karakterlerin (ç, ğ, ı, İ, ö, ş, ü)
 * Microsoft Excel ve Google E-Tablolar'da sütunlara düzgün ayrılmasını sağlar.
 */
object CsvExportHelper {

    private const val DELIMITER = ";"

    fun exportHivesSummaryCsv(
        context: Context,
        kovanlar: List<KovanEntity>,
        bakimlar: List<BakimKaydiEntity>
    ): CsvExportResult {
        val bakimSayilari = bakimlar.groupingBy { it.kovanId }.eachCount()
        val fileName = "kovan_ozet_raporu_${fileTimestamp()}.csv"
        val outFile = createExportFile(context, fileName)

        OutputStreamWriter(FileOutputStream(outFile), StandardCharsets.UTF_8).use { writer ->
            // Excel'in UTF-8 Türkçe karakterleri otomatik tanıması için BOM
            writer.write("\uFEFF")
            writer.write(
                listOf(
                    "Kovan Adı",
                    "Çerçeve",
                    "Maks Çerçeve",
                    "Kraliçe Arı",
                    "Hastalık Durumu",
                    "Hastalık Türü",
                    "Koloni Gücü",
                    "Bal/Polen Stoğu",
                    "Son Bakım Tarihi",
                    "Son Oğul Tarihi",
                    "Toplam Bakım Sayısı",
                    "GPS Enlem",
                    "GPS Boylam",
                    "Hatırlatma (Gün)",
                    "Son Yapılan İşlemler",
                    "Son Bakım Notu"
                ).joinToString(DELIMITER) { csvCell(it) }
            )
            writer.write("\r\n")

            for (k in kovanlar) {
                val row = listOf(
                    k.kovanNoAdi,
                    k.cerceveSayisi.toString(),
                    k.maksCerceve.toString(),
                    if (k.anaAriVarMi) "Var" else "Yok",
                    if (k.hastalikVarMi) "Var" else "Sağlıklı",
                    k.hastalikTuru.orEmpty(),
                    k.koloniGucu,
                    k.balPolenDurumu,
                    formatDateTime(k.sonBakimTarihi),
                    k.sonOgulTarihi?.let { formatDate(it) } ?: "Kayıt Yok",
                    (bakimSayilari[k.kovanId] ?: 0).toString(),
                    k.enlem?.let { String.format(Locale.US, "%.6f", it) }.orEmpty(),
                    k.boylam?.let { String.format(Locale.US, "%.6f", it) }.orEmpty(),
                    if (k.hatirlatmaPeriyotGun > 0) k.hatirlatmaPeriyotGun.toString() else "Kapalı",
                    k.sonYapilanIslemler.orEmpty(),
                    k.sonBakimNotu.orEmpty()
                ).joinToString(DELIMITER) { csvCell(it) }
                writer.write(row)
                writer.write("\r\n")
            }
        }

        return CsvExportResult(
            file = outFile,
            fileName = fileName,
            rowCount = kovanlar.size,
            reportTitle = "Kovan Özet Raporu"
        )
    }

    fun exportInspectionHistoryCsv(
        context: Context,
        kovanlar: List<KovanEntity>,
        bakimlar: List<BakimKaydiEntity>
    ): CsvExportResult {
        val kovanAdHaritasi = kovanlar.associate { it.kovanId to it.kovanNoAdi }
        val siraliBakimlar = bakimlar.sortedByDescending { it.bakimTarihi }
        val fileName = "bakim_gecmisi_raporu_${fileTimestamp()}.csv"
        val outFile = createExportFile(context, fileName)

        OutputStreamWriter(FileOutputStream(outFile), StandardCharsets.UTF_8).use { writer ->
            writer.write("\uFEFF")
            writer.write(
                listOf(
                    "Bakım Tarihi",
                    "Kovan Adı",
                    "Çerçeve",
                    "Kraliçe Arı",
                    "Hastalık",
                    "Hastalık Türü",
                    "Oğul Durumu",
                    "Koloni Gücü",
                    "Bal/Polen Stoğu",
                    "Besleme",
                    "İlaçlama",
                    "Kat İşlemi",
                    "Diğer İşlem",
                    "Bakım Notu"
                ).joinToString(DELIMITER) { csvCell(it) }
            )
            writer.write("\r\n")

            for (b in siraliBakimlar) {
                val kovanAdi = kovanAdHaritasi[b.kovanId] ?: "Silinmiş Kovan"
                val row = listOf(
                    formatDateTime(b.bakimTarihi),
                    kovanAdi,
                    b.cerceveSayisi.toString(),
                    if (b.anaAriDurumu) "Var" else "Yok",
                    if (b.hastalikDurumu) "Var" else "Yok",
                    b.hastalikTuru.orEmpty(),
                    if (b.ogulDurumu) "Var" else "Yok",
                    b.koloniGucu,
                    b.balPolenDurumu,
                    if (b.beslemeYapildiMi) "Evet" else "Hayır",
                    if (b.ilaclamaYapildiMi) "Evet" else "Hayır",
                    if (b.katIslemiYapildiMi) "Evet" else "Hayır",
                    b.digerIslem.orEmpty(),
                    b.bakimNotu.orEmpty()
                ).joinToString(DELIMITER) { csvCell(it) }
                writer.write(row)
                writer.write("\r\n")
            }
        }

        return CsvExportResult(
            file = outFile,
            fileName = fileName,
            rowCount = siraliBakimlar.size,
            reportTitle = "Bakım Geçmişi Raporu"
        )
    }

    fun getShareUri(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun copyToUri(context: Context, sourceFile: File, targetUri: Uri): Boolean {
        return runCatching {
            context.contentResolver.openOutputStream(targetUri)?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out)
                }
            } ?: return false
            true
        }.getOrDefault(false)
    }

    private fun createExportFile(context: Context, fileName: String): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        // Eski geçici CSV dosyalarını 10'dan fazlaysa temizle
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(10)?.forEach {
            runCatching { it.delete() }
        }
        return File(dir, fileName)
    }

    private fun csvCell(raw: String): String {
        val cleaned = raw
            .replace("\r\n", " ")
            .replace("\n", " ")
            .replace("\r", " ")
            .trim()
        val safe = if (cleaned.startsWith("=") || cleaned.startsWith("@")) {
            "'$cleaned"
        } else {
            cleaned
        }
        val escaped = safe.replace("\"", "\"\"")
        return "\"$escaped\""
    }

    private fun fileTimestamp(): String {
        return SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
    }

    private fun formatDateTime(millis: Long): String {
        return SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.forLanguageTag("tr-TR")).format(Date(millis))
    }

    private fun formatDate(millis: Long): String {
        return SimpleDateFormat("dd.MM.yyyy", Locale.forLanguageTag("tr-TR")).format(Date(millis))
    }
}
