package com.aroplayer.tv

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.aroplayer.tv.data.Channel
import com.aroplayer.tv.data.Playlist
import com.aroplayer.tv.data.Store
import com.aroplayer.tv.data.Taxonomy
import com.aroplayer.tv.i18n.I18n
import com.aroplayer.tv.i18n.Lang
import com.aroplayer.tv.net.XtreamClient
import com.aroplayer.tv.player.PlayerHub
import com.aroplayer.tv.ui.ChannelAdapter
import com.aroplayer.tv.ui.PickAdapter
import com.aroplayer.tv.ui.PosterAdapter
import com.aroplayer.tv.ui.TreeAdapter
import com.aroplayer.tv.ui.TreeItem
import com.aroplayer.tv.ui.enableTvFocus
import com.aroplayer.tv.update.UpdateChecker
import java.util.concurrent.Executors

class HomeActivity : AppCompatActivity() {

    private lateinit var playlist: Playlist
    private lateinit var favorites: MutableSet<String>

    private lateinit var bgPlayer: PlayerView
    private lateinit var previewCard: View
    private lateinit var treeList: RecyclerView
    private lateinit var channelList: RecyclerView
    private lateinit var posterGrid: RecyclerView
    private lateinit var seriesGrid: RecyclerView

    private lateinit var treeAdapter: TreeAdapter
    private lateinit var channelAdapter: ChannelAdapter
    private lateinit var movieAdapter: PosterAdapter
    private lateinit var seriesAdapter: PosterAdapter
    private lateinit var pickAdapter: PickAdapter

    private lateinit var livePane: View
    private lateinit var vodPane: View
    private lateinit var seriesPane: View
    private lateinit var settingsPane: View

    private lateinit var tabLive: TextView
    private lateinit var tabMovies: TextView
    private lateinit var tabSeries: TextView
    private lateinit var tabSettings: TextView

    private lateinit var chipNewest: TextView
    private lateinit var chipClassics: TextView
    private lateinit var seriesChipNewest: TextView
    private lateinit var seriesChipClassics: TextView
    private lateinit var vodCount: TextView
    private lateinit var seriesCount: TextView
    private lateinit var listOverlay: View
    private lateinit var overlayTitle: TextView
    private lateinit var overlayList: RecyclerView

    private var expandedCountry: String? = null
    private var currentTreeKey = "all"
    private var currentIndex = -1
    private var activeTab = 0

    /** Liste arka planda hazırlanana kadar filtreleme yapılmaz. */
    private var ready = false
    private lateinit var homeLoading: View
    private lateinit var homeLoadingText: TextView

    private var liveCountryList: List<Pair<String, Int>> = emptyList()
    private var movieCountryList: List<Pair<String, Int>> = emptyList()
    private var seriesCountryList: List<Pair<String, Int>> = emptyList()

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private val ALL_LIMIT = 1000
    private val GRID_LIMIT = 400
    private val SEARCH_LIMIT = 800
    private val SEARCH_DEBOUNCE_MS = 320L

    private var liveGen = 0L
    private var movieGen = 0L
    private var seriesGen = 0L

    private var movieSortNewest = true
    private var seriesSortNewest = true
    private var movieQuery = ""
    private var seriesQuery = ""
    private var vodCountry: String? = null
    private var seriesCountry: String? = null
    private lateinit var vodCountryBar: LinearLayout
    private lateinit var seriesCountryBar: LinearLayout

    private var overlayEpisodes: List<Channel> = emptyList()
    private var overlayYearPick = false

    private val movieSearchTask = Runnable { refreshMovies() }
    private val seriesSearchTask = Runnable { refreshSeries() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        I18n.load(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        if (!Store.hasPlaylistFast(this)) {
            startActivity(Intent(this, SetupActivity::class.java))
            finish()
            return
        }

        setContentView(R.layout.activity_home)

        bindViews()
        setupTabs()
        setupLiveShell()
        setupVodShell()
        setupOverlay()
        setupSettings()
        applyAspect()
        selectTab(0)
        loadAsync()

        UpdateChecker.check(this)
    }

    private fun loadAsync() {
        homeLoading.visibility = View.VISIBLE
        homeLoadingText.text = I18n.t("loading")
        io.execute {
            try {
                val loaded = Store.loadPlaylistMigrated(this)
                if (loaded == null) {
                    main.post { goToSetup() }
                    return@execute
                }
                val favs = Store.favorites(this)
                val liveCountries = Taxonomy.countriesIn(loaded.live)
                val movieCountries = Taxonomy.countriesIn(loaded.movies)
                val seriesCountries = Taxonomy.countriesIn(loaded.series)

                main.post {
                    try {
                        if (isFinishing || isDestroyed) return@post
                        playlist = loaded
                        favorites = favs.toMutableSet()
                        liveCountryList = liveCountries
                        movieCountryList = movieCountries
                        seriesCountryList = seriesCountries
                        ready = true
                        homeLoading.visibility = View.GONE
                        rebuildTree()
                        applyTreeFilter("all")
                        rebuildCountryBars()
                        refreshMovies()
                        refreshSeries()
                        treeList.requestFocus()
                    } catch (t: Throwable) {
                        onLoadFailed(t)
                    }
                }
            } catch (t: Throwable) {
                main.post { onLoadFailed(t) }
            }
        }
    }

    private fun goToSetup() {
        if (isFinishing || isDestroyed) return
        startActivity(Intent(this, SetupActivity::class.java))
        finish()
    }

    private fun onLoadFailed(t: Throwable) {
        if (isFinishing || isDestroyed) return
        ready = false
        homeLoading.visibility = View.GONE
        val detail = "${t.javaClass.simpleName}: ${t.message.orEmpty()}".trim()
        AlertDialog.Builder(this)
            .setTitle(I18n.t("error"))
            .setMessage(detail.ifBlank { I18n.t("error") })
            .setPositiveButton(I18n.t("ok")) { _, _ -> goToSetup() }
            .setCancelable(false)
            .show()
    }

    private fun bindViews() {
        bgPlayer = findViewById(R.id.bgPlayer)
        previewCard = findViewById(R.id.previewCard)
        treeList = findViewById(R.id.treeList)
        channelList = findViewById(R.id.channelList)
        posterGrid = findViewById(R.id.posterGrid)
        seriesGrid = findViewById(R.id.seriesGrid)
        livePane = findViewById(R.id.livePane)
        vodPane = findViewById(R.id.vodPane)
        seriesPane = findViewById(R.id.seriesPane)
        settingsPane = findViewById(R.id.settingsPane)
        tabLive = findViewById(R.id.tabLive)
        tabMovies = findViewById(R.id.tabMovies)
        tabSeries = findViewById(R.id.tabSeries)
        tabSettings = findViewById(R.id.tabSettings)
        vodCountryBar = findViewById(R.id.vodCountryBar)
        seriesCountryBar = findViewById(R.id.seriesCountryBar)
        homeLoading = findViewById(R.id.homeLoading)
        homeLoadingText = findViewById(R.id.homeLoadingText)
        chipNewest = findViewById(R.id.chipNewest)
        chipClassics = findViewById(R.id.chipClassics)
        seriesChipNewest = findViewById(R.id.seriesChipNewest)
        seriesChipClassics = findViewById(R.id.seriesChipClassics)
        vodCount = findViewById(R.id.vodCount)
        seriesCount = findViewById(R.id.seriesCount)
        listOverlay = findViewById(R.id.listOverlay)
        overlayTitle = findViewById(R.id.overlayTitle)
        overlayList = findViewById(R.id.overlayList)
    }

    private fun setupTabs() {
        tabLive.text = I18n.t("tab_live")
        tabMovies.text = I18n.t("tab_movies")
        tabSeries.text = I18n.t("tab_series")
        tabSettings.text = I18n.t("tab_settings")
        listOf(tabLive, tabMovies, tabSeries, tabSettings).forEach { tab ->
            tab.enableTvFocus(1.04f)
            tab.setOnFocusChangeListener { v, focused ->
                val s = if (focused) 1.04f else 1f
                v.animate().scaleX(s).scaleY(s).setDuration(110).start()
            }
        }
        tabLive.setOnClickListener { selectTab(0) }
        tabMovies.setOnClickListener { selectTab(1) }
        tabSeries.setOnClickListener { selectTab(2) }
        tabSettings.setOnClickListener { selectTab(3) }
    }

    private fun selectTab(index: Int) {
        activeTab = index
        livePane.visibility = if (index == 0) View.VISIBLE else View.GONE
        vodPane.visibility = if (index == 1) View.VISIBLE else View.GONE
        seriesPane.visibility = if (index == 2) View.VISIBLE else View.GONE
        settingsPane.visibility = if (index == 3) View.VISIBLE else View.GONE
        tabLive.isSelected = index == 0
        tabMovies.isSelected = index == 1
        tabSeries.isSelected = index == 2
        tabSettings.isSelected = index == 3
        previewCard.visibility = if (index == 3) View.GONE else View.VISIBLE
        when (index) {
            0 -> treeList.requestFocus()
            1 -> posterGrid.requestFocus()
            2 -> seriesGrid.requestFocus()
            else -> settingsPane.requestFocus()
        }
    }

    private fun setupLiveShell() {
        treeList.layoutManager = LinearLayoutManager(this)
        channelList.layoutManager = LinearLayoutManager(this)
        treeList.setHasFixedSize(true)
        channelList.setHasFixedSize(true)
        treeList.setItemViewCacheSize(24)
        channelList.setItemViewCacheSize(24)
        treeList.itemAnimator = null
        channelList.itemAnimator = null

        treeAdapter = TreeAdapter { index, item -> onTreePicked(index, item) }
        channelAdapter = ChannelAdapter { index, channel -> onChannelPicked(index, channel) }

        treeList.adapter = treeAdapter
        channelList.adapter = channelAdapter
    }

    private fun rebuildTree() {
        if (!ready) return
        val favs = favorites.toSet()
        val liveAll = playlist.live
        val expanded = expandedCountry
        val countries = liveCountryList
        io.execute {
            val items = ArrayList<TreeItem>()
            val favCount = liveAll.count { favs.contains(it.key) }
            items.add(TreeItem(I18n.t("favorites"), 0, "fav", count = favCount))
            items.add(TreeItem(I18n.t("all"), 0, "all", count = liveAll.size))
            for ((code, count) in countries) {
                val isExpanded = expanded == code
                items.add(
                    TreeItem(
                        label = "${Taxonomy.flag(code)} ${Taxonomy.countryName(code)}",
                        level = 0,
                        key = "c:$code",
                        expandable = true,
                        expanded = isExpanded,
                        count = count
                    )
                )
                if (isExpanded) {
                    for (sub in Taxonomy.SUB_KEYS) {
                        items.add(
                            TreeItem(
                                label = I18n.t(Taxonomy.subLabelKey(sub)),
                                level = 1,
                                key = "c:$code:$sub"
                            )
                        )
                    }
                }
            }
            main.post {
                if (isFinishing || isDestroyed || !ready) return@post
                treeAdapter.submit(items) {
                    treeAdapter.selectByKey(currentTreeKey)
                }
            }
        }
    }

    private fun onTreePicked(index: Int, item: TreeItem) {
        if (item.expandable) {
            expandedCountry = if (expandedCountry == item.key.removePrefix("c:")) null
            else item.key.removePrefix("c:")
            rebuildTree()
            treeAdapter.selectByKey(item.key)
            currentTreeKey = item.key
            applyTreeFilter(item.key)
            syncVodCountry(item.key.removePrefix("c:"))
            return
        }
        currentTreeKey = item.key
        treeAdapter.select(index)
        applyTreeFilter(item.key)
        if (item.key.startsWith("c:")) {
            syncVodCountry(item.key.split(':')[1])
        }
        channelList.requestFocus()
    }

    private fun countryOf(channel: Channel): String? =
        channel.country ?: Taxonomy.countryCodeOf(channel.group, channel.name)

    private fun applyTreeFilter(key: String) {
        if (!ready) return
        val gen = ++liveGen
        val favs = favorites.toSet()
        io.execute {
            val list = when {
                key == "fav" -> playlist.live.filter { favs.contains(it.key) }
                key == "all" -> if (playlist.live.isEmpty()) playlist.channels else playlist.live
                key.startsWith("c:") && key.count { it == ':' } == 1 -> {
                    val code = key.removePrefix("c:")
                    playlist.live.filter { countryOf(it) == code }
                }
                key.startsWith("c:") -> {
                    val parts = key.split(':')
                    val code = parts[1]
                    val sub = parts[2]
                    playlist.live.filter {
                        countryOf(it) == code && (sub == "all" || it.sub == sub)
                    }
                }
                else -> playlist.live
            }
            val shown = if (key == "all" && list.size > ALL_LIMIT) {
                list.take(ALL_LIMIT)
            } else {
                list
            }
            main.post {
                if (gen != liveGen || isFinishing || isDestroyed) return@post
                channelAdapter.submit(shown, favs)
                currentIndex = -1
                findViewById<TextView>(R.id.channelHeader).text = if (shown.size < list.size) {
                    "${I18n.t("channels")} · ${shown.size} / ${list.size}"
                } else {
                    "${I18n.t("channels")} · ${list.size}"
                }
            }
        }
    }

    private fun onChannelPicked(index: Int, channel: Channel) {
        if (currentIndex == index && PlayerHub.currentUrl() == channel.url) {
            startActivity(
                Intent(this, PlayerActivity::class.java)
                    .putExtra("title", channel.name)
                    .putExtra("url", channel.url)
                    .putExtra("number", index + 1)
                    .putExtra("kind", "live")
            )
            return
        }
        currentIndex = index
        channelAdapter.select(index)
        PlayerHub.cancelPending()
        PlayerHub.play(this, channel.url)
    }

    private fun setupVodShell() {
        posterGrid.layoutManager = GridLayoutManager(this, 5)
        seriesGrid.layoutManager = GridLayoutManager(this, 5)
        posterGrid.setHasFixedSize(true)
        seriesGrid.setHasFixedSize(true)
        posterGrid.setItemViewCacheSize(20)
        seriesGrid.setItemViewCacheSize(20)
        posterGrid.itemAnimator = null
        seriesGrid.itemAnimator = null

        movieAdapter = PosterAdapter { _, channel -> playVod(channel) }
        seriesAdapter = PosterAdapter { _, channel -> openSeries(channel) }
        posterGrid.adapter = movieAdapter
        seriesGrid.adapter = seriesAdapter

        chipNewest.apply {
            text = I18n.t("newest")
            enableTvFocus(1.04f)
            setOnClickListener { movieSortNewest = true; updateMovieChips(); refreshMovies() }
        }
        chipClassics.apply {
            text = I18n.t("classics")
            enableTvFocus(1.04f)
            setOnClickListener { movieSortNewest = false; updateMovieChips(); refreshMovies() }
        }
        findViewById<TextView>(R.id.chipRange).apply {
            text = I18n.t("year_range")
            enableTvFocus(1.04f)
            setOnClickListener { showYearRangeOverlay() }
        }
        seriesChipNewest.apply {
            text = I18n.t("newest")
            enableTvFocus(1.04f)
            setOnClickListener { seriesSortNewest = true; updateSeriesChips(); refreshSeries() }
        }
        seriesChipClassics.apply {
            text = I18n.t("classics")
            enableTvFocus(1.04f)
            setOnClickListener { seriesSortNewest = false; updateSeriesChips(); refreshSeries() }
        }
        updateMovieChips()
        updateSeriesChips()

        findViewById<EditText>(R.id.searchBox).apply {
            hint = I18n.t("search_hint")
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    movieQuery = s?.toString().orEmpty()
                    main.removeCallbacks(movieSearchTask)
                    main.postDelayed(movieSearchTask, SEARCH_DEBOUNCE_MS)
                }
            })
        }
        findViewById<EditText>(R.id.seriesSearchBox).apply {
            hint = I18n.t("search_hint")
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    seriesQuery = s?.toString().orEmpty()
                    main.removeCallbacks(seriesSearchTask)
                    main.postDelayed(seriesSearchTask, SEARCH_DEBOUNCE_MS)
                }
            })
        }
    }

    private fun updateMovieChips() {
        chipNewest.isSelected = movieSortNewest
        chipClassics.isSelected = !movieSortNewest
    }

    private fun updateSeriesChips() {
        seriesChipNewest.isSelected = seriesSortNewest
        seriesChipClassics.isSelected = !seriesSortNewest
    }

    private fun setupOverlay() {
        pickAdapter = PickAdapter { id -> onOverlayPicked(id) }
        overlayList.layoutManager = LinearLayoutManager(this)
        overlayList.setHasFixedSize(true)
        overlayList.itemAnimator = null
        overlayList.adapter = pickAdapter
    }

    private fun overlayOpen(): Boolean = listOverlay.visibility == View.VISIBLE

    private fun hideOverlay() {
        listOverlay.visibility = View.GONE
        overlayEpisodes = emptyList()
        overlayYearPick = false
    }

    private fun showOverlay(title: String) {
        overlayTitle.text = title
        listOverlay.visibility = View.VISIBLE
        overlayList.requestFocus()
    }

    private fun onOverlayPicked(id: Int) {
        if (overlayYearPick) {
            when (id) {
                0 -> { yearFrom = 2020; yearTo = 2100 }
                1 -> { yearFrom = 2010; yearTo = 2019 }
                2 -> { yearFrom = 2000; yearTo = 2009 }
                3 -> { yearFrom = 1990; yearTo = 1999 }
                else -> { yearFrom = 0; yearTo = 0 }
            }
            hideOverlay()
            refreshMovies()
            return
        }
        val ep = overlayEpisodes.getOrNull(id) ?: return
        hideOverlay()
        PlayerHub.play(this, ep.url)
        startActivity(
            Intent(this, PlayerActivity::class.java)
                .putExtra("title", ep.name)
                .putExtra("url", ep.url)
                .putExtra("kind", "vod")
        )
    }

    private fun rebuildCountryBars() {
        if (!ready) return
        buildCountryChips(vodCountryBar, movieCountryList, vodCountry) { code ->
            vodCountry = code
            rebuildCountryBars()
            refreshMovies()
        }
        buildCountryChips(
            seriesCountryBar,
            seriesCountryList,
            seriesCountry
        ) { code ->
            seriesCountry = code
            rebuildCountryBars()
            refreshSeries()
        }
    }

    private fun buildCountryChips(
        container: LinearLayout,
        countries: List<Pair<String, Int>>,
        selected: String?,
        onPick: (String?) -> Unit
    ) {
        container.removeAllViews()
        val density = resources.displayMetrics.density
        val margin = (8 * density).toInt()
        val padH = (16 * density).toInt()
        val padV = (10 * density).toInt()

        fun addChip(label: String, code: String?) {
            val chip = TextView(this)
            chip.text = label
            chip.setTextColor(ContextCompat.getColor(this, R.color.text))
            chip.textSize = 14f
            chip.gravity = Gravity.CENTER
            chip.setPadding(padH, padV, padH, padV)
            chip.background = ContextCompat.getDrawable(this, R.drawable.chip_bg)
            chip.isSelected = selected == code
            chip.isFocusable = true
            chip.isClickable = true
            chip.enableTvFocus(1.05f)
            chip.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = margin }
            chip.setOnClickListener { onPick(code) }
            container.addView(chip)
        }

        addChip(I18n.t("all"), null)
        for ((code, _) in countries) {
            addChip("${Taxonomy.flag(code)} ${Taxonomy.countryName(code)}", code)
        }
    }

    private fun syncVodCountry(code: String?) {
        if (!ready) return
        io.execute {
            val nextVod =
                if (code != null && playlist.movies.any { countryOf(it) == code }) code else null
            val nextSeries =
                if (code != null && playlist.series.any { countryOf(it) == code }) code else null
            main.post {
                if (isFinishing || isDestroyed || !ready) return@post
                vodCountry = nextVod
                seriesCountry = nextSeries
                rebuildCountryBars()
                refreshMovies()
                refreshSeries()
            }
        }
    }

    private var yearFrom = 0
    private var yearTo = 0

    private fun showYearRangeOverlay() {
        overlayYearPick = true
        overlayEpisodes = emptyList()
        pickAdapter.submitLabels(
            listOf("2020+", "2010-2019", "2000-2009", "1990-1999", I18n.t("all"))
        )
        showOverlay(I18n.t("year_range"))
    }

    private fun refreshMovies() {
        if (!ready) return
        val gen = ++movieGen
        val country = vodCountry
        val query = movieQuery
        val newest = movieSortNewest
        val from = yearFrom
        val to = yearTo
        io.execute {
            val filtered = playlist.movies.filter { channel ->
                val countryOk = country == null || countryOf(channel) == country
                val yearOk = if (from == 0 && to == 0) true else {
                    val y = channel.year ?: return@filter false
                    y in from..to
                }
                val queryOk = query.isBlank() ||
                    channel.name.contains(query, ignoreCase = true)
                countryOk && yearOk && queryOk
            }
            val sorted = if (newest) {
                filtered.sortedWith(compareByDescending<Channel> { it.year ?: 0 }.thenBy { it.name })
            } else {
                filtered.sortedWith(compareBy<Channel> { it.year ?: Int.MAX_VALUE }.thenBy { it.name })
            }
            val cap = if (query.isBlank()) GRID_LIMIT else SEARCH_LIMIT
            val shown = if (sorted.size > cap) sorted.take(cap) else sorted
            main.post {
                if (gen != movieGen || isFinishing || isDestroyed) return@post
                movieAdapter.submit(shown)
                findViewById<TextView>(R.id.vodEmpty).visibility =
                    if (shown.isEmpty()) View.VISIBLE else View.GONE
                vodCount.text = if (shown.size < sorted.size) {
                    "${I18n.t("tab_movies")} · ${shown.size} / ${sorted.size}"
                } else {
                    "${I18n.t("tab_movies")} · ${sorted.size}"
                }
            }
        }
    }

    private fun refreshSeries() {
        if (!ready) return
        val gen = ++seriesGen
        val country = seriesCountry
        val query = seriesQuery
        val newest = seriesSortNewest
        io.execute {
            val cards = playlist.series
                .filter { country == null || countryOf(it) == country }
                .groupBy { it.seriesName ?: it.name }
                .map { (name, eps) -> eps.first().copy(name = name) }
                .filter { query.isBlank() || it.name.contains(query, ignoreCase = true) }
            val sorted = if (newest) {
                cards.sortedWith(compareByDescending<Channel> { it.year ?: 0 }.thenBy { it.name })
            } else {
                cards.sortedWith(compareBy<Channel> { it.year ?: Int.MAX_VALUE }.thenBy { it.name })
            }
            val cap = if (query.isBlank()) GRID_LIMIT else SEARCH_LIMIT
            val shown = if (sorted.size > cap) sorted.take(cap) else sorted
            main.post {
                if (gen != seriesGen || isFinishing || isDestroyed) return@post
                seriesAdapter.submit(shown)
                findViewById<TextView>(R.id.seriesEmpty).visibility =
                    if (shown.isEmpty()) View.VISIBLE else View.GONE
                seriesCount.text = if (shown.size < sorted.size) {
                    "${I18n.t("tab_series")} · ${shown.size} / ${sorted.size}"
                } else {
                    "${I18n.t("tab_series")} · ${sorted.size}"
                }
            }
        }
    }

    private fun playVod(channel: Channel) {
        PlayerHub.play(this, channel.url)
        startActivity(
            Intent(this, PlayerActivity::class.java)
                .putExtra("title", channel.name)
                .putExtra("url", channel.url)
                .putExtra("kind", "vod")
        )
    }

    private fun openSeries(card: Channel) {
        val url = card.url
        if (url.startsWith("xtream-series://")) {
            overlayYearPick = false
            overlayEpisodes = emptyList()
            pickAdapter.submitLabels(listOf(I18n.t("loading")))
            showOverlay(card.name)
            io.execute {
                val episodes = runCatching { XtreamClient.episodes(url) }.getOrDefault(emptyList())
                main.post {
                    if (isFinishing || isDestroyed) return@post
                    if (episodes.isEmpty()) {
                        hideOverlay()
                        toast(I18n.t("no_items"))
                    } else {
                        showEpisodeOverlay(card.name, episodes)
                    }
                }
            }
            return
        }
        io.execute {
            val episodes = playlist.series
                .filter { (it.seriesName ?: it.name) == card.name }
                .sortedWith(compareBy<Channel> { it.season ?: 0 }.thenBy { it.episode ?: 0 })
            main.post {
                if (isFinishing || isDestroyed) return@post
                if (episodes.isEmpty()) {
                    toast(I18n.t("no_items"))
                } else {
                    showEpisodeOverlay(card.name, episodes)
                }
            }
        }
    }

    private fun showEpisodeOverlay(title: String, episodes: List<Channel>) {
        overlayYearPick = false
        overlayEpisodes = episodes
        pickAdapter.submitLabels(episodes.map { it.name })
        showOverlay(title)
    }

    private fun setupSettings() {
        findViewById<TextView>(R.id.settingsLangTitle).text = I18n.t("settings_language")
        findViewById<TextView>(R.id.settingsAspectTitle).text = I18n.t("settings_aspect")
        findViewById<TextView>(R.id.aspectFit).text = I18n.t("aspect_fit")
        findViewById<TextView>(R.id.aspectFill).text = I18n.t("aspect_fill")
        findViewById<TextView>(R.id.aspectZoom).text = I18n.t("aspect_zoom")
        findViewById<TextView>(R.id.btnPlaylist).text = I18n.t("settings_playlist")
        findViewById<TextView>(R.id.btnDevice).text = I18n.t("settings_device")
        findViewById<TextView>(R.id.btnUpdate).text = I18n.t("settings_update")
        findViewById<TextView>(R.id.settingsVersion).text =
            "${I18n.t("settings_about")}: ${BuildConfig.VERSION_NAME}"

        findViewById<TextView>(R.id.langTr).isSelected = I18n.lang == Lang.TR
        findViewById<TextView>(R.id.langDe).isSelected = I18n.lang == Lang.DE
        findViewById<TextView>(R.id.langEn).isSelected = I18n.lang == Lang.EN

        listOf(
            R.id.langTr, R.id.langDe, R.id.langEn,
            R.id.aspectFit, R.id.aspectFill, R.id.aspectZoom,
            R.id.btnPlaylist, R.id.btnDevice, R.id.btnUpdate
        ).forEach { id ->
            findViewById<TextView>(id).enableTvFocus(1.03f)
        }

        findViewById<TextView>(R.id.langTr).setOnClickListener { switchLang(Lang.TR) }
        findViewById<TextView>(R.id.langDe).setOnClickListener { switchLang(Lang.DE) }
        findViewById<TextView>(R.id.langEn).setOnClickListener { switchLang(Lang.EN) }

        findViewById<TextView>(R.id.aspectFit).setOnClickListener { setAspect(0) }
        findViewById<TextView>(R.id.aspectFill).setOnClickListener { setAspect(1) }
        findViewById<TextView>(R.id.aspectZoom).setOnClickListener { setAspect(2) }

        findViewById<TextView>(R.id.btnPlaylist).setOnClickListener {
            startActivity(Intent(this, SetupActivity::class.java))
        }
        findViewById<TextView>(R.id.btnDevice).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle(I18n.t("settings_device"))
                .setMessage("MAC: ${Store.mac(this)}\nPIN: ${Store.pin(this)}")
                .setPositiveButton(I18n.t("ok"), null)
                .show()
        }
        findViewById<TextView>(R.id.btnUpdate).setOnClickListener {
            UpdateChecker.check(this, manual = true)
        }
    }

    private fun switchLang(lang: Lang) {
        I18n.set(this, lang)
        recreate()
    }

    private fun setAspect(mode: Int) {
        Store.setAspect(this, mode)
        applyAspect()
    }

    private fun applyAspect() {
        bgPlayer.resizeMode = when (Store.aspect(this)) {
            1 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            2 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
    }

    private fun toast(message: String) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && overlayOpen()) {
            if (event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_ESCAPE) {
                hideOverlay()
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onStart() {
        super.onStart()
        if (::bgPlayer.isInitialized) {
            bgPlayer.player = PlayerHub.player(this)
        }
    }

    override fun onStop() {
        super.onStop()
        if (::bgPlayer.isInitialized) {
            bgPlayer.player = null
        }
    }

    override fun onResume() {
        super.onResume()
        if (ready && ::favorites.isInitialized) {
            favorites = Store.favorites(this).toMutableSet()
            if (activeTab == 0) applyTreeFilter(currentTreeKey)
        }
    }

    override fun onDestroy() {
        main.removeCallbacks(movieSearchTask)
        main.removeCallbacks(seriesSearchTask)
        super.onDestroy()
        io.shutdown()
        if (isFinishing) {
            PlayerHub.release()
        }
    }
}
