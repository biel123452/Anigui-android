package moe.twicestans.anigui.android.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

internal enum class JourneyLighting(val label: String) {
    APP("Tema do app"), DAY("Dia"), NIGHT("Noite");

    fun isDark(appDark: Boolean): Boolean = this == NIGHT || (this == APP && appDark)
}

internal val JourneyNightPalette = ColorFilter.tint(Color(0xFF7895C5), BlendMode.Modulate)
internal val JourneyNightActors = ColorFilter.tint(Color(0xFFBAC8EC), BlendMode.Modulate)

/** Decoration coordinates are tied to their world chunk; the clock only moves the animals and light. */
internal fun DrawScope.drawLivingScenery(
    chunk: JourneyChunk, terrain: String, water: Boolean, time: Long, rain: Float, dark: Boolean,
) {
    val left = chunk.x.roundToInt()
    val width = chunk.width.roundToInt()
    val visible = 308
    val seed = chunk.sceneId * 31
    val plantLife = terrain in setOf("forest", "meadow", "lake", "coast", "swamp")
    val settlement = !plantLife || water || terrain == "forest"
    fun px(x: Int, y: Int, w: Int, h: Int, c: Color) {
        drawRect(c, Offset(x.toFloat(), y.toFloat()), Size(w.toFloat(), h.toFloat()))
    }
    fun shade(day: Long, night: Long) = Color(if (dark) night else day)

    // The verge sits above the walking surface and the puddles are drawn on it.
    for (localX in 22 until width - 16 step 26) {
        val x = left + localX
        if (x !in -32..visible + 12) continue
        val n = localX + seed
        val grass = shade(0xFF43785A, 0xFF335D5F)
        val tip = shade(0xFF82AB64, 0xFF5D937D)
        val sway = (n + time / 310).rem(3).toInt() - 1
        if (plantLife) {
            for (i in 0..2) {
                val base = x + i * 3
                val height = 2 + (n + i) % 4
                px(base, 126 - height, 2, height, grass)
                px(base + sway, 125 - height, 1, 2, tip)
            }
        }
        if ((rain > .12f || water) && (n / 26) % 4 == 0) {
            px(x + 10, 128, 16, 2, shade(0xFF749FAD, 0xFF486986))
            px(x + 12, 127, 11, 1, shade(0xFFB8D3D8, 0xFF789BB2))
            if (rain > .12f) {
                val ring = (time / 125 + n).rem(7).toInt()
                px(x + 17 - ring / 2, 129, 2 + ring, 1,
                    shade(0xFFEDF5DE, 0xFFA1CBE0).copy(alpha = 1f - ring / 8f))
            }
        }
    }

    for (localX in 124 until width - 26 step 144) {
        val x = left + localX
        if (x !in -24..visible + 24) continue
        val n = localX + seed
        val flicker = .9f + sin((time % 2400) * PI / 1200 + n).toFloat() * .1f
        if (settlement) {
            val wood = shade(0xFF65495B, 0xFF3A384F)
            val paper = shade(0xFFE2AB86, 0xFFFFCE80)
            val urban = terrain == "city" || terrain == "space"
            if (dark) {
                val glow = Offset(x + 2f, 108f)
                drawCircle(paper.copy(alpha = .09f * flicker), 13f, glow)
                drawCircle(paper.copy(alpha = .17f * flicker), 8f, glow)
                px(x - 9, 126, 19, 2, paper.copy(alpha = .28f * flicker))
            }
            px(x - 5, 104, 2, 22, wood)
            px(x - 6, 102, 14, 2, wood)
            px(x - 2, 104, 9, 8, paper)
            px(x, 106, 5, 4, if (urban && dark) Color(0xFFB0ECFF) else lerp(paper, Color.White, .38f))
            px(x - 3, 111, 11, 2, wood)
        }
        if (!water) continue
        val wave = (time + n * 47L) % 3600
        for (i in 0..5) {
            val shimmer = ((time / 130 + n + i * 7) % 13).toInt()
            val y = 113 + i
            px(x - 21 + (i * 11 + shimmer) % 44, y, 2 + shimmer / 2, 1,
                shade(0xFFE3DBAA, 0xFF9ACEE0).copy(alpha = .45f))
        }
        // A fish swims just below the surface; the frog hops near the reeds.
        val fishX = x - 16 + (wave / 160).toInt()
        val fishY = 117 + (wave / 470 % 3).toInt()
        px(fishX, fishY, 5, 2, shade(0xFFDBA481, 0xFF8E879F))
        px(fishX - 2, fishY - 1, 2, 3, shade(0xFF9B716D, 0xFF626B8E))
        px(fishX + 4, fishY, 1, 1, shade(0xFF674B60, 0xFF3A4A66))
        val hop = if (wave < 480) (sin(wave * PI / 480) * 6).roundToInt() else 0
        val frogY = 123 - hop
        px(x + 13, frogY, 8, 3, shade(0xFF679350, 0xFF407E72))
        px(x + 16, frogY - 2, 4, 2, shade(0xFFA0CC70, 0xFF67AE8C))
        px(x + 19, frogY - 2, 1, 1, shade(0xFF333E44, 0xFFD2D5A0))
    }
}
