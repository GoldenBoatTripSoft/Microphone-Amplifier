package com.ronasoftstudios.earmaxfxpro

import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.CompoundButton
import android.widget.SeekBar
import android.widget.Spinner
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.ronasoftstudios.earmaxfxpro.util.Logger

/**
 * Base for every screen. Its whole job is the tracing the brief asks for — all of it funnels through
 * [Logger] (tag `VN_NAMI`, vendored from the scaffold's base-application-wrapper):
 *
 *  - **Screens**: `SCREEN_CREATE` / `SCREEN_SHOW` / `SCREEN_HIDE` from the lifecycle.
 *  - **Dialogs**: [logDialog] — call it wherever a dialog/popup is shown or dismissed.
 *  - **Clicks**: [logClick] plus the `onClickLog` / `onCheckedLog` / `onSeekLog` / `onItemSelectedLog`
 *    helpers, so buttons, icons, images, list items, text, switches, sliders and spinners are all
 *    covered rather than just `Button`s.
 *
 * Portrait is enforced per-activity in the manifest; the nav bar is hidden app-wide by [App].
 */
abstract class BaseActivity : AppCompatActivity() {

    /** Simple class name used as the "screen" tag in every log line. */
    protected val screenName: String get() = javaClass.simpleName

    /**
     * Pad the content root down by the status-bar height so content never sits under the status-bar
     * icons. Screens that manage their own insets (RecordingsActivity has an ActionBar) opt out.
     */
    protected open val padStatusBarContent: Boolean get() = true

    override fun onContentChanged() {
        super.onContentChanged()
        if (!padStatusBarContent) return
        findViewById<View>(android.R.id.content)?.let { c ->
            ViewCompat.setOnApplyWindowInsetsListener(c) { v, insets ->
                v.updatePadding(top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top)
                insets
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Logger.d("SCREEN_CREATE", "screen=$screenName")
    }

    override fun onResume() {
        super.onResume()
        Logger.d("SCREEN_SHOW", "screen=$screenName")
    }

    override fun onPause() {
        super.onPause()
        Logger.d("SCREEN_HIDE", "screen=$screenName")
    }

    // ---------------------------------------------------------------- tracing helpers

    /** Log a dialog / popup / bottom-sheet being shown or dismissed. */
    fun logDialog(dialog: String, action: String = "SHOW", extra: String? = null) {
        Logger.d("DIALOG_$action", "screen=$screenName dialog=$dialog" + (extra?.let { " $it" } ?: ""))
    }

    /** Log a user interaction. Call from any click / selection handler. */
    fun logClick(target: String, extra: String? = null) {
        Logger.d("CLICK", "screen=$screenName target=$target" + (extra?.let { " $it" } ?: ""))
    }

    /** Click listener that logs [target] first, then runs [block]. Works for any View. */
    fun View.onClickLog(target: String, block: (View) -> Unit) {
        setOnClickListener {
            logClick(target)
            block(it)
        }
    }

    /** Long-click listener that logs, then runs [block]. */
    fun View.onLongClickLog(target: String, block: (View) -> Boolean) {
        setOnLongClickListener {
            logClick(target, "gesture=long_press")
            block(it)
        }
    }

    /** Checked-change listener that logs the new state. */
    fun CompoundButton.onCheckedLog(target: String, block: (Boolean) -> Unit) {
        setOnCheckedChangeListener { _, isChecked ->
            logClick(target, "checked=$isChecked")
            block(isChecked)
        }
    }

    /**
     * SeekBar listener that logs on release only — logging every `onProgressChanged` would spam the
     * log with hundreds of lines per drag while telling you nothing extra.
     */
    fun SeekBar.onSeekLog(target: String, block: (Int, Boolean) -> Unit) {
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) =
                block(progress, fromUser)

            override fun onStartTrackingTouch(sb: SeekBar) = Unit
            override fun onStopTrackingTouch(sb: SeekBar) = logClick(target, "value=${sb.progress}")
        })
    }

    /**
     * Spinner selection listener that logs the chosen entry.
     *
     * A Spinner always delivers one `onItemSelected` for its INITIAL selection, asynchronously on a
     * later layout pass. That is not a user action: logging it would report a CLICK the user never
     * made, and running [block] for it would fire real side effects (marking settings dirty,
     * restarting capture) on a screen the user has not touched. So the first callback is swallowed.
     */
    fun Spinner.onItemSelectedLog(target: String, block: (Int) -> Unit) {
        var sawInitial = false
        onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, position: Int, id: Long) {
                if (!sawInitial) {
                    sawInitial = true
                    return
                }
                logClick(target, "position=$position value=${p?.getItemAtPosition(position)}")
                block(position)
            }

            override fun onNothingSelected(p: AdapterView<*>?) = Unit
        }
    }
}
