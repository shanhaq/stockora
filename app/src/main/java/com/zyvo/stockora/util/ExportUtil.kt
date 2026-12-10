package com.zyvo.stockora.util

import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import java.io.File

object ExportUtil {

    fun csv(headers: List<String>, rows: List<List<String>>): String {
        fun esc(v: String): String {
            val clean = v.replace("\"", "\"\"")
            return if (clean.contains(',') || clean.contains('\n') || clean.contains('"')) "\"$clean\"" else clean
        }
        val sb = StringBuilder()
        sb.appendLine(headers.joinToString(",") { esc(it) })
        rows.forEach { row -> sb.appendLine(row.joinToString(",") { esc(it) }) }
        return sb.toString()
    }

    fun writeText(context: Context, uri: Uri, text: String): Result<Unit> = runCatching {
        context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
            ?: error("Could not open the selected file")
    }

    fun writePdf(
        context: Context,
        uri: Uri,
        title: String,
        subtitle: String,
        headers: List<String>,
        rows: List<List<String>>
    ): Result<Unit> = runCatching {
        val doc = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 32f
        val rowHeight = 22f
        val titlePaint = Paint().apply { textSize = 18f; isFakeBoldText = true; color = 0xFF16191A.toInt() }
        val subPaint = Paint().apply { textSize = 10.5f; color = 0xFF6B7370.toInt() }
        val headPaint = Paint().apply { textSize = 10f; isFakeBoldText = true; color = 0xFF0E7C66.toInt() }
        val cellPaint = Paint().apply { textSize = 9.5f; color = 0xFF16191A.toInt() }
        val linePaint = Paint().apply { color = 0xFFDCE3DF.toInt(); strokeWidth = 0.7f }

        val colWidth = (pageWidth - margin * 2) / headers.size.coerceAtLeast(1)
        fun fit(text: String): String {
            var t = text
            while (t.length > 4 && cellPaint.measureText(t) > colWidth - 8) t = t.dropLast(2)
            return if (t != text) t + "…" else t
        }

        var pageNumber = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        var canvas = page.canvas
        var y = margin + 6

        fun drawHeader() {
            canvas.drawText(title, margin, y, titlePaint); y += 18
            canvas.drawText(subtitle, margin, y, subPaint); y += 22
            var x = margin
            headers.forEach { h ->
                canvas.drawText(fit(h), x + 4, y, headPaint)
                x += colWidth
            }
            y += 6
            canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
            y += 16
        }

        fun newPage() {
            doc.finishPage(page)
            pageNumber++
            page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            canvas = page.canvas
            y = margin + 6
            drawHeader()
        }

        drawHeader()
        rows.forEachIndexed { index, row ->
            if (y > pageHeight - margin - 24) newPage()
            var x = margin
            row.forEach { cell ->
                canvas.drawText(fit(cell), x + 4, y, cellPaint)
                x += colWidth
            }
            if (index % 2 == 1) {
                canvas.drawLine(margin, y + 7, pageWidth - margin, y + 7, linePaint)
            }
            y += rowHeight
        }
        doc.finishPage(page)
        context.contentResolver.openOutputStream(uri)?.use { doc.writeTo(it) }
            ?: error("Could not open the selected file")
        doc.close()
    }

    fun shareFile(context: Context, file: File, mime: String) {
        val uri = androidx.core.content.FileProvider.getUriForFile(
            context, "${context.packageName}.fileprovider", file
        )
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = mime
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(android.content.Intent.createChooser(intent, "Share"))
    }
}
