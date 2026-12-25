package ru.mat0kz.waybill

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalTime
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

class ExcelTest {
    @Test fun exportedTimesAreNumericAndUserTextIsNotAFormula() {
        val sample = Waybill("01", "=1+2 & <Склад>", LocalDate.of(2026, 12, 25), Driver(),
            start = LocalTime.of(8, 0), end = LocalTime.NOON, points = listOf(
                Waypoint("База", Coordinates(56.83, 60.65), arrival = LocalTime.of(9, 0),
                    departure = LocalTime.of(10, 0))))
        val output = ByteArrayOutputStream()
        Excel.write(sample, output)
        val entries = mutableMapOf<String, String>()
        ZipInputStream(output.toByteArray().inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries[entry.name] = zip.readBytes().decodeToString()
            }
        }
        val builder = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        entries.values.forEach { builder.parse(it.byteInputStream()) }
        val summary = entries.getValue("xl/worksheets/sheet1.xml")
        assertTrue(summary.contains("=1+2 &amp; &lt;Склад&gt;"))
        assertFalse(summary.contains("<f>"))
        assertTrue(summary.contains("""r="B11" s="4"><v>0.125</v>"""))
        assertTrue(entries.getValue("xl/worksheets/sheet2.xml").contains("База"))
    }
}
