package com.vnnami.applib.ui.iap

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import com.vnnami.applib.ui.LocalIapScreen
import com.vnnami.applib.utils.requireActivity

@Composable
fun LocalIapRoute(
    onNavigateBack: () -> Unit,
    /** Optional credit packs rendered inline under the subscription cards. Host apps
     *  load these from their own catalog API and pass the mapped list. */
    creditPacks: List<CreditPackInfo> = emptyList(),
    /** Fires when the user taps "Buy" on a credit pack row. Host wires the Play
     *  INAPP purchase flow (BillingClient launchBillingFlow with the pack's productId). */
    onBuyCreditPack: (packId: String) -> Unit = {},
    onTopUp: (() -> Unit)? = null,
    /** Pro state from host's source of truth (e.g. CreditsHolder). Drives the
     *  tier-filter — hide already-owned sub cards + show the "current plan" banner. */
    isVip: Boolean = false,
    currentSubType: String? = null,
    viewModel: IapViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()

    val context = LocalContext.current
    val activity = remember(context) { context.requireActivity() }

    // Seed the VM with host-known Pro state on each (re)mount + whenever it changes.
    LaunchedEffect(isVip, currentSubType) { viewModel.setProState(isVip, currentSubType) }

    LaunchedEffect(viewModel.uiEffect) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                IapEffect.NavigateBack -> onNavigateBack()
            }
        }
    }

    LocalIapScreen(
        state = state,
        onClose = { viewModel.setIntent(IapIntent.Close) },
        onRestore = { viewModel.setIntent(IapIntent.RestorePurchase) },
        onPlanSelected = { viewModel.setIntent(IapIntent.SelectPlan(it)) },
        onSubscribe = { viewModel.subscribe(activity) },
        creditPacks = creditPacks,
        onBuyCreditPack = onBuyCreditPack,
        onTopUp = onTopUp,
    )
}
