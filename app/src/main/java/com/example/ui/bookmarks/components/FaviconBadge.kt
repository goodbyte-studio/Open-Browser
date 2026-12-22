package com.example.ui.bookmarks.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.core.url.UrlResolver

@Composable
fun FaviconBadge(
    faviconBytes: ByteArray?,
    title: String,
    url: String,
    size: Dp = 36.dp,
    modifier: Modifier = Modifier,
) {
    val imageBitmap = remember(faviconBytes) {
        if (faviconBytes != null && faviconBytes.isNotEmpty()) {
            runCatching {
                BitmapFactory.decodeByteArray(faviconBytes, 0, faviconBytes.size)?.asImageBitmap()
            }.getOrNull()
        } else {
            null
        }
    }

    val fallbackChar = remember(title, url) {
        val candidate = UrlResolver.formatDisplayHost(url).ifBlank { title }
        candidate.trim().firstOrNull()?.uppercase() ?: "•"
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(9.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (imageBitmap != null) {
            Image(
                bitmap = imageBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(size * 0.68f)
                    .clip(RoundedCornerShape(5.dp)),
            )
        } else {
            Text(
                text = fallbackChar,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
