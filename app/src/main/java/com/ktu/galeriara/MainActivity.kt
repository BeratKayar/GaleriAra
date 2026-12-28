package com.ktu.galeriara

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ktu.galeriara.search.SearchResult
import com.ktu.galeriara.ui.MainViewModel
import com.ktu.galeriara.ui.screens.AlbumsScreen
import com.ktu.galeriara.ui.screens.ModelAndStatsScreen
import com.ktu.galeriara.ui.screens.NativeSearchScreen
import com.ktu.galeriara.ui.screens.PhotoFullScreenViewer
import com.ktu.galeriara.ui.screens.PhotosTabScreen
import com.ktu.galeriara.ui.theme.GaleriAraTheme
import com.ktu.galeriara.ui.theme.GalleryBlack
import com.ktu.galeriara.ui.theme.GalleryCard
import com.ktu.galeriara.ui.theme.GalleryPill
import com.ktu.galeriara.ui.theme.GalleryTextPrimary
import com.ktu.galeriara.ui.theme.GalleryTextSecondary

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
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

    // 0 = Fotoğraflar, 1 = Albümler
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var isSearchOpen by rememberSaveable { mutableStateOf(false) }
    var isSettingsOpen by rememberSaveable { mutableStateOf(false) }

    // İndeksleme veya model indirme sürerken ekranın kapanmasını önle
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

    // Sistem geri tuşu yönetimi
    BackHandler(enabled = isSearchOpen || isSettingsOpen || state.browsingAlbum != null) {
        when {
            isSearchOpen -> {
                isSearchOpen = false
                viewModel.clearQuery()
            }
            isSettingsOpen -> isSettingsOpen = false
            state.browsingAlbum != null -> {
                viewModel.onOpenAlbum(null)
                selectedTab = 1
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(GalleryBlack)
    ) {
        when {
            isSearchOpen -> {
                NativeSearchScreen(
                    state = state,
                    onBack = {
                        isSearchOpen = false
                        viewModel.clearQuery()
                    },
                    onQueryChange = viewModel::onQueryChanged,
                    onClearQuery = viewModel::clearQuery,
                    onSelectResult = viewModel::selectResult,
                    onRemoveSearchHistory = viewModel::removeSearchHistoryItem,
                    onClearSearchHistory = viewModel::clearSearchHistory
                )
            }
            isSettingsOpen -> {
                ModelAndStatsScreen(
                    state = state,
                    onBack = { isSettingsOpen = false },
                    onDownloadModel = viewModel::startNeuralModelDownload,
                    onCancelDownload = viewModel::cancelNeuralModelDownload,
                    onDeleteModel = viewModel::deleteNeuralModel,
                    onForceReindex = { triggerGalleryIndex(force = false) },
                    onStopIndexing = viewModel::stopIndexing,
                    onSelectAlbum = viewModel::onSelectAlbum,
                    onSelectLimit = viewModel::onSelectLimit,
                    onScheduleWorkManager = viewModel::scheduleBackgroundIndexing,
                    onLoadDemoGallery = viewModel::loadAndIndexDemoGallery,
                    onClearDemoGallery = viewModel::clearDemoGallery
                )
            }
            selectedTab == 0 -> {
                PhotosTabScreen(
                    state = state,
                    onOpenSearch = { isSearchOpen = true },
                    onOpenSettings = { isSettingsOpen = true },
                    onBackFromAlbum = {
                        viewModel.onOpenAlbum(null)
                        selectedTab = 1
                    },
                    onRequestIndexGallery = { triggerGalleryIndex(force = false) },
                    onStopIndexing = viewModel::stopIndexing,
                    onLoadDemoGallery = viewModel::loadAndIndexDemoGallery,
                    onSelectPhoto = { header ->
                        viewModel.selectResult(SearchResult(header, 100, 1f, emptyList()))
                    }
                )
            }
            else -> {
                AlbumsScreen(
                    state = state,
                    onOpenSearch = { isSearchOpen = true },
                    onOpenSettings = { isSettingsOpen = true },
                    onOpenAlbum = { albumKey ->
                        viewModel.onOpenAlbum(albumKey)
                        selectedTab = 0
                    },
                    onRequestIndexGallery = { triggerGalleryIndex(force = false) },
                    onStopIndexing = viewModel::stopIndexing
                )
            }
        }

        // Yüzen koyu bildirim hapı (HyperOS "1 item deleted" toast tarzı)
        AnimatedVisibility(
            visible = state.statusBanner != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (!isSearchOpen && !isSettingsOpen && state.browsingAlbum == null) 80.dp else 18.dp)
                .padding(horizontal = 24.dp)
        ) {
            state.statusBanner?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = GalleryCard,
                    border = BorderStroke(0.5.dp, Color(0xFF3A3A3C)),
                    shadowElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = msg,
                            color = GalleryTextPrimary,
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(Modifier.width(6.dp))
                        IconButton(
                            onClick = viewModel::dismissBanner,
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Kapat",
                                tint = GalleryTextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }

        // Yüzen ortalanmış hap alt gezinme çubuğu (HyperOS Galeri ile birebir)
        val showBottomPill = !isSearchOpen && !isSettingsOpen && state.browsingAlbum == null
        AnimatedVisibility(
            visible = showBottomPill,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 14.dp)
        ) {
            FloatingGalleryBottomPill(
                selectedTab = selectedTab,
                onSelectTab = { tab ->
                    if (tab == 0) viewModel.onOpenAlbum(null)
                    selectedTab = tab
                }
            )
        }

        // Tam ekran fotoğraf görüntüleyici
        state.selectedResult?.let { selected ->
            PhotoFullScreenViewer(
                result = selected,
                isFromSearch = isSearchOpen && state.query.isNotBlank(),
                onDismiss = { viewModel.selectResult(null) }
            )
        }
    }
}

@Composable
private fun FloatingGalleryBottomPill(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = GalleryPill.copy(alpha = 0.94f),
        border = BorderStroke(0.5.dp, Color(0xFF3A3A3C)),
        shadowElevation = 10.dp
    ) {
        Row(
            modifier = Modifier
                .width(184.dp)
                .height(54.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            PillNavIcon(
                selected = selectedTab == 0,
                contentDescription = "Fotoğraflar",
                icon = Icons.Rounded.Image,
                onClick = { onSelectTab(0) },
                modifier = Modifier.weight(1f)
            )
            PillNavIcon(
                selected = selectedTab == 1,
                contentDescription = "Albümler",
                icon = Icons.Rounded.PhotoLibrary,
                onClick = { onSelectTab(1) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun PillNavIcon(
    selected: Boolean,
    contentDescription: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(54.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (selected) GalleryTextPrimary else Color(0xFF78787D),
            modifier = Modifier.size(25.dp)
        )
    }
}
