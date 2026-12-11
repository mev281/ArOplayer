package com.aroplayer.tv

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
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
import com.aroplayer.tv.ui.PosterAdapter
import com.aroplayer.tv.ui.TreeAdapter
import com.aroplayer.tv.ui.TreeItem
import com.aroplayer.tv.update.UpdateChecker
import java.util.concurrent.Executors

class HomeActivity : AppCompatActivity() {

    private lateinit var playlist: Playlist
    private lateinit var favorites: MutableSet<String>

    private lateinit var bgPlayer: PlayerView
    private lateinit var treeList: RecyclerView
    private lateinit var channelList: RecyclerView
    private lateinit var posterGrid: RecyclerView
    private lateinit var seriesGrid: RecyclerView

    private lateinit var treeAdapter: TreeAdapter
    private lateinit var channelAdapter: ChannelAdapter
    private lateinit var movieAdapter: PosterAdapter
    private lateinit var seriesAdapter: PosterAdapter

    private lateinit var livePane: View
    private lateinit var vodPane: View
    private lateinit var seriesPane: View
    private lateinit var settingsPane: View

    private lateinit var tabLive: TextView
    private lateinit var tabMovies: TextView
    private lateinit var tabSeries: TextView
    private lateinit var tabSettings: TextView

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

    /** `Tümü` seçiliyken tek seferde adaptöre verilen en fazla kanal sayısı. */
    private val ALL_LIMIT = 1000

    private var movieSortNewest = true
    private var seriesSortNewest = true
    private var movieQuery = ""
    private var seriesQuery = ""
    private var vodCountry: String? = null
    private var seriesCountry: String? = null
    private var liveQuery = ""
    private var recentKeys = ArrayList<String>()
    private var sleepMinutes = 0
    private val sleepRunnable = Runnable {
        PlayerHub.release()
        finishAffinity()
    }
    private lateinit var vodCountryBar: LinearLayout
    private lateinit var seriesCountryBar: LinearLayout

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
        setupSettings()
        applyAspect()
        selectTab(0)
        loadAsync()

        UpdateChecker.check(this)
    }

    /**
     * 93.000+ kanallık listelerde okuma, ayrıştırma, ülke hesabı ve tüm
     * türetilmiş listeler arka plan iş parçacığında hazırlanır; UI thread'de
     * yalnızca hazır listeler adaptörlere bağlanır.
     */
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
                        val lastKey = recentKeys.firstOrNull()
                        if (!lastKey.isNullOrBlank()) {
                            val lastCh = playlist.live.firstOrNull { it.key == lastKey }
                            if (lastCh != null && PlayerHub.currentUrl().isNullOrBlank()) {
                                PlayerHub.play(this, lastCh.url)
                            }
                        }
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

    /** Yükleme hatasında çökme yerine ekranda mesaj gösterip güvenli çıkış. */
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
    }

    private fun setupTabs() {
        tabLive.text = I18n.t("tab_live")
        tabMovies.text = I18n.t("tab_movies")
        tabSeries.text = I18n.t("tab_series")
        tabSettings.text = I18n.t("tab_settings")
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
        when (index) {
            0 -> treeList.requestFocus()
            1 -> posterGrid.requestFocus()
            2 -> seriesGrid.requestFocus()
            else -> settingsPane.requestFocus()
        }
    }

    // ---------------------------------------------------------------- canlı tv

    private fun setupLiveShell() {
        treeList.layoutManager = LinearLayoutManager(this)
        channelList.layoutManager = LinearLayoutManager(this)
        treeList.setHasFixedSize(true)
        channelList.setHasFixedSize(true)
        treeList.setItemViewCacheSize(30)
        channelList.setItemViewCacheSize(30)

        treeAdapter = TreeAdapter { index, item -> onTreePicked(index, item) }
        channelAdapter = ChannelAdapter { index, channel -> onChannelPicked(index, channel) }

        treeList.adapter = treeAdapter
        channelList.adapter = channelAdapter
        recentKeys = ArrayList(
            getSharedPreferences("aro_extra", MODE_PRIVATE)
                .getString("recent", "")!!
                .split("|")
                .filter { it.isNotBlank() }
        )
        val chHeader = findViewById<TextView>(R.id.channelHeader)
        (chHeader.parent as? LinearLayout)?.let { box ->
            val searchLive = EditText(this).apply {
                hint = "Kanal ara..."
                setHintTextColor(ContextCompat.getColor(context, R.color.text_dim))
                setTextColor(ContextCompat.getColor(context, R.color.text))
                setBackgroundResource(R.drawable.item_bg)
                textSize = 14f
                isSingleLine = true
                setPadding(24, 14, 24, 14)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(6, 4, 6, 8) }
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    override fun afterTextChanged(s: Editable?) {
                        liveQuery = s?.toString()?.trim().orEmpty()
                        applyTreeFilter(currentTreeKey)
                    }
                })
            }
            box.addView(searchLive, 1)
        }
    }

    private fun rebuildTree() {
        if (!ready) return
        val items = ArrayList<TreeItem>()
        val liveAll = playlist.live
        val favCount = liveAll.count { favorites.contains(it.key) }
        items.add(TreeItem("🕒 Son İzlenenler", 0, "recent", count = recentKeys.size))
        items.add(TreeItem(I18n.t("favorites"), 0, "fav", count = favCount))
        items.add(TreeItem(I18n.t("all"), 0, "all", count = liveAll.size))

        val countries = liveCountryList
        for ((code, count) in countries) {
            val expanded = expandedCountry == code
            items.add(
                TreeItem(
                    label = "${Taxonomy.flag(code)} ${Taxonomy.countryName(code)}",
                    level = 0,
                    key = "c:$code",
                    expandable = true,
                    expanded = expanded,
                    count = count
                )
            )
            if (expanded) {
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
        treeAdapter.submit(items)
        treeAdapter.selectByKey(currentTreeKey)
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
        val baseList = when { key == "recent" -> { val map = playlist.live.associateBy { it.key }; recentKeys.mapNotNull { map[it] } }
            key == "fav" -> playlist.live.filter { favorites.contains(it.key) }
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
                    countryOf(it) == code &&
                        (sub == "all" || it.sub == sub)
                }
            }
            else -> playlist.live
        }
        val list = if (liveQuery.isBlank()) baseList else {
            val pool = if (key == "all") (if (playlist.live.isEmpty()) playlist.channels else playlist.live) else baseList
            pool.filter { it.name.contains(liveQuery, ignoreCase = true) }
        }
        val shown = if (liveQuery.isBlank() && key == "all" && list.size > ALL_LIMIT) {
            list.take(ALL_LIMIT)
        } else {
            list
        }
        channelAdapter.submit(shown, favorites)
        currentIndex = -1
        findViewById<TextView>(R.id.channelHeader).text = if (shown.size < list.size) {
            "${I18n.t("channels")} · ${shown.size} / ${list.size}"
        } else {
            "${I18n.t("channels")} · ${list.size}"
        }
    }

    private fun isAdultContent(c: Channel): Boolean {
        val text = "${c.group} ${c.name}".uppercase()
        return listOf("+18", "18+", "ADULT", "XXX", "EROTIC", "PORN", "SEX").any { text.contains(it) }
    }

    private fun checkParentalPin(c: Channel, onAllowed: () -> Unit) {
        val pin = getSharedPreferences("aro_extra", MODE_PRIVATE).getString("parental_pin", "").orEmpty()
        if (pin.isBlank() || !isAdultContent(c)) {
            onAllowed()
            return
        }
        val input = EditText(this).apply {
            hint = "4 haneli PIN"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this)
            .setTitle("🔒 Ebeveyn Kilidi")
            .setMessage("Bu içeriği açmak için PIN şifrenizi girin:")
            .setView(input)
            .setPositiveButton(I18n.t("ok")) { _, _ ->
                if (input.text.toString() == pin) onAllowed()
                else toast("Hatalı PIN!")
            }
            .setNegativeButton(I18n.t("cancel"), null)
            .show()
    }

    private fun onChannelPicked(index: Int, channel: Channel) {
        checkParentalPin(channel) {
            onChannelPickedInternal(index, channel)
        }
    }

    private fun onChannelPickedInternal(index: Int, channel: Channel) {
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
        recentKeys.remove(channel.key)
        recentKeys.add(0, channel.key)
        if (recentKeys.size > 20) recentKeys.removeAt(recentKeys.lastIndex)
        getSharedPreferences("aro_extra", MODE_PRIVATE)
            .edit()
            .putString("recent", recentKeys.joinToString("|"))
            .apply()
        currentIndex = index
        channelAdapter.select(index)
        PlayerHub.play(this, channel.url)
    }

    // ------------------------------------------------------------ film / dizi

    private fun setupVodShell() {
        posterGrid.layoutManager = GridLayoutManager(this, 6)
        seriesGrid.layoutManager = GridLayoutManager(this, 6)
        posterGrid.setHasFixedSize(true)
        seriesGrid.setHasFixedSize(true)
        posterGrid.setItemViewCacheSize(30)
        seriesGrid.setItemViewCacheSize(30)

        movieAdapter = PosterAdapter { _, channel -> checkParentalPin(channel) { playVod(channel) } }
        seriesAdapter = PosterAdapter { _, channel -> checkParentalPin(channel) { openSeries(channel) } }
        posterGrid.adapter = movieAdapter
        seriesGrid.adapter = seriesAdapter

        findViewById<TextView>(R.id.chipNewest).apply {
            text = I18n.t("newest")
            setOnClickListener { movieSortNewest = true; refreshMovies() }
        }
        findViewById<TextView>(R.id.chipClassics).apply {
            text = I18n.t("classics")
            setOnClickListener { movieSortNewest = false; refreshMovies() }
        }
        findViewById<TextView>(R.id.chipRange).apply {
            text = I18n.t("year_range")
            setOnClickListener { showYearRangeDialog() }
        }
        findViewById<TextView>(R.id.seriesChipNewest).apply {
            text = I18n.t("newest")
            setOnClickListener { seriesSortNewest = true; refreshSeries() }
        }
        findViewById<TextView>(R.id.seriesChipClassics).apply {
            text = I18n.t("classics")
            setOnClickListener { seriesSortNewest = false; refreshSeries() }
        }

        findViewById<EditText>(R.id.searchBox).apply {
            hint = I18n.t("search_hint")
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    movieQuery = s?.toString().orEmpty()
                    refreshMovies()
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
                    refreshSeries()
                }
            })
        }

        refreshMovies()
        refreshSeries()
        rebuildCountryBars()
    }

    /** Filmler ve Diziler için ülke seçim çubuklarını doldurur. */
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

    /** Canlı TV'de seçilen ülkeyi film/dizi sekmelerine taşır. */
    private fun syncVodCountry(code: String?) {
        vodCountry = if (code != null && playlist.movies.any { countryOf(it) == code }) code else null
        seriesCountry =
            if (code != null && playlist.series.any { countryOf(it) == code }) code else null
        rebuildCountryBars()
        refreshMovies()
        refreshSeries()
    }

    private var yearFrom = 0
    private var yearTo = 0

    private fun showYearRangeDialog() {
        val decades = arrayOf("2020+", "2010-2019", "2000-2009", "1990-1999", "Tümü")
        AlertDialog.Builder(this)
            .setTitle(I18n.t("year_range"))
            .setItems(decades) { _, which ->
                when (which) {
                    0 -> { yearFrom = 2020; yearTo = 2100 }
                    1 -> { yearFrom = 2010; yearTo = 2019 }
                    2 -> { yearFrom = 2000; yearTo = 2009 }
                    3 -> { yearFrom = 1990; yearTo = 1999 }
                    else -> { yearFrom = 0; yearTo = 0 }
                }
                refreshMovies()
            }
            .show()
    }

    private fun refreshMovies() {
        if (!ready) return
        val filtered = playlist.movies.filter { channel ->
            val countryOk = vodCountry == null || countryOf(channel) == vodCountry
            val yearOk = if (yearFrom == 0 && yearTo == 0) true else {
                val y = channel.year ?: return@filter false
                y in yearFrom..yearTo
            }
            val queryOk = movieQuery.isBlank() ||
                channel.name.contains(movieQuery, ignoreCase = true)
            countryOk && yearOk && queryOk
        }
        val sorted = if (movieSortNewest) {
            filtered.sortedWith(compareByDescending<Channel> { it.year ?: 0 }.thenBy { it.name })
        } else {
            filtered.sortedWith(compareBy<Channel> { it.year ?: Int.MAX_VALUE }.thenBy { it.name })
        }
        movieAdapter.submit(sorted)
        findViewById<TextView>(R.id.vodEmpty).visibility =
            if (sorted.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun refreshSeries() {
        if (!ready) return
        val cards = playlist.series
            .filter { seriesCountry == null || countryOf(it) == seriesCountry }
            .groupBy { it.seriesName ?: it.name }
            .map { (name, eps) -> eps.first().copy(name = name) }
            .filter { seriesQuery.isBlank() || it.name.contains(seriesQuery, ignoreCase = true) }
        val sorted = if (seriesSortNewest) {
            cards.sortedWith(compareByDescending<Channel> { it.year ?: 0 }.thenBy { it.name })
        } else {
            cards.sortedWith(compareBy<Channel> { it.year ?: Int.MAX_VALUE }.thenBy { it.name })
        }
        seriesAdapter.submit(sorted)
        findViewById<TextView>(R.id.seriesEmpty).visibility =
            if (sorted.isEmpty()) View.VISIBLE else View.GONE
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
            val dialog = AlertDialog.Builder(this)
                .setTitle(card.name)
                .setMessage(I18n.t("loading"))
                .setNegativeButton(I18n.t("cancel"), null)
                .create()
            dialog.show()
            Thread {
                val episodes = runCatching { XtreamClient.episodes(url) }.getOrDefault(emptyList())
                runOnUiThread {
                    if (isFinishing) return@runOnUiThread
                    dialog.dismiss()
                    if (episodes.isEmpty()) {
                        toast(I18n.t("no_items"))
                    } else {
                        showEpisodePicker(card.name, episodes)
                    }
                }
            }.start()
            return
        }
        val episodes = playlist.series
            .filter { (it.seriesName ?: it.name) == card.name }
            .sortedWith(compareBy<Channel> { it.season ?: 0 }.thenBy { it.episode ?: 0 })
        if (episodes.isEmpty()) {
            toast(I18n.t("no_items"))
        } else {
            showEpisodePicker(card.name, episodes)
        }
    }

    private fun showEpisodePicker(title: String, episodes: List<Channel>) {
        val labels = episodes.map { it.name }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(labels) { _, which ->
                val ep = episodes[which]
                PlayerHub.play(this, ep.url)
                startActivity(
                    Intent(this, PlayerActivity::class.java)
                        .putExtra("title", ep.name)
                        .putExtra("url", ep.url)
                        .putExtra("kind", "vod")
                )
            }
            .show()
    }

    // -------------------------------------------------------------- ayarlar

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

    // ------------------------------------------------------------- yaşam döngü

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
        com.aroplayer.tv.net.PanelClient.reportStatusAsync(this, "Ana Menü")
        if (ready && ::favorites.isInitialized) {
            favorites = Store.favorites(this).toMutableSet()
            if (activeTab == 0) applyTreeFilter(currentTreeKey)
        }
    }

    private var lastBackMs = 0L

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        val overlay = findViewById<View>(R.id.menuOverlay)
        val scrim = findViewById<View>(R.id.bgScrim)
        if (event.action == android.view.KeyEvent.ACTION_DOWN) {
            if (event.keyCode == android.view.KeyEvent.KEYCODE_BACK) {
                if (overlay != null && overlay.visibility == View.VISIBLE) {
                    overlay.visibility = View.GONE
                    scrim?.visibility = View.GONE
                    bgPlayer.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    return true
                } else {
                    val now = System.currentTimeMillis()
                    if (now - lastBackMs < 1500L) {
                        return super.dispatchKeyEvent(event)
                    }
                    lastBackMs = now
                    overlay?.visibility = View.VISIBLE
                    scrim?.visibility = View.VISIBLE
                    applyAspect()
                    treeList.requestFocus()
                    toast("Menü açıldı (Çıkmak için tekrar Geri basın)")
                    return true
                }
            }
            if (overlay != null && overlay.visibility != View.VISIBLE &&
                (event.keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == android.view.KeyEvent.KEYCODE_ENTER)) {
                overlay.visibility = View.VISIBLE
                scrim?.visibility = View.VISIBLE
                applyAspect()
                treeList.requestFocus()
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        super.onDestroy()
        io.shutdown()
        if (isFinishing) {
            PlayerHub.release()
        }
    }
}
