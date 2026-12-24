package com.example.ui.proxy

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.ProxyConnectionStatus
import com.example.core.model.ProxyLatencyFilter
import com.example.core.model.ProxyRelayNode
import com.example.ui.theme.LocalBrowserStatusColors

private data class OpenSourceVpnLink(
    val name: String,
    val description: String,
    val url: String,
)

private val openSourceVpnApps = listOf(
    OpenSourceVpnLink(
        name = "Proton VPN",
        description = "Audited open-source WireGuard/OpenVPN client with a free tier",
        url = "https://github.com/ProtonVPN/android-app",
    ),
    OpenSourceVpnLink(
        name = "Riseup VPN",
        description = "Free, donation-funded open-source Bitmask VPN with no account",
        url = "https://riseup.net/en/vpn",
    ),
    OpenSourceVpnLink(
        name = "Orbot",
        description = "Free open-source Tor routing for Android apps",
        url = "https://orbot.app/",
    ),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProxyVpnScreen(
    connectionStatus: ProxyConnectionStatus,
    isProxySupported: Boolean,
    activeNode: ProxyRelayNode?,
    locations: List<ProxyRelayNode>,
    customNodes: List<ProxyRelayNode> = emptyList(),
    latencyFilter: ProxyLatencyFilter = ProxyLatencyFilter.ALL,
    retestingNodeId: String? = null,
    isRefreshing: Boolean,
    fetchError: String?,
    onRefreshLocations: () -> Unit,
    onSelectLocation: (ProxyRelayNode) -> Unit,
    onDisconnect: () -> Unit,
    onSelectLatencyFilter: (ProxyLatencyFilter) -> Unit = {},
    onSaveCustomNode: (ProxyRelayNode) -> Unit = {},
    onDeleteCustomNode: (ProxyRelayNode) -> Unit = {},
    onRetestNode: (ProxyRelayNode) -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    failoverHint: String? = null,
    onCheckMyIp: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val statusColors = LocalBrowserStatusColors.current
    var showAddEditDialog by remember { mutableStateOf(false) }
    var editingNode by remember { mutableStateOf<ProxyRelayNode?>(null) }

    BackHandler(onBack = onBack)

    val busyConnecting = connectionStatus == ProxyConnectionStatus.CONNECTING

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("proxy_vpn_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            Column(modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("proxy_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.nav_back_cd),
                            )
                        }
                    },
                    title = {
                        Text(
                            text = stringResource(R.string.proxy_screen_title),
                            style = MaterialTheme.typography.headlineSmall,
                        )
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                editingNode = null
                                showAddEditDialog = true
                            },
                            modifier = Modifier.testTag("proxy_add_server_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.proxy_add_server_cd),
                            )
                        }
                        IconButton(
                            onClick = onRefreshLocations,
                            enabled = !isRefreshing,
                            modifier = Modifier.testTag("proxy_refresh_button"),
                        ) {
                            if (isRefreshing) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(20.dp),
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.proxy_refresh_cd),
                                )
                            }
                        }
                    },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "hero") {
                ConnectionHeroCard(
                    connectionStatus = connectionStatus,
                    isProxySupported = isProxySupported,
                    activeNode = activeNode,
                    hasQuickTarget = locations.isNotEmpty() || customNodes.isNotEmpty(),
                    failoverHint = failoverHint,
                    onQuickConnect = {
                        (customNodes.firstOrNull() ?: locations.firstOrNull())?.let(onSelectLocation)
                    },
                    onDisconnect = onDisconnect,
                    onCheckMyIp = onCheckMyIp,
                )
            }

            item(key = "security_warning") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = statusColors.warning.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = statusColors.warning,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = stringResource(R.string.proxy_warning_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.proxy_warning_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item(key = "custom_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, start = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.proxy_custom_servers_header, customNodes.size),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            editingNode = null
                            showAddEditDialog = true
                        },
                        modifier = Modifier.testTag("proxy_add_server_inline_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.proxy_add_server_action))
                    }
                }
            }

            if (customNodes.isEmpty()) {
                item(key = "custom_empty") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable {
                                editingNode = null
                                showAddEditDialog = true
                            }
                            .testTag("proxy_custom_empty_card"),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(38.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Dns,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                            }
                            Text(
                                text = stringResource(R.string.proxy_custom_empty_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            } else {
                items(customNodes, key = { it.id }) { node ->
                    val isSelected = activeNode?.id == node.id &&
                        (connectionStatus == ProxyConnectionStatus.CONNECTED || busyConnecting)
                    CustomProxyServerRow(
                        node = node,
                        isSelected = isSelected,
                        isRetesting = retestingNodeId == node.id,
                        enabled = isProxySupported && !busyConnecting,
                        onConnect = { onSelectLocation(node) },
                        onRetest = { onRetestNode(node) },
                        onEdit = {
                            editingNode = node
                            showAddEditDialog = true
                        },
                        onDelete = { onDeleteCustomNode(node) },
                    )
                }
            }

            item(key = "locations_header") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, start = 4.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.proxy_locations_header, locations.size),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = stringResource(R.string.proxy_source_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ProxyLatencyFilter.entries.forEach { filter ->
                            FilterChip(
                                selected = latencyFilter == filter,
                                onClick = { onSelectLatencyFilter(filter) },
                                label = { Text(filter.label) },
                                leadingIcon = if (filter == ProxyLatencyFilter.FAST_400) {
                                    {
                                        Icon(
                                            imageVector = Icons.Rounded.Speed,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                } else {
                                    null
                                },
                                modifier = Modifier.testTag("proxy_filter_${filter.name.lowercase()}"),
                            )
                        }
                    }
                }
            }

            when {
                isRefreshing && locations.isEmpty() -> {
                    item(key = "loading_locations") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(32.dp))
                                Text(
                                    text = stringResource(R.string.proxy_loading_locations),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
                fetchError != null && locations.isEmpty() -> {
                    item(key = "error_locations") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CloudOff,
                                    contentDescription = null,
                                    tint = statusColors.error,
                                    modifier = Modifier.size(32.dp),
                                )
                                Text(
                                    text = stringResource(R.string.proxy_error_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = fetchError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                                FilledTonalButton(
                                    onClick = onRefreshLocations,
                                    modifier = Modifier.testTag("proxy_retry_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.error_retry))
                                }
                            }
                        }
                    }
                }
                locations.isEmpty() && latencyFilter != ProxyLatencyFilter.ALL -> {
                    item(key = "filtered_empty") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.proxy_filter_empty_title, latencyFilter.label),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = stringResource(R.string.proxy_filter_empty_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                                OutlinedButton(
                                    onClick = { onSelectLatencyFilter(ProxyLatencyFilter.ALL) },
                                ) {
                                    Text(stringResource(R.string.proxy_show_all_filter))
                                }
                            }
                        }
                    }
                }
                else -> {
                    if (fetchError != null) {
                        item(key = "inline_error") {
                            Text(
                                text = fetchError,
                                style = MaterialTheme.typography.bodySmall,
                                color = statusColors.warning,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }
                    items(locations, key = { it.id }) { node ->
                        val isSelected = activeNode?.id == node.id &&
                            (connectionStatus == ProxyConnectionStatus.CONNECTED || busyConnecting)
                        ProxyLocationRow(
                            node = node,
                            isSelected = isSelected,
                            isRetesting = retestingNodeId == node.id,
                            enabled = isProxySupported && !isRefreshing && !busyConnecting,
                            onClick = { onSelectLocation(node) },
                            onRetest = { onRetestNode(node) },
                        )
                    }
                }
            }

            item(key = "opensource_header") {
                Text(
                    text = stringResource(R.string.proxy_opensource_vpn_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 12.dp, start = 4.dp),
                )
            }

            item(key = "opensource_list") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        openSourceVpnApps.forEachIndexed { idx, app ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse(app.url))
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = app.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = app.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.OpenInNew,
                                    contentDescription = "Open ${app.name}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            if (idx < openSourceVpnApps.lastIndex) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddEditDialog) {
        ManualProxyServerDialog(
            initial = editingNode,
            onSave = { savedNode ->
                showAddEditDialog = false
                editingNode = null
                onSaveCustomNode(savedNode)
            },
            onDismiss = {
                showAddEditDialog = false
                editingNode = null
            },
        )
    }
}

@Composable
private fun ConnectionHeroCard(
    connectionStatus: ProxyConnectionStatus,
    isProxySupported: Boolean,
    activeNode: ProxyRelayNode?,
    hasQuickTarget: Boolean,
    failoverHint: String? = null,
    onQuickConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onCheckMyIp: (() -> Unit)? = null,
) {
    val statusColors = LocalBrowserStatusColors.current
    val isConnected = connectionStatus == ProxyConnectionStatus.CONNECTED && activeNode != null
    val isConnecting = connectionStatus == ProxyConnectionStatus.CONNECTING

    val containerColor = when {
        isConnected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        !isProxySupported -> statusColors.warning.copy(alpha = 0.14f)
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }

    val statusTitle = when {
        !isProxySupported -> stringResource(R.string.proxy_status_unsupported)
        isConnecting -> stringResource(R.string.proxy_status_verifying)
        isConnected -> stringResource(R.string.proxy_status_connected, activeNode!!.displayTitle)
        else -> stringResource(R.string.proxy_status_direct)
    }

    val statusSubtitle = when {
        !isProxySupported -> stringResource(R.string.proxy_unsupported_body)
        isConnected -> buildString {
            append(activeNode!!.protocolBadge)
            append(" · ")
            append(activeNode.displayEndpoint)
            activeNode.latencyMs?.let { append(" · ").append(it).append(" ms") }
            activeNode.verifiedExitIp?.takeIf { it.isNotBlank() }?.let {
                append("\nExit IP: ").append(it)
            }
        }
        isConnecting && !failoverHint.isNullOrBlank() -> failoverHint
        isConnecting && activeNode != null ->
            stringResource(R.string.proxy_verifying_subtitle, activeNode.displayTitle, activeNode.protocolBadge)
        else -> stringResource(R.string.proxy_direct_subtitle)
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("proxy_hero_card"),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(
                            if (isConnected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceContainerHigh
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isConnected) Icons.Rounded.VpnKey else Icons.Rounded.Public,
                        contentDescription = null,
                        tint = if (isConnected) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = statusTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = statusSubtitle,
                        style = if (isConnected) MaterialTheme.typography.labelMedium
                        else MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (isProxySupported) {
                if (isConnected || isConnecting) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (isConnected && onCheckMyIp != null) {
                            FilledTonalButton(
                                onClick = onCheckMyIp,
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("proxy_check_ip_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.proxy_check_my_ip_action))
                            }
                        }
                        Button(
                            onClick = onDisconnect,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                            ),
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("proxy_disconnect_button"),
                        ) {
                            Text(stringResource(R.string.proxy_disconnect_action))
                        }
                    }
                } else {
                    Button(
                        onClick = onQuickConnect,
                        enabled = hasQuickTarget,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("proxy_quick_connect_button"),
                    ) {
                        Text(stringResource(R.string.proxy_connect_fastest))
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomProxyServerRow(
    node: ProxyRelayNode,
    isSelected: Boolean,
    isRetesting: Boolean,
    enabled: Boolean,
    onConnect: () -> Unit,
    onRetest: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val statusColors = LocalBrowserStatusColors.current
    val pingColor = when {
        node.latencyMs == null -> MaterialTheme.colorScheme.onSurfaceVariant
        node.latencyMs < 400 -> statusColors.secure
        node.latencyMs < 900 -> statusColors.warning
        else -> statusColors.error
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isSelected) {
                    Modifier.border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(18.dp),
                    )
                } else {
                    Modifier
                }
            )
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = enabled, onClick = onConnect)
            .testTag("proxy_custom_row_${node.id}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.tertiaryContainer
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Dns,
                        contentDescription = null,
                        tint = if (isSelected) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = node.displayTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (node.hasCredentials) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = node.protocolBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = node.displayEndpoint,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = pingColor.copy(alpha = 0.14f),
                ) {
                    Text(
                        text = node.latencyMs?.let { "$it ms" } ?: stringResource(R.string.proxy_ping_untested),
                        style = MaterialTheme.typography.labelSmall,
                        color = pingColor,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onRetest,
                    enabled = !isRetesting && enabled,
                    modifier = Modifier.testTag("proxy_custom_retest_${node.id}"),
                ) {
                    if (isRetesting) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Speed,
                            contentDescription = stringResource(R.string.proxy_retest_ping_cd),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("proxy_custom_edit_${node.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.proxy_custom_edit_cd),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("proxy_custom_delete_${node.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.proxy_custom_delete_cd),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ProxyLocationRow(
    node: ProxyRelayNode,
    isSelected: Boolean,
    isRetesting: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onRetest: () -> Unit,
) {
    val statusColors = LocalBrowserStatusColors.current
    val pingColor = when {
        node.latencyMs == null -> MaterialTheme.colorScheme.onSurfaceVariant
        node.latencyMs < 400 -> statusColors.secure
        node.latencyMs < 900 -> statusColors.warning
        else -> statusColors.error
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isSelected) {
                    Modifier.border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(18.dp),
                    )
                } else {
                    Modifier
                }
            )
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag("proxy_location_${node.countryCode}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.secondaryContainer
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = node.countryCode,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = node.countryName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = node.protocolBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = node.displayEndpoint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                node.verifiedExitIp?.takeIf { it.isNotBlank() }?.let { exitIp ->
                    Text(
                        text = stringResource(R.string.proxy_verified_exit_ip, exitIp),
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColors.secure,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            node.latencyMs?.let { ping ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = pingColor.copy(alpha = 0.14f),
                    modifier = Modifier.widthIn(min = 60.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "$ping ms",
                            style = MaterialTheme.typography.labelSmall,
                            color = pingColor,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            IconButton(
                onClick = onRetest,
                enabled = !isRetesting && enabled,
                modifier = Modifier.testTag("proxy_retest_${node.countryCode}"),
            ) {
                if (isRetesting) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Speed,
                        contentDescription = stringResource(R.string.proxy_retest_ping_cd),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
            if (isSelected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Active relay",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun ManualProxyServerDialog(
    initial: ProxyRelayNode?,
    onSave: (ProxyRelayNode) -> Unit,
    onDismiss: () -> Unit,
) {
    var protocol by remember(initial) {
        mutableStateOf(
            if (initial?.normalizedProtocol == "https") "https" else "socks5"
        )
    }
    var label by remember(initial) { mutableStateOf(initial?.customLabel.orEmpty()) }
    var host by remember(initial) { mutableStateOf(initial?.host.orEmpty()) }
    var portText by remember(initial) {
        mutableStateOf(initial?.port?.toString() ?: "1080")
    }
    var username by remember(initial) { mutableStateOf(initial?.username.orEmpty()) }
    var password by remember(initial) { mutableStateOf(initial?.password.orEmpty()) }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                stringResource(
                    if (initial != null) R.string.proxy_dialog_edit_title
                    else R.string.proxy_dialog_add_title
                )
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.proxy_field_protocol),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = protocol == "socks5",
                        onClick = {
                            protocol = "socks5"
                            if (portText == "443" || portText == "8080") portText = "1080"
                            validationError = null
                        },
                        label = { Text("SOCKS5") },
                        modifier = Modifier.testTag("manual_proxy_proto_socks5"),
                    )
                    FilterChip(
                        selected = protocol == "https",
                        onClick = {
                            protocol = "https"
                            if (portText == "1080") portText = "8080"
                            validationError = null
                        },
                        label = { Text("HTTPS") },
                        modifier = Modifier.testTag("manual_proxy_proto_https"),
                    )
                }
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it; validationError = null },
                    label = { Text(stringResource(R.string.proxy_field_label)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manual_proxy_label_input"),
                )
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it; validationError = null },
                    label = { Text(stringResource(R.string.proxy_field_host)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manual_proxy_host_input"),
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it; validationError = null },
                    label = { Text(stringResource(R.string.proxy_field_port)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manual_proxy_port_input"),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it; validationError = null },
                    label = { Text(stringResource(R.string.proxy_field_username)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manual_proxy_username_input"),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; validationError = null },
                    label = { Text(stringResource(R.string.proxy_field_password)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manual_proxy_password_input"),
                )
                validationError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("manual_proxy_error"),
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.clear_dialog_cancel))
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when (
                        val result = ProxyRelayNode.validateManualInput(
                            protocol = protocol,
                            rawHost = host,
                            rawPort = portText,
                            rawLabel = label,
                            rawUsername = username,
                            rawPassword = password,
                            existingId = initial?.id,
                        )
                    ) {
                        is ProxyRelayNode.Companion.ManualValidationResult.Valid -> {
                            onSave(result.node)
                        }
                        is ProxyRelayNode.Companion.ManualValidationResult.Invalid -> {
                            validationError = result.errorMessage
                        }
                    }
                },
                modifier = Modifier.testTag("manual_proxy_save_button"),
            ) {
                Text(stringResource(R.string.proxy_dialog_save))
            }
        },
    )
}
