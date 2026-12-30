package com.fitcast.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.fitcast.app.data.GarmentCategory
import com.fitcast.app.data.WardrobeItem
import com.fitcast.app.ui.theme.CreamBg
import com.fitcast.app.ui.theme.HairlineBorder
import com.fitcast.app.ui.theme.Ink
import com.fitcast.app.ui.theme.InkMuted
import com.fitcast.app.ui.theme.SoftStone
import com.fitcast.app.ui.theme.SurfaceWhite
import com.fitcast.app.ui.theme.Terracotta
import com.fitcast.app.ui.theme.TerracottaSoft
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WardrobeScreen(
    wardrobe: List<WardrobeItem>,
    onAddPhoto: (Uri) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onUpdateItem: (WardrobeItem) -> Unit,
    onDeleteItem: (String) -> Unit
) {
    var selectedCategory by remember { mutableStateOf<GarmentCategory?>(null) }
    var inspectedItem by remember { mutableStateOf<WardrobeItem?>(null) }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> uri?.let(onAddPhoto) }

    val filtered = remember(wardrobe, selectedCategory) {
        if (selectedCategory == null) wardrobe else wardrobe.filter { it.category == selectedCategory }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CreamBg)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 10.dp)
            ) {
                Text(
                    text = "${wardrobe.size} ITEMS CATALOGED",
                    style = MaterialTheme.typography.labelMedium,
                    color = Terracotta
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Wardrobe",
                    style = MaterialTheme.typography.displaySmall,
                    color = Ink
                )
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    CategoryChip(
                        label = "All",
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null }
                    )
                }
                items(GarmentCategory.entries) { cat ->
                    CategoryChip(
                        label = cat.plural,
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("No pieces here yet", style = MaterialTheme.typography.titleLarge, color = Ink)
                        Text(
                            "Tap + to add a garment photo or scan your gallery in the Scan tab.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkMuted
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 112.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filtered, key = { it.id }) { item ->
                        WardrobeCard(
                            item = item,
                            onClick = { inspectedItem = item },
                            onToggleFavorite = { onToggleFavorite(item.id) }
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            containerColor = Ink,
            contentColor = Color.White,
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 92.dp)
        ) {
            Icon(Icons.Outlined.Add, contentDescription = "Add garment photo")
        }
    }

    val editing = inspectedItem
    if (editing != null) {
        var name by remember(editing.id) { mutableStateOf(editing.name) }
        var category by remember(editing.id) { mutableStateOf(editing.category) }
        var warmth by remember(editing.id) { mutableFloatStateOf(editing.warmthLevel.toFloat()) }
        var rainSafe by remember(editing.id) { mutableStateOf(editing.rainSafe) }

        ModalBottomSheet(
            onDismissRequest = { inspectedItem = null },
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = File(editing.imagePath).takeIf { it.exists() } ?: editing.imagePath,
                        contentDescription = editing.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(84.dp)
                            .clip(RoundedCornerShape(16.dp))
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(editing.colorName, style = MaterialTheme.typography.labelMedium, color = Terracotta)
                        Text(editing.name, style = MaterialTheme.typography.titleLarge, color = Ink)
                        if (editing.description.isNotBlank()) {
                            Text(editing.description, style = MaterialTheme.typography.bodySmall, color = InkMuted, maxLines = 2)
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Item Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(GarmentCategory.entries) { cat ->
                        CategoryChip(
                            label = cat.label,
                            selected = category == cat,
                            onClick = { category = cat }
                        )
                    }
                }

                Column {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Warmth Rating", style = MaterialTheme.typography.titleMedium, color = Ink)
                        Text("${warmth.toInt()} / 5", style = MaterialTheme.typography.bodySmall, color = Terracotta)
                    }
                    Slider(
                        value = warmth,
                        onValueChange = { warmth = it },
                        valueRange = 1f..5f,
                        steps = 3,
                        colors = SliderDefaults.colors(thumbColor = Ink, activeTrackColor = Terracotta)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Rain-safe piece", style = MaterialTheme.typography.titleMedium, color = Ink)
                        Text("Prioritize when precipitation is likely", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                    }
                    Switch(checked = rainSafe, onCheckedChange = { rainSafe = it })
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            onDeleteItem(editing.id)
                            inspectedItem = null
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.weight(0.6f)
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Delete")
                    }
                    Button(
                        onClick = {
                            onUpdateItem(
                                editing.copy(
                                    name = name.trim().ifBlank { editing.name },
                                    category = category,
                                    warmthLevel = warmth.toInt(),
                                    rainSafe = rainSafe
                                )
                            )
                            inspectedItem = null
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Color.White),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Save Changes", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium) },
        shape = RoundedCornerShape(50),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = SurfaceWhite,
            selectedContainerColor = Ink,
            labelColor = Ink,
            selectedLabelColor = Color.White
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = HairlineBorder,
            selectedBorderColor = Ink
        )
    )
}

@Composable
private fun WardrobeCard(
    item: WardrobeItem,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = SurfaceWhite,
        border = BorderStroke(1.dp, HairlineBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.84f)
                    .clip(RoundedCornerShape(15.dp))
                    .background(SoftStone)
            ) {
                AsyncImage(
                    model = File(item.imagePath).takeIf { it.exists() } ?: item.imagePath,
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                if (item.isUserInPhoto) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color(0xCC181715),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(7.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Outlined.Face, null, tint = Color.White, modifier = Modifier.size(12.dp))
                            Text(
                                text = item.matchSource.badgeLabel,
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color(0xD9FFFFFF))
                ) {
                    Icon(
                        imageVector = if (item.isFavorite) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = "Favorite",
                        tint = if (item.isFavorite) Terracotta else InkMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.category.label.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = Terracotta
                )
                if (item.rainSafe) {
                    Icon(
                        imageVector = Icons.Rounded.WaterDrop,
                        contentDescription = "Rain safe",
                        tint = Color(0xFF4C728A),
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
            Text(
                text = item.name,
                style = MaterialTheme.typography.titleMedium,
                color = Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${item.colorName} • Warmth ${item.warmthLevel}/5",
                style = MaterialTheme.typography.bodySmall,
                color = InkMuted,
                maxLines = 1
            )
        }
    }
}
