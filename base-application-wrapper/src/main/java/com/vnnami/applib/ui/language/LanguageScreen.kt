package com.vnnami.applib.ui.language

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ripple
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign.Companion.Center
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.vnnami.applib.R
import com.vnnami.applib.entity.Language
import com.vnnami.applib.utils.Logger

// Palette — transcribed from the host app's values/colors.xml so this screen reads as part of the
// app rather than as a library screen. Mic Amplifier is dark-only: a pure-black surface
// (deepAshColor) under a pure-red brand bar (brandColor), exactly the pairing SettingsActivity
// renders (red toolbar bleeding behind the status bar, black list below it).
private val LangBg = Color(0xFF000000)        // deepAshColor — every screen background
private val LangBar = Color(0xFFFF0000)       // brandColor — the app's red toolbar
private val LangAccent = Color(0xFFFF0000)    // brandColor — selection / focus accent
private val LangOnBar = Color(0xFFFFFFFF)     // toolbar title + back arrow
private val LangSurface = Color(0xFF000000)   // cards stay black; their hairline defines them
private val LangStroke = Color(0xFF2F2F2F)    // recordingStroke — the app's card hairline
private val LangTextHi = Color(0xFFFFFFFF)
private val LangTextMut = Color(0xFFC2C4C7)   // outlineColor — secondary label
private val LangFlagBg = Color(0xFF1A1A1A)    // flag placeholder, one step off black

/** @font/bahnschrift — the condensed face AppTheme applies to every View screen in the host app. */
private val AppFont = FontFamily(Font(R.font.bahnschrift))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguageScreen(
    navController: NavController,
    onNavigateBack: () -> Unit,
    onLanguageApplied: () -> Unit,
    viewModel: LanguageViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val isChanged = uiState.selectedLanguage?.id != uiState.appliedLanguage?.id

    LanguageScreenContent(
        uiState = uiState,
        isChanged = isChanged,
        onSearchQueryChanged = {
            // M8: log the search field interaction on the Change-Language screen.
            Logger.d("CLICK: Change Language — search, query='$it' -> filter languages")
            viewModel.onSearchQueryChanged(it)
        },
        onLanguageSelected = {
            // M8: log language item / radio selection on the Change-Language screen.
            Logger.d("CLICK: Change Language — language item selected: ${it.name} (${it.id}) -> mark radio selected")
            viewModel.onLanguageSelected(it)
        },
        onApply = {
            // M8: log the Done/Apply action on the Change-Language screen.
            Logger.d("CLICK: Change Language — Done/Apply -> apply language ${uiState.selectedLanguage?.name ?: "none"}")
            keyboardController?.hide()
            focusManager.clearFocus()
            viewModel.applyLanguage(onSuccess = onLanguageApplied)
        },
        onNavigateBack = {
            Logger.d("CLICK: Change Language — back -> close screen")
            onNavigateBack()
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguageScreenContent(
    uiState: LanguageUiState,
    isChanged: Boolean,
    onSearchQueryChanged: (String) -> Unit,
    onLanguageSelected: (Language) -> Unit,
    onApply: () -> Unit,
    onNavigateBack: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LangBg)
    ) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.language_title),
                        fontFamily = AppFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = LangOnBar,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_back),
                            contentDescription = stringResource(R.string.back_content_description),
                            tint               = LangOnBar
                        )
                    }
                },
                actions = {
                    // On the red bar a red button would vanish, so Apply inverts: white pill,
                    // red label — the same inversion the app's dialog buttons use.
                    val interactionSource = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .height(40.dp)
                            .wrapContentWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isChanged) LangOnBar else LangOnBar.copy(alpha = 0.35f)
                            )
                            .clickable(
                                interactionSource = interactionSource,
                                indication = ripple(
                                    color = LangAccent
                                ),
                                enabled = isChanged,
                                onClick = onApply
                            )
                            .padding(horizontal = 20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            stringResource(R.string.apply),
                            color = if (isChanged) LangAccent else LangBg.copy(alpha = 0.45f),
                            fontFamily = AppFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                },
                // Red container, drawn through the status-bar inset so the bar bleeds up behind it
                // the way SettingsActivity's toolbar does.
                colors = TopAppBarDefaults.topAppBarColors(containerColor = LangBar)
            )
        },
        containerColor = LangBg
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                // Search Bar
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = onSearchQueryChanged,
                    placeholder = {
                        Text(
                            stringResource(R.string.search_language_placeholder),
                            fontFamily = AppFont,
                            fontSize = 13.sp,
                            color = LangTextMut,
                            textAlign = Center
                        )
                    },
                    textStyle = TextStyle(
                        fontFamily = AppFont,
                        fontSize = 14.sp,
                        color = LangTextHi,
                        platformStyle = PlatformTextStyle(
                            includeFontPadding = false
                        )
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                        .heightIn(min = 56.dp),
                    shape = RoundedCornerShape(10.dp),
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = stringResource(R.string.search_content_description),
                            tint = LangTextMut,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        // Black field with the app's #2F2F2F hairline at rest; the brand red only
                        // appears on focus, as colorAccent does everywhere else in the app.
                        focusedContainerColor = LangSurface,
                        unfocusedContainerColor = LangSurface,
                        focusedBorderColor = LangAccent,
                        unfocusedBorderColor = LangStroke,
                        cursorColor = LangAccent,
                        focusedTextColor = LangTextHi,
                        unfocusedTextColor = LangTextHi
                    ),
                    singleLine = true
                )

                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(15.dp),
                    verticalArrangement = Arrangement.spacedBy(15.dp)
                ) {


                    // Section: Selected
                    item(span = { GridItemSpan(2) }) {
                        Text(
                            stringResource(R.string.selected_section_title),
                            fontFamily = AppFont,
                            fontWeight = FontWeight(500),
                            color = LangTextMut,
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }

                    uiState.appliedLanguage?.let { applied ->
                        item(span = { GridItemSpan(2) }) {
                            SelectedLanguageCard(
                                language = applied,
                                isSelected = uiState.isShowingInitialFocus || uiState.selectedLanguage?.id == applied.id,
                                onClick = { onLanguageSelected(applied) }
                            )
                        }
                    }

                    // Section: All language
                    item(span = { GridItemSpan(2) }) {
                        Text(
                            stringResource(R.string.all_languages_section_title),
                            fontFamily = AppFont,
                            fontWeight = FontWeight.Bold,
                            color = LangTextMut,
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)
                        )
                    }

                    items(uiState.filteredLanguages) { language ->
                        LanguageCard(
                            language = language,
                            isSelected = uiState.selectedLanguage?.id == language.id,
                            onClick = { onLanguageSelected(language) }
                        )
                    }

                    // Extra space at the bottom removed for cleaner look
                }
            }
        }

        // Full screen loading
        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LangBg.copy(alpha = 0.7f))
                    .clickable(enabled = false) { },
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    color = LangAccent
                )
            }
        }
    }
    }
}

@Composable
fun SelectedLanguageCard(
    language: Language,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val contentColor = LangTextHi
    val subTextColor = LangTextMut
    val cardBg = LangSurface

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(80.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .then(
                // Same two states as background_recording.xml: a #2F2F2F hairline at rest,
                // the brand red once the row is the chosen one.
                if (isSelected) Modifier.border(
                    2.dp,
                    LangAccent,
                    RoundedCornerShape(16.dp)
                ) else Modifier.border(
                    1.5.dp,
                    LangStroke,
                    RoundedCornerShape(16.dp)
                )
            ),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isSelected) Modifier.background(LangAccent.copy(alpha = 0.14f))
                    else Modifier
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FlagCircle(iconResName = language.flagIconName, size = 48.dp)
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = language.name,
                        color = contentColor,
                        fontFamily = AppFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        lineHeight = 27.sp
                    )
                    Text(
                        text = stringResource(R.string.system_default),
                        color = subTextColor,
                        fontFamily = AppFont,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(LangAccent),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = LangOnBar,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LanguageCard(
    language: Language,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val contentColor = LangTextHi
    val cardBg = LangSurface

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(114.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .then(
                if (isSelected) Modifier.border(2.dp, LangAccent, RoundedCornerShape(16.dp))
                else Modifier.border(1.5.dp, LangStroke, RoundedCornerShape(16.dp))
            ),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isSelected) Modifier.background(LangAccent.copy(alpha = 0.14f))
                    else Modifier
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                FlagCircle(iconResName = language.flagIconName, size = 56.dp)
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = language.name,
                    color = contentColor,
                    fontFamily = AppFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    textAlign = Center
                )
            }

            if (isSelected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(LangAccent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = LangOnBar,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun FlagCircle(iconResName: String, size: Dp) {
    val context = LocalContext.current
    val isPreview = androidx.compose.ui.platform.LocalInspectionMode.current
    val resId = remember(iconResName, isPreview) {
        if (isPreview) {
            0
        } else {
            try {
                context.resources.getIdentifier(iconResName, "drawable", context.packageName)
            } catch (e: Exception) {
                0
            }
        }
    }

    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(LangFlagBg),
        contentAlignment = Alignment.Center
    ) {
        if (resId != 0) {
            Icon(
                painter = painterResource(id = resId),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = iconResName.takeLast(2).uppercase(),
                fontFamily = AppFont,
                fontSize = (size.value * 0.4f).sp,
                fontWeight = FontWeight.Bold,
                color = LangTextMut
            )
        }
    }
}

// Preview-only fixtures. Language names are endonyms shown verbatim by the picker (a user hunting
// for their own language looks for "Tiếng Việt", not a translation of it), so they are literals
// here and in LanguageRepositoryImpl — deliberately NOT string resources.
@Preview(showBackground = true, name = "Language Screen – empty")
@Composable
private fun LanguageScreenPreview() {
    val fakeState = LanguageUiState(
        appliedLanguage = Language(
            id = "en_GB",
            name = "English UK",
            localName = "English UK",
            countryCode = "GB",
            flagIconName = "ic_gb"
        ),
        selectedLanguage = Language(
            id = "en_GB",
            name = "English UK",
            localName = "English UK",
            countryCode = "GB",
            flagIconName = "ic_gb"
        ),
        filteredLanguages = listOf(
            Language("vi_VN", "Tiếng Việt", "Tiếng Việt", "VN", "ic_vn"),
            Language("fr_FR", "Français", "Français", "FR", "ic_fr"),
            Language("de_DE", "Deutsch", "Deutsch", "DE", "ic_de"),
            Language("pt_BR", "Português", "Português", "BR", "ic_br"),
            Language("it_IT", "Italiano", "Italiano", "IT", "ic_it"),
            Language("es_ES", "Español", "Español", "ES", "ic_es"),
            Language("ja_JP", "日本語", "日本語", "JP", "ic_jp"),
            Language("ko_KR", "한국어", "한국어", "KR", "ic_kr")
        ),
        isShowingInitialFocus = true,
        isLoading = false
    )
    LanguageScreenContent(
        uiState = fakeState,
        onSearchQueryChanged = {},
        onLanguageSelected = {},
        onApply = {},
        onNavigateBack = {},
        isChanged = false,
    )
}

@Preview(showBackground = true, name = "Language Screen – Selectable")
@Composable
private fun LanguageScreenSelectablePreview() {
    val fakeState = LanguageUiState(
        appliedLanguage = Language(
            id = "en_GB",
            name = "English UK",
            localName = "English UK",
            countryCode = "GB",
            flagIconName = "ic_gb"
        ),
        selectedLanguage = Language(
            id = "vi_VN",
            name = "Tiếng Việt",
            localName = "Tiếng Việt",
            countryCode = "VN",
            flagIconName = "ic_vn"
        ),
        filteredLanguages = listOf(
            Language("vi_VN", "Tiếng Việt", "Tiếng Việt", "VN", "ic_vn"),
            Language("fr_FR", "Français", "Français", "FR", "ic_fr"),
            Language("de_DE", "Deutsch", "Deutsch", "DE", "ic_de"),
            Language("pt_BR", "Português", "Português", "BR", "ic_br"),
            Language("it_IT", "Italiano", "Italiano", "IT", "ic_it"),
            Language("es_ES", "Español", "Español", "ES", "ic_es"),
            Language("ja_JP", "日本語", "日本語", "JP", "ic_jp"),
            Language("ko_KR", "한국어", "한국어", "KR", "ic_kr")
        ),
        isShowingInitialFocus = false,
        isLoading = false
    )
    LanguageScreenContent(
        uiState = fakeState,
        onSearchQueryChanged = {},
        onLanguageSelected = {},
        onApply = {},
        onNavigateBack = {},
        isChanged = true,
    )
}
