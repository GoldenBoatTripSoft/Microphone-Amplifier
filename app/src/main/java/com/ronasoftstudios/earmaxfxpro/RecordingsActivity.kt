package com.ronasoftstudios.earmaxfxpro

import android.content.Intent
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.SeekBar
import androidx.activity.addCallback
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.ronasoftstudios.earmaxfxpro.ads.InListAds
import com.ronasoftstudios.earmaxfxpro.ads.ListNativeAds
import com.ronasoftstudios.earmaxfxpro.ads.showBottomBanner
import com.ronasoftstudios.earmaxfxpro.ads.showInterThen
import com.ronasoftstudios.earmaxfxpro.databinding.ActivityRecordingsBinding
import com.ronasoftstudios.earmaxfxpro.databinding.ItemNativeAdBinding
import com.ronasoftstudios.earmaxfxpro.databinding.ItemRecordingBinding
import com.ronasoftstudios.earmaxfxpro.util.Logger
import com.vnnami.applib.utils.ads.AdsScript
import java.util.Locale

/**
 * Saved recordings — the sample's `RecordingsActivity`.
 *
 * Behaviour confirmed against the real app (docs/clone-capture/SCREEN_MAP.md §2):
 *  - Action bar shows SELECT at rest; in select mode it becomes CANCEL, and DELETE only appears once
 *    at least one row is checked.
 *  - **Delete happens immediately — the sample shows no confirmation dialog.**
 *  - Tapping play expands the row's inline player and swaps ic_play -> ic_pause.
 *  - Empty list -> the centred red note + "NO RECORDINGS", and the SELECT action disappears.
 *
 * Ads on this screen (docs/AD_PLACEMENTS.md): `banner_files` pinned to the bottom edge, `native_files`
 * injected into the list, and `inter_back_home` on the way back to the amplifier — fired from the
 * ActionBar arrow *and* the system back gesture, so the placement is measured once per exit however
 * the user leaves. Playing a clip is a core action and stays ad-free.
 */
class RecordingsActivity : BaseActivity() {

    private lateinit var b: ActivityRecordingsBinding
    private lateinit var adapter: RecordingsAdapter

    // Insets are handled here (see onCreate): the base's status-bar padding alone is not enough,
    // because the ActionBar overlays the content under enforced edge-to-edge.
    override val padStatusBarContent: Boolean get() = false

    private var selectMode = false
    private var player: MediaPlayer? = null
    private var playingPos = RecyclerView.NO_POSITION
    private val ui = Handler(Looper.getMainLooper())

    /** In-list natives for the recordings list. */
    private val listNatives by lazy { ListNativeAds(this, AdsScript.NATIVE_FILES) }

    /** Set once the back-to-home interstitial is in flight — see [goBackHome]. */
    private var leaving = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityRecordingsBinding.inflate(layoutInflater)
        setContentView(b.root)

        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        padBelowActionBar()

        adapter = RecordingsAdapter()
        b.recyclerView.layoutManager = LinearLayoutManager(this)
        b.recyclerView.adapter = adapter
        reload()

        showBottomBanner(b.bannerAdLayout, AdsScript.BANNER_FILES)
        // System back / back gesture goes through the same tax as the ActionBar arrow — and gets the
        // same CLICK trace, so the exit is measurable whichever route the user takes.
        onBackPressedDispatcher.addCallback(this) { logClick("system.back"); goBackHome() }
    }

    /**
     * Leave for the amplifier screen behind `inter_back_home`.
     *
     * A second back press while the ad is still being fetched leaves immediately instead of queueing
     * another interstitial — one ad per exit, and never a back button that feels stuck.
     */
    private fun goBackHome() {
        if (leaving) { finish(); return }
        leaving = true
        showInterThen(AdsScript.INTER_BACK_HOME) { finish() }
    }

    override fun onPause() {
        super.onPause()
        stopPlayback()
    }

    override fun onDestroy() {
        super.onDestroy()
        ui.removeCallbacksAndMessages(null)
        stopPlayback()
    }

    /**
     * Push the list below the ActionBar.
     *
     * The sample targets SDK 34, so its window is not edge-to-edge and AppCompat simply lays content
     * out beneath the bar (its `content` frame starts at y=254). This app targets SDK 36, where
     * edge-to-edge is enforced: the content frame fills the window and the bar draws over it, so the
     * first row rendered behind the bar.
     *
     * Do NOT add actionBarSize on top of the inset: AppCompat's ActionBarOverlayLayout already folds
     * the bar's height into the insets it dispatches down to content (here: 96 status + 158 bar =
     * 254). Adding it again pushed the list a further 158px down. Consuming the inset as-is lands
     * exactly on the sample's 254.
     */
    private fun padBelowActionBar() {
        ViewCompat.setOnApplyWindowInsetsListener(b.layoutRecordings) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.updatePadding(top = bars.top)
            insets
        }
    }

    private fun reload() {
        adapter.submit(Recordings.list(this))
        // contentCount, not itemCount: the latter includes the injected native rows.
        val empty = adapter.contentCount == 0
        b.emptyviewRecordings.visibility = if (empty) View.VISIBLE else View.GONE
        if (empty && selectMode) selectMode = false
        invalidateOptionsMenu()
        Logger.d("RECORDINGS_LOADED", "count=${adapter.contentCount}")
    }

    // ---------------------------------------------------------------- action bar

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_main, menu)
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        val hasItems = adapter.contentCount > 0
        menu.findItem(R.id.select)?.isVisible = hasItems && !selectMode
        menu.findItem(R.id.cancel)?.isVisible = hasItems && selectMode
        // DELETE only shows once something is actually checked.
        menu.findItem(R.id.delete)?.isVisible = hasItems && selectMode && adapter.checked.isNotEmpty()
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        android.R.id.home -> { logClick("actionbar.back"); goBackHome(); true }
        R.id.select -> { logClick("actionbar.select"); setSelectMode(true); true }
        R.id.cancel -> { logClick("actionbar.cancel"); setSelectMode(false); true }
        R.id.delete -> { logClick("actionbar.delete", "count=${adapter.checked.size}"); deleteChecked(); true }
        else -> super.onOptionsItemSelected(item)
    }

    private fun setSelectMode(on: Boolean) {
        selectMode = on
        stopPlayback()
        adapter.setSelectMode(on)
        invalidateOptionsMenu()
    }

    private fun deleteChecked() {
        adapter.checkedRecordings().forEach { Recordings.delete(it) }
        selectMode = false
        adapter.setSelectMode(false)
        reload()
    }

    // ---------------------------------------------------------------- playback

    private fun togglePlay(position: Int, r: Recording) {
        if (playingPos == position) { stopPlayback(); return }
        stopPlayback()
        player = MediaPlayer().apply {
            runCatching {
                setDataSource(r.file.absolutePath)
                prepare()
                start()
            }.onFailure {
                Logger.e("PLAY_FAIL", "file=${r.file.name}", it)
                release(); player = null; return
            }
            setOnCompletionListener { stopPlayback() }
        }
        playingPos = position
        adapter.notifyItemChanged(position)
        ui.post(progressTicker)
        Logger.d("PLAY_START", "file=${r.file.name}")
    }

    private fun stopPlayback() {
        ui.removeCallbacks(progressTicker)
        player?.runCatching { stop() }
        player?.release()
        player = null
        val old = playingPos
        playingPos = RecyclerView.NO_POSITION
        if (old != RecyclerView.NO_POSITION) adapter.notifyItemChanged(old)
    }

    private val progressTicker = object : Runnable {
        override fun run() {
            val p = player ?: return
            // Don't fight the finger: while the user drags the thumb, the 500ms tick would keep
            // snapping it back to the playhead.
            if (!userSeeking && playingPos != RecyclerView.NO_POSITION) {
                adapter.notifyItemChanged(playingPos, PAYLOAD_PROGRESS)
            }
            if (p.isPlaying) ui.postDelayed(this, 500)
        }
    }

    /** True between ACTION_DOWN and release on the inline player's seekbar — see [progressTicker]. */
    private var userSeeking = false

    private fun share(r: Recording) {
        val uri = FileProvider.getUriForFile(this, "$packageName.provider", r.file)
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "audio/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        Logger.d("SHARE_RECORDING", "file=${r.file.name}")
        startActivity(Intent.createChooser(i, getString(R.string.share_recording)))
    }

    private fun mmss(ms: Int): String {
        val s = ms / 1000
        return String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
    }

    // ---------------------------------------------------------------- adapter

    /**
     * The recordings list, with `native_files` injected per [InListAds]: one native after the first
     * card, then one every 4 cards.
     *
     * [playingPos] and every `notifyItemChanged` call use **adapter** positions, so they already
     * account for the ad rows; only reads of the backing list go through [InListAds.contentIndex].
     */
    private inner class RecordingsAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private val items = mutableListOf<Recording>()
        val checked = mutableSetOf<String>()
        private var select = false

        /** Real recordings, excluding injected ad rows. */
        val contentCount: Int get() = items.size

        fun submit(list: List<Recording>) {
            items.clear(); items.addAll(list); checked.clear(); notifyDataSetChanged()
        }

        fun setSelectMode(on: Boolean) {
            select = on; checked.clear(); notifyDataSetChanged()
        }

        fun checkedRecordings() = items.filter { it.file.absolutePath in checked }

        inner class VH(val v: ItemRecordingBinding) : RecyclerView.ViewHolder(v.root)
        inner class AdVH(val v: ItemNativeAdBinding) : RecyclerView.ViewHolder(v.root)

        override fun getItemCount() = InListAds.itemCount(items.size)

        override fun getItemViewType(position: Int) =
            if (InListAds.isAd(position)) TYPE_AD else TYPE_RECORDING

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == TYPE_AD) {
                AdVH(ItemNativeAdBinding.inflate(inflater, parent, false))
            } else {
                VH(ItemRecordingBinding.inflate(inflater, parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int, payloads: MutableList<Any>) {
            if (payloads.contains(PAYLOAD_PROGRESS)) {
                (holder as? VH)?.let { bindProgress(it, position) }
                return
            }
            super.onBindViewHolder(holder, position, payloads)
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            if (holder is AdVH) {
                listNatives.bind(holder.v.root, holder.v.nativeAdContainer, InListAds.adIndex(position))
                return
            }
            holder as VH
            val r = items[InListAds.contentIndex(position)]
            val v = holder.v
            v.titleView.text = r.file.name
            // No isSelected here: the layout declares ellipsize=marquee, but the sample never runs
            // it — four frames ~2s apart are byte-identical, the title just sits truncated at the
            // start. Selecting the view scrolls it and would not match.
            v.durationView.text = r.durationText
            v.dateView.text = r.dateText

            // Select mode swaps the three buttons for a checkbox.
            v.playButton.visibility = if (select) View.GONE else View.VISIBLE
            v.shareButton.visibility = if (select) View.GONE else View.VISIBLE
            v.deleteButton.visibility = if (select) View.GONE else View.VISIBLE
            v.checkBox.visibility = if (select) View.VISIBLE else View.GONE

            v.checkBox.setOnCheckedChangeListener(null)
            v.checkBox.isChecked = r.file.absolutePath in checked
            v.checkBox.setOnCheckedChangeListener { _, isChecked ->
                logClick("recording.checkbox", "file=${r.file.name} checked=$isChecked")
                if (isChecked) checked.add(r.file.absolutePath) else checked.remove(r.file.absolutePath)
                invalidateOptionsMenu()   // DELETE appears/disappears with the selection
            }

            val playing = playingPos == position
            v.playButton.setImageResource(if (playing) R.mipmap.ic_pause else R.mipmap.ic_play)
            v.layoutPlayer.visibility = if (playing) View.VISIBLE else View.GONE
            bindProgress(holder, position)

            // The inline player's seekbar is a live control, not a progress read-out. Without a
            // listener the thumb followed the finger, seeked nothing, and the next 500ms tick snapped
            // it back — the row showed the thumb at the end while the clock still read 00:06.
            v.seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) = Unit
                override fun onStartTrackingTouch(sb: SeekBar) { userSeeking = true }
                override fun onStopTrackingTouch(sb: SeekBar) {
                    userSeeking = false
                    if (playingPos != position) return
                    val ms = sb.progress
                    runCatching { player?.seekTo(ms) }
                    logClick("recording.seek", "file=${r.file.name} ms=$ms")
                    v.textviewCurrentDuration.text = mmss(ms)
                }
            })

            v.playButton.onClickLog("recording.play") { togglePlay(position, r) }
            v.shareButton.onClickLog("recording.share") { share(r) }
            v.deleteButton.onClickLog("recording.delete") {
                // No confirmation — the sample deletes straight away.
                if (playingPos == position) stopPlayback()
                Recordings.delete(r)
                reload()
            }
        }

        private fun bindProgress(holder: VH, position: Int) {
            val v = holder.v
            if (playingPos != position) return
            val p = player ?: return
            v.seekBar.max = p.duration.coerceAtLeast(1)
            v.seekBar.progress = runCatching { p.currentPosition }.getOrDefault(0)
            v.textviewCurrentDuration.text = mmss(runCatching { p.currentPosition }.getOrDefault(0))
            v.textviewTotalDuration.text = mmss(p.duration)
        }
    }

    companion object {
        private const val PAYLOAD_PROGRESS = "progress"

        // View types for RecordingsAdapter. They live here rather than in the adapter because a
        // Kotlin `inner class` cannot declare a companion object.
        private const val TYPE_RECORDING = 0
        private const val TYPE_AD = 1
    }
}
