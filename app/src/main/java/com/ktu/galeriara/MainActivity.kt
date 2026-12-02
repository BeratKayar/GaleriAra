package com.ktu.galeriara

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ktu.galeriara.ui.MainViewModel
import com.ktu.galeriara.ui.screens.ModelAndStatsScreen
import com.ktu.galeriara.ui.screens.SearchScreen
import com.ktu.galeriara.ui.theme.GaleriAraTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GaleriAraTheme {
                GaleriAraRoot(
                    viewModel = viewModel,
                    onKeepScreenOnChanged = { keepOn ->
                        if (keepOn) {
                            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        } else {
                            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun GaleriAraRoot(
    viewModel: MainViewModel,
    onKeepScreenOnChanged: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    // İndeksleme veya model indirme sürerken ekranın kapanıp süreci dondurmasını önle
    val keepAlive = state.indexing.isRunning || state.modelDownload.isDownloading
    DisposableEffect(keepAlive) {
        onKeepScreenOnChanged(keepAlive)
        onDispose { onKeepScreenOnChanged(false) }
    }

    val galleryPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_IMAGES
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    fun hasReadAccess(): Boolean {
        val fullGranted = ContextCompat.checkSelfPermission(context, galleryPermission) ==
            PackageManager.PERMISSION_GRANTED
        val partialGranted = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            ) == PackageManager.PERMISSION_GRANTED
        return fullGranted || partialGranted
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val allowed = granted || hasReadAccess()
        viewModel.onPermissionChanged(allowed)
        if (allowed) {
            viewModel.indexDeviceGallery(forceReindex = false)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.onPermissionChanged(hasReadAccess())
    }

    fun triggerGalleryIndex(force: Boolean = false) {
        if (hasReadAccess()) {
            viewModel.indexDeviceGallery(forceReindex = force)
        } else {
            permissionLauncher.launch(galleryPermission)
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Rounded.PhotoLibrary, contentDescription = null) },
                    label = { Text("Galeri Arama") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                    label = { Text("Model & Ölçüm") }
                )
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            if (selectedTab == 0) {
                SearchScreen(
                    state = state,
                    onQueryChange = viewModel::onQueryChanged,
                    onClearQuery = viewModel::clearQuery,
                    onRequestIndexGallery = { triggerGalleryIndex(force = false) },
                    onStopIndexing = viewModel::stopIndexing,
                    onSelectAlbum = viewModel::onSelectAlbum,
                    onSelectLimit = viewModel::onSelectLimit,
                    onLoadDemoGallery = viewModel::loadAndIndexDemoGallery,
                    onSelectResult = viewModel::selectResult,
                    onDismissBanner = viewModel::dismissBanner
                )
            } else {
                ModelAndStatsScreen(
                    state = state,
                    onDownloadModel = viewModel::startNeuralModelDownload,
                    onCancelDownload = viewModel::cancelNeuralModelDownload,
                    onDeleteModel = viewModel::deleteNeuralModel,
                    onForceReindex = { triggerGalleryIndex(force = false) },
                    onScheduleWorkManager = viewModel::scheduleBackgroundIndexing,
                    onLoadDemoGallery = viewModel::loadAndIndexDemoGallery,
                    onClearDemoGallery = viewModel::clearDemoGallery
                )
            }
        }
    }
}
