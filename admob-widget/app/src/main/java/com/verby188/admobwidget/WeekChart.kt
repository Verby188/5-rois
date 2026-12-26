package com.verby188.admobwidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint

/**
 * Barres des 7 derniers jours. Les images sont blanches et teintées par le layout, pour que
 * les couleurs suivent le thème clair ou sombre sans redessiner.
 */
object WeekChart {
    private const val BAR = 6f
    private const val GAP = 4f
    private const val HEIGHT = 36f

    /** Dessine seulement les jours retenus par [include] ; l'échelle reste commune. */
    fun draw(context: Context, week: List<Long>, include: (Int) -> Boolean): Bitmap {
        val density = context.resources.displayMetrics.density
        val width = week.size * BAR + (week.size - 1) * GAP
        val bitmap = Bitmap.createBitmap(
            (width * density).toInt(), (HEIGHT * density).toInt(), Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(bitmap).apply { scale(density, density) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val max = week.max().coerceAtLeast(1L)
        week.forEachIndexed { i, micros ->
            if (!include(i)) return@forEachIndexed
            // Un jour à zéro garde un trait visible.
            val height = (HEIGHT * micros / max).coerceIn(2f, HEIGHT)
            val left = i * (BAR + GAP)
            canvas.drawRoundRect(left, HEIGHT - height, left + BAR, HEIGHT, 2f, 2f, paint)
        }
        return bitmap
    }
}
