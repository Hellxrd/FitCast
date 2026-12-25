package com.fitcast.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fitcast.app.ui.FitCastViewModel
import com.fitcast.app.ui.screens.ScanScreen
import com.fitcast.app.ui.screens.SettingsScreen
import com.fitcast.app.ui.screens.TodayScreen
import com.fitcast.app.ui.screens.WardrobeScreen
import com.fitcast.app.ui.theme.CreamBg
import com.fitcast.app.ui.theme.FitCastTheme
import com.fitcast.app.ui.theme.HairlineBorder
import com.fitcast.app.ui.theme.Ink
import com.fitcast.app.ui.theme.InkMuted
import com.fitcast.app.ui.theme.SurfaceWhite

enum class FitCastTab(val label: String, val icon: ImageVector) {
    TODAY("Today", Icons.Outlined.AutoAwesome),
    WARDROBE("Wardrobe", Icons.Outlined.Checkroom),
    SCAN("Scan", Icons.Outlined.Face),
    SETTINGS("Models", Icons.Outlined.Tune)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FitCastTheme {
                FitCastRoot()
            }
        }
    }
}

@Composable
private fun FitCastRoot(vm: FitCastViewModel = viewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val weather by vm.weather.collectAsStateWithLifecycle()
    val dailyLook by vm.dailyLook.collectAsStateWithLifecycle()
    val wardrobe by vm.wardrobe.collectAsStateWithLifecycle()
    val faceProfile by vm.faceProfile.collectAsStateWithLifecycle()
    val modelState by vm.modelState.collectAsStateWithLifecycle()
    val isGenerating by vm.isGeneratingLook.collectAsStateWithLifecycle()
    val scanProgress by vm.scanProgress.collectAsStateWithLifecycle()
    val toast by vm.statusToast.collectAsStateWithLifecycle()
    val cityResults by vm.cityResults.collectAsStateWithLifecycle()
    val isTestingServer by vm.isTestingServer.collectAsStateWithLifecycle()
    val serverTestResult by vm.serverTestResult.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(FitCastTab.TODAY) }
    val snackbarHost = remember { SnackbarHostState() }

    LaunchedEffect(toast) {
        val msg = toast ?: return@LaunchedEffect
        snackbarHost.showSnackbar(msg)
        vm.consumeToast()
    }

    Scaffold(
        containerColor = CreamBg,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHost,
                modifier = Modifier.padding(bottom = 78.dp)
            )
        }
    ) { _ ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CreamBg)
                .windowInsetsPadding(WindowInsets.statusBars)
        ) {
            when (currentTab) {
                FitCastTab.TODAY -> TodayScreen(
                    settings = settings,
                    weather = weather,
                    look = dailyLook,
                    wardrobe = wardrobe,
                    faceProfile = faceProfile,
                    modelState = modelState,
                    isGenerating = isGenerating,
                    onGenerateNewLook = { vm.generateDailyLook(tryLocalSd = settings.hasLocalSdServer) },
                    onSwapPiece = vm::regenerateWithItemSwapped,
                    onPinWidget = vm::pinHomeWidget,
                    onOpenScan = { currentTab = FitCastTab.SCAN },
                    onOpenSettings = { currentTab = FitCastTab.SETTINGS }
                )
                FitCastTab.WARDROBE -> WardrobeScreen(
                    wardrobe = wardrobe,
                    onAddPhoto = vm::addManualPhoto,
                    onToggleFavorite = vm::toggleFavorite,
                    onUpdateItem = vm::updateWardrobeItem,
                    onDeleteItem = vm::deleteWardrobeItem
                )
                FitCastTab.SCAN -> ScanScreen(
                    settings = settings,
                    faceProfile = faceProfile,
                    modelState = modelState,
                    scanProgress = scanProgress,
                    wardrobe = wardrobe,
                    onAddSelfie = vm::addReferenceSelfie,
                    onClearSelfie = vm::clearFaceProfile,
                    onSetStrictness = vm::setFaceStrictness,
                    onSetRequireAttribution = vm::setRequirePersonAttribution,
                    onStartGalleryScan = vm::startGalleryScan,
                    onOpenModels = { currentTab = FitCastTab.SETTINGS }
                )
                FitCastTab.SETTINGS -> SettingsScreen(
                    settings = settings,
                    modelState = modelState,
                    cityResults = cityResults,
                    isTestingServer = isTestingServer,
                    serverTestResult = serverTestResult,
                    onDownloadModel = vm::downloadModel,
                    onDownloadAllModels = vm::downloadAllModels,
                    onImportModel = vm::importLocalModel,
                    onDeleteModel = vm::deleteModel,
                    onSaveLocalSdConfig = vm::saveLocalSdConfig,
                    onTestLocalSdServer = vm::testLocalSdServer,
                    onSearchCity = vm::searchCities,
                    onSelectCity = vm::selectCity,
                    onSetUseGps = vm::setUseGps,
                    onSetTempUnit = vm::setTempUnit,
                    onSetPreferredStyle = vm::setPreferredStyle,
                    onSetRefreshTime = vm::setRefreshTime,
                    onSetUseRealLookPhotos = vm::setUseRealLookPhotos,
                    onPinWidget = vm::pinHomeWidget,
                    onClearDemoItems = vm::clearDemoItems,
                    onRestoreDemoItems = vm::restoreDemoItems
                )
            }

            Surface(
                shape = RoundedCornerShape(28.dp),
                color = SurfaceWhite.copy(alpha = 0.96f),
                shadowElevation = 10.dp,
                border = BorderStroke(1.dp, HairlineBorder),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 18.dp, vertical = 12.dp)
                    .fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    FitCastTab.entries.forEach { tab ->
                        val selected = tab == currentTab
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(20.dp))
                                .background(if (selected) Ink else Color.Transparent)
                                .clickable { currentTab = tab }
                                .padding(vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = if (selected) Color.White else InkMuted,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) Color.White else InkMuted,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}
