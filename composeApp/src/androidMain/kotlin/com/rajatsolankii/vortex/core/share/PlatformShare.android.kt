package com.rajatsolankii.vortex.core.share

import android.content.Intent
import com.rajatsolankii.vortex.features.player.PlayerSettingsStorage

actual fun shareText(text: String, subject: String?) {
    val context = PlayerSettingsStorage.applicationContext() ?: return
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
        subject?.let { putExtra(Intent.EXTRA_SUBJECT, it) }
    }
    val chooser = Intent.createChooser(send, subject ?: "Share").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(chooser) }
}
