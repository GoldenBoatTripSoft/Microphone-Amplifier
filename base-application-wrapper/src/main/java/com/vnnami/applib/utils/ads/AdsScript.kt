package com.vnnami.applib.utils.ads

/**
 * Ad placement keys for **Mic Amplifier** — 1:1 with `assets/default_ads_config.json`.
 *
 * Mỗi hằng số là một "config key" → được resolve sang AdMob unit id thật qua
 * `FirebaseRemoteConfigUtil.getAdsConfigValue(key)` (mặc định trong default_ads_config.json, override
 * được bằng Firebase Remote Config key `ads_config`). Unit rỗng ⇒ wrapper bỏ qua placement đó
 * (silent skip, không crash) — xem `AdsManagerImpl.resolveAdId`.
 *
 * **11 ad key (≤ 20)** = 4 key base AAR + 7 key của app. Bản đồ đặt quảng cáo đầy đủ (kèm lý do từng
 * chỗ CÓ / KHÔNG có ads): `docs/AD_PLACEMENTS.md`.
 *
 * Màn hình thật của app (docs/clone-capture/SCREEN_MAP.md): MainActivity = màn amplifier (LISTEN /
 * RECORD / boost / equalizer / noise / balance / profiles) → RecordingsActivity = danh sách bản ghi →
 * SettingsActivity = vùng cấm ads.
 *
 *  - Splash / Language / Resume  → [OPEN_SPLASH], [INTER_SPLASH], [NATIVE_LANGUAGE], [OPEN_ALL]
 *    (base AAR đọc thẳng bằng string, KHÔNG được xoá).
 *  - MainActivity (Home)         → [BANNER_HOME] (ghim đáy), [NATIVE_HOME] (in-list ở list profiles).
 *  - Home → Recordings           → [INTER_OPEN_FILES] (thuế điều hướng của nút FILES).
 *  - Recordings (danh sách)      → [BANNER_FILES] (ghim đáy), [NATIVE_FILES] (in-list).
 *  - Recordings → Home           → [INTER_BACK_HOME] (nút back trên ActionBar **và** system back).
 *  - SettingsActivity            → KHÔNG có key nào. Vùng cấm.
 *
 */
object AdsScript {

    // ── Base-application (AAR reads these directly via BaseLibApplication — DO NOT remove) ──
    /** Open ad khi cold-launch (Splash) — cũng là unit của resume ad, xem `BaseLibApplication.getResumeAdId`. */
    const val OPEN_SPLASH = "open_splash"
    /** Open ad khi quay lại app (global resume). Base AAR đọc trực tiếp bằng string "open_all". */
    const val OPEN_ALL = "open_all"
    /** Interstitial sau Splash, trước Home. Base AAR đọc trực tiếp. */
    const val INTER_SPLASH = "inter_splash"
    /** Native trên màn Language của wrapper. Base AAR đọc trực tiếp. */
    const val NATIVE_LANGUAGE = "native_language"

    // ── Banners (view CUỐI CÙNG sát đáy màn, + padding navigation bar) ──
    /** Banner ghim đáy MainActivity (màn amplifier). Sample gốc cũng có banner đúng chỗ này. */
    const val BANNER_HOME = "banner_home"
    /** Banner ghim đáy RecordingsActivity (danh sách bản ghi). */
    const val BANNER_FILES = "banner_files"

    // ── Interstitials (thuế ĐIỀU HƯỚNG — không bao giờ gắn vào LISTEN / RECORD / play) ──
    /** Forward-nav: Home → RecordingsActivity (nút FILES). Key riêng để đo eCPM của placement này. */
    const val INTER_OPEN_FILES = "inter_open_files"
    /** Back-to-Home dùng chung: RecordingsActivity → Home, bắn ở cả nút back lẫn system back. */
    const val INTER_BACK_HOME = "inter_back_home"

    // ── Natives (no-media, chèn theo danh sách: sau card #1 rồi 1 native mỗi 4 card) ──
    /** Native in-list cho list profiles đã lưu ở MainActivity. */
    const val NATIVE_HOME = "native_home"
    /** Native in-list cho danh sách bản ghi ở RecordingsActivity. */
    const val NATIVE_FILES = "native_files"

    // ── Rewarded ──
    /** Một lượt ghi âm miễn phí: chỉ được đề nghị ở lần nhấn RECORD đầu tiên của người dùng free. */
    const val REWARD_RECORD = "reward_record"

    // ── Dev/test override — Google test IDs. Rỗng = PRODUCTION (dùng unit từ default_ads_config.json
    //     / Remote Config). Đọc trực tiếp bởi AdsManagerImpl.resolveAdId + BaseLibApplication trong
    //     AAR wrapper: *_DEV non-blank WINS so với config unit.
    //     >>> CHỈ set khi QA muốn thấy test creative render ở mọi placement. PHẢI clear về "" trước
    //         khi live, nếu không app sẽ serve test ad cho user thật. <<<
    //     Google test units (paste vào khi cần QA):
    //       INTER  = "ca-app-pub-3940256099942544/1033173712"
    //       NATIVE = "ca-app-pub-3940256099942544/2247696110"
    //       BANNER = "ca-app-pub-3940256099942544/9214589741"
    //       OPEN   = "ca-app-pub-3940256099942544/9257395921"
    const val INTER_DEV = "ca-app-pub-3940256099942544/1033173712"
    const val NATIVE_DEV = "ca-app-pub-3940256099942544/2247696110"
    const val REWARD_DEV = "ca-app-pub-3940256099942544/5224354917"
    const val BANNER_DEV = "ca-app-pub-3940256099942544/9214589741"
    const val OPEN_DEV = "ca-app-pub-3940256099942544/9257395921"
}
