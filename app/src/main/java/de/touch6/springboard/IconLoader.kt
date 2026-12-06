package de.touch6.springboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.util.concurrent.ConcurrentHashMap

/**
 * Sucht für jede App das passende Icon:
 * 1. Theme-Ordner (icons/<paketname>.png oder icons/<App-Name>.png)
 * 2. installiertes Icon-Pack
 * 3. Android-Icon, im Stil der Zeit gerendert (abgerundet, mit Glanz)
 */
class IconLoader(private val context: Context, private val themeManager: ThemeManager) {
    private val cache = ConcurrentHashMap<String, ImageBitmap>()
    @Volatile private var generation = 0
    @Volatile private var theme: ThemeData = ThemeData.EMPTY
    @Volatile private var pack: IconPack? = null
    @Volatile private var matches: Map<String, ThemeMatch> = emptyMap()

    fun configure(theme: ThemeData, pack: IconPack?, matches: Map<String, ThemeMatch>) {
        generation++
        this.theme = theme
        this.pack = pack
        this.matches = matches
        cache.clear()
    }

    fun peek(key: String): ImageBitmap? = cache[key]

    fun load(entry: AppEntry): ImageBitmap {
        cache[entry.key]?.let { return it }
        val gen = generation
        val bitmap = fromTheme(entry) ?: fromPack(entry) ?: fallback(entry)
        val image = bitmap.asImageBitmap()
        if (gen == generation) cache[entry.key] = image
        return image
    }

    private fun fromTheme(entry: AppEntry): Bitmap? {
        val uri = matches[entry.key]?.iconUri ?: return null
        val bmp = themeManager.decode(uri, SIZE, software = true) ?: return null
        val shaped = if (hasOpaqueCorners(bmp)) roundCorners(bmp) else bmp
        return if (matches[entry.key]?.label == "Kalender") drawDate(shaped) else shaped
    }

    /** Wochentag und Tag ins Kalender-Icon schreiben – wie früher, jeden Tag aktuell. */
    private fun drawDate(src: Bitmap): Bitmap {
        val b = src.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(b)
        val w = b.width.toFloat()
        val now = java.util.Date()
        val weekday = java.text.SimpleDateFormat("EEEE", java.util.Locale.getDefault()).format(now)
        val day = java.text.SimpleDateFormat("d", java.util.Locale.getDefault()).format(now)
        val top = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = w * 0.13f
            textAlign = Paint.Align.CENTER
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
            setShadowLayer(w * 0.01f, 0f, -w * 0.008f, 0x66000000)
        }
        c.drawText(weekday, w / 2f, w * 0.185f, top)
        val big = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF2B2B2B.toInt()
            textSize = w * 0.56f
            textAlign = Paint.Align.CENTER
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
            setShadowLayer(w * 0.008f, 0f, w * 0.008f, 0x55FFFFFF)
        }
        c.drawText(day, w / 2f, w * 0.80f, big)
        return b
    }

    /** Eckige Icons (z. B. JPGs ohne Transparenz) bekommen die typischen runden Ecken. */
    private fun hasOpaqueCorners(b: Bitmap): Boolean {
        if (!b.hasAlpha()) return true
        val m = 1
        return listOf(b.getPixel(m, m), b.getPixel(b.width - 1 - m, m), b.getPixel(m, b.height - 1 - m))
            .all { (it ushr 24) > 200 }
    }

    private fun roundCorners(src: Bitmap): Bitmap {
        val s = SIZE
        val sf = s.toFloat()
        val out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val r = sf * 0.175f
        c.clipPath(Path().apply { addRoundRect(0f, 0f, sf, sf, r, r, Path.Direction.CW) })
        c.drawBitmap(src, null, android.graphics.Rect(0, 0, s, s), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    private fun fromPack(entry: AppEntry): Bitmap? =
        pack?.drawableFor(entry.component)?.let { drawableToBitmap(it) }

    private fun fallback(entry: AppEntry): Bitmap {
        val dpi = context.resources.displayMetrics.densityDpi
        return withShadow(glossy(entry.info.getIcon(dpi)))
    }

    /** Verkleinert leicht und setzt einen Schatten darunter – so groß wie typische Theme-Icons. */
    private fun withShadow(icon: Bitmap): Bitmap {
        val s = SIZE
        val sf = s.toFloat()
        val out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val inset = sf * 0.035f
        val rect = RectF(inset, inset * 0.4f, sf - inset, sf - inset * 1.6f)
        val r = rect.width() * 0.175f
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x73000000
            maskFilter = android.graphics.BlurMaskFilter(sf * 0.018f, android.graphics.BlurMaskFilter.Blur.NORMAL)
        }
        c.drawRoundRect(RectF(rect.left, rect.top + sf * 0.02f, rect.right, rect.bottom + sf * 0.02f), r, r, shadow)
        c.drawBitmap(icon, null, rect, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    private fun drawableToBitmap(d: Drawable): Bitmap {
        val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        d.setBounds(0, 0, SIZE, SIZE)
        d.draw(c)
        return bmp
    }

    /** Macht aus einem modernen Android-Icon ein glänzendes Rundquadrat. */
    private fun glossy(d: Drawable): Bitmap {
        val s = SIZE
        val sf = s.toFloat()
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val radius = sf * 0.175f
        val clip = Path().apply { addRoundRect(0f, 0f, sf, sf, radius, radius, Path.Direction.CW) }
        c.save()
        c.clipPath(clip)

        if (d is AdaptiveIconDrawable) {
            // Adaptive Ebenen sind 108dp groß, sichtbar sind die mittleren 72dp.
            val o = (sf * 0.25f).toInt()
            val bg = d.background
            if (bg != null) {
                bg.setBounds(-o, -o, s + o, s + o); bg.draw(c)
            } else c.drawColor(android.graphics.Color.WHITE)
            d.foreground?.let { it.setBounds(-o, -o, s + o, s + o); it.draw(c) }
        } else {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, 0f, 0f, sf, 0xFFFFFFFF.toInt(), 0xFFD8D8D8.toInt(), Shader.TileMode.CLAMP)
            }
            c.drawRect(0f, 0f, sf, sf, bgPaint)
            val inset = (sf * 0.14f).toInt()
            d.setBounds(inset, inset, s - inset, s - inset)
            d.draw(c)
        }

        // Glanzlicht auf der oberen Hälfte
        val gloss = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, sf * 0.5f,
                0xB0FFFFFF.toInt(), 0x26FFFFFF, Shader.TileMode.CLAMP,
            )
        }
        c.drawOval(RectF(-sf * 0.45f, -sf * 0.6f, sf * 1.45f, sf * 0.5f), gloss)
        c.restore()
        return bmp
    }

    companion object {
        const val SIZE = 192
    }
}
