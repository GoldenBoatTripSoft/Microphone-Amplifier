package com.vnnami.applib.utils.ads

import android.app.Activity
import com.brian.base_iap.utils.NativeCodecSnowFlakeCortexAI
import com.vnnami.applib.ui.iap.IapActivity
import com.vnnami.applib.utils.Logger

/**
 * Màn IAP (paywall) **của thư viện** base-application — theo HUONG_DAN_TICH_HOP.md §8.3.
 *
 * Đây là điểm vào duy nhất mà app nên dùng: app gọi [open] / [gate] của wrapper, không gọi thẳng
 * `NativeCodecSnowFlakeCortexAI` trong AAR. Lý do gom vào wrapper:
 *  - tên class/method trong AAR là tên sinh tự động (`nativeAiStartIapActivity` thực chất uỷ quyền
 *    sang một hàm **JNI** trong `libcortex_inference.so`), đổi bản AAR là đổi chữ ký → chỉ phải sửa
 *    một chỗ ở đây thay vì sửa mọi call site;
 *  - lỗi thiếu native lib nổi lên dưới dạng [UnsatisfiedLinkError] (một [Error], **không** phải
 *    [Exception]), nên chỗ gọi phải bắt [Throwable] — dễ quên nếu để rải rác trong app;
 *  - premium gate cần đúng một nguồn sự thật ([PremiumProvider]).
 *
 * Đừng lẫn với paywall Compose *riêng của wrapper* (`ui.iap.IapActivity` / `LocalIapScreen`): cái đó
 * cần host app tự truyền catalog. [LibPaywall] dùng paywall + product key mặc định của AAR
 * (`BaseLibApplication.iapPremiumKey()` → `defaultIapPremiumKey()`), nên không cần cấu hình gì thêm
 * ngoài việc product đã tồn tại trên Play Console.
 *
 * Tên app hiển thị trên paywall lấy từ `getAppNameRes()` mà host app đã khai trong Application.
 */
object LibPaywall {

    /**
     * `openPro()` — mở paywall. Gọi từ nút mua gói (crown ở Home, "Remove Ads" ở Settings…).
     *
     * Hai tầng, theo luật "openPro = IapLauncher.open, fallback route PURCHASE nếu lib fail":
     *  1. paywall của AAR (`base_iap` FullScreenActivity) qua [NativeCodecSnowFlakeCortexAI];
     *  2. nếu tầng 1 fail → paywall PURCHASE của wrapper ([IapActivity] + `LocalIapScreen`), cùng
     *     BillingRepository và cùng SKU, nên user vẫn mua được thay vì bấm vào một nút chết.
     *
     * Màn IAP **tự đóng** sau khi mua xong, nên đừng chạy tiếp tính năng ngay sau lời gọi này —
     * lần bấm kế tiếp `PremiumProvider.isPremium()` đã là `true` (xem [gate]).
     *
     * `IapActivity` của lib **không** tự check premium trước khi mở, nên call-site phải tự guard:
     * `if (!isPremium) openPro()`.
     *
     * @return `true` nếu một trong hai paywall đã mở; `false` nếu cả hai đều fail. Không throw: nút
     *   bấm không được phép làm crash app.
     */
    fun open(activity: Activity): Boolean {
        if (openAarPaywall(activity)) return true
        Logger.w("LibPaywall: paywall AAR fail — fallback route PURCHASE của wrapper")
        return openWrapperPaywall(activity)
    }

    private fun openAarPaywall(activity: Activity): Boolean = try {
        Logger.d("LibPaywall: open IAP", "screen=${activity.javaClass.simpleName}")
        NativeCodecSnowFlakeCortexAI.nativeAiStartIapActivity(activity)
        true
    } catch (t: Throwable) {
        // Throwable, không phải Exception: hàm này uỷ quyền sang JNI nên ca lỗi thật hay gặp là
        // UnsatisfiedLinkError khi bản build lọc bỏ ABI chứa libcortex_inference.so.
        Logger.e("LibPaywall: không mở được màn IAP của lib", "screen=${activity.javaClass.simpleName}", t)
        false
    }

    private fun openWrapperPaywall(activity: Activity): Boolean = try {
        activity.startActivity(IapActivity.newIntent(activity))
        true
    } catch (t: Throwable) {
        Logger.e("LibPaywall: cả paywall wrapper cũng không mở được", "screen=${activity.javaClass.simpleName}", t)
        false
    }

    /**
     * Paywall gate cho một tính năng premium — mẫu khuyến nghị ở §8.3.
     *
     * Đã mua → chạy [onPremium] luôn. Chưa mua → mở paywall và **không** chạy [onPremium]: tính năng
     * vẫn bị chặn cho tới khi user mua thật, lần bấm sau mới đi vào nhánh trên.
     */
    fun gate(activity: Activity, onPremium: () -> Unit) {
        if (PremiumProvider.isPremium(activity)) onPremium() else open(activity)
    }
}
