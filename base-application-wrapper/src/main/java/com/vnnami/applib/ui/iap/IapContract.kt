package com.vnnami.applib.ui.iap

enum class PremiumPlan { WEEKLY, MONTHLY, YEARLY }

data class IapState(
    // Fallback prices mirror BillingRepository placeholders (US tier in skus.py)
    // so the paywall renders the same numbers either before BillingClient resolves
    // real Play prices or when it fails to query the catalog at all.
    // Bumped 2026-06-08: weekly 4.99→14.99, monthly 19.99→29.99 (yearly unchanged).
    val yearlyPrice: String = "$149.99",
    val monthlyPrice: String = "$29.99",
    val weeklyPrice: String = "$14.99",
    val selectedPlan: PremiumPlan = PremiumPlan.YEARLY,
    /** When true, the paywall switches to "manage / upgrade" mode: a "Your current
     *  plan" banner appears, lower-tier plan cards are hidden, and (when no higher
     *  tier exists) the subscription Continue button disappears entirely. */
    val isVip: Boolean = false,
    /** Active sub SKU (weekly_pro / monthly_pro / yearly_pro) — drives the tier
     *  filter so a monthly_pro user sees only the Yearly upgrade and a yearly_pro
     *  user sees no sub cards at all (already top tier — packs only). */
    val currentSubType: String? = null,
)

/** One-time credit pack rendered inline under the subscription cards. Host apps
 *  fetch these from their own backend (Kiss AI uses CreditsShopViewModel) and pass
 *  the mapped list to LocalIapRoute — the wrapper stays catalog-agnostic. */
data class CreditPackInfo(
    val packId: String,
    val credits: Int,
    val price: String,
    val originalPrice: String? = null,
)

sealed class IapIntent {
    data class SelectPlan(val plan: PremiumPlan) : IapIntent()
    object RestorePurchase : IapIntent()
    object Subscribe : IapIntent()
    object Close : IapIntent()
}

sealed class IapEffect {
    object NavigateBack : IapEffect()
}
