package com.vnnami.applib.entity

data class Language(
    val id: String,
    val name: String,
    val localName: String,
    val countryCode: String,
    val flagIconName: String,
    val isSystemDefault: Boolean = false,
    val extraKeywords: List<String> = emptyList()
)
