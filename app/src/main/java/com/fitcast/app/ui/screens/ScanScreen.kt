package com.fitcast.app.ui.screens

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.fitcast.app.data.AppSettings
import com.fitcast.app.data.FaceStrictness
import com.fitcast.app.data.ScanProgress
import com.fitcast.app.data.UserFaceProfile
import com.fitcast.app.data.WardrobeItem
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
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScanScreen(
    settings: AppSettings,
    faceProfile: UserFaceProfile?,
    modelState: ModelDownloadState,
    scanProgress: ScanProgress,
    wardrobe: List<WardrobeItem>,
    onAddSelfie: (Uri) -> Unit,
    onClearSelfie: () -> Unit,
    onSetStrictness: (FaceStrictness) -> Unit,
    onSetRequireAttribution: (Boolean) -> Unit,
    onStartGalleryScan: () -> Unit,
    onOpenModels: () -> Unit
) {
    val selfiePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> uri?.let(onAddSelfie) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.any { it }) onStartGalleryScan()
    }

    val arcFaceReady = modelState.installed[OpenModelId.ARCFACE_MBF] == true
    val clipReady = modelState.installed[OpenModelId.CLIP_VISION_Q8] == true &&
        modelState.installed[OpenModelId.CLIP_TEXT_Q8] == true &&
        modelState.installed[OpenModelId.CLIP_TOKENIZER] == true

    val verifiedItems = wardrobe.filter { it.isUserInPhoto }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(CreamBg),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column {
                Text("100% LOCAL • ZERO API KEYS", style = MaterialTheme.typography.labelMedium, color = Terracotta)
                Spacer(Modifier.height(2.dp))
                Text("Face & Outfit Scan", style = MaterialTheme.typography.displaySmall, color = Ink)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Matches your face with ArcFace 512-d, verifies your skeleton is wearing the outfit, crops only YOUR clothes, and tags them locally with CLIP.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkMuted
                )
            }
        }

        // Local Engine Readiness Status Pill Banner
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (arcFaceReady && clipReady) SageSoft else TerracottaSoft,
                border = BorderStroke(
                    1.dp,
                    if (arcFaceReady && clipReady) SageOk.copy(alpha = 0.25f) else Terracotta.copy(alpha = 0.25f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            Icons.Outlined.Memory,
                            null,
                            tint = if (arcFaceReady && clipReady) SageOk else Terracotta,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = when {
                                    arcFaceReady && clipReady -> "ArcFace + Pose + CLIP Ready"
                                    arcFaceReady -> "ArcFace Ready • Download CLIP"
                                    else -> "Fallback Mode • Install ArcFace"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = Ink
                            )
                            Text(
                                text = when {
                                    arcFaceReady && clipReady -> "Full open-weight pipeline running offline."
                                    else -> "Tap Models to download open-weight ONNX files."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted
                            )
                        }
                    }
                    if (!arcFaceReady || !clipReady) {
                        OutlinedButton(
                            onClick = onOpenModels,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text("Models", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        // Step 1: Multi-Reference Face Profile (1–5 selfies)
        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = SurfaceWhite,
                border = BorderStroke(1.dp, HairlineBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("STEP 1 • FACE ENROLLMENT (${faceProfile?.sampleCount ?: 0}/5)", style = MaterialTheme.typography.labelMedium, color = Terracotta)
                        if (faceProfile != null) {
                            Surface(shape = RoundedCornerShape(50), color = SageSoft) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Outlined.CheckCircle, null, tint = SageOk, modifier = Modifier.size(13.dp))
                                    Text(
                                        faceProfile.modelKind.label.substringBefore(" "),
                                        color = SageOk,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }

                    if (faceProfile != null && faceProfile.referencePhotoPaths.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(faceProfile.referencePhotoPaths) { p ->
                                AsyncImage(
                                    model = File(p),
                                    contentDescription = "Reference selfie",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(68.dp)
                                        .clip(CircleShape)
                                        .border(2.dp, SageOk, CircleShape)
                                )
                            }
                        }
                        Text(
                            "Adding 2–4 selfies from slightly different angles & lighting dramatically improves centroid accuracy. Verified on ${faceProfile.matchedPhotosCount} outfit photos.",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted
                        )
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                                    .background(SoftStone)
                                    .border(1.5.dp, HairlineBorder, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Outlined.Face, null, tint = InkMuted, modifier = Modifier.size(32.dp))
                            }
                            Text(
                                "Enroll 1–5 clear selfies. Everything stays strictly inside your device.",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                selfiePicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            enabled = (faceProfile?.sampleCount ?: 0) < 5,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Color.White),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Add, null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (faceProfile == null) "Enroll First Selfie" else "Add Another Angle",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (faceProfile != null) {
                            OutlinedButton(
                                onClick = onClearSelfie,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, HairlineBorder)
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // Step 2: Matching & Person-to-Outfit Verification Scan
        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = SurfaceWhite,
                border = BorderStroke(1.dp, HairlineBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("STEP 2 • VERIFY FACE WEARS OUTFIT", style = MaterialTheme.typography.labelMedium, color = Terracotta)

                    Text("Face Match Strictness", style = MaterialTheme.typography.titleMedium, color = Ink)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FaceStrictness.entries.forEach { level ->
                            val selected = settings.faceStrictness == level
                            FilterChip(
                                selected = selected,
                                onClick = { onSetStrictness(level) },
                                label = { Text(level.label, style = MaterialTheme.typography.labelMedium) },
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
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Strict person-outfit ownership", style = MaterialTheme.typography.titleMedium, color = Ink)
                            Text("Skips group/background shots where someone else is wearing the foreground outfit.", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                        }
                        Switch(
                            checked = settings.requirePersonAttribution,
                            onCheckedChange = onSetRequireAttribution
                        )
                    }

                    if (scanProgress.isScanning || scanProgress.statusMessage.isNotBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (scanProgress.isScanning) {
                                val progress = if (scanProgress.totalCount > 0) {
                                    scanProgress.scannedCount.toFloat() / scanProgress.totalCount.toFloat()
                                } else 0f
                                LinearProgressIndicator(
                                    progress = { progress },
                                    color = Terracotta,
                                    trackColor = SoftStone,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(50))
                                )
                            }
                            Text(scanProgress.statusMessage, style = MaterialTheme.typography.bodySmall, color = Ink)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatPill("Scanned", "${scanProgress.scannedCount}/${scanProgress.totalCount}")
                                StatPill("Face Hits", "${scanProgress.faceMatchCount}")
                                StatPill("Verified You", "${scanProgress.attributedCount}")
                                StatPill("Skipped BG", "${scanProgress.rejectedOtherPersonCount}")
                                StatPill("Garments", "${scanProgress.outfitCount}")
                            }
                        }
                    }

                    Button(
                        onClick = {
                            val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                                arrayOf(
                                    Manifest.permission.READ_MEDIA_IMAGES,
                                    Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
                                )
                            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
                            } else {
                                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
                            }
                            permissionLauncher.launch(perms)
                        },
                        enabled = !scanProgress.isScanning && faceProfile != null,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Terracotta, contentColor = Color.White),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Icon(Icons.Outlined.PhotoLibrary, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = when {
                                faceProfile == null -> "Enroll a Selfie First"
                                scanProgress.isScanning -> "Scanning Gallery Locally…"
                                else -> "Scan Gallery & Verify Outfits"
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Verified attributed garments preview
        item {
            Text(
                "Verified Worn by You (${verifiedItems.size})",
                style = MaterialTheme.typography.titleLarge,
                color = Ink
            )
        }

        if (verifiedItems.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = SoftStone,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Garment crops verified on your own body will appear here after your first scan.",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            }
        } else {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(verifiedItems.take(15), key = { it.id }) { item ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = SurfaceWhite,
                            border = BorderStroke(1.dp, HairlineBorder),
                            modifier = Modifier.width(140.dp)
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(0.85f)
                                        .clip(RoundedCornerShape(13.dp))
                                        .background(SoftStone)
                                ) {
                                    AsyncImage(
                                        model = File(item.imagePath).takeIf { it.exists() } ?: item.imagePath,
                                        contentDescription = item.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = Color(0xD9181715),
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(6.dp)
                                    ) {
                                        Text(
                                            text = "${item.matchSource.badgeLabel} • ${(item.ownerConfidence * 100).toInt()}%",
                                            color = Color.White,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(item.name, style = MaterialTheme.typography.titleMedium, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatPill(label: String, value: String) {
    Surface(shape = RoundedCornerShape(12.dp), color = SoftStone) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(value, style = MaterialTheme.typography.titleMedium, color = Ink)
            Text(label, style = MaterialTheme.typography.labelSmall, color = InkMuted)
        }
    }
}
