package com.rajatsolankii.vortex.features.downloads

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import java.io.File

/** Folder name inside the phone's public Download folder. */
internal const val PUBLIC_DOWNLOADS_FOLDER = "Vortex"

/**
 * Where downloads are written. On Android 11+ apps may create their own files in the public
 * Download folder without a storage permission, so downloads land in Download/Vortex where the
 * Files app and gallery can see them. Older versions keep using private app storage.
 */
internal fun androidDownloadsDirectory(context: Context): File {
    publicDownloadsDirectory()?.let { return it }
    return privateDownloadsDirectory(context).apply { mkdirs() }
}

internal fun privateDownloadsDirectory(context: Context): File = File(context.filesDir, "downloads")

internal fun publicDownloadsDirectory(): File? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
    if (Environment.getExternalStorageState() != Environment.MEDIA_MOUNTED) return null
    @Suppress("DEPRECATION")
    val directory = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
        PUBLIC_DOWNLOADS_FOLDER,
    )
    return directory.takeIf { (it.isDirectory || it.mkdirs()) && it.canWrite() }
}

/** Lets the gallery and media apps pick up a finished download. */
internal fun scanCompletedDownload(context: Context, file: File) {
    runCatching { MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), null, null) }
}
