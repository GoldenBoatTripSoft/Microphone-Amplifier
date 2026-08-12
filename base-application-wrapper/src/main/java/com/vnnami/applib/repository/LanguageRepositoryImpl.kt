package com.vnnami.applib.repository

import android.content.Context
import com.vnnami.applib.entity.Language
import com.vnnami.applib.locale.LocaleManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class LanguageRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : LanguageRepository {

    private val prefs = context.getSharedPreferences("language_prefs", Context.MODE_PRIVATE)

    override fun getSupportedLanguages(): List<Language> {
        return listOf(
            Language("en-rUS", "English US", "English US", "US", "ic_us", isSystemDefault = true),
            Language("en-rGB", "English UK", "English UK", "GB", "ic_gb"),
            Language("en-rAU", "English Australia", "English Australia", "AU", "ic_au"),
            Language("en-rIN", "English India", "English India", "IN", "ic_in"),
            Language("pt", "Portuguese", "Portuguese", "PT", "ic_pt"),
            Language("pt-rBR", "Portuguese Brazil", "Portuguese Brazil", "BR", "ic_br"),
            Language("es", "Spanish", "Spanish", "ES", "ic_es"),
            Language("es-rUS", "Spanish US", "Spanish US", "US", "ic_us"),
            Language("es-rMX", "Spanish Latin America", "Spanish Latin America", "MX", "ic_mx"),
            Language("de", "German", "German", "DE", "ic_de"),
            Language("fr", "French", "French", "FR", "ic_fr"),
            Language("fr-rCA", "French Canada", "French Canada", "CA", "ic_ca"),
            Language("in", "Indonesian", "Indonesian", "ID", "ic_id"),
            Language("ar", "Arabic", "Arabic", "SA", "ic_sa"),
            Language("it", "Italian", "Italian", "IT", "ic_it"),
            Language("tr", "Turkish", "Turkish", "TR", "ic_tr"),
            Language("uk", "Ukrainian", "Ukrainian", "UA", "ic_ua"),
            Language("nl", "Dutch", "Dutch", "NL", "ic_nl"),
            Language("ja", "Japanese", "Japanese", "JP", "ic_jp"),
            Language("fa", "Persian", "Persian", "IR", "ic_ir"),
            Language("zh", "Chinese Simplified", "Chinese Simplified", "CN", "ic_cn"),
            Language("zh-rTW", "Chinese Traditional", "Chinese Traditional", "TW", "ic_tw"),
            Language("ko", "Korean", "Korean", "KR", "ic_kr"),
            Language("vi", "Vietnamese", "Vietnamese", "VN", "ic_vn"),
            Language("ru", "Russian", "Russian", "RU", "ic_ru"),
            Language("hi", "Hindi", "Hindi", "IN", "ic_in"),
            Language("iw", "Hebrew", "Hebrew", "IL", "ic_il")
        )
    }

    override fun getCurrentLanguageTag(): String {
        val saved = prefs.getString("language_tag", "")
        if (!saved.isNullOrEmpty()) return saved

        val systemLang = java.util.Locale.getDefault().language
        val supportedTags = getSupportedLanguages().map { it.id }
        return supportedTags.find { it.startsWith(systemLang) } ?: "en-rUS"
    }

    override fun setLanguage(tag: String) {
        prefs.edit().putString("language_tag", tag).apply()
        // Dùng LocaleManager thay vì AppCompatDelegate để KHÔNG recreate Activity.
        // LocaleManager chỉ update StateFlow → Compose tree tự re-render.
        val localeTag = when (tag) {
            "vi_VN" -> "vi"
            else -> tag.replace("-r", "-")
        }
        LocaleManager.applyLocale(localeTag)
    }
}
