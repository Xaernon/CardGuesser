package com.example.cardguesser.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import cardguesser.shared.generated.resources.Res
import cardguesser.shared.generated.resources.decor_bauble
import cardguesser.shared.generated.resources.decor_cake
import cardguesser.shared.generated.resources.decor_candy
import cardguesser.shared.generated.resources.decor_candy_cane
import cardguesser.shared.generated.resources.decor_christmas_tree
import cardguesser.shared.generated.resources.decor_cookie
import cardguesser.shared.generated.resources.decor_gift
import cardguesser.shared.generated.resources.decor_gift_stack
import cardguesser.shared.generated.resources.decor_gingerbread_man
import cardguesser.shared.generated.resources.decor_holly
import cardguesser.shared.generated.resources.decor_jingle_bells
import cardguesser.shared.generated.resources.decor_lollipop
import cardguesser.shared.generated.resources.decor_north_star
import cardguesser.shared.generated.resources.decor_reindeer
import cardguesser.shared.generated.resources.decor_snowman
import cardguesser.shared.generated.resources.decor_star
import cardguesser.shared.generated.resources.decor_stocking
import cardguesser.shared.generated.resources.decor_tree_pine
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin

/** Menus get the full set (with gentle motion); a round only gets a few still pieces in the corners. */
enum class DecorMode { Menu, Round }

/** Themes that draw decorations. Pictures: "with icons" Clay set (MIT, files/licenses/withicons-LICENSE.txt). */
fun hasDecorations(paletteId: String) = paletteId in setOf("sapin", "noel_rouge", "pain_epices")

/**
 * Christmas decorations drawn behind a screen's content for the three Christmas themes; nothing for
 * the other themes. Purely decorative: no touch handling, no accessibility text.
 */
@Composable
fun ChristmasDecorations(paletteId: String, mode: DecorMode, modifier: Modifier = Modifier) {
    if (!hasDecorations(paletteId)) return
    BoxWithConstraints(modifier.fillMaxSize()) {
        when (mode) {
            DecorMode.Menu -> {
                val time = rememberInfiniteTransition().animateFloat(
                    0f, 1f, infiniteRepeatable(tween(PARTICLE_CYCLE_MILLIS, easing = LinearEasing)),
                )
                val sway = rememberInfiniteTransition().animateFloat(
                    -1f, 1f, infiniteRepeatable(tween(2600), RepeatMode.Reverse),
                )
                when (paletteId) {
                    "sapin" -> SapinMenu(time, sway)
                    "noel_rouge" -> NoelRougeMenu(time, sway)
                    else -> PainEpicesMenu(time)
                }
            }
            DecorMode.Round -> when (paletteId) {
                "sapin" -> Corners(Res.drawable.decor_holly, Res.drawable.decor_holly, 52.dp, mirrorRight = true)
                "noel_rouge" -> Corners(Res.drawable.decor_gift_stack, Res.drawable.decor_gift, 54.dp)
                else -> {
                    Icing(Modifier.windowInsetsPadding(WindowInsets.statusBars).fillMaxWidth().height(22.dp), depth = 0.7f)
                    Corners(Res.drawable.decor_candy_cane, Res.drawable.decor_candy_cane, 48.dp, mirrorRight = true)
                }
            }
        }
    }
}

private const val PARTICLE_CYCLE_MILLIS = 40_000

// ------------------------------------------------------------------ the three menus

@Composable
private fun BoxWithConstraintsScope.SapinMenu(time: State<Float>, sway: State<Float>) {
    Particles(time, count = 46, kind = ParticleKind.Snow)
    val gold = Color(0xFFC9A646)
    Hanging(Res.drawable.decor_bauble, 0.34f, string = 22.dp, size = 36.dp, sway, phase = 0f, gold)
    Hanging(Res.drawable.decor_jingle_bells, 0.52f, string = 8.dp, size = 32.dp, sway, phase = 1.3f, gold)
    Hanging(Res.drawable.decor_bauble, 0.7f, string = 30.dp, size = 34.dp, sway, phase = 2.1f, gold)
    Hanging(Res.drawable.decor_jingle_bells, 0.9f, string = 14.dp, size = 38.dp, sway, phase = 0.6f, gold)
    BottomCluster(
        left = listOf(Res.drawable.decor_christmas_tree to 86.dp, Res.drawable.decor_snowman to 58.dp),
        right = listOf(Res.drawable.decor_holly to 50.dp, Res.drawable.decor_tree_pine to 80.dp),
    )
}

@Composable
private fun BoxWithConstraintsScope.NoelRougeMenu(time: State<Float>, sway: State<Float>) {
    Particles(time, count = 28, kind = ParticleKind.Sparkle)
    Lights(time, Modifier.windowInsetsPadding(WindowInsets.statusBars).fillMaxWidth().height(44.dp))
    val gold = Color(0xFFE6C26A)
    Hanging(Res.drawable.decor_north_star, 0.42f, string = 30.dp, size = 34.dp, sway, phase = 0.4f, gold)
    Hanging(Res.drawable.decor_star, 0.66f, string = 22.dp, size = 30.dp, sway, phase = 1.2f, gold)
    Hanging(Res.drawable.decor_north_star, 0.88f, string = 36.dp, size = 36.dp, sway, phase = 1.9f, gold)
    BottomCluster(
        left = listOf(Res.drawable.decor_gift_stack to 80.dp, Res.drawable.decor_gift to 54.dp),
        right = listOf(Res.drawable.decor_stocking to 56.dp, Res.drawable.decor_reindeer to 82.dp),
    )
}

@Composable
private fun BoxWithConstraintsScope.PainEpicesMenu(time: State<Float>) {
    Particles(time, count = 40, kind = ParticleKind.Sprinkle)
    Icing(Modifier.windowInsetsPadding(WindowInsets.statusBars).fillMaxWidth().height(36.dp), depth = 1f)
    BottomCluster(
        left = listOf(Res.drawable.decor_gingerbread_man to 84.dp, Res.drawable.decor_candy_cane to 60.dp),
        right = listOf(Res.drawable.decor_lollipop to 52.dp, Res.drawable.decor_cake to 78.dp),
        extraRight = Res.drawable.decor_cookie,
        extraLeft = Res.drawable.decor_candy,
    )
}

// ------------------------------------------------------------------ pieces

/** A picture hanging on a thread from the top edge, swaying around the thread's top. */
@Composable
private fun BoxWithConstraintsScope.Hanging(
    picture: DrawableResource,
    xFraction: Float,
    string: Dp,
    size: Dp,
    sway: State<Float>,
    phase: Float,
    threadColor: Color,
) {
    Column(
        Modifier
            .windowInsetsPadding(WindowInsets.statusBars)
            .offset(x = maxWidth * xFraction - size / 2)
            .graphicsLayer {
                // each piece swings a little out of step with the others
                rotationZ = sin(sway.value * (PI / 2).toFloat() + phase) * 5f
                transformOrigin = TransformOrigin(0.5f, 0f)
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.width(1.5.dp).height(string).background(threadColor))
        Image(painterResource(picture), null, Modifier.size(size).offset(y = (-3).dp))
    }
}

/** Two or three pictures grouped in each bottom corner, the first of each list on the outside. */
@Composable
private fun BoxWithConstraintsScope.BottomCluster(
    left: List<Pair<DrawableResource, Dp>>,
    right: List<Pair<DrawableResource, Dp>>,
    extraLeft: DrawableResource? = null,
    extraRight: DrawableResource? = null,
) {
    // Narrow screens get slightly smaller pieces so they don't reach the middle.
    val scale = (min(maxWidth, maxHeight) / 400.dp).coerceIn(0.75f, 1.25f)
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars)) {
        var x = 6.dp
        left.forEach { (pic, size) ->
            Image(painterResource(pic), null, Modifier.align(Alignment.BottomStart).offset(x = x, y = (-4).dp).size(size * scale))
            x += size * scale * 0.82f
        }
        extraLeft?.let {
            Image(painterResource(it), null, Modifier.align(Alignment.BottomStart).offset(x = x - 6.dp, y = (-34).dp * scale).size(30.dp * scale))
        }
        var r = 6.dp
        right.asReversed().forEach { (pic, size) ->
            Image(painterResource(pic), null, Modifier.align(Alignment.BottomEnd).offset(x = -r, y = (-4).dp).size(size * scale))
            r += size * scale * 0.82f
        }
        extraRight?.let {
            Image(painterResource(it), null, Modifier.align(Alignment.BottomEnd).offset(x = -(r - 4.dp), y = (-6).dp).size(40.dp * scale))
        }
    }
}

/** One picture in each bottom corner (rounds). */
@Composable
private fun Corners(left: DrawableResource, right: DrawableResource, size: Dp, mirrorRight: Boolean = false) {
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars)) {
        Image(painterResource(left), null, Modifier.align(Alignment.BottomStart).offset(x = 8.dp, y = (-6).dp).size(size))
        Image(
            painterResource(right), null,
            Modifier.align(Alignment.BottomEnd).offset(x = (-8).dp, y = (-6).dp).size(size)
                .graphicsLayer { if (mirrorRight) scaleX = -1f },
        )
    }
}

/** A string of warm lights across the top, each bulb twinkling at its own pace. */
@Composable
private fun Lights(time: State<Float>, modifier: Modifier) {
    val colors = listOf(Color(0xFFF2C14E), Color(0xFFFFF4D6), Color(0xFFFFB347))
    Canvas(modifier) {
        val segments = (size.width / 52.dp.toPx()).toInt().coerceIn(6, 16)
        val seg = size.width / segments
        val top = 6.dp.toPx()
        val sag = 18.dp.toPx()
        val wire = Path().apply {
            moveTo(0f, top)
            repeat(segments) { i -> quadraticTo(i * seg + seg / 2, top + sag * 2, (i + 1) * seg, top) }
        }
        drawPath(wire, Color(0xFF7A5A1E), style = Stroke(1.5.dp.toPx()))
        val t = time.value
        repeat(segments) { i ->
            val cx = i * seg + seg / 2
            val cy = top + sag  // lowest point of this dip
            val glow = 0.55f + 0.45f * abs(sin((t * 24 + i * 0.37f) * PI.toFloat()))
            drawRect(Color(0xFF7A5A1E), Offset(cx - 2.5.dp.toPx(), cy - 1.dp.toPx()), Size(5.dp.toPx(), 4.dp.toPx()))
            val c = colors[i % colors.size]
            drawCircle(c.copy(alpha = 0.18f * glow), 11.dp.toPx(), Offset(cx, cy + 9.dp.toPx()))
            drawOval(
                c.copy(alpha = glow),
                Offset(cx - 4.5.dp.toPx(), cy + 3.dp.toPx()),
                Size(9.dp.toPx(), 13.dp.toPx()),
            )
        }
    }
}

/** White icing dripping from the top edge. */
@Composable
private fun Icing(modifier: Modifier, depth: Float) {
    Canvas(modifier) { drawIcing(depth) }
}

private fun DrawScope.drawIcing(depth: Float) {
    val step = 20.dp.toPx()
    val base = 10.dp.toPx() * depth
    val path = Path().apply {
        moveTo(0f, 0f)
        lineTo(size.width, 0f)
        lineTo(size.width, base)
        var x = size.width
        var k = 0
        while (x > 0f) {
            val deep = when {
                k % 3 == 0 -> 30.dp.toPx()
                k % 2 == 1 -> 16.dp.toPx()
                else -> 22.dp.toPx()
            } * depth
            quadraticTo(x - step * 0.2f, base, x - step * 0.3f, deep - 6.dp.toPx() * depth)
            quadraticTo(x - step * 0.5f, deep + 2.dp.toPx() * depth, x - step * 0.7f, deep - 6.dp.toPx() * depth)
            quadraticTo(x - step * 0.8f, base, x - step, base)
            x -= step
            k++
        }
        close()
    }
    drawPath(path, Color(0xFFF7EBD3))
}

private enum class ParticleKind { Snow, Sparkle, Sprinkle }

/** Slowly falling particles; positions come from the index, so nothing is stored or allocated per frame. */
@Composable
private fun Particles(time: State<Float>, count: Int, kind: ParticleKind) {
    val sprinkleColors = listOf(
        Color(0xFFE8474F), Color(0xFF3FA35C), Color(0xFFF2C14E), Color(0xFFF7EBD3), Color(0xFF7CC4FF),
    )
    Canvas(Modifier.fillMaxSize()) {
        val t = time.value
        repeat(count) { i ->
            val laps = 1 + i % 3  // a few speeds, so they don't fall as one sheet
            val fx = frac(i * 0.6180339f + 0.13f)
            val fy = frac(i * 0.7548776f + 0.37f + t * laps)
            val wobble = sin((t * laps * 2 + i * 0.7f) * PI.toFloat()) * 10.dp.toPx()
            val p = Offset(fx * size.width + wobble, fy * size.height)
            when (kind) {
                ParticleKind.Snow -> drawCircle(
                    Color.White.copy(alpha = 0.18f + (i % 4) * 0.08f), (1.2f + (i % 3) * 0.7f).dp.toPx(), p,
                )
                ParticleKind.Sprinkle -> rotate(i * 37f + t * 360f * (if (i % 2 == 0) 1 else -1), p) {
                    drawRoundRect(
                        sprinkleColors[i % sprinkleColors.size].copy(alpha = 0.45f),
                        Offset(p.x - 4.5.dp.toPx(), p.y - 1.3.dp.toPx()),
                        Size(9.dp.toPx(), 2.6.dp.toPx()),
                        CornerRadius(1.3.dp.toPx()),
                    )
                }
                ParticleKind.Sparkle -> {
                    val alpha = 0.12f + 0.3f * abs(sin((t * 30 + i * 0.53f) * PI.toFloat()))
                    drawSparkle(p, (3f + (i % 3) * 1.5f).dp.toPx(), Color(0xFFF2C14E).copy(alpha = alpha))
                }
            }
        }
    }
}

/** A four-pointed star. */
private fun DrawScope.drawSparkle(c: Offset, r: Float, color: Color) {
    val w = r * 0.28f
    val path = Path().apply {
        moveTo(c.x, c.y - r)
        quadraticTo(c.x + w * 0.4f, c.y - w * 0.4f, c.x + r, c.y)
        quadraticTo(c.x + w * 0.4f, c.y + w * 0.4f, c.x, c.y + r)
        quadraticTo(c.x - w * 0.4f, c.y + w * 0.4f, c.x - r, c.y)
        quadraticTo(c.x - w * 0.4f, c.y - w * 0.4f, c.x, c.y - r)
        close()
    }
    drawPath(path, color)
}

private fun frac(x: Float) = x - floor(x)
