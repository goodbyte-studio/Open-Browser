package com.example.ui.browser.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.BrowserError
import com.example.ui.theme.LocalBrowserStatusColors

@Composable
fun ErrorPage(
    error: BrowserError,
    onRetry: () -> Unit,
    onGoHome: () -> Unit,
    modifier: Modifier = Modifier,
    isProxyActive: Boolean = false,
    onDisconnectProxyAndRetry: (() -> Unit)? = null,
) {
    val statusColors = LocalBrowserStatusColors.current
    val accent = if (error.isSslError) statusColors.error else MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp)
            .testTag("browser_error_page"),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.widthIn(max = 420.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(accent.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (error.isSslError) Icons.Rounded.GppBad else Icons.Rounded.WifiOff,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(32.dp),
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = stringResource(
                        if (error.isSslError) R.string.error_ssl_title else R.string.error_page_title
                    ),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = error.description.ifBlank {
                        if (error.isSslError) stringResource(R.string.error_ssl_body)
                        else stringResource(R.string.error_page_title)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                if (error.isSslError && isProxyActive) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.error_ssl_proxy_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = statusColors.warning,
                        textAlign = TextAlign.Center,
                    )
                }

                if (error.failingUrl.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = error.failingUrl,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        onClick = onGoHome,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.testTag("error_home_button"),
                    ) {
                        Text(stringResource(R.string.error_go_home))
                    }
                    when {
                        error.isSslError && isProxyActive && onDisconnectProxyAndRetry != null -> {
                            Button(
                                onClick = onDisconnectProxyAndRetry,
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier.testTag("error_disconnect_proxy_button"),
                            ) {
                                Text(stringResource(R.string.error_disconnect_proxy_retry))
                            }
                        }
                        !error.isSslError -> {
                            Button(
                                onClick = onRetry,
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier.testTag("error_retry_button"),
                            ) {
                                Text(stringResource(R.string.error_retry))
                            }
                        }
                    }
                }
            }
        }
    }
}
