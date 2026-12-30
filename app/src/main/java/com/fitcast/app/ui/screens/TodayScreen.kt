package com.fitcast.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.fitcast.app.data.AppSettings
import com.fitcast.app.data.DailyLook
import com.fitcast.app.data.UserFaceProfile
import com.fitcast.app.data.WardrobeItem
import com.fitcast.app.data.WeatherSnapshot
import com.fitcast.app.localai.ModelDownloadState
import com.fitcast.app.localai.OpenModelId
import com.fitcast.app.ui.theme.CreamBg
import com.fitcast.app.ui.theme.HairlineBorder
import com.fitcast.app.ui.theme.Ink
import com.fitcast.app.ui.theme.InkMuted
import com.fitcast.app.ui.theme.SoftStone
import com.fitcast.app.ui.theme.SurfaceWhite
import com.fitcast.app.ui.theme.Terracotta
import com.fitcast.app.ui.theme.TerracottaSoft
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
    settings: AppSettings,
    weather: WeatherSnapshot?,
    look: DailyLook?,
    wardrobe: List<WardrobeItem>,
    faceProfile: UserFaceProfile?,
    modelState: ModelDownloadState,
    isGenerating: Boolean,
    onGenerateNewLook: () -> Unit,
    onSwapPiece: (String, WardrobeItem) -> Unit,
    onPinWidget: () -> Unit,
    onOpenScan: () -> Unit,
    onOpenSettings: () -> Unit
) {
    var swapTarget by remember { mutableStateOf<WardrobeItem?>(null) }

    val lookItems = remember(look, wardrobe) {
        if (look == null) emptyList()
        else {
            val map = wardrobe.associateBy { it.id }
            look.itemIds.mapNotNull { map[it] }
        }
    }

    val arcFaceInstalled = modelState.installed[OpenModelId.ARCFACE_MBF] == true
    val dateSubtitle = remember { LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, MMM d")) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(CreamBg),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = dateSubtitle.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = Terracotta
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Today’s Look",
                        style = MaterialTheme.typography.displaySmall,
                        color = Ink
                    )
                }
                if (weather != null) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = SurfaceWhite,
                        border = BorderStroke(1.dp, HairlineBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Outlined.LocationOn, null, tint = Terracotta, modifier = Modifier.size(14.dp))
                            Text(
                                text = weather.cityName,
                                style = MaterialTheme.typography.labelMedium,
                                color = Ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        if (weather != null) {
            item { WeatherMetricsStrip(weather = weather, settings = settings) }
        }

        item {
            HeroLookPortraitCard(
                look = look,
                weather = weather,
                settings = settings,
                isGenerating = isGenerating,
                onGenerateClick = onGenerateNewLook
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onGenerateNewLook,
                    enabled = !isGenerating,
                    modifier = Modifier
                        .weight(1.25f)
                        .height(50.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Color.White)
                ) {
                    if (isGenerating) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Styling…", fontWeight = FontWeight.SemiBold)
                    } else {
                        Icon(
                            imageVector = if (settings.hasLocalSdServer) Icons.Outlined.AutoAwesome else Icons.Outlined.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (settings.hasLocalSdServer) "Generate Local AI" else "New Outfit",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                OutlinedButton(
                    onClick = onPinWidget,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, HairlineBorder),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceWhite, contentColor = Ink)
                ) {
                    Icon(Icons.Outlined.Widgets, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Pin Widget", fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }

        if (!arcFaceInstalled || faceProfile == null) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = TerracottaSoft,
                    border = BorderStroke(1.dp, Terracotta.copy(alpha = 0.22f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (!arcFaceInstalled) onOpenSettings() else onOpenScan()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Terracotta.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.AutoAwesome, null, tint = Terracotta, modifier = Modifier.size(19.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (!arcFaceInstalled) "Download local open-weight AI models" else "Enroll your reference selfies",
                                style = MaterialTheme.typography.titleMedium,
                                color = Ink
                            )
                            Text(
                                text = if (!arcFaceInstalled) {
                                    "No API keys needed — run ArcFace & CLIP ViT-B/32 directly on your phone."
                                } else {
                                    "Add 1–5 selfies so FitCast recognizes your face & outfits in your gallery."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted
                            )
                        }
                    }
                }
            }
        }

        if (look != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = SurfaceWhite,
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("WHY THIS OUTFIT", style = MaterialTheme.typography.labelMedium, color = Terracotta)
                            Surface(shape = RoundedCornerShape(50), color = SoftStone) {
                                Text(
                                    text = "${look.matchScore}% Weather Match",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Ink,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Text(look.reasoning, style = MaterialTheme.typography.bodyMedium, color = InkMuted)
                    }
                }
            }
        }

        if (lookItems.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Pieces in This Look", style = MaterialTheme.typography.titleLarge, color = Ink)
                    Text("Tap to swap", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                }
            }

            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(end = 4.dp)
                ) {
                    items(lookItems, key = { it.id }) { item ->
                        LookPieceCard(item = item, onClick = { swapTarget = item })
                    }
                }
            }
        }
    }

    val target = swapTarget
    if (target != null) {
        val alternatives = wardrobe.filter { it.category == target.category && it.id != target.id }
        ModalBottomSheet(
            onDismissRequest = { swapTarget = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = SurfaceWhite
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Swap ${target.category.label}", style = MaterialTheme.typography.headlineMedium, color = Ink)
                Text("Replacing: ${target.name}", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                if (alternatives.isEmpty()) {
                    Text(
                        "Scan your gallery or add more ${target.category.plural.lowercase()} to see alternatives.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkMuted,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                } else {
                    alternatives.forEach { alt ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = CreamBg,
                            border = BorderStroke(1.dp, HairlineBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSwapPiece(target.id, alt)
                                    swapTarget = null
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AsyncImage(
                                    model = File(alt.imagePath).takeIf { it.exists() } ?: alt.imagePath,
                                    contentDescription = alt.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(alt.name, style = MaterialTheme.typography.titleMedium, color = Ink)
                                    Text(
                                        "${alt.colorName} • Warmth ${alt.warmthLevel}/5" + if (alt.rainSafe) " • Rain-safe" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = InkMuted
                                    )
                                }
                                Icon(Icons.Outlined.SwapHoriz, "Select", tint = Terracotta)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeatherMetricsStrip(weather: WeatherSnapshot, settings: AppSettings) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = SurfaceWhite,
        border = BorderStroke(1.dp, HairlineBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(TerracottaSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (weather.isRainy) Icons.Rounded.WaterDrop else Icons.Rounded.WbSunny,
                        contentDescription = null,
                        tint = Terracotta,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column {
                    Text(
                        "${weather.formatTemp(settings.tempUnit)}  ${weather.conditionLabel}",
                        style = MaterialTheme.typography.titleMedium,
                        color = Ink
                    )
                    Text(
                        "H ${weather.formatTemp(settings.tempUnit, weather.maxTempC)}  L ${weather.formatTemp(settings.tempUnit, weather.minTempC)}  •  Feels ${weather.formatTemp(settings.tempUnit, weather.feelsLikeC)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Rounded.WaterDrop, null, tint = InkMuted, modifier = Modifier.size(12.dp))
                    Text("${weather.precipProbability}%", style = MaterialTheme.typography.labelMedium, color = Ink)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Rounded.Air, null, tint = InkMuted, modifier = Modifier.size(12.dp))
                    Text("${Math.round(weather.windKph)} km/h", style = MaterialTheme.typography.labelMedium, color = InkMuted)
                }
            }
        }
    }
}

@Composable
private fun HeroLookPortraitCard(
    look: DailyLook?,
    weather: WeatherSnapshot?,
    settings: AppSettings,
    isGenerating: Boolean,
    onGenerateClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(3f / 4f)
            .clip(RoundedCornerShape(28.dp))
            .background(Ink)
            .border(1.dp, HairlineBorder, RoundedCornerShape(28.dp))
    ) {
        val imagePath = look?.renderedImagePath
        if (imagePath != null) {
            AsyncImage(
                model = File(imagePath).takeIf { it.exists() } ?: imagePath,
                contentDescription = look.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .align(Alignment.TopCenter)
                .background(Brush.verticalGradient(listOf(Color(0x990E0D0C), Color.Transparent)))
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(170.dp)
                .align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC0E0D0C), Color(0xEE0B0A09))))
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (weather != null) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color(0xB3181715),
                    border = BorderStroke(0.75.dp, Color(0x45FFFFFF))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(weather.formatTemp(settings.tempUnit), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(weather.conditionLabel, color = Color(0xDCF7F5F2), fontSize = 12.sp)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(0xB3181715))
                    .border(0.75.dp, Color(0x45FFFFFF), CircleShape)
                    .clickable(enabled = !isGenerating) { onGenerateClick() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.Refresh, "Refresh look", tint = Color.White, modifier = Modifier.size(19.dp))
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomStart)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val badgeLabel = when {
                isGenerating -> "STYLING YOUR LOOK…"
                look != null -> "${look.renderModeLabel.uppercase()} • ${look.matchScore}% MATCH"
                else -> "FITCAST • TODAY"
            }
            Text(badgeLabel, color = Color(0xFFE8B093), style = MaterialTheme.typography.labelMedium)
            Text(
                text = look?.title ?: "Styling your wardrobe…",
                color = Color.White,
                fontFamily = FontFamily.Serif,
                fontSize = 26.sp,
                lineHeight = 30.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (look != null) {
                Text(
                    look.summary,
                    color = Color(0xCCF7F5F2),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (isGenerating) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x66000000)),
                contentAlignment = Alignment.Center
            ) {
                Surface(shape = RoundedCornerShape(20.dp), color = Color(0xE6181715)) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Terracotta, strokeWidth = 2.5.dp)
                        Text(
                            text = if (settings.hasLocalSdServer) "Rendering via local SD server…" else "Composing your daily look…",
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LookPieceCard(item: WardrobeItem, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = SurfaceWhite,
        border = BorderStroke(1.dp, HairlineBorder),
        modifier = Modifier
            .width(142.dp)
            .clickable { onClick() }
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(13.dp))
                    .background(SoftStone)
            ) {
                AsyncImage(
                    model = File(item.imagePath).takeIf { it.exists() } ?: item.imagePath,
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color(0xCCFFFFFF)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.SwapHoriz, "Swap", tint = Ink, modifier = Modifier.size(14.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(item.category.label.uppercase(), style = MaterialTheme.typography.labelSmall, color = Terracotta)
            Text(item.name, style = MaterialTheme.typography.titleMedium, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
