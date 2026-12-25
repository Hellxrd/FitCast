package com.fitcast.app.ui.screens

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fitcast.app.data.AppSettings
import com.fitcast.app.data.CitySearchResult
import com.fitcast.app.data.StyleVibe
import com.fitcast.app.data.TemperatureUnit
import com.fitcast.app.localai.ModelDownloadState
import com.fitcast.app.localai.OpenModelId
import com.fitcast.app.ui.theme.CreamBg
import com.fitcast.app.ui.theme.HairlineBorder
import com.fitcast.app.ui.theme.Ink
import com.fitcast.app.ui.theme.InkMuted
import com.fitcast.app.ui.theme.SageOk
import com.fitcast.app.ui.theme.SageSoft
import com.fitcast.app.ui.theme.SoftStone
import com.fitcast.app.ui.theme.SurfaceWhite
import com.fitcast.app.ui.theme.Terracotta
import com.fitcast.app.ui.theme.TerracottaSoft

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    modelState: ModelDownloadState,
    cityResults: List<CitySearchResult>,
    isTestingServer: Boolean,
    serverTestResult: Pair<Boolean, String>?,
    onDownloadModel: (OpenModelId) -> Unit,
    onDownloadAllModels: () -> Unit,
    onImportModel: (OpenModelId, Uri) -> Unit,
    onDeleteModel: (OpenModelId) -> Unit,
    onSaveLocalSdConfig: (Boolean, String, Float) -> Unit,
    onTestLocalSdServer: (String) -> Unit,
    onSearchCity: (String) -> Unit,
    onSelectCity: (CitySearchResult) -> Unit,
    onSetUseGps: (Boolean) -> Unit,
    onSetTempUnit: (TemperatureUnit) -> Unit,
    onSetPreferredStyle: (StyleVibe) -> Unit,
    onSetRefreshTime: (Int, Int) -> Unit,
    onSetUseRealLookPhotos: (Boolean) -> Unit,
    onPinWidget: () -> Unit,
    onClearDemoItems: () -> Unit,
    onRestoreDemoItems: () -> Unit
) {
    var pendingImportId by remember { mutableStateOf<OpenModelId?>(null) }
    var sdEnabled by remember(settings.localSdEnabled) { mutableStateOf(settings.localSdEnabled) }
    var sdUrl by remember(settings.localSdServerUrl) { mutableStateOf(settings.localSdServerUrl) }
    var sdStrength by remember(settings.localSdDenoisingStrength) { mutableFloatStateOf(settings.localSdDenoisingStrength) }
    var cityQuery by remember { mutableStateOf("") }

    val modelFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val id = pendingImportId
        if (uri != null && id != null) onImportModel(id, uri)
        pendingImportId = null
    }

    val locPerm = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onSetUseGps(true)
    }

    val allInstalled = OpenModelId.entries.all { modelState.installed[it] == true }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(CreamBg),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column {
                Text("OPEN-WEIGHT • ON-DEVICE", style = MaterialTheme.typography.labelMedium, color = Terracotta)
                Spacer(Modifier.height(2.dp))
                Text("Models & Settings", style = MaterialTheme.typography.displaySmall, color = Ink)
            }
        }

        // Open-Weight On-Device Models Manager (No Google API Keys!)
        item {
            SectionCard(title = "LOCAL OPEN-WEIGHT AI MODELS", icon = Icons.Outlined.Memory) {
                Text(
                    "Zero API keys or cloud accounts. Download pinned open-weight ONNX models once (SHA-256 verified) or import local files from your device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted
                )

                if (modelState.activeDownload != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(
                            progress = { modelState.progress },
                            color = Terracotta,
                            trackColor = SoftStone,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50))
                        )
                        Text(modelState.statusMessage, style = MaterialTheme.typography.bodySmall, color = Ink)
                    }
                } else if (modelState.lastError != null) {
                    Surface(shape = RoundedCornerShape(12.dp), color = TerracottaSoft, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.ErrorOutline, null, tint = Terracotta, modifier = Modifier.size(18.dp))
                            Text(modelState.lastError, style = MaterialTheme.typography.bodySmall, color = Ink)
                        }
                    }
                } else if (modelState.statusMessage.isNotBlank()) {
                    Text(modelState.statusMessage, style = MaterialTheme.typography.bodySmall, color = SageOk)
                }

                OpenModelId.entries.forEach { modelId ->
                    val installed = modelState.installed[modelId] == true
                    val isBusy = modelState.activeDownload == modelId
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = CreamBg,
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(modelId.displayName, style = MaterialTheme.typography.titleMedium, color = Ink)
                                    Text(
                                        "${modelId.approxSizeMb} MB • ${if (installed) "Installed offline" else "Not installed"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (installed) SageOk else Terracotta
                                    )
                                }
                                if (installed) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Outlined.CheckCircle, null, tint = SageOk, modifier = Modifier.size(20.dp))
                                        IconButton(onClick = { onDeleteModel(modelId) }) {
                                            Icon(Icons.Outlined.DeleteOutline, "Remove", tint = InkMuted, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                } else {
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        IconButton(
                                            onClick = {
                                                pendingImportId = modelId
                                                modelFilePicker.launch(arrayOf("*/*"))
                                            },
                                            enabled = modelState.activeDownload == null
                                        ) {
                                            Icon(Icons.Outlined.FileOpen, "Import local file", tint = Ink, modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(
                                            onClick = { onDownloadModel(modelId) },
                                            enabled = modelState.activeDownload == null
                                        ) {
                                            if (isBusy) {
                                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                            } else {
                                                Icon(Icons.Outlined.Download, "Download", tint = Terracotta, modifier = Modifier.size(20.dp))
                                            }
                                        }
                                    }
                                }
                            }
                            Text(modelId.description, style = MaterialTheme.typography.bodySmall, color = InkMuted)
                            Text(modelId.licenseNote, style = MaterialTheme.typography.labelSmall, color = InkMuted)
                        }
                    }
                }

                if (!allInstalled) {
                    Button(
                        onClick = onDownloadAllModels,
                        enabled = modelState.activeDownload == null,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Color.White),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.Download, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Download All Open-Weight Models (~169 MB)", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Daily Look Portrait Mode & Optional Self-Hosted Open-Source SD Server
        item {
            SectionCard(title = "LOOK PORTRAIT GENERATION (NO CLOUD)", icon = null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Use real verified photos of me", style = MaterialTheme.typography.titleMedium, color = Ink)
                        Text("Show your actual pose-attributed photo wearing today’s matched outfit.", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                    }
                    Switch(checked = settings.useRealLookPhotos, onCheckedChange = onSetUseRealLookPhotos)
                }

                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Optional local SD WebUI / Forge", style = MaterialTheme.typography.titleMedium, color = Ink)
                        Text("Connect your own PC running open-source Stable Diffusion with --api on Wi-Fi.", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                    }
                    Switch(checked = sdEnabled, onCheckedChange = { sdEnabled = it })
                }

                if (sdEnabled) {
                    OutlinedTextField(
                        value = sdUrl,
                        onValueChange = { sdUrl = it },
                        label = { Text("Local Server URL") },
                        placeholder = { Text("http://192.168.1.50:7860") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Column {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Restyle Strength", style = MaterialTheme.typography.bodySmall, color = Ink)
                            Text("${String.format("%.2f", sdStrength)}", style = MaterialTheme.typography.bodySmall, color = Terracotta)
                        }
                        Slider(
                            value = sdStrength,
                            onValueChange = { sdStrength = it },
                            valueRange = 0.25f..0.65f,
                            colors = SliderDefaults.colors(thumbColor = Ink, activeTrackColor = Terracotta)
                        )
                    }
                    if (serverTestResult != null) {
                        val (ok, msg) = serverTestResult
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (ok) SageSoft else TerracottaSoft,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(msg, style = MaterialTheme.typography.bodySmall, color = Ink, modifier = Modifier.padding(10.dp))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { onTestLocalSdServer(sdUrl) },
                            enabled = !isTestingServer,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, HairlineBorder),
                            modifier = Modifier.weight(0.9f)
                        ) {
                            if (isTestingServer) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            else Text("Ping")
                        }
                        Button(
                            onClick = { onSaveLocalSdConfig(sdEnabled, sdUrl, sdStrength) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Color.White),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Save Server")
                        }
                    }
                }
            }
        }

        // Home Screen Widget card
        item {
            SectionCard(title = "HOME SCREEN WIDGET", icon = Icons.Outlined.Widgets) {
                Text(
                    "Pin the full-bleed FitCast portrait widget showing today’s look, live temperature, and one-tap refresh.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted
                )
                Button(
                    onClick = onPinWidget,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Terracotta, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Widgets, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Add Widget to Home Screen", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Weather & Location Card
        item {
            SectionCard(title = "WEATHER & LOCATION", icon = Icons.Outlined.LocationOn) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Use device location", style = MaterialTheme.typography.titleMedium, color = Ink)
                        Text("Current city: ${settings.cityName}", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                    }
                    Switch(
                        checked = settings.useGpsLocation,
                        onCheckedChange = { enable ->
                            if (enable) locPerm.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                            else onSetUseGps(false)
                        }
                    )
                }

                OutlinedTextField(
                    value = cityQuery,
                    onValueChange = {
                        cityQuery = it
                        onSearchCity(it)
                    },
                    label = { Text("Search city manually") },
                    placeholder = { Text("Cairo, London, Tokyo…") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                if (cityResults.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        cityResults.forEach { city ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = CreamBg,
                                border = BorderStroke(1.dp, HairlineBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onSelectCity(city)
                                        cityQuery = ""
                                    }
                            ) {
                                Text(
                                    text = city.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Ink,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Units:", style = MaterialTheme.typography.titleMedium, color = Ink)
                    TemperatureUnit.entries.forEach { u ->
                        SmallOptionChip(
                            label = if (u == TemperatureUnit.CELSIUS) "Celsius (°C)" else "Fahrenheit (°F)",
                            selected = settings.tempUnit == u,
                            onClick = { onSetTempUnit(u) }
                        )
                    }
                }
            }
        }

        // Style & Morning Refresh Schedule
        item {
            SectionCard(title = "STYLE & DAILY REFRESH", icon = null) {
                Text("Default Style Vibe", style = MaterialTheme.typography.titleMedium, color = Ink)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    StyleVibe.entries.forEach { vibe ->
                        SmallOptionChip(
                            label = vibe.label,
                            selected = settings.preferredStyle == vibe,
                            onClick = { onSetPreferredStyle(vibe) }
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("Daily Morning Auto-Refresh", style = MaterialTheme.typography.titleMedium, color = Ink)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(6, 7, 8, 9).forEach { hr ->
                        SmallOptionChip(
                            label = "$hr:00 AM",
                            selected = settings.refreshHour == hr,
                            onClick = { onSetRefreshTime(hr, 0) }
                        )
                    }
                }
            }
        }

        // Demo Data Controls
        item {
            SectionCard(title = "DEMO WARDROBE", icon = null) {
                Text(
                    "Sample garments let you preview FitCast and the widget before scanning your own gallery.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onClearDemoItems,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.weight(1f)
                    ) { Text("Clear Demo") }
                    OutlinedButton(
                        onClick = onRestoreDemoItems,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.weight(1f)
                    ) { Text("Restore Demo") }
                }
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = SurfaceWhite,
        border = BorderStroke(1.dp, HairlineBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                if (icon != null) Icon(icon, null, tint = Terracotta, modifier = Modifier.size(16.dp))
                Text(title, style = MaterialTheme.typography.labelMedium, color = Terracotta)
            }
            content()
        }
    }
}

@Composable
private fun SmallOptionChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
        shape = RoundedCornerShape(50),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = SoftStone,
            selectedContainerColor = Ink,
            labelColor = Ink,
            selectedLabelColor = Color.White
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = Color.Transparent,
            selectedBorderColor = Ink
        )
    )
}
