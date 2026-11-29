package com.rajatsolankii.vortex.core.share

/** Opens the system share sheet with [text]; [subject] is used by apps that support one. */
expect fun shareText(text: String, subject: String? = null)
