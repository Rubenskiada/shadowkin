package app.shadowkin.theatre

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import com.pico.spatial.core.ecs.resource.TextureCreateOption
import com.pico.spatial.core.ecs.resource.TextureEncoding
import com.pico.spatial.core.ecs.resource.TextureMipmapMode
import com.pico.spatial.core.ecs.resource.TextureResource
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Procedural textures baked once onto Android Bitmaps and uploaded to UnlitMaterials.
 * Keeps every surface tactile and warmly lit while staying 100% off the PBR shader path.
 */
class TheatreTextures {
    val parchment: TextureResource = upload("parchment", buildParchment())
    val wood: TextureResource = upload("wood", buildWood())
    val cutoutPaper: TextureResource = upload("cutout_paper", buildCutoutPaper())
    val softGlow: TextureResource = upload("soft_glow", buildSoftGlow())
    val lanternPaper: TextureResource = upload("lantern_paper", buildLanternPaper())
    val nightSky: TextureResource = upload("night_sky", buildNightSky())

    private fun upload(name: String, bitmap: Bitmap): TextureResource =
        try {
            TextureResource.create(
                bitmap,
                TextureCreateOption().apply {
                    this.name = "shadowkin_$name"
                    textureEncoding = TextureEncoding.SRGB
                    mipmapMode = TextureMipmapMode.NONE
                },
            )
        } finally {
            bitmap.recycle()
        }

    /** Warm lamp-lit washi parchment with subtle fibers and recessed inner-frame shading. */
    private fun buildParchment(): Bitmap {
        val w = 512
        val h = 340
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Warm radial lantern falloff, slightly right-of-center to match the shoulder lamp.
        paint.shader = RadialGradient(
            w * 0.57f,
            h * 0.45f,
            w * 0.68f,
            intArrayOf(
                Color.rgb(255, 246, 224),
                Color.rgb(247, 232, 198),
                Color.rgb(228, 203, 162),
                Color.rgb(198, 169, 127),
            ),
            floatArrayOf(0f, 0.42f, 0.78f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = null

        // Delicate rice-paper fibers and fine organic speckle.
        val rng = Random(1337)
        paint.style = Paint.Style.STROKE
        for (i in 0 until 420) {
            val x = rng.nextFloat() * w
            val y = rng.nextFloat() * h
            val len = 6f + rng.nextFloat() * 24f
            val angle = rng.nextFloat() * Math.PI.toFloat() * 2f
            val light = rng.nextBoolean()
            paint.color = if (light) Color.argb(26, 255, 252, 242) else Color.argb(18, 152, 120, 82)
            paint.strokeWidth = 0.8f + rng.nextFloat() * 1.1f
            canvas.drawLine(x, y, x + cos(angle) * len, y + sin(angle) * len, paint)
        }
        paint.style = Paint.Style.FILL
        for (i in 0 until 1400) {
            val x = rng.nextFloat() * w
            val y = rng.nextFloat() * h
            paint.color = if (rng.nextBoolean()) Color.argb(14, 255, 250, 238) else Color.argb(14, 130, 98, 64)
            canvas.drawCircle(x, y, 0.7f + rng.nextFloat() * 1.0f, paint)
        }

        // Baked ambient-occlusion border where the paper sits inside the wooden frame.
        val edge = 22f
        val shadowDark = Color.argb(95, 72, 46, 24)
        val shadowClear = Color.argb(0, 72, 46, 24)
        paint.shader = LinearGradient(0f, 0f, 0f, edge, shadowDark, shadowClear, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w.toFloat(), edge, paint)
        paint.shader = LinearGradient(0f, h.toFloat(), 0f, h - edge, shadowDark, shadowClear, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, h - edge, w.toFloat(), h.toFloat(), paint)
        paint.shader = LinearGradient(0f, 0f, edge, 0f, shadowDark, shadowClear, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, edge, h.toFloat(), paint)
        paint.shader = LinearGradient(w.toFloat(), 0f, w - edge, 0f, shadowDark, shadowClear, Shader.TileMode.CLAMP)
        canvas.drawRect(w - edge, 0f, w.toFloat(), h.toFloat(), paint)
        return bmp
    }

    /** Warm walnut wood grain for the handcrafted theatre frame and stand. */
    private fun buildWood(): Bitmap {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            for (x in 0 until size) {
                val nx = x / size.toFloat()
                val ny = y / size.toFloat()
                val wave = sin(ny * 26f + sin(nx * 9f) * 1.6f) * 0.5f + 0.5f
                val fine = sin(ny * 110f + nx * 12f) * 0.5f + 0.5f
                val t = 0.65f * wave + 0.35f * fine
                val r = (74 + t * 38).toInt().coerceIn(0, 255)
                val g = (43 + t * 24).toInt().coerceIn(0, 255)
                val b = (24 + t * 14).toInt().coerceIn(0, 255)
                pixels[y * size + x] = Color.rgb(r, g, b)
            }
        }
        bmp.setPixels(pixels, 0, size, 0, 0, size, size)
        return bmp
    }

    /**
     * Neutral bright paper-craft grain multiplied by each species' base color.
     * Left 86% is crisp handmade paper (front/back faces); right 14% is a darker cut-edge band
     * so extruded 4 mm creature rims read with real 3D paper depth under UnlitMaterial.
     */
    private fun buildCutoutPaper(): Bitmap {
        val size = 256
        val split = (size * 0.86f).toInt()
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Bright neutral face zone (multiplied by species paper color).
        paint.color = Color.rgb(252, 250, 246)
        canvas.drawRect(0f, 0f, split.toFloat(), size.toFloat(), paint)

        // Subtle warm shaded cut-edge zone on the right strip.
        paint.color = Color.rgb(196, 186, 174)
        canvas.drawRect(split.toFloat(), 0f, size.toFloat(), size.toFloat(), paint)

        // Tactile paper fibers across the face zone.
        val rng = Random(2026)
        paint.style = Paint.Style.STROKE
        for (i in 0 until 320) {
            val x = rng.nextFloat() * (split - 4f)
            val y = rng.nextFloat() * size
            val len = 5f + rng.nextFloat() * 16f
            val angle = rng.nextFloat() * Math.PI.toFloat() * 2f
            paint.color = if (rng.nextBoolean()) Color.argb(30, 255, 255, 255) else Color.argb(24, 182, 172, 158)
            paint.strokeWidth = 0.9f + rng.nextFloat() * 0.9f
            canvas.drawLine(x, y, (x + cos(angle) * len).coerceIn(0f, split - 2f), y + sin(angle) * len, paint)
        }
        // Faint horizontal paper-mill laid lines.
        paint.color = Color.argb(14, 170, 160, 146)
        paint.strokeWidth = 1f
        for (y in 0 until size step 12) {
            canvas.drawLine(0f, y.toFloat(), (split - 2).toFloat(), y.toFloat(), paint)
        }
        return bmp
    }

    /** Ribbed warm paper texture for the glowing stage lantern. */
    private fun buildLanternPaper(): Bitmap {
        val size = 128
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(
            0f, 0f, 0f, size.toFloat(),
            intArrayOf(
                Color.rgb(232, 178, 108),
                Color.rgb(255, 232, 174),
                Color.rgb(255, 244, 206),
                Color.rgb(255, 224, 158),
                Color.rgb(220, 162, 96),
            ),
            floatArrayOf(0f, 0.25f, 0.5f, 0.78f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
        paint.shader = null
        paint.color = Color.argb(55, 138, 86, 42)
        paint.strokeWidth = 2f
        for (x in 8 until size step 16) {
            canvas.drawLine(x.toFloat(), 0f, x.toFloat(), size.toFloat(), paint)
        }
        return bmp
    }

    /** Smooth radial alpha falloff (white RGB so tinting works for both golden glows and dark floor shadows). */
    private fun buildSoftGlow(): Bitmap {
        val size = 128
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size * size)
        val half = (size - 1) * 0.5f
        for (y in 0 until size) {
            for (x in 0 until size) {
                val dx = (x - half) / half
                val dy = (y - half) / half
                val r = sqrt(dx * dx + dy * dy).coerceIn(0f, 1f)
                val falloff = (1f - r * r)
                val alpha = (falloff * falloff * 255f).toInt().coerceIn(0, 255)
                pixels[y * size + x] = Color.argb(alpha, 255, 255, 255)
            }
        }
        bmp.setPixels(pixels, 0, size, 0, 0, size, size)
        return bmp
    }

    /** Silky-smooth midnight-velvet gradient dome for Night Theatre dimming (stars are crisp 3D motes). */
    private fun buildNightSky(): Bitmap {
        val w = 128
        val h = 256
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(
                Color.rgb(8, 6, 18),
                Color.rgb(16, 12, 30),
                Color.rgb(24, 17, 36),
                Color.rgb(10, 8, 18),
            ),
            floatArrayOf(0f, 0.45f, 0.68f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        return bmp
    }
}
