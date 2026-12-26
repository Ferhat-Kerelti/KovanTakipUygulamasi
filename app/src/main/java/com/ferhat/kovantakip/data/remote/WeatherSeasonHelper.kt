package com.ferhat.kovantakip.data.remote

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import java.util.Locale

data class BeekeepingCity(
    val code: String,
    val name: String,
    val regionCode: String,
    val regionLabel: String,
    val lat: Double,
    val lng: Double
)

data class LiveWeatherData(
    val temperatureC: Double,
    val windKmh: Double,
    val humidityPercent: Int,
    val precipitationMm: Double,
    val weatherCode: Int,
    val fetchedAtMillis: Long,
    val fromCache: Boolean,
    val cachedCityKey: String
)

data class WeatherSeasonSummary(
    val cityLabel: String,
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
 * İsteğe bağlı şehre/konuma göre hava durumu ve bölgesel arıcılık sezon/ilaçlama rehberi.
 *
 * Offline-First kuralını asla bozmaz:
 * - İnternet yokken hiçbir ağ çağrısı yapmaz; tamamen çevrimdışı aylık/bölgesel arıcılık rehberi sunar.
 * - İnternet varken ücretsiz ve API anahtarı gerektirmeyen Open-Meteo'dan seçilen ilin (veya kovan GPS
 *   konumunun) anlık hava bilgisini çeker ve cihazda önbelleğe alır.
 * - Bal mevsimi ve Varroa ilaçlama zamanı önerisi seçilen ilin ait olduğu arıcılık iklim bölgesine göre üretilir.
 */
object WeatherSeasonHelper {

    private const val PREFS_NAME = "kovan_weather_cache"
    private const val KEY_TEMP = "temp_c"
    private const val KEY_WIND = "wind_kmh"
    private const val KEY_HUMIDITY = "humidity"
    private const val KEY_PRECIP = "precip_mm"
    private const val KEY_WCODE = "weather_code"
    private const val KEY_TIME = "fetched_at"
    private const val KEY_CITY_KEY = "city_key"
    private const val CACHE_TTL_MS = 20 * 60 * 1000L // 20 dk taze önbellek
    private const val MAX_OFFLINE_CACHE_MS = 24 * 60 * 60 * 1000L // 24 saat offline son bilinen hava

    const val CODE_AUTO = "AUTO"

    private const val REG_MARMARA = "MARMARA"
    private const val REG_EGE_AKDENIZ = "EGE_AKDENIZ"
    private const val REG_KARADENIZ = "KARADENIZ"
    private const val REG_IC_ANADOLU = "IC_ANADOLU"
    private const val REG_DOGU_ANADOLU = "DOGU_ANADOLU"
    private const val REG_GUNEYDOGU = "GUNEYDOGU"

    private fun regionName(code: String): String = when (code) {
        REG_MARMARA -> "Marmara"
        REG_EGE_AKDENIZ -> "Ege & Akdeniz"
        REG_KARADENIZ -> "Karadeniz"
        REG_IC_ANADOLU -> "İç Anadolu"
        REG_DOGU_ANADOLU -> "Doğu Anadolu"
        REG_GUNEYDOGU -> "Güneydoğu Anadolu"
        else -> "Türkiye Geneli"
    }

    private fun city(name: String, region: String, lat: Double, lng: Double): BeekeepingCity {
        val code = name
            .uppercase(Locale.forLanguageTag("tr-TR"))
            .replace('Ç', 'C').replace('Ğ', 'G').replace('İ', 'I').replace('I', 'I')
            .replace('Ö', 'O').replace('Ş', 'S').replace('Ü', 'U')
        return BeekeepingCity(
            code = code,
            name = name,
            regionCode = region,
            regionLabel = regionName(region),
            lat = lat,
            lng = lng
        )
    }

    /** Türkiye'nin 81 ili (alfabetik, gerçek merkez koordinatları ve arıcılık iklim bölgesiyle). */
    val CITIES: List<BeekeepingCity> = listOf(
        city("Adana", REG_EGE_AKDENIZ, 37.0000, 35.3213),
        city("Adıyaman", REG_GUNEYDOGU, 37.7648, 38.2786),
        city("Afyonkarahisar", REG_IC_ANADOLU, 38.7507, 30.5567),
        city("Ağrı", REG_DOGU_ANADOLU, 39.7191, 43.0503),
        city("Aksaray", REG_IC_ANADOLU, 38.3687, 34.0370),
        city("Amasya", REG_KARADENIZ, 40.6499, 35.8353),
        city("Ankara", REG_IC_ANADOLU, 39.9334, 32.8597),
        city("Antalya", REG_EGE_AKDENIZ, 36.8969, 30.7133),
        city("Ardahan", REG_DOGU_ANADOLU, 41.1105, 42.7022),
        city("Artvin", REG_KARADENIZ, 41.1828, 41.8183),
        city("Aydın", REG_EGE_AKDENIZ, 37.8560, 27.8416),
        city("Balıkesir", REG_MARMARA, 39.6484, 27.8826),
        city("Bartın", REG_KARADENIZ, 41.6344, 32.3375),
        city("Batman", REG_GUNEYDOGU, 37.8812, 41.1351),
        city("Bayburt", REG_KARADENIZ, 40.2552, 40.2249),
        city("Bilecik", REG_MARMARA, 40.1451, 29.9799),
        city("Bingöl", REG_DOGU_ANADOLU, 38.8855, 40.4966),
        city("Bitlis", REG_DOGU_ANADOLU, 38.4006, 42.1095),
        city("Bolu", REG_KARADENIZ, 40.7350, 31.6061),
        city("Burdur", REG_EGE_AKDENIZ, 37.7203, 30.2908),
        city("Bursa", REG_MARMARA, 40.1885, 29.0610),
        city("Çanakkale", REG_MARMARA, 40.1553, 26.4142),
        city("Çankırı", REG_IC_ANADOLU, 40.6013, 33.6134),
        city("Çorum", REG_KARADENIZ, 40.5506, 34.9556),
        city("Denizli", REG_EGE_AKDENIZ, 37.7765, 29.0864),
        city("Diyarbakır", REG_GUNEYDOGU, 37.9144, 40.2306),
        city("Düzce", REG_KARADENIZ, 40.8438, 31.1565),
        city("Edirne", REG_MARMARA, 41.6771, 26.5557),
        city("Elazığ", REG_DOGU_ANADOLU, 38.6810, 39.2264),
        city("Erzincan", REG_DOGU_ANADOLU, 39.7500, 39.5000),
        city("Erzurum", REG_DOGU_ANADOLU, 39.9043, 41.2679),
        city("Eskişehir", REG_IC_ANADOLU, 39.7767, 30.5206),
        city("Gaziantep", REG_GUNEYDOGU, 37.0662, 37.3833),
        city("Giresun", REG_KARADENIZ, 40.9128, 38.3895),
        city("Gümüşhane", REG_KARADENIZ, 40.4603, 39.4814),
        city("Hakkari", REG_DOGU_ANADOLU, 37.5833, 43.7333),
        city("Hatay", REG_EGE_AKDENIZ, 36.2023, 36.1613),
        city("Iğdır", REG_DOGU_ANADOLU, 39.9167, 44.0333),
        city("Isparta", REG_EGE_AKDENIZ, 37.7648, 30.5566),
        city("İstanbul", REG_MARMARA, 41.0082, 28.9784),
        city("İzmir", REG_EGE_AKDENIZ, 38.4237, 27.1428),
        city("Kahramanmaraş", REG_EGE_AKDENIZ, 37.5858, 36.9371),
        city("Karabük", REG_KARADENIZ, 41.2061, 32.6204),
        city("Karaman", REG_IC_ANADOLU, 37.1759, 33.2287),
        city("Kars", REG_DOGU_ANADOLU, 40.6013, 43.0975),
        city("Kastamonu", REG_KARADENIZ, 41.3887, 33.7827),
        city("Kayseri", REG_IC_ANADOLU, 38.7312, 35.4787),
        city("Kilis", REG_GUNEYDOGU, 36.7184, 37.1212),
        city("Kırıkkale", REG_IC_ANADOLU, 39.8468, 33.5153),
        city("Kırklareli", REG_MARMARA, 41.7333, 27.2167),
        city("Kırşehir", REG_IC_ANADOLU, 39.1425, 34.1709),
        city("Kocaeli", REG_MARMARA, 40.7667, 29.9167),
        city("Konya", REG_IC_ANADOLU, 37.8746, 32.4932),
        city("Kütahya", REG_EGE_AKDENIZ, 39.4167, 29.9833),
        city("Malatya", REG_DOGU_ANADOLU, 38.3552, 38.3095),
        city("Manisa", REG_EGE_AKDENIZ, 38.6191, 27.4289),
        city("Mardin", REG_GUNEYDOGU, 37.3212, 40.7245),
        city("Mersin", REG_EGE_AKDENIZ, 36.8121, 34.6415),
        city("Muğla", REG_EGE_AKDENIZ, 37.2153, 28.3636),
        city("Muş", REG_DOGU_ANADOLU, 38.7432, 41.5064),
        city("Nevşehir", REG_IC_ANADOLU, 38.6244, 34.7239),
        city("Niğde", REG_IC_ANADOLU, 37.9667, 34.6833),
        city("Ordu", REG_KARADENIZ, 40.9839, 37.8764),
        city("Osmaniye", REG_EGE_AKDENIZ, 37.0742, 36.2478),
        city("Rize", REG_KARADENIZ, 41.0201, 40.5234),
        city("Sakarya", REG_MARMARA, 40.7569, 30.3781),
        city("Samsun", REG_KARADENIZ, 41.2867, 36.3300),
        city("Şanlıurfa", REG_GUNEYDOGU, 37.1591, 38.7969),
        city("Siirt", REG_GUNEYDOGU, 37.9333, 41.9500),
        city("Sinop", REG_KARADENIZ, 42.0231, 35.1531),
        city("Şırnak", REG_GUNEYDOGU, 37.5164, 42.4611),
        city("Sivas", REG_IC_ANADOLU, 39.7477, 37.0179),
        city("Tekirdağ", REG_MARMARA, 40.9833, 27.5167),
        city("Tokat", REG_KARADENIZ, 40.3167, 36.5500),
        city("Trabzon", REG_KARADENIZ, 41.0027, 39.7168),
        city("Tunceli", REG_DOGU_ANADOLU, 39.1079, 39.5401),
        city("Uşak", REG_EGE_AKDENIZ, 38.6823, 29.4082),
        city("Van", REG_DOGU_ANADOLU, 38.4891, 43.4089),
        city("Yalova", REG_MARMARA, 40.6500, 29.2667),
        city("Yozgat", REG_IC_ANADOLU, 39.8181, 34.8147),
        city("Zonguldak", REG_KARADENIZ, 41.4564, 31.7987)
    )

    private data class ResolvedLocation(
        val cacheKey: String,
        val cityLabel: String,
        val regionCode: String,
        val regionLabel: String,
        val lat: Double,
        val lng: Double
    )

    fun buildOfflineSummary(
        context: Context,
        selectedCode: String,
        hiveLat: Double?,
        hiveLng: Double?
    ): WeatherSeasonSummary {
        val loc = resolveLocation(selectedCode, hiveLat, hiveLng)
        val cached = loadCachedWeather(context, loc.cacheKey, allowStaleForOffline = true)
        return composeSummary(
            loc = loc,
            weather = cached,
            isOnlineLive = false
        )
    }

    suspend fun fetchOrBuildSummary(
        context: Context,
        selectedCode: String,
        hiveLat: Double?,
        hiveLng: Double?,
        forceRefresh: Boolean = false
    ): WeatherSeasonSummary = withContext(Dispatchers.IO) {
        val loc = resolveLocation(selectedCode, hiveLat, hiveLng)

        if (!NetworkHelper.isOnline(context)) {
            val cached = loadCachedWeather(context, loc.cacheKey, allowStaleForOffline = true)
            return@withContext composeSummary(
                loc = loc,
                weather = cached,
                isOnlineLive = false
            )
        }

        if (!forceRefresh) {
            val freshCache = loadCachedWeather(context, loc.cacheKey, allowStaleForOffline = false)
            if (freshCache != null) {
                return@withContext composeSummary(
                    loc = loc,
                    weather = freshCache,
                    isOnlineLive = true
                )
            }
        }

        val fetched = fetchOpenMeteo(loc.lat, loc.lng, loc.cacheKey)
        if (fetched != null) {
            saveCachedWeather(context, fetched)
            composeSummary(
                loc = loc,
                weather = fetched,
                isOnlineLive = true
            )
        } else {
            val cached = loadCachedWeather(context, loc.cacheKey, allowStaleForOffline = true)
            composeSummary(
                loc = loc,
                weather = cached,
                isOnlineLive = false
            )
        }
    }

    private fun resolveLocation(
        selectedCode: String,
        hiveLat: Double?,
        hiveLng: Double?
    ): ResolvedLocation {
        if (selectedCode != CODE_AUTO) {
            val foundCity = CITIES.firstOrNull { it.code == selectedCode }
            if (foundCity != null) {
                return ResolvedLocation(
                    cacheKey = "CITY_${foundCity.code}",
                    cityLabel = foundCity.name,
                    regionCode = foundCity.regionCode,
                    regionLabel = foundCity.regionLabel,
                    lat = foundCity.lat,
                    lng = foundCity.lng
                )
            }
        }

        // Otomatik mod: Kovanın GPS konumu varsa Türkiye içindeki en yakın ili otomatik eşle
        if (hiveLat != null && hiveLng != null) {
            val nearest = findNearestTurkishCity(hiveLat, hiveLng)
            return if (nearest != null) {
                ResolvedLocation(
                    cacheKey = String.format(Locale.US, "GPS_%.2f_%.2f", hiveLat, hiveLng),
                    cityLabel = "${nearest.name} (GPS)",
                    regionCode = nearest.regionCode,
                    regionLabel = nearest.regionLabel,
                    lat = hiveLat,
                    lng = hiveLng
                )
            } else {
                ResolvedLocation(
                    cacheKey = String.format(Locale.US, "GPS_%.2f_%.2f", hiveLat, hiveLng),
                    cityLabel = "Kovan GPS Konumu",
                    regionCode = REG_IC_ANADOLU,
                    regionLabel = "Genel İklim",
                    lat = hiveLat,
                    lng = hiveLng
                )
            }
        }

        // Ne şehir ne de GPS seçilmişse varsayılan başkent (Ankara)
        return ResolvedLocation(
            cacheKey = "CITY_ANKARA",
            cityLabel = "Ankara (Varsayılan)",
            regionCode = REG_IC_ANADOLU,
            regionLabel = "İç Anadolu",
            lat = 39.9334,
            lng = 32.8597
        )
    }

    fun findNearestTurkishCity(lat: Double, lng: Double): BeekeepingCity? {
        if (lat !in 35.5..42.6 || lng !in 25.4..45.2) return null
        return CITIES.minByOrNull { c ->
            val dLat = c.lat - lat
            val dLng = c.lng - lng
            dLat * dLat + dLng * dLng
        }
    }

    private fun fetchOpenMeteo(lat: Double, lng: Double, cacheKey: String): LiveWeatherData? {
        var conn: HttpURLConnection? = null
        return try {
            // Gizlilik koruması: Open-Meteo'ya tam kovan koordinatı yerine ~1.1 km yuvarlanmış yaklaşık konum gönderilir.
            val urlStr = String.format(
                Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f" +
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
                fromCache = false,
                cachedCityKey = cacheKey
            )
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun saveCachedWeather(context: Context, data: LiveWeatherData) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putFloat(KEY_TEMP, data.temperatureC.toFloat())
            .putFloat(KEY_WIND, data.windKmh.toFloat())
            .putInt(KEY_HUMIDITY, data.humidityPercent)
            .putFloat(KEY_PRECIP, data.precipitationMm.toFloat())
            .putInt(KEY_WCODE, data.weatherCode)
            .putLong(KEY_TIME, data.fetchedAtMillis)
            .putString(KEY_CITY_KEY, data.cachedCityKey)
            .apply()
    }

    private fun loadCachedWeather(
        context: Context,
        expectedCacheKey: String,
        allowStaleForOffline: Boolean
    ): LiveWeatherData? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedKey = prefs.getString(KEY_CITY_KEY, null) ?: return null
        if (savedKey != expectedCacheKey) return null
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
            fromCache = true,
            cachedCityKey = savedKey
        )
    }

    private fun composeSummary(
        loc: ResolvedLocation,
        weather: LiveWeatherData?,
        isOnlineLive: Boolean
    ): WeatherSeasonSummary {
        val month = Calendar.getInstance().get(Calendar.MONTH) + 1 // 1..12
        val monthName = turkishMonthName(month)
        val seasonal = buildRegionalSeasonAdvice(month, loc.regionCode)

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
            "${loc.cityLabel} • $tempInt°C • $desc ($windInt km/s)"
        } else {
            "${loc.cityLabel} • $monthName (${seasonal.phaseLabel})"
        }

        val compactAdvice = if (weather != null) {
            "${loc.regionLabel} — $fieldCheckAdvice ${seasonal.shortTip}"
        } else {
            "${loc.regionLabel} — ${seasonal.shortTip}"
        }

        return WeatherSeasonSummary(
            cityLabel = loc.cityLabel,
            regionLabel = loc.regionLabel,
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
        val isWarmCoast = regionCode == REG_EGE_AKDENIZ || regionCode == REG_GUNEYDOGU
        val isHighland = regionCode == REG_DOGU_ANADOLU
        val isBlackSea = regionCode == REG_KARADENIZ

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
                nectarAdvice = if (regionCode == REG_EGE_AKDENIZ) {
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
