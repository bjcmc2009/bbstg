package com.drb.bbstg

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.io.FileOutputStream

data class PageContent(
    val volume: Int,
    val pageIndex: Int,
    val text: String
)

data class IndexEntry(
    val title: String,
    val volume: Int,
    val pageIndex: Int
)

data class SearchHit(
    val volume: Int,
    val pageIndex: Int,
    val snippet: String
)

class BookRepository(private val context: Context) {

    val allPages = mutableListOf<PageContent>()
    val allIndexEntries = mutableListOf<IndexEntry>()

    fun getVolumeFile(volume: Int): File {
        val fileName = if (volume == 1) "volume1.pdf" else "volume2.pdf"
        val outFile = File(context.filesDir, fileName)
        if (!outFile.exists()) {
            context.assets.open(fileName).use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            }
        }
        return outFile
    }

    fun buildIndexAndSearchDatabase() {
        PDFBoxResourceLoader.init(context.applicationContext)
        allPages.clear()
        allIndexEntries.clear()

        for (vol in listOf(1, 2)) {
            val file = getVolumeFile(vol)
            PDDocument.load(file).use { doc ->
                val stripper = PDFTextStripper()
                val totalPages = doc.numberOfPages

                val outline = doc.documentCatalog.documentOutline
                if (outline != null) {
                    extractOutlineItems(doc, outline.firstChild, vol)
                }

                for (p in 1..totalPages) {
                    stripper.startPage = p
                    stripper.endPage = p
                    val pageText = stripper.getText(doc) ?: ""
                    allPages.add(PageContent(vol, p - 1, pageText))

                    val lines = pageText.lines()
                        .map { it.trim() }
                        .filter { it.length in 4..90 && !it.all { ch -> ch.isDigit() } }

                    if (lines.isNotEmpty()) {
                        val heading = lines.first()
                        allIndexEntries.add(
                            IndexEntry(
                                title = "Vol $vol • P.$p — $heading",
                                volume = vol,
                                pageIndex = p - 1
                            )
                        )
                    }
                }
            }
        }
    }

    private fun extractOutlineItems(doc: PDDocument, firstItem: PDOutlineItem?, volume: Int) {
        var current = firstItem
        while (current != null) {
            val dest = current.destination
            val pageNum = if (dest is PDPageDestination) {
                dest.retrievePageNumber()
            } else {
                -1
            }
            if (pageNum >= 0 && !current.title.isNullOrBlank()) {
                allIndexEntries.add(
                    IndexEntry(
                        title = "Vol $volume • P.${pageNum + 1} — ${current.title.trim()}",
                        volume = volume,
                        pageIndex = pageNum
                    )
                )
            }
            if (current.hasChildren()) {
                extractOutlineItems(doc, current.firstChild, volume)
            }
            current = current.nextSibling
        }
    }

    fun searchAllPages(query: String): List<SearchHit> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()

        val hits = mutableListOf<SearchHit>()
        for (page in allPages) {
            val lower = page.text.lowercase()
            val idx = lower.indexOf(q)
            if (idx >= 0) {
                val start = maxOf(0, idx - 45)
                val end = minOf(page.text.length, idx + q.length + 75)
                val rawSnippet = page.text.substring(start, end).replace("\n", " ").trim()
                hits.add(
                    SearchHit(
                        volume = page.volume,
                        pageIndex = page.pageIndex,
                        snippet = "Vol ${page.volume} • Page ${page.pageIndex + 1}: ...$rawSnippet..."
                    )
                )
            }
        }
        return hits
    }

    fun searchIndex(query: String): List<IndexEntry> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return allIndexEntries

        val matchingPageKeys = allPages
            .filter { it.text.lowercase().contains(q) }
            .map { "${it.volume}:${it.pageIndex}" }
            .toSet()

        return allIndexEntries.filter { entry ->
            entry.title.lowercase().contains(q) ||
                matchingPageKeys.contains("${entry.volume}:${entry.pageIndex}")
        }
    }
}
