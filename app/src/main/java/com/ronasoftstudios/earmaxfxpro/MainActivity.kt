package com.ronasoftstudios.earmaxfxpro

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.PopupMenu
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.ronasoftstudios.earmaxfxpro.ads.InListAds
import com.ronasoftstudios.earmaxfxpro.ads.ListNativeAds
import com.ronasoftstudios.earmaxfxpro.ads.showBottomBanner
import com.ronasoftstudios.earmaxfxpro.ads.showInterThen
import com.ronasoftstudios.earmaxfxpro.databinding.ActivityMainBinding
import com.ronasoftstudios.earmaxfxpro.databinding.ItemEqualizerBandBinding
import com.ronasoftstudios.earmaxfxpro.databinding.ItemNativeAdBinding
import com.ronasoftstudios.earmaxfxpro.databinding.ItemSettingsBinding
import com.ronasoftstudios.earmaxfxpro.ui.common.bindIsPremium
import com.ronasoftstudios.earmaxfxpro.util.Logger
import com.vnnami.applib.repository.AdsManager
import com.vnnami.applib.repository.AdsManagerImpl
import com.vnnami.applib.ui.RewardGateDialog
import com.vnnami.applib.utils.ads.AdsScript
import com.vnnami.applib.utils.ads.LibPaywall
import com.vnnami.applib.utils.ads.PremiumProvider
import com.vnnami.applib.utils.ads.RemoteConfigProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The amplifier screen — the sample's `com.ronasoftstudios.earmaxfxpro.MainActivity`.
 *
 * Behaviour reproduced from driving the real app (docs/clone-capture/SCREEN_MAP.md §1):
 *  - LISTEN toggles text `Listen` -> `Stop` (`@string/pause`) and icon `round_play` -> `ic_pause`.
 *  - RECORD captures silently when Listen is off; while recording its label becomes an `mm:ss`
 *    timer and the icon becomes `round_stop`.
 *  - The equalizer preset list and the band columns only exist once an audio session does, so both
 *    stay in their idle state ("OFF", bands GONE) until LISTEN starts. Bands remain visible after
 *    STOP, exactly as the sample leaves them.
 *  - "Save Current Settings" starts disabled (grey) and enables once LISTEN has created an audio
 *    session — not on value changes; see [enableSaveForSession].
 *
 * Ads on this screen (docs/AD_PLACEMENTS.md): `banner_home` pinned to the bottom edge, `native_home`
 * injected into the saved-profile list, and `inter_open_files` as the navigation tax on FILES. The
 * transport buttons are core actions and stay ad-free — LISTEN / RECORD never trigger an interstitial.
 */
class MainActivity : BaseActivity() {

    private lateinit var b: ActivityMainBinding

    private val ui = Handler(Looper.getMainLooper())
    private var recordStartMs = 0L
    private val bandBars = mutableListOf<VerticalSeekBar>()
    private var presetNames = mutableListOf<String>()
    private lateinit var profilesAdapter: ProfilesAdapter

    /** The reward offer is a one-time acquisition prompt, persisted across app restarts. */
    private val recordGatePrefs by lazy { getSharedPreferences(RECORD_GATE_PREFS, MODE_PRIVATE) }

    /** In-list natives for the saved-profile list; created lazily so premium users never build one. */
    private val profileNatives by lazy { ListNativeAds(this, AdsScript.NATIVE_HOME) }

    private val recordTicker = object : Runnable {
        override fun run() {
            if (!AudioEngine.isRecording) return
            val s = ((System.currentTimeMillis() - recordStartMs) / 1000).toInt()
            b.recordButton.text = String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
            ui.postDelayed(this, 500)
        }
    }

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        Logger.d("PERMISSION_RESULT", "permission=RECORD_AUDIO granted=$granted")
        if (granted) pendingAction?.invoke() else showPermissionRationale()
        pendingAction = null
    }
    private var pendingAction: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)

        setupTransport()
        setupMicSpinner()
        setupBoost()
        setupEqualizer()
        setupNoise()
        setupBalance()
        setupProfiles()

        showBottomBanner(b.bannerAdLayout, AdsScript.BANNER_HOME)
        // Large native placement between the primary transport controls and the adjustment blocks.
        // The manager keeps this container collapsed for premium users or when no ad can be loaded.
        AdsManagerImpl.getInstance(this).loadNativeAdNoMedia(
            this, b.mainNativeAdContainer, AdsScript.NATIVE_HOME, AdsManager.NativeAdSize.EXTENDED
        )

        // Premium on this app means exactly one thing: no ads (it is a pure tool — nothing is gated).
        // So going premium has to take BOTH the upsell and the ads off this screen, live, without
        // waiting for a recreate. bindIsPremium re-reads on every resume, which is what makes coming
        // back from the paywall enough.
        bindIsPremium { isPremium ->
            b.premiumButton.isVisible = !isPremium
            if (isPremium) {
                b.bannerAdLayout.removeAllViews()
                b.bannerAdLayout.isVisible = false
                b.mainNativeAdContainer.removeAllViews()
                b.mainNativeAdContainer.isVisible = false
                profilesAdapter.notifyDataSetChanged()   // drops the in-list native rows
            }
        }

        AudioEngine.onWaveform = { wave -> b.visualizerView.updateVisualizer(wave) }
        AudioEngine.onStoppedUnexpectedly = { runOnUiThread { stopListening() } }
    }

    override fun onResume() {
        super.onResume()
        // BOOST tracks the real media volume, which is why the sample's percentage changes by itself.
        updateBoostLabel(AudioEngine.volumePercent(this))
        refreshTransport()
        // The engine outlives this Activity (it is an object behind a foreground service), so a
        // recreate — locale change from the Language screen, a config change, process-death restore —
        // can land on a screen that IS listening but has no equalizer UI: preset stuck on OFF, no band
        // columns, save pill still grey. Rebuild both for the session that is already running.
        // buildEqualizerUi() no-ops into a band re-sync once the columns exist, so this is safe to
        // call on every resume.
        if (AudioEngine.isListening) {
            buildEqualizerUi()
            enableSaveForSession()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        ui.removeCallbacksAndMessages(null)
        AudioEngine.onWaveform = null
        AudioEngine.onStoppedUnexpectedly = null
        if (isFinishing) {
            AudioEngine.stop()
            AudioService.stop(this)
        }
    }

    // ---------------------------------------------------------------- transport

    private fun setupTransport() {
        // LISTEN is premium-gated. A non-subscriber sees the IAP screen; a subscriber can start or
        // stop live monitoring immediately. RECORD stays available without a subscription.
        b.listenButton.onClickLog("listenButton") {
            if (AudioEngine.isListening) {
                stopListening()
            } else if (PremiumProvider.isPremium(this)) {
                withMic { startListening() }
            } else if (!LibPaywall.open(this)) {
                Logger.e("IAP_OPEN_FAILED", "entry=listen screen=$screenName")
            }
        }
        b.recordButton.onClickLog("recordButton") {
            if (AudioEngine.isRecording) stopRecording() else startRecordingWithGate()
        }
        // Forward navigation into a feature screen — this one carries the tax.
        b.filesButton.onClickLog("filesButton") {
            showInterThen(AdsScript.INTER_OPEN_FILES) {
                startActivity(Intent(this, RecordingsActivity::class.java))
            }
        }
        // The sample opens its PremiumHelper paywall here; this opens the scaffold's own
        // (docs/AD_PLACEMENTS.md §6). No interstitial in front of it — a paywall is not a feature
        // screen, and taxing the route to "remove ads" is the wrong kind of greedy.
        //
        // Guarded even though the button is hidden for premium users: the lib's IapActivity does NOT
        // check premium itself, and there is a window on a fresh install where the cache says "free"
        // until Play answers. `if (!premium) openPro()` is the rule, at the call site.
        b.premiumButton.onClickLog("premiumButton") {
            if (PremiumProvider.isPremium(this)) {
                Logger.d("IAP_OPEN_SKIPPED", "reason=already_premium")
            } else if (!LibPaywall.open(this)) {
                Logger.e("IAP_OPEN_FAILED", "screen=$screenName")
            }
        }
    }

    /** Run [block] once RECORD_AUDIO is held, requesting it first if needed. */
    private fun withMic(block: () -> Unit) {
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        if (granted) block() else {
            pendingAction = block
            logDialog("RecordAudioPermission")
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun showPermissionRationale() {
        logDialog("PermissionRequired")
        // Solid variant: this dialog has no custom view to paint its own background (see themes.xml).
        AlertDialog.Builder(this, R.style.Theme_MicAmp_Dialog_Solid)
            .setTitle(R.string.dialog_permission_title)
            .setMessage(R.string.rationale_permission)
            .setPositiveButton(android.R.string.ok) { d, _ ->
                logClick("permissionDialog.ok"); d.dismiss()
            }
            .setOnDismissListener { logDialog("PermissionRequired", "DISMISS") }
            .show()
    }

    private fun startListening() {
        Prefs.micSource.let { AudioEngine.applyRouting(this, it) }
        if (!AudioEngine.start(this, AudioEngine.sourceFor(Prefs.micSource))) return
        AudioService.start(this, recording = AudioEngine.isRecording)
        buildEqualizerUi()
        enableSaveForSession()
        refreshTransport()
    }

    private fun stopListening() {
        if (AudioEngine.isRecording) {
            AudioEngine.stopListening()
            AudioService.start(this, recording = true)
            b.visualizerView.clear()
            refreshTransport()
            return
        }
        AudioEngine.stop()
        AudioService.stop(this)
        b.visualizerView.clear()
        refreshTransport()
    }

    private fun startRecording() {
        // Sample's naming shape: REC<HHmmss><ddMMyyyy>.mp3 — a clip made at 12:54:31 on 17/07/2026
        // lands as REC12543117072026.mp3 on the sample, so the digits are a wall-clock time, not the
        // epoch millis the notes used to claim (that made the name two characters too long).
        val name = "REC" + SimpleDateFormat("HHmmssddMMyyyy", Locale.US).format(Date()) + ".mp3"
        val file = File(Recordings.dir(this), name)
        val started = if (AudioEngine.isListening) {
            AudioEngine.startRecording(file)
        } else {
            Prefs.micSource.let { AudioEngine.applyRouting(this, it) }
            AudioEngine.startSilentRecording(AudioEngine.sourceFor(Prefs.micSource), file)
        }
        if (!started) return
        recordStartMs = System.currentTimeMillis()
        AudioService.start(this, recording = true)
        ui.post(recordTicker)
        refreshTransport()
    }

    /**
     * Premium subscribers record immediately. A free user sees the Reward dialog only on their
     * first RECORD tap; all later attempts go straight to IAP, including if they dismiss that first
     * dialog without watching the ad.
     */
    private fun startRecordingWithGate() {
        if (PremiumProvider.isPremium(this)) {
            withMic { startRecording() }
            return
        }
        val rewardOfferSeen = recordGatePrefs.getBoolean(KEY_RECORD_REWARD_OFFER_SEEN, false)
        Logger.d("RECORD_GATE", "rewardOfferSeen=$rewardOfferSeen")
        if (rewardOfferSeen) {
            openIap("record_repeat")
            return
        }

        RewardGateDialog.show(
            activity = this,
            onWatchAd = {
                // Persist synchronously before launching full-screen ad/IAP activities. `apply()`
                // can be delayed while their process/lifecycle transitions run, causing a return
                // from IAP to show the reward prompt again.
                markRecordRewardOfferSeen("watch_ad")
                showRewardedAdThenRecord()
            },
            onBuyPremium = {
                markRecordRewardOfferSeen("go_premium")
                openIap("record_reward_dialog")
            },
            onCancel = {
                // The offer is one-time from the moment it is presented, not from a successful
                // recording. Closing it therefore still makes the next Record tap enter IAP.
                markRecordRewardOfferSeen("dismiss")
            }
        )
    }

    private fun markRecordRewardOfferSeen(reason: String) {
        val saved = recordGatePrefs.edit().putBoolean(KEY_RECORD_REWARD_OFFER_SEEN, true).commit()
        Logger.d("RECORD_GATE_MARK", "reason=$reason saved=$saved")
    }

    /** Show one rewarded creative, then grant the first recording attempt only after its reward. */
    private fun showRewardedAdThenRecord() {
        val configuredId = RemoteConfigProvider.get().getAdsConfigValue(AdsScript.REWARD_RECORD)
        val adId = AdsScript.REWARD_DEV.ifBlank { configuredId }
        if (adId.isBlank()) {
            Logger.w("REWARD_RECORD_SKIPPED", "reason=empty_ad_id")
            withMic { startRecording() }
            return
        }

        RewardedAd.load(this, adId, AdRequest.Builder().build(), object : RewardedAdLoadCallback() {
            override fun onAdLoaded(ad: RewardedAd) {
                var earned = false
                ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                    override fun onAdDismissedFullScreenContent() {
                        if (earned) withMic { startRecording() }
                    }
                }
                ad.show(this@MainActivity) { earned = true }
            }

            override fun onAdFailedToLoad(error: LoadAdError) {
                // The free first attempt must not become a dead button because rewarded inventory
                // is unavailable. The user still sees the offer; only its ad is skipped safely.
                Logger.w("REWARD_RECORD_SKIPPED", "reason=load_failed code=${error.code}")
                withMic { startRecording() }
            }
        })
    }

    private fun openIap(entry: String) {
        if (!LibPaywall.open(this)) Logger.e("IAP_OPEN_FAILED", "entry=$entry screen=$screenName")
    }

    private fun stopRecording() {
        val wasListening = AudioEngine.isListening
        val file = AudioEngine.stopRecording()
        ui.removeCallbacks(recordTicker)
        if (wasListening) {
            AudioService.start(this, recording = false)
        } else {
            AudioEngine.stop()
            AudioService.stop(this)
            b.visualizerView.clear()
        }
        Logger.d("REC_SAVED", "file=${file?.name}")
        refreshTransport()
    }

    /** Push engine state onto the two transport buttons. */
    private fun refreshTransport() {
        val listening = AudioEngine.isListening
        b.listenButton.setText(if (listening) R.string.pause else R.string.listen)
        b.listenButton.setCompoundDrawablesRelativeWithIntrinsicBounds(
            if (listening) R.mipmap.ic_pause else R.mipmap.round_play, 0, 0, 0
        )
        if (AudioEngine.isRecording) {
            b.recordButton.setCompoundDrawablesRelativeWithIntrinsicBounds(R.mipmap.round_stop, 0, 0, 0)
        } else {
            b.recordButton.setText(R.string.record)
            b.recordButton.setCompoundDrawablesRelativeWithIntrinsicBounds(R.mipmap.ic_record, 0, 0, 0)
        }
    }

    // ---------------------------------------------------------------- microphone

    private fun setupMicSpinner() {
        val items = listOf(
            getString(R.string.phone_mic), getString(R.string.headset_mic), getString(R.string.bluetooth_mic)
        ).map { it.uppercase(Locale.getDefault()) }
        b.spinnerMicrophone.adapter = spinnerAdapter(items)
        b.spinnerMicrophone.setSelection(Prefs.micSource)
        b.spinnerMicrophone.onItemSelectedLog("spinner_microphone") { pos ->
            Prefs.micSource = pos
            // Re-open capture on the new source so the change takes effect immediately.
            if (AudioEngine.isListening) {
                val wasRecording = AudioEngine.isRecording
                stopListening()
                startListening()
                if (wasRecording) startRecording()
            }
        }
    }

    /**
     * Spinner rows: Large white uppercase text on the black popup. The framework's
     * simple_spinner_item is ~18sp and would render visibly smaller than the sample's.
     */
    private fun spinnerAdapter(items: List<String>) =
        ArrayAdapter(this, R.layout.item_spinner, items).apply {
            setDropDownViewResource(R.layout.item_spinner_dropdown)
        }

    // ---------------------------------------------------------------- boost

    private fun setupBoost() {
        b.seekbarBoost.max = 100
        b.seekbarBoost.progress = Prefs.boost
        AudioEngine.boostPercent = Prefs.boost
        b.seekbarBoost.onSeekLog("seekbar_boost") { value, fromUser ->
            if (!fromUser) return@onSeekLog
            AudioEngine.boostPercent = value
            Prefs.boost = value
            updateBoostLabel(value)
        }
    }

    private fun updateBoostLabel(percent: Int) {
        b.textviewBoostPercentage.text = "$percent%"
    }

    // ---------------------------------------------------------------- equalizer

    private fun setupEqualizer() {
        // Set state BEFORE attaching the listener, so restoring it is not traced as a user click.
        b.switchEqualizer.isChecked = Prefs.eqEnabled
        AudioEngine.equalizerEnabled = Prefs.eqEnabled

        // Idle list is just "OFF" — the real presets only appear once an Equalizer exists.
        presetNames = mutableListOf(getString(R.string.off))
        b.spinnerPreset.adapter = spinnerAdapter(presetNames)

        attachEqualizerSwitch()
        attachPresetListener()
    }

    private fun attachEqualizerSwitch() {
        b.switchEqualizer.onCheckedLog("switch_equalizer") { checked ->
            Prefs.eqEnabled = checked
            AudioEngine.equalizerEnabled = checked
            runCatching { AudioEngine.equalizer?.enabled = checked }
        }
    }

    /**
     * (Re)attach the preset listener. Must be called again whenever the adapter is swapped
     * (idle "OFF" list -> the real Equalizer presets): a new adapter emits a fresh initial
     * selection, and the listener needs to swallow that one too rather than treat it as a tap.
     */
    private fun attachPresetListener() {
        b.spinnerPreset.onItemSelectedLog("spinner_preset") { pos ->
            // Remember first, and unconditionally. The preset list stays on screen after STOP, so a
            // pick can land with no Equalizer alive — bailing out early used to drop it on the floor,
            // and the next LISTEN then snapped the spinner back to NORMAL.
            AudioEngine.rememberEqPreset(pos)
            val eq = AudioEngine.equalizer ?: return@onItemSelectedLog
            runCatching {
                eq.usePreset(pos.toShort())
                syncBandsFromEffect()
            }.onFailure { Logger.e("EQ_PRESET_FAIL", "preset=$pos", it) }
        }
    }

    /**
     * Build the band columns from the live Equalizer. The sample does exactly this — the count and
     * the 60/260/920/6k/20k labels come from `numberOfBands` / `getCenterFreq`, not from a layout.
     */
    private fun buildEqualizerUi() {
        val eq = AudioEngine.equalizer ?: return

        // presets
        val names = mutableListOf<String>()
        runCatching {
            for (i in 0 until eq.numberOfPresets) names.add(eq.getPresetName(i.toShort()).uppercase(Locale.getDefault()))
        }
        if (names.isNotEmpty()) {
            presetNames = names
            b.spinnerPreset.adapter = spinnerAdapter(presetNames)
            attachPresetListener()   // re-arm: a new adapter re-fires the initial selection
            // The user's own choice wins over the effect. `eq` here is the session's BRAND NEW
            // Equalizer: AudioEngine.start() has already re-applied the remembered preset to it, but
            // currentPreset still reports PRESET_UNDEFINED (-1) whenever a band was dragged off the
            // preset — and -1 coerces to 0, which is exactly how this line used to force NORMAL.
            b.spinnerPreset.setSelection(
                (AudioEngine.eqPreset.takeIf { it != AudioEngine.PRESET_NONE }
                    ?: runCatching { eq.currentPreset.toInt() }.getOrDefault(0))
                    .coerceIn(0, names.lastIndex)
            )
        }

        // bands
        if (bandBars.isNotEmpty()) { syncBandsFromEffect(); return }
        val n = runCatching { eq.numberOfBands.toInt() }.getOrDefault(0)
        if (n == 0) return
        val range = runCatching { eq.bandLevelRange }.getOrNull() ?: return
        val minLevel = range[0].toInt()
        val maxLevel = range[1].toInt()

        b.layoutEqualizerBands.removeAllViews()
        bandBars.clear()
        for (i in 0 until n) {
            val cell = ItemEqualizerBandBinding.inflate(LayoutInflater.from(this), b.layoutEqualizerBands, false)
            cell.bandLabel.text = bandLabel(eq, i, n)
            cell.bandSeekBar.max = maxLevel - minLevel
            cell.bandSeekBar.progress = (runCatching { eq.getBandLevel(i.toShort()).toInt() }
                .getOrDefault(0)) - minLevel
            // Resolve the Equalizer at call time, NOT via the `eq` captured above. The band cells are
            // built once and reused across sessions (see the early return higher up), but
            // AudioEngine.stop() releases the Equalizer — so a captured one is dead the moment the
            // user hits STOP, and every later drag threw IllegalStateException ("setParameter() called
            // on uninitialized AudioEffect"), was swallowed into EQ_BAND_FAIL and silently lost.
            cell.bandSeekBar.onUserProgress = { v ->
                val live = AudioEngine.equalizer
                if (live != null) {
                    runCatching {
                        val lo = live.bandLevelRange[0].toInt()
                        live.setBandLevel(i.toShort(), (v + lo).toShort())
                    }.onFailure { Logger.e("EQ_BAND_FAIL", "band=$i", it) }
                }
            }
            cell.bandSeekBar.onUserStop = { v -> logClick("equalizer_band[$i]", "value=$v") }
            b.layoutEqualizerBands.addView(cell.root)
            bandBars.add(cell.bandSeekBar)
        }
        b.layoutEqualizerBands.visibility = View.VISIBLE
        Logger.d("EQ_UI_BUILT", "bands=$n presets=${presetNames.size}")
    }

    private fun syncBandsFromEffect() {
        val eq = AudioEngine.equalizer ?: return
        val range = runCatching { eq.bandLevelRange }.getOrNull() ?: return
        val minLevel = range[0].toInt()
        bandBars.forEachIndexed { i, bar ->
            bar.progress = (runCatching { eq.getBandLevel(i.toShort()).toInt() }.getOrDefault(0)) - minLevel
        }
    }

    /**
     * Band label.
     *
     * The sample shows **60 / 260 / 920 / 6k / 20k**. Those are NOT what the effect reports: probing
     * `getCenterFreq()` on this same device returns the AOSP set 60 / 230 / 910 / 3600 / 14000 — for
     * both the AudioTrack session and the global output mix (session 0). So the sample hardcodes its
     * labels for the usual 5-band case, and we match it. Any other band count is unknown territory,
     * so fall back to the effect's real centre frequencies.
     */
    private fun bandLabel(eq: android.media.audiofx.Equalizer, index: Int, bandCount: Int): String {
        if (bandCount == SAMPLE_BAND_LABELS.size) return SAMPLE_BAND_LABELS[index]
        val hz = runCatching { eq.getCenterFreq(index.toShort()) }.getOrDefault(0) / 1000
        return if (hz >= 1000) "${hz / 1000}k" else "$hz"
    }

    // ---------------------------------------------------------------- noise / balance

    private fun setupNoise() {
        b.switchNoiseReduction.isChecked = Prefs.noiseEnabled
        AudioEngine.noiseCancelEnabled = Prefs.noiseEnabled
        b.seekbarNoiseReduction.max = 100
        b.seekbarNoiseReduction.progress = Prefs.noiseLevel

        attachNoiseSwitch()
        b.seekbarNoiseReduction.onSeekLog("seekbar_noise_reduction") { value, fromUser ->
            if (!fromUser) return@onSeekLog
            Prefs.noiseLevel = value
        }
    }

    private fun attachNoiseSwitch() {
        b.switchNoiseReduction.onCheckedLog("switch_noise_reduction") { checked ->
            Prefs.noiseEnabled = checked
            AudioEngine.noiseCancelEnabled = checked
        }
    }

    private fun setupBalance() {
        // max=2 is set in the layout: left / centre / right.
        b.seekbarBalance.progress = Prefs.balance
        AudioEngine.balance = Prefs.balance
        b.seekbarBalance.onSeekLog("seekbar_balance") { value, fromUser ->
            if (!fromUser) return@onSeekLog
            Prefs.balance = value
            AudioEngine.balance = value
        }
    }

    // ---------------------------------------------------------------- profiles

    private fun setupProfiles() {
        profilesAdapter = ProfilesAdapter(
            natives = profileNatives,
            onClick = { p, anchor -> logClick("profile", "name=${p.name}"); showProfileMenu(p, anchor) }
        )
        b.recyclerView.layoutManager = LinearLayoutManager(this)
        b.recyclerView.adapter = profilesAdapter
        reloadProfiles()

        b.buttonSaveCurrentSetting.onClickLog("button_save_current_setting") { showSaveDialog() }
        // No interstitial on the way to Settings: Settings is an ad-free zone, and taxing the route to
        // it would tax the route to "Remove Ads" itself.
        b.buttonSettings.onClickLog("button_settings") {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
    }

    private fun reloadProfiles() = profilesAdapter.submit(Prefs.profiles())

    /**
     * The sample's save pill is gated on an audio session existing, NOT on a value having changed.
     *
     * Driven on the real app: dragging boost, dragging noise and toggling the equalizer switch all
     * leave it grey, while pressing LISTEN alone turns it red — and it then stays red, including
     * after STOP and after a profile is saved. That fits what a profile actually holds: the EQ band
     * levels only exist once the Equalizer is bound to a session, so before LISTEN there is nothing
     * to save. (The old "any control change marks it dirty" rule lit the button up on an untouched,
     * never-listened screen.)
     */
    private fun enableSaveForSession() {
        if (!b.buttonSaveCurrentSetting.isEnabled) {
            b.buttonSaveCurrentSetting.isEnabled = true
            Logger.d("SETTINGS_SAVABLE", "saveButton=enabled reason=audio_session")
        }
    }

    /**
     * Pin the dialog window to the sample's width.
     *
     * The sample's save dialog measures a 900px window (320dp on this 450dpi device) holding 810px of
     * content inside the panel background's 45px padding. AppCompat's own default is
     * `windowMinWidthMinor` = 95%, i.e. 1026px here — visibly wider, and it pushed CANCEL / SAVE
     * ~108px right of where the sample draws them.
     */
    private fun AlertDialog.matchSampleDialogWidth() = apply {
        val px = (SAMPLE_DIALOG_WIDTH_DP * resources.displayMetrics.density).toInt()
        window?.setLayout(px, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun showSaveDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.layout_dialog, null)
        val input = view.findViewById<android.widget.EditText>(R.id.inputFolderName)
        input.setText(Prefs.nextProfileName(this))
        input.setSelection(input.text.length)
        logDialog("SaveProfile")
        AlertDialog.Builder(this, R.style.Theme_MicAmp_Dialog)
            .setView(view)
            .setNegativeButton(R.string.cancel) { d, _ -> logClick("saveDialog.cancel"); d.dismiss() }
            .setPositiveButton(R.string.save) { d, _ ->
                val name = input.text.toString().trim()
                logClick("saveDialog.save", "name=$name")
                if (name.isNotEmpty()) {
                    Prefs.addProfile(snapshot(name))
                    reloadProfiles()
                    // Deliberately not disabled again: the sample's pill stays red after a save.
                }
                d.dismiss()
            }
            .setOnDismissListener { logDialog("SaveProfile", "DISMISS") }
            .show()
            .matchSampleDialogWidth()
    }

    private fun snapshot(name: String) = Profile(
        name = name,
        boost = b.seekbarBoost.progress,
        balance = b.seekbarBalance.progress,
        preset = b.spinnerPreset.selectedItemPosition,
        eqEnabled = b.switchEqualizer.isChecked,
        noiseEnabled = b.switchNoiseReduction.isChecked,
        noiseLevel = b.seekbarNoiseReduction.progress,
        bands = bandBars.map { it.progress }
    )

    /** LOAD / RENAME / DELETE — the sample's menu_settings. */
    private fun showProfileMenu(p: Profile, anchor: View) {
        logDialog("ProfileMenu", extra = "name=${p.name}")
        PopupMenu(this, anchor).apply {
            menuInflater.inflate(R.menu.menu_settings, menu)
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    R.id.load_profile -> { logClick("profileMenu.load", "name=${p.name}"); applyProfile(p); true }
                    R.id.rename_profile -> { logClick("profileMenu.rename", "name=${p.name}"); showRenameDialog(p); true }
                    R.id.delete_profile -> { logClick("profileMenu.delete", "name=${p.name}"); confirmDelete(p); true }
                    else -> false
                }
            }
            show()
        }
    }

    private fun applyProfile(p: Profile) {
        // Restoring a profile drives the widgets programmatically. Detach the switch listeners and
        // re-arm the spinner first, otherwise each restored value is reported as a CLICK the user
        // never made (and re-marks the settings dirty). SeekBars are safe: their handlers key off
        // fromUser, and only onStopTrackingTouch logs.
        b.switchEqualizer.setOnCheckedChangeListener(null)
        b.switchNoiseReduction.setOnCheckedChangeListener(null)
        b.seekbarBoost.progress = p.boost
        b.seekbarBalance.progress = p.balance
        b.seekbarNoiseReduction.progress = p.noiseLevel
        b.switchEqualizer.isChecked = p.eqEnabled
        b.switchNoiseReduction.isChecked = p.noiseEnabled
        attachEqualizerSwitch()
        attachNoiseSwitch()
        if (p.preset < presetNames.size) {
            attachPresetListener()   // re-arm: swallow the programmatic selection below
            b.spinnerPreset.setSelection(p.preset)
            // ...and because it IS swallowed, the listener never records it — do that here, or the
            // profile's preset would live only on the spinner and be lost at the next LISTEN.
            AudioEngine.rememberEqPreset(p.preset)
        }

        AudioEngine.boostPercent = p.boost
        AudioEngine.balance = p.balance
        AudioEngine.equalizerEnabled = p.eqEnabled
        AudioEngine.noiseCancelEnabled = p.noiseEnabled
        Prefs.boost = p.boost; Prefs.balance = p.balance; Prefs.noiseLevel = p.noiseLevel
        Prefs.eqEnabled = p.eqEnabled; Prefs.noiseEnabled = p.noiseEnabled

        val eq = AudioEngine.equalizer
        val range = eq?.let { runCatching { it.bandLevelRange }.getOrNull() }
        if (eq != null && range != null) {
            p.bands.forEachIndexed { i, v ->
                if (i < bandBars.size) {
                    bandBars[i].progress = v
                    runCatching { eq.setBandLevel(i.toShort(), (v + range[0]).toShort()) }
                }
            }
        }
        updateBoostLabel(p.boost)
        Logger.d("PROFILE_LOADED", "name=${p.name}")
    }

    private fun showRenameDialog(p: Profile) {
        val view = LayoutInflater.from(this).inflate(R.layout.layout_dialog, null)
        val input = view.findViewById<android.widget.EditText>(R.id.inputFolderName)
        input.setText(p.name)
        input.setSelection(input.text.length)
        logDialog("RenameProfile")
        AlertDialog.Builder(this, R.style.Theme_MicAmp_Dialog)
            .setView(view)
            .setNegativeButton(R.string.cancel) { d, _ -> logClick("renameDialog.cancel"); d.dismiss() }
            .setPositiveButton(R.string.save) { d, _ ->
                val name = input.text.toString().trim()
                logClick("renameDialog.save", "from=${p.name} to=$name")
                if (name.isNotEmpty()) { Prefs.renameProfile(p.name, name); reloadProfiles() }
                d.dismiss()
            }
            .setOnDismissListener { logDialog("RenameProfile", "DISMISS") }
            .show()
            .matchSampleDialogWidth()
    }

    private fun confirmDelete(p: Profile) {
        logDialog("DeleteProfile")
        // Solid variant: title + buttons only, so nothing else would paint a panel (see themes.xml).
        AlertDialog.Builder(this, R.style.Theme_MicAmp_Dialog_Solid)
            .setTitle(R.string.delete_profile_question)
            .setNegativeButton(R.string.cancel) { d, _ -> logClick("deleteDialog.cancel"); d.dismiss() }
            .setPositiveButton(R.string.delete_profile) { d, _ ->
                logClick("deleteDialog.confirm", "name=${p.name}")
                Prefs.deleteProfile(p.name); reloadProfiles(); d.dismiss()
            }
            .setOnDismissListener { logDialog("DeleteProfile", "DISMISS") }
            .show()
    }

    companion object {
        private const val RECORD_GATE_PREFS = "record_gate"
        private const val KEY_RECORD_REWARD_OFFER_SEEN = "reward_offer_seen"

        /** Verbatim from the sample's equalizer strip; see [bandLabel]. */
        private val SAMPLE_BAND_LABELS = arrayOf("60", "260", "920", "6k", "20k")

        /** Measured off the sample: a 900px dialog window on this 450dpi device. */
        private const val SAMPLE_DIALOG_WIDTH_DP = 320f
    }

    /**
     * Saved-profile chips under the SETTINGS button, with `native_home` injected per [InListAds]:
     * one native after the first chip, then one every 4 chips. An empty profile list carries no ad at
     * all — there is no card to place it after.
     */
    private class ProfilesAdapter(
        val natives: ListNativeAds,
        val onClick: (Profile, View) -> Unit
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private val items = mutableListOf<Profile>()

        fun submit(list: List<Profile>) {
            items.clear(); items.addAll(list); notifyDataSetChanged()
        }

        class VH(val v: ItemSettingsBinding) : RecyclerView.ViewHolder(v.root)
        class AdVH(val v: ItemNativeAdBinding) : RecyclerView.ViewHolder(v.root)

        override fun getItemCount() = InListAds.itemCount(items.size)

        override fun getItemViewType(position: Int) =
            if (InListAds.isAd(position)) TYPE_AD else TYPE_PROFILE

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == TYPE_AD) {
                AdVH(ItemNativeAdBinding.inflate(inflater, parent, false))
            } else {
                VH(ItemSettingsBinding.inflate(inflater, parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            if (holder is AdVH) {
                natives.bind(holder.v.root, holder.v.nativeAdContainer, InListAds.adIndex(position))
                return
            }
            val v = (holder as VH).v
            val p = items[InListAds.contentIndex(position)]
            v.nameView.text = p.name
            v.nameView.setOnClickListener { onClick(p, v.nameView) }
            v.root.setOnClickListener { onClick(p, v.nameView) }
        }

        private companion object {
            const val TYPE_PROFILE = 0
            const val TYPE_AD = 1
        }
    }
}
