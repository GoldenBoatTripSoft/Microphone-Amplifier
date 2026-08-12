package com.vnnami.applib.repository

import com.vnnami.applib.entity.Language

interface LanguageRepository {
    fun getSupportedLanguages(): List<Language>
    fun getCurrentLanguageTag(): String
    fun setLanguage(tag: String)
}
