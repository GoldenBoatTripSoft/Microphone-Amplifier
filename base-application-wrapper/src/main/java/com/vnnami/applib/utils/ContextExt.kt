package com.vnnami.applib.utils

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.fragment.app.FragmentActivity

fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun Context.requireActivity(): Activity = findActivity() 
    ?: throw IllegalStateException("Context $this is not an Activity.")

fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}

fun Context.requireFragmentActivity(): FragmentActivity = findFragmentActivity()
    ?: throw IllegalStateException("Context $this is not a FragmentActivity.")
