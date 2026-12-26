package com.ferhat.kovantakip.data.local

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.ferhat.kovantakip.data.remote.WeatherSeasonHelper
import com.ferhat.kovantakip.model.BakimKaydiEntity
import com.ferhat.kovantakip.model.KovanEntity
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToLong

/**
 * CSV dışa aktarmada kovan GPS konum gizliliği düzeyleri.
 * Kovan hırsızlığı riskini önlemek için varsayılan mod [HIDDEN]'dır.
 */
enum class CsvLocationPrivacyMode(
    val title: String,
    val summary: String,
    val allowExternalShare: Boolean
) {
    HIDDEN(
        title = "Konumu Gizle (Önerilen)",
        summary = "GPS koordinatları rapora yazılmaz. Paylaşım ve kaydetme için en güvenli seçenektir.",
        allowExternalShare = true
    ),
    APPROXIMATE(
        title = "Yaklaşık Konum (~1.1 km / İl)",
        summary = "Koordinatlar 2 ondalığa yuvarlanır ve yalnızca en yakın il/bölge yazılır; tam kovan yeri bulunamaz.",
        allowExternalShare = true
    ),
    EXACT_PERSONAL_ONLY(
        title = "Tam GPS (Yalnızca Kişisel Yedek)",
        summary = "Tam koordinatlar dahil edilir; güvenlik gereği 3. parti uygulamalara paylaşım kapatılır, yalnızca cihaza kaydedilebilir.",
        allowExternalShare = false
    )
}

data class CsvExportResult(
    val file: File,
    val fileName: String,
    val rowCount: Int,
    val reportTitle: String,
    val locationPrivacyMode: CsvLocationPrivacyMode = CsvLocationPrivacyMode.HIDDEN,
    val allowExternalShare: Boolean = true
)

/**
 * İnternetsiz (Offline-First) güvenli CSV / Excel dışa aktarma yardımcısı.
 *
 * Güvenlik kontrolleri:
 * - Kovan GPS konumlarını varsayılan olarak gizler ([CsvLocationPrivacyMode.HIDDEN]),
 *   isteğe bağlı olarak ~1.1 km yuvarlanmış yaklaşık konum ([CsvLocationPrivacyMode.APPROXIMATE])
 *   veya yalnızca yerel kayıt için tam konum ([CsvLocationPrivacyMode.EXACT_PERSONAL_ONLY], paylaşım kapalı) üretir.
 * - Excel formül enjeksiyonuna (=, +, -, @, TAB, CR) karşı tüm hücreleri temizler.
 * - UTF-8 BOM + noktalı virgül (;) ayırıcı ile Türkçe Excel ve Google E-Tablolar uyumu sağlar.
 */
object CsvExportHelper {

    private const val DELIMITER = ";"

    fun exportHivesSummaryCsv(
        context: Context,
        kovanlar: List<KovanEntity>,
        bakimlar: List<BakimKaydiEntity>,
        locationPrivacyMode: CsvLocationPrivacyMode = CsvLocationPrivacyMode.HIDDEN
    ): CsvExportResult {
        val suffix = when (locationPrivacyMode) {
            CsvLocationPrivacyMode.HIDDEN -> "konumsuz"
            CsvLocationPrivacyMode.APPROXIMATE -> "yaklasik_konum"
            CsvLocationPrivacyMode.EXACT_PERSONAL_ONLY -> "kisisel_tam_yedek"
        }
        val fileName = "kovan_ozet_${suffix}_${fileTimestamp()}.csv"
        val outFile = createExportFile(context, fileName)
        val csvContent = buildHivesSummaryCsvContent(kovanlar, bakimlar, locationPrivacyMode)

        OutputStreamWriter(FileOutputStream(outFile), StandardCharsets.UTF_8).use { writer ->
            writer.write("\uFEFF")
            writer.write(csvContent)
        }

        return CsvExportResult(
            file = outFile,
            fileName = fileName,
            rowCount = kovanlar.size,
            reportTitle = "Kovan Özet Raporu",
            locationPrivacyMode = locationPrivacyMode,
            allowExternalShare = locationPrivacyMode.allowExternalShare
        )
    }

    internal fun buildHivesSummaryCsvContent(
        kovanlar: List<KovanEntity>,
        bakimlar: List<BakimKaydiEntity>,
        locationPrivacyMode: CsvLocationPrivacyMode = CsvLocationPrivacyMode.HIDDEN
    ): String {
        val bakimSayilari = bakimlar.groupingBy { it.kovanId }.eachCount()
        val sb = StringBuilder()

        val baseHeaders = mutableListOf(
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
            "Toplam Bakım Sayısı"
        )
        when (locationPrivacyMode) {
            CsvLocationPrivacyMode.HIDDEN -> {
                baseHeaders.add("Konum Durumu")
            }
            CsvLocationPrivacyMode.APPROXIMATE -> {
                baseHeaders.add("Yaklaşık Bölge")
                baseHeaders.add("Yaklaşık Enlem (~1.1 km)")
                baseHeaders.add("Yaklaşık Boylam (~1.1 km)")
            }
            CsvLocationPrivacyMode.EXACT_PERSONAL_ONLY -> {
                baseHeaders.add("GPS Enlem")
                baseHeaders.add("GPS Boylam")
            }
        }
        baseHeaders.addAll(
            listOf(
                "Hatırlatma (Gün)",
                "Son Yapılan İşlemler",
                "Son Bakım Notu"
            )
        )

        sb.append(baseHeaders.joinToString(DELIMITER) { csvCell(it) })
        sb.append("\r\n")

        for (k in kovanlar) {
            val row = mutableListOf(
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
                (bakimSayilari[k.kovanId] ?: 0).toString()
            )
            when (locationPrivacyMode) {
                CsvLocationPrivacyMode.HIDDEN -> {
                    row.add(if (k.konumVarMi()) "Kayıtlı (Gizlendi)" else "Kayıt Yok")
                }
                CsvLocationPrivacyMode.APPROXIMATE -> {
                    val lat = k.enlem
                    val lng = k.boylam
                    if (lat != null && lng != null) {
                        val approxLat = roundCoordinateApproximate(lat)
                        val approxLng = roundCoordinateApproximate(lng)
                        val nearestCity = WeatherSeasonHelper.findNearestTurkishCity(lat, lng)
                        val regionText = if (nearestCity != null) {
                            "${nearestCity.name} (${nearestCity.regionLabel})"
                        } else {
                            "Yaklaşık Bölge"
                        }
                        row.add(regionText)
                        row.add(String.format(Locale.US, "%.2f", approxLat))
                        row.add(String.format(Locale.US, "%.2f", approxLng))
                    } else {
                        row.add("Kayıt Yok")
                        row.add("")
                        row.add("")
                    }
                }
                CsvLocationPrivacyMode.EXACT_PERSONAL_ONLY -> {
                    row.add(k.enlem?.let { String.format(Locale.US, "%.6f", it) }.orEmpty())
                    row.add(k.boylam?.let { String.format(Locale.US, "%.6f", it) }.orEmpty())
                }
            }
            row.addAll(
                listOf(
                    if (k.hatirlatmaPeriyotGun > 0) k.hatirlatmaPeriyotGun.toString() else "Kapalı",
                    k.sonYapilanIslemler.orEmpty(),
                    k.sonBakimNotu.orEmpty()
                )
            )

            sb.append(row.joinToString(DELIMITER) { csvCell(it) })
            sb.append("\r\n")
        }
        return sb.toString()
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
            reportTitle = "Bakım Geçmişi Raporu",
            locationPrivacyMode = CsvLocationPrivacyMode.HIDDEN,
            allowExternalShare = true
        )
    }

    /**
     * Koordinatı 2 ondalık basamağa (~1.1 km yarıçap) yuvarlayarak kesin kovan yerini anonimleştirir.
     */
    fun roundCoordinateApproximate(coordinate: Double): Double {
        return (coordinate * 100.0).roundToLong() / 100.0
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

    fun deleteExportFile(file: File) {
        runCatching {
            if (file.exists()) file.delete()
        }
    }

    fun cleanupTempExports(context: Context) {
        runCatching {
            File(context.cacheDir, "exports").listFiles()?.forEach { it.delete() }
        }
    }

    private fun createExportFile(context: Context, fileName: String): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        // Eski geçici CSV dosyalarını gizlilik için temizle
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(3)?.forEach {
            runCatching { it.delete() }
        }
        return File(dir, fileName)
    }

    internal fun csvCell(raw: String): String {
        val cleaned = raw
            .replace("\r\n", " ")
            .replace("\n", " ")
            .replace("\r", " ")
            .replace("\t", " ")
            .trim()
        val first = cleaned.firstOrNull()
        val isDangerousFormulaPrefix = when (first) {
            '=', '@' -> true
            '+', '-' -> cleaned.toDoubleOrNull() == null
            else -> false
        }
        val safe = if (isDangerousFormulaPrefix) "'$cleaned" else cleaned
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
