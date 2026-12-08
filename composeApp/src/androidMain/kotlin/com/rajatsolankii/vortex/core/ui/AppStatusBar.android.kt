package com.rajatsolankii.vortex.core.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

@Composable
internal actual fun ApplyAppStatusBarVisibility(visible: Boolean) {
    val activity = LocalContext.current.findStatusBarActivity() ?: return
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(activity, visible, lifecycleOwner) {
        applyAppStatusBarVisibility(activity.window, visible)
        // The system (or the player) can bring the bar back; re-apply whenever the app resumes.
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) applyAppStatusBarVisibility(activity.window, visible)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

/** Hidden = swipe down from the top edge to peek at it; it hides again on its own. */
fun applyAppStatusBarVisibility(window: Window, visible: Boolean) {
    val controller = WindowCompat.getInsetsController(window, window.decorView)
    if (visible) {
        controller.show(WindowInsetsCompat.Type.statusBars())
    } else {
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.statusBars())
    }
}

private tailrec fun Context.findStatusBarActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findStatusBarActivity()
    else -> null
}
