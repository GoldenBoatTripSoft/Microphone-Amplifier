package com.vnnami.applib.ui.language

import com.vnnami.applib.entity.Language

data class LanguageUiState(
    val languages: List<Language> = emptyList(),
    val filteredLanguages: List<Language> = emptyList(),
    val appliedLanguage: Language? = null,
    val selectedLanguage: Language? = null,
    val searchQuery: String = "",
    val isShowingInitialFocus: Boolean = true,
    val isLoading: Boolean = false
)
