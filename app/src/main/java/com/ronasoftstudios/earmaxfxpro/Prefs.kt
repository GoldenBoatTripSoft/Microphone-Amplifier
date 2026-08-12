package com.ronasoftstudios.earmaxfxpro

import android.content.Context
import android.content.SharedPreferences
import com.ronasoftstudios.earmaxfxpro.util.Logger
import org.json.JSONArray
import org.json.JSONObject

/** One saved settings profile — what the sample's "Save Current Settings" writes. */
data class Profile(
    val name: String,
    val boost: Int,
    val balance: Int,
    val preset: Int,
    val eqEnabled: Boolean,
    val noiseEnabled: Boolean,
    val noiseLevel: Int,
    val bands: List<Int>
)

/**
 * Persistence for the amplifier: the live control values plus the saved profiles listed in
 * MainActivity's recyclerView (LOAD / RENAME / DELETE).
 */
object Prefs {

    private const val FILE = "mic_amp_prefs"
    private const val KEY_PROFILES = "profiles"
    private const val KEY_MIC = "mic_source"
    private const val KEY_BOOST = "boost"
    private const val KEY_BALANCE = "balance"
    private const val KEY_NOISE = "noise_level"
    private const val KEY_EQ_ON = "eq_enabled"
    private const val KEY_NOISE_ON = "noise_enabled"

    private lateinit var sp: SharedPreferences

    fun init(context: Context) {
        sp = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    }

    var micSource: Int
        get() = sp.getInt(KEY_MIC, 0)
        set(v) = sp.edit().putInt(KEY_MIC, v).apply()

    var boost: Int
        get() = sp.getInt(KEY_BOOST, 0)
        set(v) = sp.edit().putInt(KEY_BOOST, v).apply()

    /** 0 = left, 1 = centre, 2 = right. */
    var balance: Int
        get() = sp.getInt(KEY_BALANCE, 1)
        set(v) = sp.edit().putInt(KEY_BALANCE, v).apply()

    var noiseLevel: Int
        get() = sp.getInt(KEY_NOISE, 0)
        set(v) = sp.edit().putInt(KEY_NOISE, v).apply()

    /** Both switches are ON by default — matches the sample's first-run state. */
    var eqEnabled: Boolean
        get() = sp.getBoolean(KEY_EQ_ON, true)
        set(v) = sp.edit().putBoolean(KEY_EQ_ON, v).apply()

    var noiseEnabled: Boolean
        get() = sp.getBoolean(KEY_NOISE_ON, true)
        set(v) = sp.edit().putBoolean(KEY_NOISE_ON, v).apply()

    // ------------------------------------------------------------------ profiles

    fun profiles(): MutableList<Profile> {
        val raw = sp.getString(KEY_PROFILES, null) ?: return mutableListOf()
        return try {
            val arr = JSONArray(raw)
            MutableList(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                val b = o.optJSONArray("bands") ?: JSONArray()
                Profile(
                    name = o.getString("name"),
                    boost = o.optInt("boost"),
                    balance = o.optInt("balance", 1),
                    preset = o.optInt("preset"),
                    eqEnabled = o.optBoolean("eqEnabled", true),
                    noiseEnabled = o.optBoolean("noiseEnabled", true),
                    noiseLevel = o.optInt("noiseLevel"),
                    bands = List(b.length()) { j -> b.getInt(j) }
                )
            }
        } catch (e: Exception) {
            Logger.e("PROFILES_PARSE_FAIL", null, e)
            mutableListOf()
        }
    }

    private fun save(list: List<Profile>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(JSONObject().apply {
                put("name", p.name)
                put("boost", p.boost)
                put("balance", p.balance)
                put("preset", p.preset)
                put("eqEnabled", p.eqEnabled)
                put("noiseEnabled", p.noiseEnabled)
                put("noiseLevel", p.noiseLevel)
                put("bands", JSONArray().also { a -> p.bands.forEach(a::put) })
            })
        }
        sp.edit().putString(KEY_PROFILES, arr.toString()).apply()
    }

    fun addProfile(p: Profile) = save(profiles().apply { add(p) })

    fun deleteProfile(name: String) = save(profiles().apply { removeAll { it.name == name } })

    fun renameProfile(old: String, new: String) =
        save(profiles().map { if (it.name == old) it.copy(name = new) else it })

    /** Next unused "SETTINGS n" name — the sample prefills the save dialog this way. */
    fun nextProfileName(context: Context): String {
        val taken = profiles().map { it.name }.toSet()
        var i = 1
        while (true) {
            val candidate = context.getString(R.string.default_profile_name, i)
            if (candidate !in taken) return candidate
            i++
        }
    }
}
