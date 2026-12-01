package it.emicrania.diario

import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.annotation.RequiresApi
import androidx.test.platform.app.InstrumentationRegistry
import it.emicrania.diario.data.Episode
import it.emicrania.diario.export.HistoryPdf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId

@RequiresApi(35)
class HistoryPdfTest {
    private val zone = ZoneId.of("Europe/Rome")
    private val exportTime = Instant.parse("2026-11-30T12:00:00Z")
    private val older = Episode(
        "older", "2026-11-29T10:15:00Z", "2026-11-29T11:45:00Z", false, "none", "Nessuno", "not_applicable"
    )
    private val newer = Episode(
        "newer", "2026-11-30T09:30:00Z", "2026-11-30T10:45:00Z", true, "medicine", "Farmaco di prova", "yes", 3, "Nausea e fotofobia"
    )

    @Before
    fun requirePdfTextExtraction() {
        assumeTrue(Build.VERSION.SDK_INT >= 35)
    }

    @Test
    fun exportsAllEpisodeDetailsInNewestFirstOrder() {
        withPdf(listOf(older, newer)) { pdf ->
            assertEquals(1, pdf.pageCount)
            val text = text(pdf)
            assertTrue(text.contains("2episodi"))
            assertTrue(text.contains("30/11/202610:30"))
            assertTrue(text.contains("29/11/202611:15"))
            assertTrue(text.indexOf("30/11/202610:30") < text.indexOf("29/11/202611:15"))
            assertTrue(text.contains("Inizio:30/11/202610:30"))
            assertTrue(text.contains("Fine:30/11/202611:45"))
            assertTrue(text.contains("Fine:29/11/202612:45"))
            listOf(
                "Con aura", "Senza aura", "3/3", "Non indicata", "Nausea e fotofobia",
                "Non indicati", "Farmaco di prova", "Nessuno", "Sì", "Non applicabile", "Pagina 1"
            ).forEach { expected -> assertTrue("Missing PDF text: $expected", text.contains(compact(expected))) }
            assertFalse(text.contains("medicine"))
        }
    }

    @Test
    fun paginatesLongSymptomsWithoutLosingLinesOrEpisodes() {
        val symptoms = (1..55).joinToString("\n") { "Riga sintomo $it" }
        val records = (1..12).map { index ->
            newer.copy(
                id = "episode-$index",
                medicationName = "Farmaco-prova-$index-fine",
                associatedSymptoms = symptoms,
                effect = if (index % 2 == 0) "no" else "pending"
            )
        }
        withPdf(records) { pdf ->
            assertTrue(pdf.pageCount > 2)
            val text = text(pdf)
            records.forEach {
                assertTrue(
                    "Missing ${it.medicationName}",
                    text.contains(it.medicationName)
                )
            }
            for (line in 1..55) {
                assertEquals("Missing or repeated symptom line $line", 12, Regex("Rigasintomo$line(?!\\d)").findAll(text).count())
            }
            assertTrue(text.contains("Davalutare"))
            assertTrue(text.contains("Effettodelfarmaco:No"))
            val pageNumbers = Regex("Pagina(\\d+)").findAll(text).map { it.groupValues[1].toInt() }.toList()
            assertEquals((1..pdf.pageCount).toList(), pageNumbers)
        }
    }

    @Test
    fun refusesEmptyHistoryAndPropagatesWriteFailures() {
        val output = ByteArrayOutputStream()
        assertThrows(IllegalArgumentException::class.java) { HistoryPdf.write(emptyList(), output) }
        assertEquals(0, output.size())
        val brokenOutput = object : OutputStream() {
            override fun write(value: Int) { throw IOException("Test destination unavailable") }
            override fun write(bytes: ByteArray, offset: Int, length: Int) { throw IOException("Test destination unavailable") }
        }
        assertThrows(IOException::class.java) { HistoryPdf.write(listOf(newer), brokenOutput, exportTime, zone) }
    }

    private fun withPdf(records: List<Episode>, check: (PdfRenderer) -> Unit) {
        val file = File.createTempFile("history-pdf-test-", ".pdf", InstrumentationRegistry.getInstrumentation().targetContext.cacheDir)
        try {
            file.outputStream().use { HistoryPdf.write(records, it, exportTime, zone) }
            PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use(check)
        } finally {
            file.delete()
        }
    }

    private fun text(pdf: PdfRenderer): String = compact(
        (0 until pdf.pageCount).joinToString("\n") { index ->
            pdf.openPage(index).use { page -> page.textContents.joinToString("\n") { it.text } }
        }
    )

    private fun compact(text: String): String = text.filterNot(Char::isWhitespace)
}
