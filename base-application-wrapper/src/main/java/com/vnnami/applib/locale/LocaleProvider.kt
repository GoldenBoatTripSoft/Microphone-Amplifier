package com.vnnami.applib.locale

import android.app.Activity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.text.TextUtilsCompat
import android.view.View

/**
 * Component quản lý Locale và LayoutDirection tập trung.
 * Dùng component này bọc quanh nội dung chính của App (thường là trong MainActivity).
 */
@Composable
fun LocaleProvider(
    activity: Activity,
    content: @Composable () -> Unit
) {
    val currentLocale by LocaleManager.currentLocale.collectAsState()

    // 1. Tạo Context mới với locale đã chọn
    val localizedContext = remember(currentLocale) {
        LocaleContextWrapper(activity, currentLocale)
    }

    // 2. Xác định hướng layout (LTR/RTL)
    val layoutDirection = remember(currentLocale) {
        if (TextUtilsCompat.getLayoutDirectionFromLocale(currentLocale) == View.LAYOUT_DIRECTION_RTL) {
            LayoutDirection.Rtl
        } else {
            LayoutDirection.Ltr
        }
    }

    CompositionLocalProvider(
        LocalContext provides localizedContext,
        LocalLayoutDirection provides layoutDirection
    ) {
        MaterialTheme {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
                content = content
            )
        }
    }
}
