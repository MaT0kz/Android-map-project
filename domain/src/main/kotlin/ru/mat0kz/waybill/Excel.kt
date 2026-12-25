package ru.mat0kz.waybill

import java.io.OutputStream
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Небольшая книга Office Open XML без зависимостей от Android. */
object Excel {
    private const val MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml"
    private data class Minutes(val count: Long)

    fun write(item: Waybill, output: OutputStream) {
        val totals = item.totals()
        val rows = listOf(
            listOf("Путевой лист", item.number),
            listOf("Маршрут", item.title), listOf("Дата", item.date),
            listOf("Водитель", item.driver.name), listOf("Автомобиль", item.driver.vehicle),
            listOf("Госномер", item.driver.plate), listOf("Выезд", item.start),
            listOf("Окончание", item.end), listOf("Длительность", totals?.duration?.let(::Minutes)),
            listOf("Простой", totals?.idle?.let(::Minutes)), listOf("В движении", totals?.driving?.let(::Minutes)),
            listOf("Начальный пробег, км", item.startKm), listOf("Конечный пробег, км", item.endKm),
            listOf("Топливо, л", item.fuelLiters), listOf("Комментарий", item.note)
        )
        val stops = listOf(listOf("№", "Точка", "Адрес", "Широта", "Долгота", "Прибытие",
            "Убытие", "Простой", "Посещение", "Комментарий")) + item.points.mapIndexed { i, p ->
            listOf(i + 1, p.name, p.address, p.position.latitude, p.position.longitude, p.arrival,
                p.departure, p.idleMinutes?.let(::Minutes), if (p.visited) "Да" else "Нет", p.note)
        }
        ZipOutputStream(output).use { zip ->
            fun part(path: String, xml: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(xml.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            part("[Content_Types].xml", """
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                  <Default Extension="xml" ContentType="application/xml"/>
                  <Override PartName="/xl/workbook.xml" ContentType="$TYPE.sheet.main+xml"/>
                  <Override PartName="/xl/styles.xml" ContentType="$TYPE.styles+xml"/>
                  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="$TYPE.worksheet+xml"/>
                  <Override PartName="/xl/worksheets/sheet2.xml" ContentType="$TYPE.worksheet+xml"/>
                </Types>
            """.trimIndent())
            part("_rels/.rels", relationships("officeDocument" to "xl/workbook.xml"))
            part("xl/workbook.xml", """
                <workbook xmlns="$MAIN" xmlns:r="$REL"><sheets>
                  <sheet name="Рейс" sheetId="1" r:id="rId1"/>
                  <sheet name="Точки" sheetId="2" r:id="rId2"/>
                </sheets></workbook>
            """.trimIndent())
            part("xl/_rels/workbook.xml.rels", relationships("worksheet" to "worksheets/sheet1.xml",
                "worksheet" to "worksheets/sheet2.xml", "styles" to "styles.xml"))
            part("xl/styles.xml", styles)
            part("xl/worksheets/sheet1.xml", sheet(rows, listOf(27, 44)))
            part("xl/worksheets/sheet2.xml", sheet(stops, listOf(6, 24, 35, 16, 16, 14, 14, 14, 15, 40)))
        }
    }

    private fun relationships(vararg targets: Pair<String, String>) = buildString {
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        targets.forEachIndexed { index, (type, path) ->
            append("""<Relationship Id="rId${index + 1}" Type="$REL/$type" Target="$path"/>""")
        }
        append("</Relationships>")
    }

    private fun sheet(rows: List<List<Any?>>, widths: List<Int>) = buildString {
        append("""<worksheet xmlns="$MAIN"><cols>""")
        widths.forEachIndexed { i, w ->
            append("""<col min="${i+1}" max="${i+1}" width="$w" customWidth="1"/>""")
        }
        append("</cols><sheetData>")
        rows.forEachIndexed { row, values ->
            append("""<row r="${row + 1}">""")
            values.forEachIndexed { column, value ->
                val cell = "${'A' + column}${row + 1}"
                fun number(n: Number, style: Int) = """<c r="$cell" s="$style"><v>$n</v></c>"""
                append(when (value) {
                    null -> ""
                    is LocalDate -> number(ChronoUnit.DAYS.between(LocalDate.of(1899, 12, 30), value), 2)
                    is LocalTime -> number(value.toSecondOfDay() / 86400.0, 3)
                    is Minutes -> number(value.count / 1440.0, 4)
                    is Number -> number(value, 0)
                    else -> {
                        val style = if (row == 0) 1 else 0
                        val text = value.toString().filter { it >= ' ' || it in "\r\n\t" }
                            .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                        """<c r="$cell" s="$style" t="inlineStr"><is><t xml:space="preserve">$text</t></is></c>"""
                    }
                })
            }
            append("</row>")
        }
        append("</sheetData></worksheet>")
    }

    private val styles = """
        <styleSheet xmlns="$MAIN">
          <numFmts count="1"><numFmt numFmtId="164" formatCode="[h]:mm"/></numFmts>
          <fonts count="2"><font><sz val="11"/><name val="Calibri"/></font>
            <font><b/><color rgb="FFFFFFFF"/><sz val="11"/><name val="Calibri"/></font></fonts>
          <fills count="3"><fill><patternFill patternType="none"/></fill>
            <fill><patternFill patternType="gray125"/></fill>
            <fill><patternFill patternType="solid"><fgColor rgb="FF104D44"/></patternFill></fill></fills>
          <borders count="1"><border/></borders>
          <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
          <cellXfs count="5">
            <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
            <xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFill="1" applyFont="1"/>
            <xf numFmtId="14" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>
            <xf numFmtId="20" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>
            <xf numFmtId="164" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>
          </cellXfs>
          <cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>
        </styleSheet>
    """.trimIndent()
}
