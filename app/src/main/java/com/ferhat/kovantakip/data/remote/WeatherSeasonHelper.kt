package com.ferhat.kovantakip.data.remote

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import java.util.Locale

data class BeekeepingRegion(
    val code: String,
    val label: String,
    val defaultLat: Double,
    val defaultLng: Double
)

data class LiveWeatherData(
    val temperatureC: Double,
    val windKmh: Double,
    val humidityPercent: Int,
    val precipitationMm: Double,
    val weatherCode: Int,
    val fetchedAtMillis: Long,
    val fromCache: Boolean
)

data class WeatherSeasonSummary(
    val regionLabel: String,
    val isOnlineLive: Boolean,
    val weather: LiveWeatherData?,
    val badgeText: String,
    val headline: String,
    val compactAdvice: String,
    val fieldCheckAdvice: String,
    val seasonTitle: String,
    val nectarAdvice: String,
    val treatmentAdvice: String
)

/**
 * İsteğe bağlı hava durumu ve bölgesel arıcılık sezon/ilaçlama rehberi.
 *
 * Offline-First kuralını asla bozmaz:
 * - İnternet yokken hiçbir ağ çağrısı yapmaz; tamamen çevrimdışı aylık/bölgesel arıcılık rehberi sunar.
 * - İnternet varken ücretsiz ve API anahtarı gerektirmeyen Open-Meteo'dan anlık hava bilgisini çeker
 *   ve cihazda önbelleğe alır.
 */
object WeatherSeasonHelper {

    private const val PREFS_NAME = "kovan_weather_cache"
    private const val KEY_TEMP = "temp_c"
    private const val KEY_WIND = "wind_kmh"
    private const val KEY_HUMIDITY = "humidity"
    private const val KEY_PRECIP = "precip_mm"
    private const val KEY_WCODE = "weather_code"
    private const val KEY_TIME = "fetched_at"
    private const val KEY_REGION = "region_label"
    private const val CACHE_TTL_MS = 20 * 60 * 1000L // 20 dk taze önbellek
    private const val MAX_OFFLINE_CACHE_MS = 24 * 60 * 60 * 1000L // 24 saat offline son bilinen hava

    val REGIONS: List<BeekeepingRegion> = listOf(
        BeekeepingRegion("AUTO", "Otomatik (Kovan Konumu / Türkiye)", 39.9334, 32.8597),
        BeekeepingRegion("MARMARA", "Marmara Bölgesi", 40.7667, 29.9167),
        BeekeepingRegion("EGE_AKDENIZ", "Ege & Akdeniz Kıyıları", 38.4237, 27.1428),
        BeekeepingRegion("KARADENIZ", "Karadeniz Bölgesi", 41.0027, 39.7168),
        BeekeepingRegion("IC_ANADOLU", "İç Anadolu Bölgesi", 39.9334, 32.8597),
        BeekeepingRegion("DOGU_ANADOLU", "Doğu Anadolu Yaylaları", 39.9043, 41.2679),
        BeekeepingRegion("GUNEYDOGU", "Güneydoğu Anadolu", 37.9144, 40.2306)
    )

    fun buildOfflineSummary(
        context: Context,
        selectedRegionCode: String,
        hiveLat: Double?,
        hiveLng: Double?
    ): WeatherSeasonSummary {
        val resolved = resolveRegion(selectedRegionCode, hiveLat, hiveLng)
        val cached = loadCachedWeather(context, allowStaleForOffline = true)
        return composeSummary(
            regionCode = resolved.first,
            regionLabel = resolved.second,
            weather = cached,
            isOnlineLive = false
        )
    }

    suspend fun fetchOrBuildSummary(
        context: Context,
        selectedRegionCode: String,
        hiveLat: Double?,
        hiveLng: Double?,
        forceRefresh: Boolean = false
    ): WeatherSeasonSummary = withContext(Dispatchers.IO) {
        val resolved = resolveRegion(selectedRegionCode, hiveLat, hiveLng)
        val regionCode = resolved.first
        val regionLabel = resolved.second
        val targetLat = resolved.third.first
        val targetLng = resolved.third.second

        if (!NetworkHelper.isOnline(context)) {
            val cached = loadCachedWeather(context, allowStaleForOffline = true)
            return@withContext composeSummary(
                regionCode = regionCode,
                regionLabel = regionLabel,
                weather = cached,
                isOnlineLive = false
            )
        }

        if (!forceRefresh) {
            val freshCache = loadCachedWeather(context, allowStaleForOffline = false)
            if (freshCache != null) {
                return@withContext composeSummary(
                    regionCode = regionCode,
                    regionLabel = regionLabel,
                    weather = freshCache,
                    isOnlineLive = true
                )
            }
        }

        val fetched = fetchOpenMeteo(targetLat, targetLng)
        if (fetched != null) {
            saveCachedWeather(context, fetched, regionLabel)
            composeSummary(
                regionCode = regionCode,
                regionLabel = regionLabel,
                weather = fetched,
                isOnlineLive = true
            )
        } else {
            val cached = loadCachedWeather(context, allowStaleForOffline = true)
            composeSummary(
                regionCode = regionCode,
                regionLabel = regionLabel,
                weather = cached,
                isOnlineLive = false
            )
        }
    }

    private fun resolveRegion(
        selectedCode: String,
        hiveLat: Double?,
        hiveLng: Double?
    ): Triple<String, String, Pair<Double, Double>> {
        if (selectedCode != "AUTO") {
            val found = REGIONS.firstOrNull { it.code == selectedCode }
            if (found != null) {
                val lat = hiveLat ?: found.defaultLat
                val lng = hiveLng ?: found.defaultLng
                return Triple(found.code, found.label, Pair(lat, lng))
            }
        }

        if (hiveLat != null && hiveLng != null) {
            val inferred = inferTurkeyRegionFromCoords(hiveLat, hiveLng)
            return if (inferred != null) {
                Triple(inferred.code, inferred.label, Pair(hiveLat, hiveLng))
            } else {
                Triple("GENEL", "Kovan GPS Konumu", Pair(hiveLat, hiveLng))
            }
        }

        return Triple("IC_ANADOLU", "Türkiye Geneli", Pair(39.9334, 32.8597))
    }

    private fun inferTurkeyRegionFromCoords(lat: Double, lng: Double): BeekeepingRegion? {
        // Türkiye coğrafi sınırları yaklaşık [35.8..42.2] enlem, [25.6..44.9] boylam
        if (lat !in 35.8..42.2 || lng !in 25.6..44.9) return null
        val code = when {
            lat >= 40.3 && lng < 30.8 -> "MARMARA"
            lat >= 40.4 && lng >= 30.8 -> "KARADENIZ"
            lat < 38.6 && lng >= 37.5 -> "GUNEYDOGU"
            lng >= 38.2 -> "DOGU_ANADOLU"
            lat < 39.2 && lng < 31.2 -> "EGE_AKDENIZ"
            lat < 37.5 && lng < 37.5 -> "EGE_AKDENIZ"
            else -> "IC_ANADOLU"
        }
        return REGIONS.firstOrNull { it.code == code }
    }

    private fun fetchOpenMeteo(lat: Double, lng: Double): LiveWeatherData? {
        var conn: HttpURLConnection? = null
        return try {
            val urlStr = String.format(
                Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f" +
                    "&current=temperature_2m,relative_humidity_2m,wind_speed_10m,weather_code,precipitation" +
                    "&timezone=auto",
                lat,
                lng
            )
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3_500
                readTimeout = 4_000
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val current = JSONObject(body).optJSONObject("current") ?: return null
            LiveWeatherData(
                temperatureC = current.optDouble("temperature_2m", 15.0),
                windKmh = current.optDouble("wind_speed_10m", 0.0),
                humidityPercent = current.optInt("relative_humidity_2m", 50),
                precipitationMm = current.optDouble("precipitation", 0.0),
                weatherCode = current.optInt("weather_code", 0),
                fetchedAtMillis = System.currentTimeMillis(),
                fromCache = false
            )
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun saveCachedWeather(context: Context, data: LiveWeatherData, regionLabel: String) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putFloat(KEY_TEMP, data.temperatureC.toFloat())
            .putFloat(KEY_WIND, data.windKmh.toFloat())
            .putInt(KEY_HUMIDITY, data.humidityPercent)
            .putFloat(KEY_PRECIP, data.precipitationMm.toFloat())
            .putInt(KEY_WCODE, data.weatherCode)
            .putLong(KEY_TIME, data.fetchedAtMillis)
            .putString(KEY_REGION, regionLabel)
            .apply()
    }

    private fun loadCachedWeather(context: Context, allowStaleForOffline: Boolean): LiveWeatherData? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedAt = prefs.getLong(KEY_TIME, 0L)
        if (savedAt <= 0L) return null
        val age = System.currentTimeMillis() - savedAt
        val limit = if (allowStaleForOffline) MAX_OFFLINE_CACHE_MS else CACHE_TTL_MS
        if (age > limit) return null
        return LiveWeatherData(
            temperatureC = prefs.getFloat(KEY_TEMP, 15f).toDouble(),
            windKmh = prefs.getFloat(KEY_WIND, 0f).toDouble(),
            humidityPercent = prefs.getInt(KEY_HUMIDITY, 50),
            precipitationMm = prefs.getFloat(KEY_PRECIP, 0f).toDouble(),
            weatherCode = prefs.getInt(KEY_WCODE, 0),
            fetchedAtMillis = savedAt,
            fromCache = true
        )
    }

    private fun composeSummary(
        regionCode: String,
        regionLabel: String,
        weather: LiveWeatherData?,
        isOnlineLive: Boolean
    ): WeatherSeasonSummary {
        val month = Calendar.getInstance().get(Calendar.MONTH) + 1 // 1..12
        val monthName = turkishMonthName(month)
        val seasonal = buildRegionalSeasonAdvice(month, regionCode)

        val fieldCheckAdvice = if (weather != null) {
            evaluateFieldCondition(weather)
        } else {
            "İnternet yok — saha kontrolünü mevcut hava şartlarına göre yapın. ${seasonal.shortTip}"
        }

        val badgeText = when {
            isOnlineLive && weather != null -> "Canlı Hava"
            weather != null -> "Önbellek • Offline"
            else -> "Çevrimdışı Rehber"
        }

        val headline = if (weather != null) {
            val tempInt = Math.round(weather.temperatureC).toInt()
            val windInt = Math.round(weather.windKmh).toInt()
            val desc = weatherCodeToTurkish(weather.weatherCode)
            "$tempInt°C • $desc • Rüzgar $windInt km/s"
        } else {
            "$monthName • ${seasonal.phaseLabel}"
        }

        val compactAdvice = if (weather != null) {
            "$regionLabel — $fieldCheckAdvice ${seasonal.shortTip}"
        } else {
            "$regionLabel — ${seasonal.shortTip}"
        }

        return WeatherSeasonSummary(
            regionLabel = regionLabel,
            isOnlineLive = isOnlineLive && weather != null,
            weather = weather,
            badgeText = badgeText,
            headline = headline,
            compactAdvice = compactAdvice,
            fieldCheckAdvice = fieldCheckAdvice,
            seasonTitle = "$monthName • ${seasonal.phaseLabel}",
            nectarAdvice = seasonal.nectarAdvice,
            treatmentAdvice = seasonal.treatmentAdvice
        )
    }

    private fun evaluateFieldCondition(w: LiveWeatherData): String {
        val isRainy = w.precipitationMm > 0.1 || w.weatherCode in 51..99
        return when {
            isRainy -> "Yağışlı hava: Kovan kapağını açmayın, dıştan uçuş tahtasını gözlemleyin."
            w.temperatureC < 12.0 -> "Hava serin (<12°C): Yavru üşümemesi için kovanı açmayın."
            w.windKmh >= 25.0 -> "Rüzgar kuvvetli (${Math.round(w.windKmh)} km/s): Arılar hırçınlaşabilir, bakımı erteleyin."
            w.temperatureC >= 35.0 -> "Yüksek sıcaklık: Gölgelendirme ve temiz su kaynağını kontrol edin."
            else -> "Kovan açma ve rutin saha kontrolü için uygun hava."
        }
    }

    private data class SeasonAdvice(
        val phaseLabel: String,
        val shortTip: String,
        val nectarAdvice: String,
        val treatmentAdvice: String
    )

    private fun buildRegionalSeasonAdvice(month: Int, regionCode: String): SeasonAdvice {
        val isWarmCoast = regionCode == "EGE_AKDENIZ" || regionCode == "GUNEYDOGU"
        val isHighland = regionCode == "DOGU_ANADOLU"
        val isBlackSea = regionCode == "KARADENIZ"

        return when (month) {
            12, 1, 2 -> SeasonAdvice(
                phaseLabel = "Kışlatma Dönemi",
                shortTip = "Kovan açmadan ağırlık/fondan kek kontrolü ve yavrusuz dönem Varroa kontrolü yapın.",
                nectarAdvice = if (isWarmCoast) {
                    "Kıyı şeridinde sıcak günlerde erken polen uçuşu görülebilir; ancak gece soğuklarına karşı bal stoğunu koruyun."
                } else {
                    "Koloniler kış salkımındadır. Kovanı gereksiz açmayın; bal stoğu düşük kovanlara üstten fondan kek takviyesi yapın."
                },
                treatmentAdvice = "Yavrusuz kış dönemi oksalik asit damlatma/buharlaştırma ile Varroa temizliği için en verimli penceredir (etiket dozuna uyun)."
            )

            3, 4 -> SeasonAdvice(
                phaseLabel = "İlkbahar Gelişim & Erken Nektar",
                shortTip = if (isWarmCoast) {
                    "Erken narenciye/bahar nektarı başlıyor; kraliçe yumurta kontrolü ve bal öncesi Varroa takibi yapın."
                } else {
                    "Bahar gelişimi başlıyor; teşvik beslemesi, kraliçe kontrolü ve nektar öncesi Varroa mücadelesi zamanı."
                },
                nectarAdvice = when {
                    isWarmCoast -> "Narenciye, badem ve erken kır çiçekleri nektar akışı başlar; güçlü kolonilerde çerçeve genişletmeye hazırlanın."
                    isHighland -> "Yüksek rakımda bahar geç gelir; ılık günlerde 1:1 şurup/polen keki ile koloni gelişimini destekleyin."
                    else -> "Meyve ağaçları ve erken polen akışı başlar; yavru alanını üşütmeden kontrollü çerçeve ilavesi yapın."
                },
                treatmentAdvice = "Ballık/kat atmadan ÖNCE ilkbahar Varroa kontrolünü ve gerekli ruhsatlı mücadeleyi tamamlayın; nektar akışıyla ilaçlamayı durdurun."
            )

            5, 6 -> SeasonAdvice(
                phaseLabel = "Oğul Kontrolü & Ana Nektar Akışı",
                shortTip = "Haftalık oğul/yüksük kontrolü ve ballık (kat) zamanı; bal sezonunda kimyasal ilaçlama yapmayın.",
                nectarAdvice = when {
                    isBlackSea -> "Kestane ve yayla çiçekleri nektar dönemi; yüksek nem nedeniyle kovan havalandırmasına dikkat edin."
                    isWarmCoast -> "Kekik ve kır çiçeği ana bal akışı yoğunlaşır; kat atarak kraliçeye yumurta alanı açın."
                    isHighland -> "Yayla florası hızla açılır; sıkışan güçlü kovanlarda oğul eğilimini haftalık takip edin."
                    else -> "Ana çiçek/kanola/ayçiçeği nektar dönemine girilir; çerçeveler dolduğunda zamanında ballık (kat) verin."
                },
                treatmentAdvice = "BAL MEVSİMİ UYARISI: Ballık takılıyken kesinlikle kimyasal Varroa ilacı kullanmayın; yalnızca mekanik/erkek arı gözü takibi yapın."
            )

            7, 8 -> SeasonAdvice(
                phaseLabel = "Bal Hasadı & Yaz Bakımı",
                shortTip = "Sırlı peteklerde hasat olgunluğunu kontrol edin; hasat hemen sonrası sonbahar Varroa planını hazırlayın.",
                nectarAdvice = when {
                    isHighland -> "Doğu Anadolu geven ve yayla balı ana akış ve olgunlaşma dönemidir; gölgelendirme ve temiz su sağlayın."
                    isWarmCoast -> "Çiçek balı hasadı sonrası çam balı (basra) bölgelerine göç ve hazırlık dönemi; aşırı sıcakta su eksiltmeyin."
                    else -> "Peteklerin en az 2/3'ü sırlandığında hasat yapın; yağmacılığı önlemek için hasat sonrası uçuş deliğini daraltın."
                },
                treatmentAdvice = "Ballıklar alındıktan hemen sonra (hasat sonrası) sonbahar Varroa mücadelesine gecikmeden geçin; kış arılarını sağlıklı yetiştirin."
            )

            else -> SeasonAdvice( // 9, 10, 11
                phaseLabel = "Sonbahar & Kışa Hazırlık",
                shortTip = "Hasat sonrası Varroa ilaçlaması, kışlık bal/şurup stoğu tamamlama ve zayıf kovan birleştirme dönemi.",
                nectarAdvice = if (regionCode == "EGE_AKDENIZ") {
                    "Ege/Akdeniz'de çam balı hasadı sonrası kolonilere mutlaka temiz çiçek poleni ve kışlık stok dengesi sağlayın."
                } else {
                    "Nektar akışı biter; kışlık besin stoğunu (koyu 2:1 şurup) soğuklar basmadan tamamlayın ve zayıf kolonileri birleştirin."
                },
                treatmentAdvice = "Sonbahar Varroa ilaçlamasını kış salkımı öncesi tamamlayın; nosema riskine karşı kovan içi rutubeti ve havalandırmayı dengeleyin."
            )
        }
    }

    private fun weatherCodeToTurkish(code: Int): String = when (code) {
        0 -> "Açık"
        1, 2 -> "Az Bulutlu"
        3 -> "Çok Bulutlu"
        45, 48 -> "Sisli"
        51, 53, 55, 56, 57 -> "Çiseleme"
        61, 63, 65, 66, 67 -> "Yağmurlu"
        71, 73, 75, 77 -> "Kar Yağışlı"
        80, 81, 82 -> "Sağanak"
        85, 86 -> "Kar Sağanağı"
        95, 96, 99 -> "Fırtınalı"
        else -> "Parçalı Bulutlu"
    }

    private fun turkishMonthName(month: Int): String = when (month) {
        1 -> "Ocak"
        2 -> "Şubat"
        3 -> "Mart"
        4 -> "Nisan"
        5 -> "Mayıs"
        6 -> "Haziran"
        7 -> "Temmuz"
        8 -> "Ağustos"
        9 -> "Eylül"
        10 -> "Ekim"
        11 -> "Kasım"
        else -> "Aralık"
    }
}
