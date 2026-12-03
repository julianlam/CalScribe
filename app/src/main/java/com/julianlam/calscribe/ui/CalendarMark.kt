package com.julianlam.calscribe.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path

/**
 * Vector recreation of the launcher icon (ic_launcher_foreground.xml on the
 * ic_launcher_background tile), drawn on a [Canvas] so it scales to any size.
 * Coordinates are the icon's 108x108 viewport, scaled to the canvas.
 */
@Composable
fun CalendarMark(modifier: Modifier = Modifier) {
	val navy = Color(0xFF1B1B3A)
	val yellow = Color(0xFFFFC94D)
	val white = Color.White
	Canvas(modifier = modifier) {
		val s = size.minDimension / 108f
		val dx = (size.width - 108f * s) / 2f
		val dy = (size.height - 108f * s) / 2f
		fun px(v: Float) = v * s + dx
		fun py(v: Float) = v * s + dy
		fun roundRect(color: Color, l: Float, t: Float, r: Float, b: Float, cr: Float) {
			drawRoundRect(color, Offset(l, t), Size(r - l, b - t), CornerRadius(cr, cr))
		}

		// Launcher-style navy tile
		val tileR = size.minDimension * 24f / 108f
		drawRoundRect(navy, Offset.Zero, size, CornerRadius(tileR, tileR))

		// Binding rings (the body below covers their lower halves)
		roundRect(white, px(40f), py(26f), px(44f), py(42f), 2f * s)
		roundRect(white, px(62f), py(26f), px(66f), py(42f), 2f * s)

		// Calendar body
		val body = Path().apply {
			addRoundRect(RoundRect(px(31f), py(37f), px(77f), py(73f), 6f * s, 6f * s))
		}
		drawPath(body, white)

		// Header band: clip to the body so a plain rectangle gets the
		// body's rounded top corners and a flat bottom for free.
		drawContext.canvas.save()
		drawContext.canvas.clipPath(body)
		drawRect(yellow, Offset(px(31f), py(37f)), Size(46f * s, 14f * s))
		drawContext.canvas.restore()

		// Date dots
		val dots = listOf(41f to 55f, 54f to 55f, 67f to 55f, 41f to 66f, 54f to 66f)
		dots.forEach { (x, y) -> drawCircle(navy, 3f * s, Offset(px(x), py(y))) }

		// Highlighted date
		drawCircle(yellow, 5f * s, Offset(px(67f), py(66f)))
	}
}
