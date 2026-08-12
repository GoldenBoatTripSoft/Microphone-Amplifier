package com.ronasoftstudios.earmaxfxpro

import android.content.Context
import android.media.MediaMetadataRetriever
import com.ronasoftstudios.earmaxfxpro.util.Logger
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One row in RecordingsActivity. */
data class Recording(
    val file: File,
    val durationMs: Long,
    val dateMs: Long
) {
    /** "00:36" */
    val durationText: String
        get() {
            val s = (durationMs / 1000).toInt()
            return String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
        }

    /** "JUL 17, 2026" — the sample renders the date uppercase.
     *
     *  Formatted in the CURRENT locale, not Locale.US: the sample is English-only, this clone ships
     *  29 languages, and an English month name under a Japanese UI is just a bug. Uppercasing uses
     *  the same locale on purpose — Turkish maps i→İ, so borrowing US casing rules would corrupt it.
     *  [durationText] stays Locale.US: it is a "%02d:%02d" stopwatch and wants ASCII digits. */
    val dateText: String
        get() {
            val locale = Locale.getDefault()
            return SimpleDateFormat("MMM d, yyyy", locale).format(Date(dateMs)).uppercase(locale)
        }
}

/** Where recordings live and how they are listed. */
object Recordings {

    fun dir(context: Context): File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "recordings").apply { mkdirs() }

    /** Newest first — the sample puts the most recent recording at the top. */
    fun list(context: Context): MutableList<Recording> {
        val files = dir(context).listFiles()?.filter { it.isFile && it.length() > 0 } ?: emptyList()
        return files.map { f -> Recording(f, durationOf(f), f.lastModified()) }
            .sortedByDescending { it.dateMs }
            .toMutableList()
    }

    private fun durationOf(f: File): Long = try {
        MediaMetadataRetriever().use { mr ->
            mr.setDataSource(f.absolutePath)
            mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        }
    } catch (e: Exception) {
        Logger.w("REC_DURATION_FAIL", "file=${f.name}", e)
        0L
    }

    fun delete(r: Recording): Boolean {
        val ok = r.file.delete()
        Logger.d("REC_DELETE", "file=${r.file.name} ok=$ok")
        return ok
    }
}
