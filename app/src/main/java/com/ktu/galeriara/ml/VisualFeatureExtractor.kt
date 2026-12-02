package com.ktu.galeriara.ml

import android.graphics.Bitmap
import android.graphics.Color
import com.ktu.galeriara.data.db.FloatVectorCodec
import kotlin.math.abs
import kotlin.math.sqrt

data class VisualFeatureResult(
    val dominantColorsTr: List<String>,
    val sceneTagsTr: List<String>,
    val visualSignature: FloatArray
)

/**
 * Yalnızca ön-indeksleme sırasında (fotoğraf başına 1 kez, ~10 ms) çalışan saf Kotlin
 * görsel öznitelik çıkarıcı.
 *
 * Fotoğrafın HSV renk dağılımını, üst/orta/alt bölge kompozisyonunu, parlaklık, kontrast,
 * doygunluk ve sıcaklık profilini çıkararak Türkçe renk/sahne etiketleri ile 32 boyutlu
 * görsel imza vektörü üretir.
 */
object VisualFeatureExtractor {

    private const val SAMPLE_SIZE = 48

    fun extract(bitmap: Bitmap, originalWidth: Int, originalHeight: Int): VisualFeatureResult {
        val scaled = if (bitmap.width != SAMPLE_SIZE || bitmap.height != SAMPLE_SIZE) {
            Bitmap.createScaledBitmap(bitmap, SAMPLE_SIZE, SAMPLE_SIZE, true)
        } else {
            bitmap
        }

        val pixels = IntArray(SAMPLE_SIZE * SAMPLE_SIZE)
        scaled.getPixels(pixels, 0, SAMPLE_SIZE, 0, 0, SAMPLE_SIZE, SAMPLE_SIZE)
        if (scaled !== bitmap) scaled.recycle()

        val hsv = FloatArray(3)
        val total = pixels.size.toFloat()

        // 12 renk kovası + 3 akromatik (siyah, beyaz, gri) + kahverengi = 16 renk kanalı
        val colorBuckets = FloatArray(16)
        // Bölgesel renk/parlaklık metrikleri (üst = gökyüzü, orta = odak, alt = zemin/su)
        var topBlue = 0f
        var topOrangeWarm = 0f
        var topDark = 0f
        var bottomBlue = 0f
        var bottomGreen = 0f
        var bottomWhite = 0f
        var centerRed = 0f
        var centerBrownWarm = 0f
        var centerBrightOrange = 0f
        var purplePinkCount = 0f
        var yellowCount = 0f

        var sumV = 0f
        var sumV2 = 0f
        var sumS = 0f
        var warmCount = 0f
        var coolCount = 0f
        var edgeStrength = 0f

        val third = SAMPLE_SIZE / 3
        val thirdPixels = (third * SAMPLE_SIZE).toFloat()

        for (y in 0 until SAMPLE_SIZE) {
            val rowOffset = y * SAMPLE_SIZE
            for (x in 0 until SAMPLE_SIZE) {
                val px = pixels[rowOffset + x]
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                Color.RGBToHSV(r, g, b, hsv)

                val h = hsv[0] // 0..360
                val s = hsv[1] // 0..1
                val v = hsv[2] // 0..1

                sumV += v
                sumV2 += v * v
                sumS += s

                if (x + 1 < SAMPLE_SIZE) {
                    val rightPx = pixels[rowOffset + x + 1]
                    val dr = abs(r - ((rightPx shr 16) and 0xFF))
                    val dg = abs(g - ((rightPx shr 8) and 0xFF))
                    val db = abs(b - (rightPx and 0xFF))
                    edgeStrength += (dr + dg + db) / 765f
                }

                // Akromatik vs kromatik sınıflandırma
                val isBlack = v < 0.17f
                val isWhite = v > 0.84f && s < 0.16f
                val isGray = !isBlack && !isWhite && s < 0.16f

                when {
                    isBlack -> colorBuckets[12] += 1f
                    isWhite -> colorBuckets[13] += 1f
                    isGray -> colorBuckets[14] += 1f
                    else -> {
                        val isBrown = h in 15f..42f && v in 0.17f..0.55f && s in 0.20f..0.85f
                        if (isBrown) {
                            colorBuckets[15] += 1f
                        } else {
                            val hueBin = ((h / 30f).toInt()).coerceIn(0, 11)
                            colorBuckets[hueBin] += 1f
                        }
                        if (h <= 65f || h >= 315f) warmCount += 1f
                        if (h in 155f..265f) coolCount += 1f
                    }
                }

                val isBlueHue = !isBlack && !isWhite && !isGray && h in 185f..255f && s > 0.22f
                val isGreenHue = !isBlack && !isWhite && !isGray && h in 72f..162f && s > 0.20f
                val isWarmSunset = !isBlack && !isGray && (h <= 48f || h >= 330f) && s > 0.35f && v > 0.35f
                val isRedHue = !isBlack && !isGray && (h <= 14f || h >= 344f) && s > 0.42f && v > 0.25f
                val isPurplePink = !isBlack && !isGray && h in 262f..338f && s > 0.24f
                val isYellowHue = !isBlack && !isGray && h in 44f..68f && s > 0.38f && v > 0.45f

                if (isPurplePink) purplePinkCount += 1f
                if (isYellowHue) yellowCount += 1f

                if (y < third) {
                    if (isBlueHue) topBlue += 1f
                    if (isWarmSunset) topOrangeWarm += 1f
                    if (v < 0.22f) topDark += 1f
                } else if (y >= 2 * third) {
                    if (isBlueHue) bottomBlue += 1f
                    if (isGreenHue) bottomGreen += 1f
                    if (isWhite) bottomWhite += 1f
                } else {
                    if (isRedHue) centerRed += 1f
                    if (h in 15f..42f && v in 0.16f..0.60f && s > 0.22f) centerBrownWarm += 1f
                    if (h in 15f..52f && s > 0.55f && v > 0.58f) centerBrightOrange += 1f
                }
            }
        }

        val meanV = sumV / total
        val stdV = sqrt((sumV2 / total - meanV * meanV).coerceAtLeast(0f))
        val meanS = sumS / total
        val meanEdge = edgeStrength / total

        // Renk oranları
        val redRatio = (colorBuckets[0] + colorBuckets[11] * 0.4f) / total
        val orangeRatio = colorBuckets[1] / total
        val yellowRatio = colorBuckets[2] / total
        val greenRatio = (colorBuckets[3] + colorBuckets[4] + colorBuckets[5] * 0.5f) / total
        val cyanRatio = (colorBuckets[5] * 0.5f + colorBuckets[6]) / total
        val blueRatio = (colorBuckets[7] + colorBuckets[8]) / total
        val purpleRatio = colorBuckets[9] / total
        val pinkRatio = (colorBuckets[10] + colorBuckets[11] * 0.6f) / total
        val blackRatio = colorBuckets[12] / total
        val whiteRatio = colorBuckets[13] / total
        val grayRatio = colorBuckets[14] / total
        val brownRatio = colorBuckets[15] / total

        val colorScores = listOf(
            "kırmızı" to redRatio,
            "turuncu" to orangeRatio,
            "sarı" to yellowRatio,
            "yeşil" to greenRatio,
            "turkuaz" to cyanRatio,
            "mavi" to blueRatio,
            "mor" to purpleRatio,
            "pembe" to pinkRatio,
            "kahverengi" to brownRatio,
            "siyah" to blackRatio,
            "beyaz" to whiteRatio,
            "gri" to grayRatio
        ).sortedByDescending { it.second }

        val dominantColors = colorScores
            .filter { it.second >= 0.085f }
            .take(4)
            .map { it.first }
            .ifEmpty { listOf(colorScores.first().first) }
            .toMutableList()

        // Koyu mavi tonlarda lacivert etiketi ekle
        if (blueRatio > 0.14f && meanV < 0.42f && "lacivert" !in dominantColors) {
            dominantColors.add("lacivert")
        }

        val sceneTags = LinkedHashSet<String>()

        // Aydınlatma & ruh hali
        when {
            meanV < 0.27f || (blackRatio > 0.45f && topDark / thirdPixels > 0.55f) -> {
                sceneTags.addAll(listOf("gece", "karanlık"))
                if (blueRatio > 0.10f) sceneTags.add("lacivert")
            }
            meanV > 0.64f -> {
                sceneTags.addAll(listOf("gündüz", "aydınlık", "parlak"))
            }
            else -> {
                sceneTags.add("gündüz")
            }
        }

        if (meanS < 0.11f && (blackRatio + whiteRatio + grayRatio) > 0.80f) {
            sceneTags.addAll(listOf("siyah beyaz", "monokrom"))
        } else if (meanS > 0.48f) {
            sceneTags.add("canlı renkli")
        }

        val warmRatio = warmCount / total
        val coolRatio = coolCount / total
        if (warmRatio > coolRatio + 0.18f) sceneTags.add("sıcak tonlar")
        if (coolRatio > warmRatio + 0.18f) sceneTags.add("soğuk tonlar")

        // Mekânsal sahne örüntüleri
        val topBlueR = topBlue / thirdPixels
        val topWarmR = topOrangeWarm / thirdPixels
        val botBlueR = bottomBlue / thirdPixels
        val botGreenR = bottomGreen / thirdPixels
        val botWhiteR = bottomWhite / thirdPixels

        if (topWarmR > 0.25f && (orangeRatio + yellowRatio + redRatio) > 0.20f) {
            sceneTags.addAll(listOf("gün batımı", "günbatımı", "akşam", "ufuk"))
        }
        if (topBlueR > 0.24f) {
            sceneTags.addAll(listOf("gökyüzü", "açık hava", "dış mekan"))
        }
        if (botBlueR > 0.22f || (blueRatio + cyanRatio > 0.34f && meanV > 0.32f)) {
            sceneTags.addAll(listOf("deniz", "su", "sahil", "manzara"))
        }
        if (botGreenR > 0.20f || greenRatio > 0.22f) {
            sceneTags.addAll(listOf("doğa", "yeşil alan", "orman", "manzara"))
        }
        if (whiteRatio > 0.32f && (botWhiteR > 0.25f || coolRatio > 0.15f) && meanV > 0.56f) {
            sceneTags.addAll(listOf("kar", "karlı", "kış", "soğuk"))
        }
        if (purplePinkCount / total > 0.14f || (yellowCount / total > 0.16f && greenRatio > 0.10f)) {
            sceneTags.addAll(listOf("çiçek", "bahçe", "bahar"))
        }
        if (meanV < 0.34f && centerBrightOrange / thirdPixels > 0.08f) {
            sceneTags.addAll(listOf("ateş", "sıcak ışık", "kamp"))
        }
        if (brownRatio > 0.20f && centerBrownWarm / thirdPixels > 0.16f) {
            sceneTags.add("sıcak iç mekan")
        }
        if (centerRed / thirdPixels > 0.14f) {
            sceneTags.add("kırmızı odak")
        }
        if (meanEdge > 0.11f && stdV > 0.20f) {
            sceneTags.add("detaylı")
        }

        // En-boy oranı etiketleri
        val aspect = if (originalHeight > 0) originalWidth.toFloat() / originalHeight.toFloat() else 1f
        when {
            aspect > 1.75f -> sceneTags.addAll(listOf("panoramik", "yatay", "manzara"))
            aspect > 1.12f -> sceneTags.add("yatay")
            aspect < 0.85f -> sceneTags.addAll(listOf("dikey", "portre"))
            else -> sceneTags.add("kare")
        }

        // 32 boyutlu normalize görsel imza vektörü
        val rawSig = FloatArray(32)
        for (i in 0 until 16) {
            rawSig[i] = colorBuckets[i] / total
        }
        rawSig[16] = meanV
        rawSig[17] = stdV
        rawSig[18] = meanS
        rawSig[19] = meanEdge
        rawSig[20] = warmRatio
        rawSig[21] = coolRatio
        rawSig[22] = topBlueR
        rawSig[23] = topWarmR
        rawSig[24] = topDark / thirdPixels
        rawSig[25] = botBlueR
        rawSig[26] = botGreenR
        rawSig[27] = botWhiteR
        rawSig[28] = centerRed / thirdPixels
        rawSig[29] = centerBrownWarm / thirdPixels
        rawSig[30] = purplePinkCount / total
        rawSig[31] = yellowCount / total

        return VisualFeatureResult(
            dominantColorsTr = dominantColors,
            sceneTagsTr = sceneTags.toList(),
            visualSignature = FloatVectorCodec.l2Normalize(rawSig)
        )
    }
}
