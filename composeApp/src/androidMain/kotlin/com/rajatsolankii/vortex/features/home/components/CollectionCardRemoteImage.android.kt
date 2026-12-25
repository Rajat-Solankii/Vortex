package com.rajatsolankii.vortex.features.home.components

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.toBitmap

private const val MAX_CARD_GIF_WIDTH_PX = 528
private const val MAX_CARD_GIF_HEIGHT_PX = 297

@Composable
internal actual fun CollectionCardRemoteImage(
    imageUrl: String,
    contentDescription: String,
    modifier: Modifier,
    contentScale: ContentScale,
    animateIfPossible: Boolean,
) {
    val context = LocalContext.current
    if (!animateIfPossible) {
        var staticBitmap by remember(context, imageUrl) { mutableStateOf<ImageBitmap?>(null) }
        LaunchedEffect(context, imageUrl) {
            val request = ImageRequest.Builder(context)
                .data(imageUrl)
                .size(MAX_CARD_GIF_WIDTH_PX, MAX_CARD_GIF_HEIGHT_PX)
                .memoryCacheKey("home-collection-static:$imageUrl")
                .diskCacheKey(imageUrl)
                .build()
            val result = context.imageLoader.execute(request)
            if (result is SuccessResult) {
                staticBitmap = runCatching { result.image.toBitmap().asImageBitmap() }.getOrNull()
            }
        }
        val bitmap = staticBitmap
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = contentDescription,
                modifier = modifier,
                contentScale = contentScale,
            )
        }
        return
    }

    val request: ImageRequest = remember(context, imageUrl) {
        ImageRequest.Builder(context)
            .data(imageUrl)
            .size(MAX_CARD_GIF_WIDTH_PX, MAX_CARD_GIF_HEIGHT_PX)
            .memoryCacheKey("home-collection:$imageUrl")
            .diskCacheKey(imageUrl)
            .build()
    }

    AsyncImage(
        model = request,
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale,
    )
}