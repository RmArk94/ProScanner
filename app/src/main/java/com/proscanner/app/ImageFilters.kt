package com.proscanner.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint

enum class ScanFilter(val label: String) {
    ORIGINAL("Originale"),
    MAGIC_COLOR("Magic Color"),
    BW_SHARP("B&N Nitido"),
    GRAYSCALE("Scala Grigi"),
    HIGH_CONTRAST("Alto Contrasto")
}

object ImageFilters {

    fun applyFilter(source: Bitmap, filter: ScanFilter): Bitmap {
        if (filter == ScanFilter.ORIGINAL) return source

        val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val matrix = ColorMatrix()

        when (filter) {
            ScanFilter.MAGIC_COLOR -> {
                val contrast = 1.35f
                val brightness = -25f
                matrix.set(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, brightness,
                        0f, contrast, 0f, 0f, brightness,
                        0f, 0f, contrast, 0f, brightness,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                val sat = ColorMatrix().apply { setSaturation(1.25f) }
                matrix.postConcat(sat)
            }
            ScanFilter.GRAYSCALE -> {
                matrix.setSaturation(0f)
            }
            ScanFilter.BW_SHARP -> {
                matrix.setSaturation(0f)
                val contrast = 2.4f
                val brightness = -160f
                val contrastMatrix = ColorMatrix(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, brightness,
                        0f, contrast, 0f, 0f, brightness,
                        0f, 0f, contrast, 0f, brightness,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                matrix.postConcat(contrastMatrix)
            }
            ScanFilter.HIGH_CONTRAST -> {
                val contrast = 1.6f
                val brightness = -50f
                matrix.set(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, brightness,
                        0f, contrast, 0f, 0f, brightness,
                        0f, 0f, contrast, 0f, brightness,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }
            ScanFilter.ORIGINAL -> return source
        }

        paint.colorFilter = ColorMatrixColorFilter(matrix)
        canvas.drawBitmap(source, 0f, 0f, paint)
        return result
    }
}
