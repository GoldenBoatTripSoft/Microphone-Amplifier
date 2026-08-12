package com.vnnami.applib.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vnnami.applib.R
import com.vnnami.applib.ui.iap.CreditPackInfo
import com.vnnami.applib.ui.iap.IapState
import com.vnnami.applib.ui.iap.PremiumPlan
import com.vnnami.applib.utils.Logger
import java.util.Locale

// ── "Go Premium" palette — matches the app identity (deep-navy + neon cyan/green, gold premium) ──
private val BgTop   = Color(0xFF0B1E3E)
private val BgMid   = Color(0xFF061530)
private val BgBot   = Color(0xFF01060F)
private val Cyan    = Color(0xFF00E5FF)
private val Green   = Color(0xFF34E6A8)
private val Gold    = Color(0xFFFFC64B)
private val CardBg  = Color(0xFF0C1B33)
private val CardBg2 = Color(0xFF10233F)
private val TextHi  = Color(0xFFFFFFFF)
private val TextMut = Color(0xFFAEB9D4)
private val Divider = Color(0x1FFFFFFF)

private val TitleBrush = Brush.horizontalGradient(listOf(Cyan, Green))
private val CtaBrush    = Brush.horizontalGradient(listOf(Color(0xFF00E5FF), Color(0xFF34E6A8)))
private val BadgeBrush  = Brush.horizontalGradient(listOf(Gold, Color(0xFFFF8A3D)))
private val CardBorder  = Brush.horizontalGradient(listOf(Cyan, Green, Cyan))

/** Scrim over the full-bleed dawn hero: the top shows the sunrise scene + alarm/note motif at full
 *  colour, then a transparent → dark (#00000000 → BgBot) gradient dissolves it into the background as
 *  it flows downward, so it melts into the dark behind the title/features (no hard edge). */
private val HeroScrim = Brush.verticalGradient(
    0.00f to Color.Transparent,
    0.40f to Color.Transparent,   // brush stays clear through the upper ~40%
    0.66f to BgBot,               // fully dark by the title -> text is crisp below
    1.00f to BgBot,
)

/** Strikethrough "original" price = 2× the current weekly price (e.g. $4.99 → $9.99). */
private const val ORIGINAL_FACTOR = 2.0

/**
 * "Go Premium" paywall — a dawn "wake up to music" hero (iap_hero_mornify + alarm-clock/music-note
 * motif) is the full-bleed background with the crown title, subtitle and features overlaid through a
 * readability scrim in a flexible top region; the price card + CTA + footer are pinned to the bottom
 * of the screen. Driven by
 * [IapState]; the single weekly plan is pre-selected so [onSubscribe] buys it directly.
 *
 * All text is localized via `goprem_*` string resources and every icon is a swappable
 * `ic_goprem_*` drawable (drop replacements into res/drawable, same file name). The copy is the host
 * app's — see values/string.xml; do not leave a previous skin's wording here.
 */
@Composable
fun LocalIapScreen(
    state: IapState,
    onClose: () -> Unit,
    onRestore: () -> Unit,
    onPlanSelected: (PremiumPlan) -> Unit,
    onSubscribe: () -> Unit,
    creditPacks: List<CreditPackInfo> = emptyList(),
    onBuyCreditPack: (packId: String) -> Unit = {},
    onTopUp: (() -> Unit)? = null,
) {
    LaunchedEffect(Unit) {
        Logger.d("Enter LocalIapScreen (Go Premium paywall)")
        onPlanSelected(PremiumPlan.WEEKLY)
    }

    val price = state.weeklyPrice
    val amount = parseAmount(price)
    val symbol = symbolOf(price)
    val original = amount?.let { "$symbol${fmt(it * ORIGINAL_FACTOR)}" }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(BgTop, BgMid, BgBot)))
    ) {
        Column(Modifier.fillMaxSize()) {

            // ── Flexible top region: hero photo (full-bleed) + overlaid content ──
            Box(Modifier.fillMaxWidth().weight(1f)) {
                // Dawn "wake up to music" scene (sunrise sky + sun glow + hills)
                Image(
                    painter = painterResource(R.drawable.iap_hero_mornify),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.matchParentSize(),
                )
                // Alarm-clock + music-note motif in the bright upper region
                Box(Modifier.matchParentSize()) {
                    Box(
                        Modifier.align(Alignment.TopCenter).padding(top = 48.dp)
                            .size(200.dp).clip(CircleShape)
                            .background(Brush.radialGradient(listOf(Color(0x5524D0B2), Color.Transparent))),
                    )
                    Image(
                        painterResource(R.drawable.ic_hero_alarm), null,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 74.dp).size(140.dp),
                    )
                    Image(
                        painterResource(R.drawable.ic_hero_note), null,
                        colorFilter = ColorFilter.tint(Green),
                        modifier = Modifier.align(Alignment.TopCenter).offset(x = 112.dp, y = 58.dp).size(36.dp).rotate(-16f),
                    )
                    Image(
                        painterResource(R.drawable.ic_hero_note), null,
                        colorFilter = ColorFilter.tint(Color.White.copy(alpha = 0.75f)),
                        modifier = Modifier.align(Alignment.TopCenter).offset(x = (-118).dp, y = 112.dp).size(26.dp).rotate(14f),
                    )
                    Image(
                        painterResource(R.drawable.ic_hero_note), null,
                        colorFilter = ColorFilter.tint(Cyan.copy(alpha = 0.9f)),
                        modifier = Modifier.align(Alignment.TopCenter).offset(x = 92.dp, y = 176.dp).size(30.dp).rotate(9f),
                    )
                }
                Box(Modifier.matchParentSize().background(HeroScrim))

                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // leave the top (moon / card art) clear; the crown+title start on the dark fade
                    Spacer(Modifier.height(240.dp))

                    // crown + "Go Premium" gradient title
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painterResource(R.drawable.ic_goprem_crown), null,
                            tint = Gold, modifier = Modifier.size(34.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.goprem_title),
                            style = TextStyle(
                                brush = TitleBrush, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.5).sp,
                                shadow = Shadow(Color(0xE60A0F1E), Offset(0f, 3f), blurRadius = 16f),
                            ),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(R.string.goprem_subtitle),
                        color = TextHi, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center,
                        style = TextStyle(shadow = Shadow(Color(0xE60A0F1E), Offset(0f, 2f), blurRadius = 14f)),
                    )

                    Spacer(Modifier.height(22.dp))

                    // Mic Amplifier Pro value props (recordings / equalizer / boost+noise / VIP
                    // support / no-ads) — the same five the AAR paywall lists via feature*_text.
                    // The _music / _alarm / _shuffle vectors these rows used to draw are leftovers
                    // from the alarm-clock skin and literally render clock glyphs, so they cannot be
                    // kept next to microphone copy (same trap documented in BaseLibApplication).
                    FeatureRow(R.drawable.ic_goprem_feat_mic, Cyan,
                        stringResource(R.string.goprem_feat1_title), stringResource(R.string.goprem_feat1_desc))
                    FeatureDivider()
                    FeatureRow(R.drawable.ic_goprem_feat_equalizer, Green,
                        stringResource(R.string.goprem_feat2_title), stringResource(R.string.goprem_feat2_desc))
                    FeatureDivider()
                    FeatureRow(R.drawable.ic_goprem_feat_speed, Gold,
                        stringResource(R.string.goprem_feat3_title), stringResource(R.string.goprem_feat3_desc))
                    FeatureDivider()
                    FeatureRow(R.drawable.ic_goprem_feat_support, Cyan,
                        stringResource(R.string.goprem_feat4_title), stringResource(R.string.goprem_feat4_desc))
                    FeatureDivider()
                    FeatureRow(R.drawable.ic_goprem_feat_adfree, Green,
                        stringResource(R.string.goprem_feat5_title), stringResource(R.string.goprem_feat5_desc))

                    Spacer(Modifier.height(14.dp))
                }
            }

            // ── Pinned bottom: price card + CTA + footer (always at the bottom) ──
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(BgBot)
                    .navigationBarsPadding()
                    .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PriceCard(price = price, original = original)

                Spacer(Modifier.height(16.dp))

                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(30.dp))
                        .background(CtaBrush)
                        .clickable { Logger.d("Click Continue @ LocalIapScreen"); onSubscribe() }
                        .padding(vertical = 19.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.goprem_continue),
                        color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }

                Spacer(Modifier.height(11.dp))
                Text(
                    stringResource(R.string.goprem_footer),
                    color = TextMut, fontSize = 12.sp, textAlign = TextAlign.Center,
                )
            }
        }

        // ── Top overlay: Close + Restore ──
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 18.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                Modifier
                    .size(34.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.30f))
                    .clickable { Logger.d("Click Close @ LocalIapScreen"); onClose() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_goprem_close), stringResource(R.string.goprem_cd_close),
                    tint = Color.White, modifier = Modifier.size(20.dp),
                )
            }
            Text(
                stringResource(R.string.goprem_restore),
                color = Color(0xFF9FC4FF), fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.32f))
                    .clickable { Logger.d("Click Restore @ LocalIapScreen"); onRestore() }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun ColumnScope.FeatureRow(@DrawableRes iconRes: Int, tint: Color, title: String, desc: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(44.dp).clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.28f))
                .border(1.2.dp, tint.copy(alpha = 0.55f), CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(iconRes), null, tint = tint, modifier = Modifier.size(21.dp)) }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextHi, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(3.dp))
            Text(desc, color = TextMut, fontSize = 13.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun FeatureDivider() {
    Box(Modifier.fillMaxWidth().padding(start = 60.dp).height(1.dp).background(Divider))
}

@Composable
private fun PriceCard(price: String, original: String?) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = 11.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Brush.horizontalGradient(listOf(CardBg2, CardBg)))
                .border(1.6.dp, CardBorder, RoundedCornerShape(20.dp))
                .padding(start = 18.dp, end = 18.dp, top = 22.dp, bottom = 18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                        .background(Gold.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(painterResource(R.drawable.ic_goprem_star), null, tint = Gold, modifier = Modifier.size(22.dp)) }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.goprem_plan_name),
                        color = TextHi, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(2.dp))
                    Text(stringResource(R.string.goprem_plan_sub), color = Green, fontSize = 13.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(price, color = TextHi, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                    if (original != null) {
                        Text(
                            original, color = TextMut, fontSize = 14.sp,
                            textDecoration = TextDecoration.LineThrough,
                        )
                    }
                }
            }
        }

        // MOST POPULAR badge
        Box(
            Modifier.clip(RoundedCornerShape(50)).background(BadgeBrush)
                .padding(horizontal = 14.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🔥", fontSize = 11.sp)
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.goprem_most_popular),
                    color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
            }
        }
    }
}

// ── price helpers ────────────────────────────────────────────────────────────
private fun parseAmount(price: String): Double? {
    val cleaned = price.replace(Regex("[^0-9.,]"), "")
    if (cleaned.isEmpty()) return null
    val norm = if (cleaned.contains('.') && cleaned.contains(',')) cleaned.replace(",", "")
    else cleaned.replace(',', '.')
    return norm.toDoubleOrNull()
}

private fun symbolOf(price: String): String = price.replace(Regex("[0-9.,\\s]"), "")
private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)

@Preview(showBackground = true, widthDp = 393, heightDp = 851)
@Composable
private fun LocalIapScreenPreview() {
    MaterialTheme {
        LocalIapScreen(
            state = IapState(weeklyPrice = "$4.99"),
            onClose = {}, onRestore = {}, onPlanSelected = {}, onSubscribe = {},
        )
    }
}
