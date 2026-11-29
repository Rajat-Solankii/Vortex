package com.rajatsolankii.vortex.features.updater

/** Posts a system notification saying update [tag] is available (no-op where unsupported). */
internal expect fun postUpdateAvailableNotification(tag: String, title: String)
