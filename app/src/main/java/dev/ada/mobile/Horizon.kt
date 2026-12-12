package dev.ada.mobile

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import kotlin.random.Random

/** A small landscape drawn in a 360 × 144 viewport. */
@Composable
internal fun Horizon() {
    val night = MaterialTheme.colorScheme.background.luminance() < .5f
    Canvas(Modifier.fillMaxWidth().aspectRatio(2.5f).clip(MaterialTheme.shapes.large)) {
        scale(size.width / 360f, pivot = Offset.Zero) {
            val random = Random(42)
            drawRect(Brush.verticalGradient(
                if (night) listOf(Color(0xFF19294F), Color(0xFF717EB5), Color(0xFFF2B480))
                else listOf(Color(0xFFBDD7FF), Color(0xFFFFE9C3), Color(0xFFFFBC85)),
                endY = 105f,
            ), size = androidx.compose.ui.geometry.Size(360f, 144f))
            if (night) repeat(48) {
                drawCircle(Color.White.copy(alpha = .7f), random.nextFloat() * .8f,
                    Offset(random.nextFloat() * 360, random.nextFloat() * 64))
            }
            val sun = Offset(213f, 66f)
            drawCircle(Color.White.copy(alpha = .14f), 44f, sun)
            drawCircle(Color.White.copy(alpha = .22f), 35f, sun)
            drawCircle(if (night) Color(0xFFFFEDC8) else Color(0xFFFF955B), 28f, sun)
            fun ridge(color: Long, start: Float, line: Path.() -> Unit) {
                drawPath(Path().apply {
                    moveTo(0f, start)
                    line()
                    lineTo(360f, 145f)
                    lineTo(0f, 145f)
                    close()
                }, Color(color))
            }
            ridge(if (night) 0xFF546696 else 0xFFA2AFE0, 70f) {
                cubicTo(75f, 98f, 100f, 32f, 145f, 61f)
                cubicTo(213f, 107f, 259f, 66f, 360f, 55f)
            }
            ridge(if (night) 0xFF405586 else 0xFF758AC9, 92f) {
                cubicTo(130f, 50f, 156f, 122f, 262f, 73f)
                cubicTo(310f, 50f, 322f, 27f, 360f, 38f)
            }
            ridge(0xFF455FA4, 38f) {
                cubicTo(75f, 53f, 102f, 106f, 220f, 104f)
                cubicTo(272f, 103f, 307f, 65f, 360f, 67f)
            }
            ridge(0xFF283F79, 75f) { cubicTo(115f, 64f, 183f, 176f, 360f, 78f) }
            ridge(0xFF182B56, 127f) { cubicTo(156f, 160f, 270f, 105f, 360f, 83f) }
            repeat(85) {
                val x = 242f + random.nextFloat() * 120f
                val y = 128f - (x - 242f) * .35f
                val h = (x - 236f) * (.08f + random.nextFloat() * .32f)
                drawPath(Path().apply {
                    moveTo(x, y - h)
                    for (side in listOf(1, -1)) {
                        for (i in 1..4) {
                            lineTo(x + side * h * i * .04f, y - h + h * i / 4)
                            lineTo(x + side * h * i * .018f, y - h + h * i / 4)
                        }
                        lineTo(x, y + 5)
                        lineTo(x, y - h)
                    }
                }, Color(0xFF182B56))
            }
            for ((x, y) in listOf(86f to 31f, 104f to 39f, 117f to 24f)) {
                drawPath(Path().apply {
                    moveTo(x - 6, y - 2)
                    quadraticTo(x - 2, y - 2, x, y + 1)
                    quadraticTo(x + 2, y - 3, x + 6, y - 4)
                }, Color(0xFF192F60), style = Stroke(1.35f))
            }
        }
    }
}
