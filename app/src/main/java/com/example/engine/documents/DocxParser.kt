package com.example.engine.documents

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

sealed class DocxBlock {
    data class Heading(val level: Int, val text: String) : DocxBlock()
    data class Paragraph(val runs: List<DocxRun>, val isBullet: Boolean = false) : DocxBlock()
    data class Table(val rows: List<List<String>>) : DocxBlock()
}

data class DocxRun(
    val text: String,
    val isBold: Boolean = false,
)

data class DocxDocument(
    val blocks: List<DocxBlock>,
    val truncated: Boolean = false,
)

object DocxParser {
    // Hard safety cap against zip-bomb / malformed archives (8 MB uncompressed word/document.xml)
    const val MAX_DOCUMENT_XML_BYTES = 8 * 1024 * 1024
    const val MAX_BLOCKS = 2_000

    fun parseStream(inputStream: InputStream): Result<DocxDocument> = runCatching {
        val xmlBytes = extractDocumentXml(inputStream)
            ?: error("Missing word/document.xml inside this DOCX archive.")
        parseDocumentXml(ByteArrayInputStream(xmlBytes))
    }

    internal fun extractDocumentXml(
        inputStream: InputStream,
        maxBytes: Int = MAX_DOCUMENT_XML_BYTES,
    ): ByteArray? {
        ZipInputStream(inputStream).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val normalizedName = entry.name.replace('\\', '/')
                if (normalizedName == "word/document.xml") {
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val read = zip.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > maxBytes) {
                            error("Document XML exceeds safe reader limit (${maxBytes / (1024 * 1024)} MB).")
                        }
                        out.write(buffer, 0, read)
                    }
                    return out.toByteArray()
                }
                zip.closeEntry()
            }
        }
        return null
    }

    internal fun parseDocumentXml(xmlStream: InputStream): DocxDocument {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = true
        }
        val parser = factory.newPullParser()
        parser.setInput(xmlStream, "UTF-8")

        val blocks = mutableListOf<DocxBlock>()
        var truncated = false

        var inParagraph = false
        var inRun = false
        var inRunProps = false
        var inText = false
        var isBoldRun = false
        var headingLevel = 0
        var isBullet = false
        val currentRuns = mutableListOf<DocxRun>()
        val currentText = StringBuilder()

        var inTable = false
        var inTableRow = false
        var inTableCell = false
        val currentTableRows = mutableListOf<List<String>>()
        val currentRowCells = mutableListOf<String>()
        val currentCellText = StringBuilder()

        fun flushRun() {
            if (currentText.isNotEmpty()) {
                val text = currentText.toString()
                if (inTableCell) {
                    currentCellText.append(text)
                } else {
                    currentRuns.add(DocxRun(text = text, isBold = isBoldRun))
                }
                currentText.clear()
            }
        }

        fun flushParagraph() {
            if (inTableCell) {
                if (currentCellText.isNotEmpty() && !currentCellText.endsWith("\n")) {
                    currentCellText.append(" ")
                }
                currentRuns.clear()
                return
            }
            val combined = currentRuns.joinToString("") { it.text }.trim()
            if (combined.isNotEmpty()) {
                if (blocks.size >= MAX_BLOCKS) {
                    truncated = true
                } else if (headingLevel > 0) {
                    blocks.add(DocxBlock.Heading(level = headingLevel, text = combined))
                } else {
                    blocks.add(
                        DocxBlock.Paragraph(
                            runs = mergeAdjacentRuns(currentRuns),
                            isBullet = isBullet,
                        )
                    )
                }
            }
            currentRuns.clear()
            headingLevel = 0
            isBullet = false
        }

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT && !truncated) {
            val tagName = parser.name?.substringAfter(':').orEmpty()
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    when (tagName) {
                        "tbl" -> {
                            inTable = true
                            currentTableRows.clear()
                        }
                        "tr" -> if (inTable) {
                            inTableRow = true
                            currentRowCells.clear()
                        }
                        "tc" -> if (inTableRow) {
                            inTableCell = true
                            currentCellText.clear()
                        }
                        "p" -> {
                            inParagraph = true
                            headingLevel = 0
                            isBullet = false
                            currentRuns.clear()
                        }
                        "pStyle" -> if (inParagraph) {
                            val styleVal = findAttributeValue(parser, "val").lowercase()
                            headingLevel = when {
                                styleVal.startsWith("heading1") || styleVal == "title" -> 1
                                styleVal.startsWith("heading2") || styleVal == "subtitle" -> 2
                                styleVal.startsWith("heading") -> 3
                                else -> headingLevel
                            }
                            if (styleVal.contains("list")) {
                                isBullet = true
                            }
                        }
                        "numPr" -> if (inParagraph) {
                            isBullet = true
                        }
                        "r" -> if (inParagraph) {
                            inRun = true
                            isBoldRun = false
                            currentText.clear()
                        }
                        "rPr" -> if (inRun) {
                            inRunProps = true
                        }
                        "b" -> if (inRunProps) {
                            val valAttr = findAttributeValue(parser, "val").lowercase()
                            isBoldRun = valAttr != "false" && valAttr != "0" && valAttr != "off"
                        }
                        "t" -> if (inRun) {
                            inText = true
                        }
                        "tab" -> if (inRun) {
                            currentText.append("\t")
                        }
                        "br" -> if (inRun) {
                            currentText.append("\n")
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inText) {
                        currentText.append(parser.text.orEmpty())
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (tagName) {
                        "t" -> inText = false
                        "rPr" -> inRunProps = false
                        "r" -> {
                            if (inRun) {
                                flushRun()
                                inRun = false
                            }
                        }
                        "p" -> {
                            if (inParagraph) {
                                flushParagraph()
                                inParagraph = false
                            }
                        }
                        "tc" -> if (inTableCell) {
                            currentRowCells.add(currentCellText.toString().trim())
                            currentCellText.clear()
                            inTableCell = false
                        }
                        "tr" -> if (inTableRow) {
                            if (currentRowCells.any { it.isNotEmpty() }) {
                                currentTableRows.add(currentRowCells.toList())
                            }
                            currentRowCells.clear()
                            inTableRow = false
                        }
                        "tbl" -> if (inTable) {
                            if (currentTableRows.isNotEmpty()) {
                                if (blocks.size >= MAX_BLOCKS) {
                                    truncated = true
                                } else {
                                    blocks.add(DocxBlock.Table(rows = currentTableRows.toList()))
                                }
                            }
                            currentTableRows.clear()
                            inTable = false
                        }
                    }
                }
            }
            eventType = parser.next()
        }

        return DocxDocument(blocks = blocks, truncated = truncated)
    }

    private fun findAttributeValue(parser: XmlPullParser, localName: String): String {
        for (i in 0 until parser.attributeCount) {
            if (parser.getAttributeName(i)?.substringAfter(':') == localName) {
                return parser.getAttributeValue(i).orEmpty()
            }
        }
        return ""
    }

    private fun mergeAdjacentRuns(runs: List<DocxRun>): List<DocxRun> {
        if (runs.isEmpty()) return emptyList()
        val merged = mutableListOf<DocxRun>()
        for (run in runs) {
            val prev = merged.lastOrNull()
            if (prev != null && prev.isBold == run.isBold) {
                merged[merged.lastIndex] = prev.copy(text = prev.text + run.text)
            } else {
                merged.add(run)
            }
        }
        return merged
    }
}
