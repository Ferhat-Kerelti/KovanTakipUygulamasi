package com.ferhat.kovantakip.security

import com.ferhat.kovantakip.data.local.CoordinateCrypto
import com.ferhat.kovantakip.data.local.CsvExportHelper
import com.ferhat.kovantakip.data.local.CsvLocationPrivacyMode
import com.ferhat.kovantakip.data.local.EncryptedCoord
import com.ferhat.kovantakip.model.KovanEntity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import javax.crypto.KeyGenerator

/**
 * Kovan GPS koordinat şifreleme (AES-256-GCM) ve güvenli CSV dışa aktarım
 * konum gizliliği birim testleri.
 */
class SecurityHardeningTest {

    @Before
    fun setUp() {
        val keyGen = KeyGenerator.getInstance("AES").apply { init(256) }
        CoordinateCrypto.testKeyOverride = keyGen.generateKey()
    }

    @After
    fun tearDown() {
        CoordinateCrypto.testKeyOverride = null
    }

    @Test
    fun coordinateCrypto_encryptsWithUniqueIvAndDecryptsAccurately() {
        val lat = 39.9255331
        val enc1 = CoordinateCrypto.encrypt(lat)
        val enc2 = CoordinateCrypto.encrypt(lat)

        assertTrue("Şifreli biçim enc:v1: ile başlamalı", enc1.startsWith(CoordinateCrypto.PREFIX_V1))
        assertFalse("Şifreli metin düz koordinatı içermemeli", enc1.contains("39.9255"))
        assertNotEquals("Her şifreleme rastgele benzersiz IV üretmeli", enc1, enc2)

        val dec1 = CoordinateCrypto.decrypt(enc1)
        val dec2 = CoordinateCrypto.decrypt(enc2)
        assertNotNull(dec1)
        assertNotNull(dec2)
        assertEquals(lat, dec1!!, 1e-6)
        assertEquals(lat, dec2!!, 1e-6)
    }

    @Test
    fun coordinateCrypto_rejectsTamperedCiphertext() {
        val enc = CoordinateCrypto.encrypt(38.4192001)
        val flippedLastChar = if (enc.last() == 'a') 'b' else 'a'
        val tampered = enc.dropLast(1) + flippedLastChar

        assertNull("Bozulmuş GCM şifreli metni reddedilmeli", CoordinateCrypto.decrypt(tampered))
    }

    @Test
    fun csvHiddenMode_omitsAllGpsCoordinatesAndAllowsShare() {
        val kovan = sampleHiveWithExactGps()
        val csv = CsvExportHelper.buildHivesSummaryCsvContent(
            kovanlar = listOf(kovan),
            bakimlar = emptyList(),
            locationPrivacyMode = CsvLocationPrivacyMode.HIDDEN
        )

        assertFalse("Gizli modda tam enlem bulunmamalı", csv.contains("39.925533"))
        assertFalse("Gizli modda tam boylam bulunmamalı", csv.contains("32.866287"))
        assertTrue("Gizli modda 'Kayıtlı (Gizlendi)' yazmalı", csv.contains("Kayıtlı (Gizlendi)"))
        assertTrue("Gizli mod dış paylaşıma açık olmalı", CsvLocationPrivacyMode.HIDDEN.allowExternalShare)
    }

    @Test
    fun csvApproximateMode_roundsToApproxOneKmAndHidesExactGps() {
        val kovan = sampleHiveWithExactGps()
        val csv = CsvExportHelper.buildHivesSummaryCsvContent(
            kovanlar = listOf(kovan),
            bakimlar = emptyList(),
            locationPrivacyMode = CsvLocationPrivacyMode.APPROXIMATE
        )

        assertFalse("Yaklaşık modda tam enlem bulunmamalı", csv.contains("39.925533"))
        assertFalse("Yaklaşık modda tam boylam bulunmamalı", csv.contains("32.866287"))
        assertTrue("Yaklaşık modda en yakın il yer almalı", csv.contains("Ankara (İç Anadolu)"))
        assertTrue("Yaklaşık enlem 2 ondalığa yuvarlanmalı", csv.contains("\"39.93\""))
        assertTrue("Yaklaşık boylam 2 ondalığa yuvarlanmalı", csv.contains("\"32.87\""))
        assertTrue("Yaklaşık mod dış paylaşıma açık olmalı", CsvLocationPrivacyMode.APPROXIMATE.allowExternalShare)
    }

    @Test
    fun csvExactMode_blocksExternalSharing() {
        val kovan = sampleHiveWithExactGps()
        val csv = CsvExportHelper.buildHivesSummaryCsvContent(
            kovanlar = listOf(kovan),
            bakimlar = emptyList(),
            locationPrivacyMode = CsvLocationPrivacyMode.EXACT_PERSONAL_ONLY
        )

        assertTrue("Kişisel tam yedekte koordinat bulunmalı", csv.contains("39.925533"))
        assertFalse(
            "Tam GPS koordinatlı raporda dış paylaşım kapalı olmalı",
            CsvLocationPrivacyMode.EXACT_PERSONAL_ONLY.allowExternalShare
        )
    }

    @Test
    fun csvCell_preventsFormulaInjection() {
        assertEquals("\"'=SUM(A1:A5)\"", CsvExportHelper.csvCell("=SUM(A1:A5)"))
        assertEquals("\"'+cmd|'/C calc'!A0\"", CsvExportHelper.csvCell("+cmd|'/C calc'!A0"))
        assertEquals("\"'@HYPERLINK(1)\"", CsvExportHelper.csvCell("@HYPERLINK(1)"))
        assertEquals("\"-12.5\"", CsvExportHelper.csvCell("-12.5"))
    }

    private fun sampleHiveWithExactGps(): KovanEntity {
        return KovanEntity(
            kovanId = "hive-sec-1",
            userId = "user-1",
            kovanNoAdi = "Kovan #1",
            cerceveSayisi = 9,
            maksCerceve = 10,
            enlemSifreli = EncryptedCoord.of(39.925533),
            boylamSifreli = EncryptedCoord.of(32.866287)
        )
    }
}
