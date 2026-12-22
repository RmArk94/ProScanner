package com.proscanner.app

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PdfAndExportHelper {

    private const val A4_WIDTH = 1240
    private const val A4_HEIGHT = 1754

    /**
     * Ruota automaticamente in orizzontale fronte e retro e li impagina
     * proporzionati e centrati su un unico foglio A4 bianco.
     */
    fun combineIdCardOnSinglePage(front: Bitmap, back: Bitmap): Bitmap {
        val frontLandscape = ensureLandscape(front)
        val backLandscape = ensureLandscape(back)

        val page = Bitmap.createBitmap(A4_WIDTH, A4_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(page)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

        // Dimensioni proporzionate stile documento su A4 (circa 72% larghezza foglio)
        val maxCardWidth = A4_WIDTH * 0.72f
        val maxCardHeight = A4_HEIGHT * 0.34f

        val topCenterY = A4_HEIGHT * 0.28f
        val bottomCenterY = A4_HEIGHT * 0.72f

        drawCenteredAt(canvas, frontLandscape, topCenterY, maxCardWidth, maxCardHeight, paint)
        drawCenteredAt(canvas, backLandscape, bottomCenterY, maxCardWidth, maxCardHeight, paint)

        return page
    }

    private fun ensureLandscape(bmp: Bitmap): Bitmap {
        if (bmp.width >= bmp.height) return bmp
        val matrix = Matrix().apply { postRotate(90f) }
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
    }

    private fun drawCenteredAt(
        canvas: Canvas,
        bmp: Bitmap,
        centerY: Float,
        maxW: Float,
        maxH: Float,
        paint: Paint
    ) {
        val scale = minOf(maxW / bmp.width.toFloat(), maxH / bmp.height.toFloat())
        val dstW = bmp.width * scale
        val dstH = bmp.height * scale
        val left = (A4_WIDTH - dstW) / 2f
        val top = centerY - (dstH / 2f)
        canvas.drawBitmap(bmp, null, RectF(left, top, left + dstW, top + dstH), paint)
    }

    fun createPdfFile(context: Context, pages: List<Bitmap>, prefix: String = "Scan"): File {
        val pdfDocument = PdfDocument()
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

        pages.forEachIndexed { index, bitmap ->
            val pageInfo = PdfDocument.PageInfo.Builder(A4_WIDTH, A4_HEIGHT, index + 1).create()
            val page = pdfDocument.startPage(pageInfo)
            val canvas = page.canvas
            canvas.drawColor(Color.WHITE)

            val scale = minOf(
                A4_WIDTH.toFloat() / bitmap.width,
                A4_HEIGHT.toFloat() / bitmap.height
            )
            val dstW = bitmap.width * scale
            val dstH = bitmap.height * scale
            val left = (A4_WIDTH - dstW) / 2f
            val top = (A4_HEIGHT - dstH) / 2f
            canvas.drawBitmap(bitmap, null, RectF(left, top, left + dstW, top + dstH), paint)

            pdfDocument.finishPage(page)
        }

        val dir = File(context.cacheDir, "scans").apply { mkdirs() }
        val file = File(dir, "${prefix}_${timestamp()}.pdf")
        FileOutputStream(file).use { pdfDocument.writeTo(it) }
        pdfDocument.close()
        return file
    }

    fun createJpegFile(context: Context, bitmap: Bitmap, prefix: String = "Scan"): File {
        val dir = File(context.cacheDir, "scans").apply { mkdirs() }
        val file = File(dir, "${prefix}_${timestamp()}.jpg")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
        }
        return file
    }

    fun shareFile(context: Context, file: File, mimeType: String) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Condividi scansione tramite"))
    }

    fun saveToDownloads(context: Context, sourceFile: File, mimeType: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, sourceFile.name)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/ProScanner")
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return false
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    sourceFile.inputStream().use { it.copyTo(out) }
                }
            } else {
                val destDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "ProScanner"
                ).apply { mkdirs() }
                sourceFile.copyTo(File(destDir, sourceFile.name), overwrite = true)
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun timestamp(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
}
