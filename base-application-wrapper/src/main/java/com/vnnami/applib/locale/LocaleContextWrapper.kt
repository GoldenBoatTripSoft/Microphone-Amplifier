package com.vnnami.applib.locale

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import java.util.Locale

/**
 * ContextWrapper giữ Activity làm base context (để Hilt/ViewModel hoạt động)
 * nhưng override Resources để trả về strings đúng locale.
 */
class LocaleContextWrapper(base: Context, private val locale: Locale) : ContextWrapper(base) {

    override fun getResources(): Resources {
        val config = Configuration(baseContext.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return createConfigurationContext(config).resources
    }
}
