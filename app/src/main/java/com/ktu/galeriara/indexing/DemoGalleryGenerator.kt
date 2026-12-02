package com.ktu.galeriara.indexing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import java.util.Random

/**
 * Boş bir emülatör veya test cihazında Türkçe istemle fotoğraf aramayı anında
 * deneyimleyebilmek için 12 farklı görsel sahneden oluşan yerel demo galerisi üretir.
 */
object DemoGalleryGenerator {

    private data class DemoSpec(
        val id: String,
        val fileName: String,
        val album: String,
        val month: Int,
        val hour: Int,
        val draw: (Canvas, Int, Int) -> Unit
    )

    fun generateOrLoadDemoPhotos(context: Context): List<GalleryPhotoCandidate> {
        val dir = File(context.filesDir, "demo_gallery").apply { mkdirs() }
        val specs = demoSpecs()
        val list = ArrayList<GalleryPhotoCandidate>(specs.size)

        for ((idx, spec) in specs.withIndex()) {
            val file = File(dir, spec.fileName)
            val width = 640
            val height = 480
            if (!file.exists() || file.length() < 1024L) {
                val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                spec.draw(canvas, width, height)
                FileOutputStream(file).use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
                }
                bmp.recycle()
            }

            val cal = Calendar.getInstance().apply {
                set(Calendar.YEAR, 2026)
                set(Calendar.MONTH, spec.month)
                set(Calendar.DAY_OF_MONTH, (idx * 2 + 3).coerceAtMost(27))
                set(Calendar.HOUR_OF_DAY, spec.hour)
                set(Calendar.MINUTE, 15)
            }

            list.add(
                GalleryPhotoCandidate(
                    id = "demo_${spec.id}",
                    contentUri = Uri.fromFile(file),
                    displayName = spec.fileName,
                    bucketName = spec.album,
                    dateTakenMillis = cal.timeInMillis,
                    dateModifiedSeconds = file.lastModified() / 1000L,
                    width = width,
                    height = height,
                    isDemo = true
                )
            )
        }
        return list
    }

    fun clearDemoFiles(context: Context) {
        File(context.filesDir, "demo_gallery").deleteRecursively()
    }

    private fun demoSpecs(): List<DemoSpec> = listOf(
        DemoSpec(
            id = "sahil_gun_batimi",
            fileName = "sahilde_gun_batimi.jpg",
            album = "Yaz Tatili",
            month = Calendar.JULY,
            hour = 19,
            draw = { c, w, h ->
                val sky = Paint().apply {
                    shader = LinearGradient(
                        0f, 0f, 0f, h * 0.62f,
                        intArrayOf(Color.rgb(90, 28, 86), Color.rgb(225, 78, 38), Color.rgb(255, 166, 48), Color.rgb(255, 220, 102)),
                        null, Shader.TileMode.CLAMP
                    )
                }
                c.drawRect(0f, 0f, w.toFloat(), h * 0.62f, sky)
                val sun = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 240, 145) }
                c.drawCircle(w * 0.5f, h * 0.56f, 66f, sun)
                val sea = Paint().apply {
                    shader = LinearGradient(
                        0f, h * 0.60f, 0f, h.toFloat(),
                        intArrayOf(Color.rgb(218, 92, 34), Color.rgb(44, 62, 112), Color.rgb(22, 42, 82)),
                        null, Shader.TileMode.CLAMP
                    )
                }
                c.drawRect(0f, h * 0.60f, w.toFloat(), h.toFloat(), sea)
                val reflect = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(175, 255, 198, 72) }
                for (i in 0..8) {
                    val y = h * 0.63f + i * 16f
                    val halfW = (62f - i * 4f).coerceAtLeast(14f)
                    c.drawRoundRect(RectF(w * 0.5f - halfW, y, w * 0.5f + halfW, y + 7f), 4f, 4f, reflect)
                }
            }
        ),
        DemoSpec(
            id = "gece_yildizli",
            fileName = "gece_yildizli_gokyuzu_ay.jpg",
            album = "Gece Çekimleri",
            month = Calendar.AUGUST,
            hour = 23,
            draw = { c, w, h ->
                val bg = Paint().apply {
                    shader = LinearGradient(
                        0f, 0f, 0f, h.toFloat(),
                        intArrayOf(Color.rgb(5, 9, 26), Color.rgb(12, 22, 58), Color.rgb(19, 32, 74)),
                        null, Shader.TileMode.CLAMP
                    )
                }
                c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bg)
                val rng = Random(42)
                val star = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(240, 246, 255) }
                repeat(120) {
                    c.drawCircle(rng.nextFloat() * w, rng.nextFloat() * h * 0.72f, 1.2f + rng.nextFloat() * 2.4f, star)
                }
                val moon = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(245, 240, 210) }
                c.drawCircle(w * 0.76f, h * 0.24f, 46f, moon)
                val cutout = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(9, 17, 44) }
                c.drawCircle(w * 0.79f, h * 0.21f, 40f, cutout)
                val hills = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(8, 12, 24) }
                val path = Path().apply {
                    moveTo(0f, h.toFloat())
                    lineTo(0f, h * 0.76f)
                    lineTo(w * 0.28f, h * 0.64f)
                    lineTo(w * 0.56f, h * 0.75f)
                    lineTo(w * 0.84f, h * 0.66f)
                    lineTo(w.toFloat(), h * 0.74f)
                    lineTo(w.toFloat(), h.toFloat())
                    close()
                }
                c.drawPath(path, hills)
            }
        ),
        DemoSpec(
            id = "yesil_orman_dag",
            fileName = "yesil_orman_ve_daglar.jpg",
            album = "Doğa Yürüyüşü",
            month = Calendar.MAY,
            hour = 13,
            draw = { c, w, h ->
                val sky = Paint().apply {
                    shader = LinearGradient(0f, 0f, 0f, h * 0.45f, Color.rgb(82, 168, 242), Color.rgb(186, 228, 255), Shader.TileMode.CLAMP)
                }
                c.drawRect(0f, 0f, w.toFloat(), h * 0.48f, sky)
                val mountain = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(46, 108, 72) }
                val mPath = Path().apply {
                    moveTo(0f, h * 0.65f)
                    lineTo(w * 0.25f, h * 0.28f)
                    lineTo(w * 0.52f, h * 0.52f)
                    lineTo(w * 0.78f, h * 0.24f)
                    lineTo(w.toFloat(), h * 0.58f)
                    lineTo(w.toFloat(), h.toFloat())
                    lineTo(0f, h.toFloat())
                    close()
                }
                c.drawPath(mPath, mountain)
                val meadow = Paint().apply { color = Color.rgb(52, 152, 62) }
                c.drawRect(0f, h * 0.62f, w.toFloat(), h.toFloat(), meadow)
                val treePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(22, 86, 38) }
                for (x in 40..w step 74) {
                    val tPath = Path().apply {
                        moveTo(x.toFloat(), h * 0.46f)
                        lineTo(x - 30f, h * 0.76f)
                        lineTo(x + 30f, h * 0.76f)
                        close()
                    }
                    c.drawPath(tPath, treePaint)
                }
            }
        ),
        DemoSpec(
            id = "kirmizi_araba",
            fileName = "kirmizi_spor_araba_yol.jpg",
            album = "Otomobiller",
            month = Calendar.JUNE,
            hour = 15,
            draw = { c, w, h ->
                c.drawColor(Color.rgb(212, 224, 236))
                val road = Paint().apply { color = Color.rgb(56, 62, 70) }
                c.drawRect(0f, h * 0.58f, w.toFloat(), h.toFloat(), road)
                val stripe = Paint().apply { color = Color.rgb(245, 212, 66) }
                for (x in 20..w step 110) {
                    c.drawRect(x.toFloat(), h * 0.78f, x + 55f, h * 0.80f, stripe)
                }
                val carRed = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(216, 26, 34) }
                c.drawRoundRect(RectF(w * 0.14f, h * 0.46f, w * 0.86f, h * 0.66f), 26f, 26f, carRed)
                val cabin = Path().apply {
                    moveTo(w * 0.28f, h * 0.48f)
                    lineTo(w * 0.40f, h * 0.31f)
                    lineTo(w * 0.66f, h * 0.31f)
                    lineTo(w * 0.77f, h * 0.48f)
                    close()
                }
                c.drawPath(cabin, carRed)
                val window = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(38, 52, 68) }
                c.drawRoundRect(RectF(w * 0.38f, h * 0.34f, w * 0.66f, h * 0.46f), 10f, 10f, window)
                val tire = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(22, 22, 26) }
                val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(215, 220, 226) }
                c.drawCircle(w * 0.29f, h * 0.66f, 44f, tire)
                c.drawCircle(w * 0.29f, h * 0.66f, 22f, rim)
                c.drawCircle(w * 0.71f, h * 0.66f, 44f, tire)
                c.drawCircle(w * 0.71f, h * 0.66f, 22f, rim)
            }
        ),
        DemoSpec(
            id = "masada_kahve",
            fileName = "masada_sicak_kahve_fincan.jpg",
            album = "Kafe & Yemek",
            month = Calendar.OCTOBER,
            hour = 10,
            draw = { c, w, h ->
                val wood = Paint().apply {
                    shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), Color.rgb(126, 74, 38), Color.rgb(86, 48, 24), Shader.TileMode.CLAMP)
                }
                c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), wood)
                val plate = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(240, 232, 218) }
                c.drawOval(RectF(w * 0.24f, h * 0.64f, w * 0.76f, h * 0.80f), plate)
                val cup = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(248, 242, 232) }
                c.drawRoundRect(RectF(w * 0.33f, h * 0.38f, w * 0.67f, h * 0.72f), 28f, 28f, cup)
                val handle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(248, 242, 232)
                    style = Paint.Style.STROKE
                    strokeWidth = 18f
                }
                c.drawArc(RectF(w * 0.61f, h * 0.45f, w * 0.75f, h * 0.63f), -90f, 180f, false, handle)
                val coffee = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(74, 38, 18) }
                c.drawOval(RectF(w * 0.36f, h * 0.36f, w * 0.64f, h * 0.45f), coffee)
                val steam = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(140, 255, 248, 235)
                    style = Paint.Style.STROKE
                    strokeWidth = 7f
                    strokeCap = Paint.Cap.ROUND
                }
                for (dx in listOf(-32f, 0f, 32f)) {
                    c.drawLine(w * 0.5f + dx, h * 0.30f, w * 0.5f + dx + 10f, h * 0.16f, steam)
                }
            }
        ),
        DemoSpec(
            id = "karli_kis_dagi",
            fileName = "karli_kis_dagi_manzara.jpg",
            album = "Kış Tatili",
            month = Calendar.JANUARY,
            hour = 12,
            draw = { c, w, h ->
                val sky = Paint().apply {
                    shader = LinearGradient(0f, 0f, 0f, h * 0.52f, Color.rgb(122, 182, 236), Color.rgb(225, 242, 255), Shader.TileMode.CLAMP)
                }
                c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), sky)
                val rock = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(142, 166, 192) }
                val m1 = Path().apply {
                    moveTo(0f, h * 0.72f)
                    lineTo(w * 0.34f, h * 0.18f)
                    lineTo(w * 0.70f, h * 0.72f)
                    close()
                }
                c.drawPath(m1, rock)
                val snow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(248, 252, 255) }
                val cap = Path().apply {
                    moveTo(w * 0.34f, h * 0.18f)
                    lineTo(w * 0.19f, h * 0.44f)
                    lineTo(w * 0.28f, h * 0.39f)
                    lineTo(w * 0.35f, h * 0.46f)
                    lineTo(w * 0.42f, h * 0.39f)
                    lineTo(w * 0.50f, h * 0.44f)
                    close()
                }
                c.drawPath(cap, snow)
                c.drawRect(0f, h * 0.66f, w.toFloat(), h.toFloat(), snow)
                val snowFlake = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
                val rng = Random(7)
                repeat(70) {
                    c.drawCircle(rng.nextFloat() * w, rng.nextFloat() * h, 2.5f + rng.nextFloat() * 3f, snowFlake)
                }
            }
        ),
        DemoSpec(
            id = "mavi_deniz_yelkenli",
            fileName = "mavi_deniz_yelkenli_tekne.jpg",
            album = "Yaz Tatili",
            month = Calendar.AUGUST,
            hour = 14,
            draw = { c, w, h ->
                val sky = Paint().apply {
                    shader = LinearGradient(0f, 0f, 0f, h * 0.5f, Color.rgb(42, 145, 240), Color.rgb(154, 218, 252), Shader.TileMode.CLAMP)
                }
                c.drawRect(0f, 0f, w.toFloat(), h * 0.5f, sky)
                val sea = Paint().apply {
                    shader = LinearGradient(0f, h * 0.5f, 0f, h.toFloat(), Color.rgb(12, 118, 198), Color.rgb(6, 72, 146), Shader.TileMode.CLAMP)
                }
                c.drawRect(0f, h * 0.5f, w.toFloat(), h.toFloat(), sea)
                val sail = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
                val sailPath = Path().apply {
                    moveTo(w * 0.50f, h * 0.16f)
                    lineTo(w * 0.50f, h * 0.56f)
                    lineTo(w * 0.68f, h * 0.56f)
                    close()
                }
                c.drawPath(sailPath, sail)
                val hull = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(235, 238, 242) }
                val hullPath = Path().apply {
                    moveTo(w * 0.34f, h * 0.58f)
                    lineTo(w * 0.68f, h * 0.58f)
                    lineTo(w * 0.62f, h * 0.68f)
                    lineTo(w * 0.40f, h * 0.68f)
                    close()
                }
                c.drawPath(hullPath, hull)
            }
        ),
        DemoSpec(
            id = "sari_aycicegi",
            fileName = "sari_aycicegi_tarlasi.jpg",
            album = "Doğa Yürüyüşü",
            month = Calendar.JULY,
            hour = 11,
            draw = { c, w, h ->
                val sky = Paint().apply { color = Color.rgb(112, 192, 248) }
                c.drawRect(0f, 0f, w.toFloat(), h * 0.36f, sky)
                val field = Paint().apply { color = Color.rgb(68, 146, 48) }
                c.drawRect(0f, h * 0.36f, w.toFloat(), h.toFloat(), field)
                val petal = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(252, 206, 22) }
                val core = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(86, 46, 18) }
                for (row in 0..2) {
                    val cy = h * (0.48f + row * 0.18f)
                    for (col in 0..4) {
                        val cx = w * (0.12f + col * 0.19f) + (row % 2) * 26f
                        c.drawCircle(cx, cy, 42f, petal)
                        c.drawCircle(cx, cy, 19f, core)
                    }
                }
            }
        ),
        DemoSpec(
            id = "mor_lavanta",
            fileName = "mor_lavanta_bahcesi_cicek.jpg",
            album = "Bahçe",
            month = Calendar.JUNE,
            hour = 17,
            draw = { c, w, h ->
                val sky = Paint().apply {
                    shader = LinearGradient(0f, 0f, 0f, h * 0.36f, Color.rgb(174, 142, 232), Color.rgb(235, 204, 246), Shader.TileMode.CLAMP)
                }
                c.drawRect(0f, 0f, w.toFloat(), h * 0.38f, sky)
                val base = Paint().apply { color = Color.rgb(92, 54, 152) }
                c.drawRect(0f, h * 0.36f, w.toFloat(), h.toFloat(), base)
                val stripeLight = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(154, 96, 222) }
                val stripeDeep = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(122, 68, 190) }
                for (i in -3..3) {
                    val p = Path().apply {
                        moveTo(w * 0.5f + i * 24f, h * 0.36f)
                        lineTo(w * 0.5f + i * 115f - 28f, h.toFloat())
                        lineTo(w * 0.5f + i * 115f + 28f, h.toFloat())
                        close()
                    }
                    c.drawPath(p, if (i % 2 == 0) stripeLight else stripeDeep)
                }
            }
        ),
        DemoSpec(
            id = "siyah_beyaz_sehir",
            fileName = "siyah_beyaz_sehir_bina_siluet.jpg",
            album = "Şehir & Mimari",
            month = Calendar.NOVEMBER,
            hour = 16,
            draw = { c, w, h ->
                val sky = Paint().apply {
                    shader = LinearGradient(0f, 0f, 0f, h.toFloat(), Color.rgb(228, 228, 228), Color.rgb(142, 142, 142), Shader.TileMode.CLAMP)
                }
                c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), sky)
                val bldgDark = Paint().apply { color = Color.rgb(34, 34, 34) }
                val bldgMid = Paint().apply { color = Color.rgb(72, 72, 72) }
                val win = Paint().apply { color = Color.rgb(235, 235, 235) }
                val heights = listOf(0.32f, 0.22f, 0.42f, 0.16f, 0.36f, 0.26f, 0.44f)
                val bw = w / heights.size.toFloat()
                heights.forEachIndexed { idx, topFrac ->
                    val left = idx * bw + 4f
                    val right = (idx + 1) * bw - 4f
                    val top = h * topFrac
                    c.drawRect(left, top, right, h.toFloat(), if (idx % 2 == 0) bldgDark else bldgMid)
                    var wy = top + 16f
                    while (wy < h - 24f) {
                        c.drawRect(left + 12f, wy, left + 28f, wy + 12f, win)
                        c.drawRect(right - 28f, wy, right - 12f, wy + 12f, win)
                        wy += 28f
                    }
                }
            }
        ),
        DemoSpec(
            id = "pembe_bahar_cicek",
            fileName = "pembe_bahar_cicekleri.jpg",
            album = "Bahçe",
            month = Calendar.APRIL,
            hour = 11,
            draw = { c, w, h ->
                val bg = Paint().apply {
                    shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), Color.rgb(252, 212, 228), Color.rgb(214, 240, 206), Shader.TileMode.CLAMP)
                }
                c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bg)
                val branch = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(92, 62, 44)
                    strokeWidth = 12f
                }
                c.drawLine(0f, h * 0.72f, w.toFloat(), h * 0.28f, branch)
                val blossom = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(245, 112, 168) }
                val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 224, 128) }
                val pts = listOf(0.18f to 0.62f, 0.34f to 0.54f, 0.50f to 0.47f, 0.66f to 0.40f, 0.82f to 0.34f, 0.44f to 0.32f, 0.60f to 0.60f)
                for ((fx, fy) in pts) {
                    val cx = w * fx
                    val cy = h * fy
                    c.drawCircle(cx - 20f, cy, 24f, blossom)
                    c.drawCircle(cx + 20f, cy, 24f, blossom)
                    c.drawCircle(cx, cy - 20f, 24f, blossom)
                    c.drawCircle(cx, cy + 20f, 24f, blossom)
                    c.drawCircle(cx, cy, 12f, inner)
                }
            }
        ),
        DemoSpec(
            id = "kamp_atesi_gece",
            fileName = "kamp_atesi_gece_orman.jpg",
            album = "Kamp",
            month = Calendar.SEPTEMBER,
            hour = 22,
            draw = { c, w, h ->
                c.drawColor(Color.rgb(14, 16, 26))
                val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        w * 0.5f, h * 0.62f, 220f,
                        intArrayOf(Color.argb(220, 255, 148, 32), Color.argb(90, 180, 56, 12), Color.TRANSPARENT),
                        null, Shader.TileMode.CLAMP
                    )
                }
                c.drawCircle(w * 0.5f, h * 0.62f, 220f, glow)
                val log = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(82, 46, 22); strokeWidth = 22f; strokeCap = Paint.Cap.ROUND }
                c.drawLine(w * 0.32f, h * 0.78f, w * 0.68f, h * 0.70f, log)
                c.drawLine(w * 0.32f, h * 0.70f, w * 0.68f, h * 0.78f, log)
                val outerFlame = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(246, 98, 22) }
                val flamePath = Path().apply {
                    moveTo(w * 0.5f, h * 0.28f)
                    cubicTo(w * 0.66f, h * 0.48f, w * 0.64f, h * 0.72f, w * 0.5f, h * 0.74f)
                    cubicTo(w * 0.36f, h * 0.72f, w * 0.34f, h * 0.48f, w * 0.5f, h * 0.28f)
                    close()
                }
                c.drawPath(flamePath, outerFlame)
                val innerFlame = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 224, 72) }
                val innerPath = Path().apply {
                    moveTo(w * 0.5f, h * 0.44f)
                    cubicTo(w * 0.58f, h * 0.56f, w * 0.56f, h * 0.70f, w * 0.5f, h * 0.72f)
                    cubicTo(w * 0.44f, h * 0.70f, w * 0.42f, h * 0.56f, w * 0.5f, h * 0.44f)
                    close()
                }
                c.drawPath(innerPath, innerFlame)
            }
        )
    )
}
