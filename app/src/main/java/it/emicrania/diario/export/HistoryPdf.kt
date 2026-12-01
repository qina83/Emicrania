package it.emicrania.diario.export

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import it.emicrania.diario.data.Episode
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object HistoryPdf {
    fun write(
        episodes: List<Episode>,
        output: OutputStream,
        exportedAt: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault()
    ) {
        require(episodes.isNotEmpty()) { "Nessun episodio da esportare" }
        val records = episodes.sortedByDescending { Instant.parse(it.occurredAt) }
        val dateFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.ITALY).withZone(zone)
        val violet = Color.rgb(75, 38, 123)
        val lavender = Color.rgb(148, 101, 201)
        val lilac = Color.rgb(198, 160, 232)
        val margin = 36f
        val width = 595
        val height = 842
        val contentBottom = 784f
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)

        val document = PdfDocument()
        try {
            lateinit var page: PdfDocument.Page
            var pageNumber = 0
            var y = 0f

            fun startPage() {
                pageNumber++
                page = document.startPage(PdfDocument.PageInfo.Builder(width, height, pageNumber).create())
                paint.color = violet
                paint.textSize = 20f
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                page.canvas.drawText("Emicrania Diary", margin, 52f, paint)
                paint.textSize = 12f
                page.canvas.drawText("Storico completo - ${records.size} episodi", margin, 72f, paint)
                paint.typeface = Typeface.DEFAULT
                paint.textSize = 9f
                page.canvas.drawText("Esportato il ${dateFormat.format(exportedAt)} (${zone.id})", margin, 89f, paint)
                paint.color = lilac
                page.canvas.drawLine(margin, 100f, width - margin, 100f, paint)
                y = 114f
            }

            fun finishPage() {
                paint.color = lavender
                paint.textSize = 9f
                paint.typeface = Typeface.DEFAULT
                page.canvas.drawLine(margin, 800f, width - margin, 800f, paint)
                page.canvas.drawText("Dati personali - conserva il PDF in un luogo sicuro", margin, 815f, paint)
                paint.textAlign = Paint.Align.RIGHT
                page.canvas.drawText("Pagina $pageNumber", width - margin, 815f, paint)
                paint.textAlign = Paint.Align.LEFT
                document.finishPage(page)
            }

            fun nextPage() {
                finishPage()
                startPage()
            }

            fun paragraph(text: String, bold: Boolean = false) {
                val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = violet
                    textSize = if (bold) 13f else 11f
                    typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
                }
                val layout = StaticLayout.Builder.obtain(text, 0, text.length, textPaint, width - (margin * 2).toInt())
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setIncludePad(false)
                    .setLineSpacing(3f, 1f)
                    .build()
                var firstLine = 0
                while (firstLine < layout.lineCount) {
                    val top = layout.getLineTop(firstLine)
                    if (y + layout.getLineBottom(firstLine) - top > contentBottom) nextPage()
                    var lastLine = firstLine
                    while (lastLine + 1 < layout.lineCount &&
                        y + layout.getLineBottom(lastLine + 1) - top <= contentBottom
                    ) {
                        lastLine++
                    }
                    val drawnHeight = layout.getLineBottom(lastLine) - top
                    page.canvas.save()
                    page.canvas.clipRect(margin, y, width - margin, y + drawnHeight)
                    page.canvas.translate(margin, y - top)
                    layout.draw(page.canvas)
                    page.canvas.restore()
                    y += drawnHeight
                    firstLine = lastLine + 1
                }
                y += 6f
            }

            startPage()
            try {
                records.forEachIndexed { index, episode ->
                    if (y + 90f > contentBottom) nextPage()
                    paragraph("${index + 1}. Inizio: ${dateFormat.format(Instant.parse(episode.occurredAt))}", bold = true)
                    paragraph("Fine: ${dateFormat.format(Instant.parse(episode.endedAt))}")
                    paragraph(if (episode.aura) "Con aura" else "Senza aura")
                    paragraph("Intensità: ${episode.intensity?.let { "$it/3" } ?: "Non indicata"}")
                    paragraph("Altri sintomi: ${episode.associatedSymptoms.ifBlank { "Non indicati" }}")
                    paragraph("Farmaco: ${episode.medicationName}")
                    val effect = when (episode.effect) {
                        "yes" -> "Sì"
                        "no" -> "No"
                        "pending" -> "Da valutare"
                        "not_applicable" -> "Non applicabile"
                        else -> episode.effect
                    }
                    paragraph("Effetto del farmaco: $effect")
                    y += 12f
                }
            } finally {
                finishPage()
            }
            // Native PDF writing can swallow stream errors; copy the bytes in managed code.
            val buffer = ByteArrayOutputStream()
            document.writeTo(buffer)
            buffer.writeTo(output)
        } finally {
            document.close()
        }
    }
}
