package com.aroplayer.tv

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.aroplayer.tv.data.Channel
import com.aroplayer.tv.data.Playlist
import com.aroplayer.tv.data.Store
import com.aroplayer.tv.player.PlayerHub
import com.aroplayer.tv.ui.CategoryAdapter
import com.aroplayer.tv.ui.ChannelAdapter
import com.aroplayer.tv.update.UpdateChecker

class HomeActivity : AppCompatActivity() {

    private lateinit var playlist: Playlist
    private lateinit var categoryAdapter: CategoryAdapter
    private lateinit var channelAdapter: ChannelAdapter
    private lateinit var categoryList: RecyclerView
    private lateinit var channelList: RecyclerView
    private lateinit var preview: PlayerView
    private lateinit var previewTitle: TextView
    private lateinit var homeStatus: TextView

    private var currentGroup: String? = null
    private var currentIndex = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val loaded = Store.loadPlaylist(this)
        if (loaded == null) {
            startActivity(Intent(this, SetupActivity::class.java))
            finish()
            return
        }
        playlist = loaded
        setContentView(R.layout.activity_home)

        categoryList = findViewById(R.id.categoryList)
        channelList = findViewById(R.id.channelList)
        preview = findViewById(R.id.previewPlayer)
        previewTitle = findViewById(R.id.previewTitle)
        homeStatus = findViewById(R.id.homeStatus)

        categoryList.layoutManager = LinearLayoutManager(this)
        channelList.layoutManager = LinearLayoutManager(this)

        categoryAdapter = CategoryAdapter { index, group ->
            currentGroup = if (index == 0) null else group
            categoryAdapter.select(index)
            showChannels(currentGroup)
            channelList.requestFocus()
        }

        channelAdapter = ChannelAdapter { index, channel ->
            onChannelPicked(index, channel)
        }

        categoryList.adapter = categoryAdapter
        channelList.adapter = channelAdapter

        val groups = ArrayList<String>()
        groups.add("Tümü")
        groups.addAll(playlist.groups)
        categoryAdapter.submit(groups)
        categoryAdapter.select(0)
        showChannels(null)

        homeStatus.visibility = View.VISIBLE
        homeStatus.text = "${playlist.channels.size} kanal"
        categoryList.requestFocus()

        UpdateChecker.check(this)
    }

    private fun showChannels(group: String?) {
        channelAdapter.submit(playlist.byGroup(group))
        currentIndex = -1
    }

    private fun onChannelPicked(index: Int, channel: Channel) {
        if (currentIndex == index && PlayerHub.currentUrl() == channel.url) {
            startActivity(Intent(this, PlayerActivity::class.java).putExtra("title", channel.name))
            return
        }
        currentIndex = index
        channelAdapter.select(index)
        previewTitle.text = channel.name
        PlayerHub.play(this, channel.url)
    }

    override fun onStart() {
        super.onStart()
        if (::preview.isInitialized) {
            preview.player = PlayerHub.player(this)
        }
    }

    override fun onStop() {
        super.onStop()
        if (::preview.isInitialized) {
            preview.player = null
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) {
            PlayerHub.release()
        }
    }
}
