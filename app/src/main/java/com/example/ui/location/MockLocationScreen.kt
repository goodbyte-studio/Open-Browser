package com.example.ui.location

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationOff
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.LocationPreset
import com.example.engine.geolocation.DeviceLocationCapture
import com.example.engine.geolocation.GeocodedPlace
import com.example.engine.geolocation.LocationGeocodingService
import com.example.ui.theme.LocalBrowserStatusColors
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MockLocationScreen(
    isEnabled: Boolean,
    activePresetId: String?,
    presets: List<LocationPreset>,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectPreset: (LocationPreset) -> Unit,
    onSavePreset: (LocationPreset, Boolean) -> Unit,
    onDeletePreset: (LocationPreset) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenProxyScreen: (() -> Unit)? = null,
    isMatchingCountryProxy: Boolean = false,
    onMatchCountryProxy: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val statusColors = LocalBrowserStatusColors.current

    var editingId by remember { mutableStateOf<String?>(null) }
    var nameInput by remember { mutableStateOf("") }
    var latInput by remember { mutableStateOf("") }
    var lngInput by remember { mutableStateOf("") }
    var accInput by remember { mutableStateOf("12") }
    var selectedCountryCode by remember { mutableStateOf<String?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }
    var captureStatus by remember { mutableStateOf<String?>(null) }
    var isCapturing by remember { mutableStateOf(false) }
    var deletingPreset by remember { mutableStateOf<LocationPreset?>(null) }

    var searchQuery by remember { mutableStateOf("") }
    var isSearchingPlaces by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<GeocodedPlace>>(emptyList()) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var showMapPicker by remember { mutableStateOf(false) }

    val activePreset = remember(activePresetId, presets) {
        activePresetId?.let { id -> presets.firstOrNull { it.id == id } }
    }

    fun runPlaceSearch() {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            searchError = context.getString(R.string.location_search_empty_query)
            return
        }
        isSearchingPlaces = true
        searchError = null
        scope.launch {
            val result = LocationGeocodingService.searchPlaces(context, q)
            isSearchingPlaces = false
            result.onSuccess { places ->
                searchResults = places
                if (places.isEmpty()) {
                    searchError = context.getString(R.string.location_search_no_results)
                }
            }.onFailure { err ->
                searchResults = emptyList()
                searchError = err.message ?: context.getString(R.string.location_search_failed)
            }
        }
    }

    fun runLocationCapture() {
        isCapturing = true
        captureStatus = null
        formError = null
        scope.launch {
            val result = DeviceLocationCapture.captureSingleFix(context)
            isCapturing = false
            result.onSuccess { coords ->
                latInput = String.format(Locale.US, "%.6f", coords.latitude)
                lngInput = String.format(Locale.US, "%.6f", coords.longitude)
                accInput = String.format(Locale.US, "%.0f", coords.accuracyMeters)
                if (nameInput.isBlank()) {
                    nameInput = context.getString(R.string.location_default_captured_name)
                }
                captureStatus = context.getString(R.string.location_capture_success)
            }.onFailure { err ->
                captureStatus = err.message ?: context.getString(R.string.location_capture_failed)
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            runLocationCapture()
        } else {
            captureStatus = context.getString(R.string.location_permission_denied)
        }
    }

    fun triggerCapture() {
        if (DeviceLocationCapture.hasLocationPermission(context)) {
            runLocationCapture()
        } else {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                )
            )
        }
    }

    fun clearForm() {
        editingId = null
        nameInput = ""
        latInput = ""
        lngInput = ""
        accInput = "12"
        selectedCountryCode = null
        formError = null
    }

    BackHandler(onBack = onBack)

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("mock_location_screen"),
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
                            modifier = Modifier.testTag("mock_location_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.nav_back_cd),
                            )
                        }
                    },
                    title = {
                        Text(
                            text = stringResource(R.string.location_screen_title),
                            style = MaterialTheme.typography.headlineSmall,
                        )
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
            // Master Override Switch Hero Card
            item(key = "master_toggle") {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = if (isEnabled && activePreset != null) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isEnabled && activePreset != null) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    }
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (isEnabled && activePreset != null) {
                                    Icons.Rounded.LocationOn
                                } else {
                                    Icons.Rounded.LocationOff
                                },
                                contentDescription = null,
                                tint = if (isEnabled && activePreset != null) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.location_master_toggle_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (isEnabled && activePreset != null) {
                                    "${activePreset.name} · ${activePreset.formattedCoordinates()}"
                                } else if (activePreset != null) {
                                    stringResource(R.string.location_ready_subtitle, activePreset.name)
                                } else {
                                    stringResource(R.string.location_select_preset_hint)
                                },
                                style = if (isEnabled && activePreset != null) {
                                    MaterialTheme.typography.labelSmall
                                } else {
                                    MaterialTheme.typography.bodySmall
                                },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = isEnabled && activePreset != null,
                            enabled = activePreset != null || isEnabled,
                            onCheckedChange = onToggleEnabled,
                            modifier = Modifier.testTag("mock_location_master_switch"),
                        )
                    }
                }
            }

            // Prominent Turn ON now nudge when presets exist while master switch is OFF
            if (!isEnabled && activePreset != null) {
                item(key = "turn_on_nudge") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = statusColors.warning.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.location_turn_on_nudge, activePreset.name),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            FilledTonalButton(
                                onClick = { onToggleEnabled(true) },
                                modifier = Modifier.testTag("mock_location_turn_on_now_button"),
                            ) {
                                Text(stringResource(R.string.location_turn_on_now))
                            }
                        }
                    }
                }
            }

            // Honest Scope Notice
            item(key = "disclaimer") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.location_disclaimer_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Clear bridge explaining IP lookup vs browser GPS override
            if (onOpenProxyScreen != null || (activePreset?.normalizedCountryCode != null && onMatchCountryProxy != null)) {
                item(key = "ip_location_bridge") {
                    val countryCode = activePreset?.normalizedCountryCode
                    val countryLabel = remember(countryCode) {
                        countryCode?.let { iso ->
                            Locale("", iso).displayCountry.takeIf { it.isNotBlank() } ?: iso
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.location_ip_bridge_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.location_ip_bridge_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (countryCode != null && countryLabel != null && onMatchCountryProxy != null) {
                                Button(
                                    onClick = { onMatchCountryProxy(countryCode) },
                                    enabled = !isMatchingCountryProxy,
                                    shape = RoundedCornerShape(24.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("mock_location_match_ip_button"),
                                ) {
                                    if (isMatchingCountryProxy) {
                                        CircularProgressIndicator(
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = stringResource(R.string.location_ip_matching),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    } else {
                                        Text(
                                            text = stringResource(R.string.location_ip_match_country_action, countryLabel),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            if (onOpenProxyScreen != null) {
                                FilledTonalButton(
                                    onClick = onOpenProxyScreen,
                                    shape = RoundedCornerShape(24.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("mock_location_open_proxy_button"),
                                ) {
                                    Text(stringResource(R.string.location_ip_bridge_action))
                                }
                            }
                        }
                    }
                }
            }

            // Capture / Manual Entry Form Card
            item(key = "editor_form") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(
                                    if (editingId != null) R.string.location_edit_preset_title
                                    else R.string.location_add_preset_title
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (editingId != null) {
                                TextButton(onClick = { clearForm() }) {
                                    Text(stringResource(R.string.clear_dialog_cancel))
                                }
                            }
                        }

                        // Search by pin code, address, or place name
                        Text(
                            text = stringResource(R.string.location_search_section_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = {
                                    searchQuery = it
                                    searchError = null
                                },
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.location_search_placeholder),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { runPlaceSearch() }),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(56.dp)
                                    .testTag("mock_location_search_input"),
                            )
                            FilledTonalButton(
                                onClick = { runPlaceSearch() },
                                enabled = !isSearchingPlaces,
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(0.dp),
                                modifier = Modifier
                                    .size(56.dp)
                                    .testTag("mock_location_search_button"),
                            ) {
                                if (isSearchingPlaces) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(20.dp),
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = stringResource(R.string.location_search_action),
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                        }

                        searchError?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = statusColors.warning,
                            )
                        }

                        if (searchResults.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column {
                                    searchResults.forEachIndexed { idx, place ->
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    nameInput = place.shortName
                                                    latInput = String.format(Locale.US, "%.6f", place.latitude)
                                                    lngInput = String.format(Locale.US, "%.6f", place.longitude)
                                                    selectedCountryCode = place.countryCode?.uppercase(Locale.US)?.takeIf { it.length == 2 }
                                                    formError = null
                                                    searchResults = emptyList()
                                                    captureStatus = context.getString(R.string.location_picked_from_search)
                                                }
                                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                                .testTag("mock_location_search_result_$idx"),
                                        ) {
                                            Text(
                                                text = place.shortName,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (place.subtitle.isNotBlank()) {
                                                Text(
                                                    text = place.subtitle,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            Text(
                                                text = place.formattedCoordinates(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                        if (idx < searchResults.lastIndex) {
                                            HorizontalDivider(
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                                modifier = Modifier.padding(horizontal = 12.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Select on interactive map + Capture current device location
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(
                                onClick = { showMapPicker = true },
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("mock_location_open_map_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Map,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.location_open_map_action),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            FilledTonalButton(
                                onClick = { triggerCapture() },
                                enabled = !isCapturing,
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("mock_location_capture_button"),
                            ) {
                                if (isCapturing) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp),
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.MyLocation,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(
                                        if (isCapturing) R.string.location_capturing_short
                                        else R.string.location_capture_short
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        captureStatus?.let { status ->
                            Text(
                                text = status,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (
                                    status == stringResource(R.string.location_capture_success) ||
                                    status == stringResource(R.string.location_picked_from_search) ||
                                    status == stringResource(R.string.location_picked_from_map)
                                ) {
                                    statusColors.secure
                                } else {
                                    statusColors.warning
                                },
                            )
                        }

                        OutlinedTextField(
                            value = nameInput,
                            onValueChange = {
                                nameInput = it
                                formError = null
                            },
                            label = { Text(stringResource(R.string.location_field_name)) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("mock_location_name_input"),
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = latInput,
                                onValueChange = {
                                    latInput = it
                                    formError = null
                                },
                                label = { Text(stringResource(R.string.location_field_lat)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("mock_location_lat_input"),
                            )
                            OutlinedTextField(
                                value = lngInput,
                                onValueChange = {
                                    lngInput = it
                                    formError = null
                                },
                                label = { Text(stringResource(R.string.location_field_lng)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("mock_location_lng_input"),
                            )
                        }

                        OutlinedTextField(
                            value = accInput,
                            onValueChange = {
                                accInput = it
                                formError = null
                            },
                            label = { Text(stringResource(R.string.location_field_accuracy)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("mock_location_acc_input"),
                        )

                        formError?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = statusColors.error,
                            )
                        }

                        Button(
                            onClick = {
                                val cleanName = nameInput.trim()
                                val validated = LocationPreset.validateCoordinates(latInput, lngInput, accInput)
                                if (cleanName.isEmpty()) {
                                    formError = context.getString(R.string.location_error_name)
                                    return@Button
                                }
                                if (validated == null) {
                                    formError = context.getString(R.string.location_error_coords)
                                    return@Button
                                }
                                val (lat, lng, acc) = validated
                                val preset = LocationPreset(
                                    id = editingId ?: UUID.randomUUID().toString(),
                                    name = cleanName,
                                    latitude = lat,
                                    longitude = lng,
                                    accuracyMeters = acc,
                                    capturedAt = System.currentTimeMillis(),
                                    countryCode = selectedCountryCode,
                                )
                                onSavePreset(preset, true)
                                clearForm()
                            },
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("mock_location_save_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                stringResource(
                                    if (editingId != null) R.string.location_update_action
                                    else R.string.location_save_action
                                )
                            )
                        }
                    }
                }
            }

            // Saved Presets List Header
            item(key = "presets_header") {
                Text(
                    text = stringResource(R.string.location_saved_header, presets.size),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 6.dp, start = 4.dp),
                )
            }

            if (presets.isEmpty()) {
                item(key = "presets_empty") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.location_empty_presets),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                }
            } else {
                items(presets, key = { it.id }) { preset ->
                    val isSelected = preset.id == activePresetId
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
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
                            .clickable { onSelectPreset(preset) }
                            .testTag("mock_location_preset_${preset.id}"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (isSelected) Icons.Rounded.CheckCircle
                                else Icons.Rounded.LocationOn,
                                contentDescription = null,
                                tint = if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = preset.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (isSelected && isEnabled) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                            modifier = Modifier.testTag("location_active_badge"),
                                        ) {
                                            Text(
                                                text = stringResource(R.string.location_active_badge),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "${preset.formattedCoordinates()} · ±${preset.accuracyMeters.toInt()}m",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = {
                                    editingId = preset.id
                                    nameInput = preset.name
                                    latInput = String.format(Locale.US, "%.6f", preset.latitude)
                                    lngInput = String.format(Locale.US, "%.6f", preset.longitude)
                                    accInput = preset.accuracyMeters.toInt().toString()
                                    selectedCountryCode = preset.normalizedCountryCode
                                    formError = null
                                },
                                modifier = Modifier.testTag("mock_location_edit_${preset.id}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = stringResource(R.string.bookmark_action_edit),
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                            IconButton(
                                onClick = { deletingPreset = preset },
                                modifier = Modifier.testTag("mock_location_delete_${preset.id}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.bookmark_delete),
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    deletingPreset?.let { preset ->
        AlertDialog(
            onDismissRequest = { deletingPreset = null },
            shape = RoundedCornerShape(24.dp),
            title = { Text(stringResource(R.string.location_delete_title)) },
            text = { Text(stringResource(R.string.location_delete_body, preset.name)) },
            dismissButton = {
                TextButton(onClick = { deletingPreset = null }) {
                    Text(stringResource(R.string.clear_dialog_cancel))
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        onDeletePreset(preset)
                        if (editingId == preset.id) clearForm()
                        deletingPreset = null
                    },
                    modifier = Modifier.testTag("mock_location_confirm_delete_button"),
                ) {
                    Text(stringResource(R.string.bookmark_delete))
                }
            },
        )
    }

    if (showMapPicker) {
        val seedLat = latInput.trim().replace(',', '.').toDoubleOrNull()
            ?: activePreset?.latitude
            ?: 28.6139
        val seedLng = lngInput.trim().replace(',', '.').toDoubleOrNull()
            ?: activePreset?.longitude
            ?: 77.2090
        OsmMapPickerDialog(
            initialLatitude = seedLat,
            initialLongitude = seedLng,
            initialLabel = nameInput.trim().takeIf { it.isNotEmpty() },
            onConfirm = { lat, lng, suggestedName ->
                latInput = String.format(Locale.US, "%.6f", lat)
                lngInput = String.format(Locale.US, "%.6f", lng)
                if (nameInput.isBlank()) {
                    nameInput = suggestedName?.takeIf { it.isNotBlank() }
                        ?: context.getString(R.string.location_default_map_name)
                }
                formError = null
                captureStatus = context.getString(R.string.location_picked_from_map)
                showMapPicker = false
            },
            onDismiss = { showMapPicker = false },
        )
    }
}
