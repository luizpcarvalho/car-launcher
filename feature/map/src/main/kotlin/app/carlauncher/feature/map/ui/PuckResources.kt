package app.carlauncher.feature.map.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path

internal const val PUCK_SIZE_PX = 96
internal const val SELECTED_POINT_SIZE_PX = 28

/** Seta do puck apontando para cima; a rotacao e aplicada no bitmap. */
fun createPuckBitmap(darkTheme: Boolean): Bitmap {
    val size = PUCK_SIZE_PX
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val cx = size / 2f
    val cy = size / 2f
    val radius = size * 0.42f
    val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1565C0.toInt() }
    val ring =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (darkTheme) 0xFFBBDEFB.toInt() else 0xFFFFFFFF.toInt()
            style = Paint.Style.STROKE
            strokeWidth = size * 0.06f
        }
    canvas.drawCircle(cx, cy, radius, body)
    canvas.drawCircle(cx, cy, radius, ring)
    // Seta indicando a direcao de marcha (para cima no bitmap).
    val wingX = radius * 0.38f
    val arrow =
        Path().apply {
            moveTo(cx, cy - radius * 0.55f)
            lineTo(cx - wingX, cy + radius * 0.15f)
            lineTo(cx, cy + radius * 0.15f - radius * 0.18f)
            lineTo(cx + wingX, cy + radius * 0.15f)
            close()
        }
    canvas.drawPath(arrow, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() })
    return bitmap
}

fun createSelectedPointBitmap(): Bitmap {
    val size = SELECTED_POINT_SIZE_PX
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val cx = size / 2f
    canvas.drawCircle(
        cx,
        cx,
        size * 0.36f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE53935.toInt() },
    )
    canvas.drawCircle(
        cx,
        cx,
        size * 0.36f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            style = Paint.Style.STROKE
            strokeWidth = size * 0.12f
        },
    )
    return bitmap
}
