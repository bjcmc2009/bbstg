package com.drb.bbstg

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.text.Editable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.BackgroundColorSpan
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.tabs.TabLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private lateinit var repo: BookRepository
    private var pdfRenderer: PdfRenderer? = null
    private var fileDescriptor: ParcelFileDescriptor? = null

    private var currentVolume = 1
    private var currentPageIndex = 0
    private var totalPagesInVolume = 1

    private var uiScaleFactor = 1.0f

    private var displayedIndexList = listOf<IndexEntry>()
    private var displayedSearchHits = listOf<SearchHit>()

    private lateinit var ivPdfPage: ImageView
    private lateinit var tvPageTextOverlay: TextView
    private lateinit var tvPageIndicator: TextView
    private lateinit var tvScalePercent: TextView
    private lateinit var tvPageMatchCount: TextView
    private lateinit var tvIndexHeader: TextView
    private lateinit var tvResultsHeader: TextView
    private lateinit var etGlobalSearch: EditText
    private lateinit var etPageSearch: EditText
    private lateinit var progressIndexing: ProgressBar
    private lateinit var tabLayout: TabLayout

    private lateinit var layoutReader: View
    private lateinit var layoutIndex: View
    private lateinit var layoutResults: View

    private lateinit var lvIndex: ListView
    private lateinit var lvResults: ListView

    private lateinit var btnVol1: Button
    private lateinit var btnVol2: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        repo = BookRepository(this)
        bindViews()
        setupListeners()

        openVolume(1, 0)

        progressIndexing.visibility = View.VISIBLE
        lifecycleScope.launch(Dispatchers.IO) {
            repo.buildIndexAndSearchDatabase()
            withContext(Dispatchers.Main) {
                progressIndexing.visibility = View.GONE
                refreshIndexList("")
                refreshPageTextHighlight(etPageSearch.text.toString())
            }
        }
    }

    private fun bindViews() {
        ivPdfPage = findViewById(R.id.ivPdfPage)
        tvPageTextOverlay = findViewById(R.id.tvPageTextOverlay)
        tvPageIndicator = findViewById(R.id.tvPageIndicator)
        tvScalePercent = findViewById(R.id.tvScalePercent)
        tvPageMatchCount = findViewById(R.id.tvPageMatchCount)
        tvIndexHeader = findViewById(R.id.tvIndexHeader)
        tvResultsHeader = findViewById(R.id.tvResultsHeader)
        etGlobalSearch = findViewById(R.id.etGlobalSearch)
        etPageSearch = findViewById(R.id.etPageSearch)
        progressIndexing = findViewById(R.id.progressIndexing)
        tabLayout = findViewById(R.id.tabLayout)

        layoutReader = findViewById(R.id.layoutReader)
        layoutIndex = findViewById(R.id.layoutIndex)
        layoutResults = findViewById(R.id.layoutResults)

        lvIndex = findViewById(R.id.lvIndex)
        lvResults = findViewById(R.id.lvResults)

        btnVol1 = findViewById(R.id.btnVol1)
        btnVol2 = findViewById(R.id.btnVol2)
    }

    private fun setupListeners() {
        btnVol1.setOnClickListener { openVolume(1, 0) }
        btnVol2.setOnClickListener { openVolume(2, 0) }

        findViewById<Button>(R.id.btnPrevPage).setOnClickListener {
            if (currentPageIndex > 0) renderPage(currentPageIndex - 1)
        }

        findViewById<Button>(R.id.btnNextPage).setOnClickListener {
            if (currentPageIndex < totalPagesInVolume - 1) renderPage(currentPageIndex + 1)
        }

        findViewById<Button>(R.id.btnFontDown).setOnClickListener {
            if (uiScaleFactor > 0.75f) {
                uiScaleFactor = ((uiScaleFactor - 0.15f) * 100).toInt() / 100f
                applyUnifiedScale()
            }
        }

        findViewById<Button>(R.id.btnFontUp).setOnClickListener {
            if (uiScaleFactor < 2.20f) {
                uiScaleFactor = ((uiScaleFactor + 0.15f) * 100).toInt() / 100f
                applyUnifiedScale()
            }
        }

        tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                layoutReader.visibility = if (tab.position == 0) View.VISIBLE else View.GONE
                layoutIndex.visibility = if (tab.position == 1) View.VISIBLE else View.GONE
                layoutResults.visibility = if (tab.position == 2) View.VISIBLE else View.GONE
            }
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })

        findViewById<Button>(R.id.btnGlobalSearch).setOnClickListener {
            performGlobalAndIndexSearch()
        }

        etGlobalSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                performGlobalAndIndexSearch()
                true
            } else false
        }

        etGlobalSearch.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                refreshIndexList(s?.toString().orEmpty())
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })

        lvIndex.setOnItemClickListener { _, _, position, _ ->
            val selected = displayedIndexList[position]
            tabLayout.getTabAt(0)?.select()
            openVolume(selected.volume, selected.pageIndex)
        }

        lvResults.setOnItemClickListener { _, _, position, _ ->
            val hit = displayedSearchHits[position]
            val query = etGlobalSearch.text.toString()
            tabLayout.getTabAt(0)?.select()
            openVolume(hit.volume, hit.pageIndex)
            etPageSearch.setText(query)
        }

        etPageSearch.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                refreshPageTextHighlight(s?.toString().orEmpty())
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
    }

    private fun openVolume(volume: Int, targetPage: Int) {
        currentVolume = volume
        btnVol1.alpha = if (volume == 1) 1.0f else 0.65f
        btnVol2.alpha = if (volume == 2) 1.0f else 0.65f

        closeRenderer()
        val file = repo.getVolumeFile(volume)
        fileDescriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        pdfRenderer = PdfRenderer(fileDescriptor!!)
        totalPagesInVolume = pdfRenderer?.pageCount ?: 1

        val safePage = targetPage.coerceIn(0, totalPagesInVolume - 1)
        renderPage(safePage)
    }

    private fun renderPage(pageIndex: Int) {
        val renderer = pdfRenderer ?: return
        currentPageIndex = pageIndex

        renderer.openPage(pageIndex).use { page ->
            val screenWidth = resources.displayMetrics.widthPixels
            val targetWidth = (screenWidth * uiScaleFactor * 1.4f).toInt().coerceAtLeast(600)
            val ratio = page.height.toFloat() / page.width.toFloat()
            val targetHeight = (targetWidth * ratio).toInt()

            val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

            ivPdfPage.setImageBitmap(bitmap)

            val displayWidth = (screenWidth * uiScaleFactor).toInt()
            val params = ivPdfPage.layoutParams
            params.width = displayWidth
            ivPdfPage.layoutParams = params
        }

        tvPageIndicator.text = "Vol $currentVolume • Page ${currentPageIndex + 1} / $totalPagesInVolume"
        tvScalePercent.text = "${(uiScaleFactor * 100).toInt()}%"
        tvPageTextOverlay.textSize = 15f * uiScaleFactor

        refreshPageTextHighlight(etPageSearch.text.toString())
    }

    private fun applyUnifiedScale() {
        renderPage(currentPageIndex)
    }

    private fun performGlobalAndIndexSearch() {
        val query = etGlobalSearch.text.toString().trim()
        if (query.isEmpty()) return

        refreshIndexList(query)

        displayedSearchHits = repo.searchAllPages(query)
        tvResultsHeader.text = "Found ${displayedSearchHits.size} page(s) for \"$query\" (Check Index tab too)"

        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_list_item_1,
            displayedSearchHits.map { it.snippet }
        )
        lvResults.adapter = adapter

        tabLayout.getTabAt(2)?.select()
    }

    private fun refreshIndexList(query: String) {
        displayedIndexList = repo.searchIndex(query)
        tvIndexHeader.text = if (query.isBlank()) {
            "Full Book Index (${displayedIndexList.size} entries) — Tap to jump"
        } else {
            "Index Matches for \"$query\" (${displayedIndexList.size}) — Tap to jump"
        }

        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_list_item_1,
            displayedIndexList.map { it.title }
        )
        lvIndex.adapter = adapter
    }

    private fun refreshPageTextHighlight(query: String) {
        val q = query.trim()
        if (q.isEmpty()) {
            tvPageTextOverlay.visibility = View.GONE
            tvPageMatchCount.text = ""
            return
        }

        val pageData = repo.allPages.find {
            it.volume == currentVolume && it.pageIndex == currentPageIndex
        }

        if (pageData == null || pageData.text.isBlank()) {
            tvPageTextOverlay.visibility = View.VISIBLE
            tvPageTextOverlay.text = "Indexing page text..."
            tvPageMatchCount.text = ""
            return
        }

        val text = pageData.text
        val lowerText = text.lowercase()
        val lowerQuery = q.lowercase()

        val spannable = SpannableString(text)
        var startIndex = 0
        var count = 0

        while (true) {
            val found = lowerText.indexOf(lowerQuery, startIndex)
            if (found < 0) break
            spannable.setSpan(
                BackgroundColorSpan(Color.parseColor("#FFF176")),
                found,
                found + lowerQuery.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            count++
            startIndex = found + lowerQuery.length
        }

        tvPageMatchCount.text = "$count hit(s)"
        tvPageTextOverlay.visibility = View.VISIBLE
        tvPageTextOverlay.text = spannable
    }

    private fun closeRenderer() {
        try {
            pdfRenderer?.close()
            fileDescriptor?.close()
        } catch (_: Exception) {
        }
        pdfRenderer = null
        fileDescriptor = null
    }

    override fun onDestroy() {
        closeRenderer()
        super.onDestroy()
    }
}
