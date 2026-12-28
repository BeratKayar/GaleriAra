package com.ktu.galeriara.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.ktu.galeriara.data.db.PhotoHeader
import com.ktu.galeriara.search.SearchResult
import com.ktu.galeriara.ui.MainUiState
import com.ktu.galeriara.ui.theme.GalleryAccentBlue
import com.ktu.galeriara.ui.theme.GalleryBlack
import com.ktu.galeriara.ui.theme.GalleryCard
import com.ktu.galeriara.ui.theme.GalleryCardElevated
import com.ktu.galeriara.ui.theme.GalleryHairline
import com.ktu.galeriara.ui.theme.GalleryStatusGreen
import com.ktu.galeriara.ui.theme.GalleryStatusRed
import com.ktu.galeriara.ui.theme.GalleryTextPrimary
import com.ktu.galeriara.ui.theme.GalleryTextSecondary
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val SAMPLE_PROMPTS = listOf(
    "sahilde gün batımı",
    "araba",
    "kedi",
    "ekran görüntüsü",
    "masada kahve",
    "yeşil doğa",
    "gece şehir",
    "karlı dağ",
    "çiçek",
    "belge veya not"
)

private sealed interface TimelineGridItem {
    data class DateHeader(val label: String) : TimelineGridItem
    data class PhotoTile(val photo: PhotoHeader) : TimelineGridItem
}

/**
 * Yerel HyperOS Galeri "Fotoğraflar" sekmesi:
 * - Saf OLED siyah arka plan
 * - Üst sağda yalnızca Arama (🔍) ve Menü (⋮)
 * - Geniş "Fotoğraflar" başlığı + ortalanmış sade durum özeti
 * - Tarihe göre gruplanmış, kenardan kenara 4 sütunlu sıkı fotoğraf ızgarası
 */
@Composable
fun PhotosTabScreen(
    state: MainUiState,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onBackFromAlbum: () -> Unit,
    onRequestIndexGallery: () -> Unit,
    onStopIndexing: () -> Unit,
    onLoadDemoGallery: () -> Unit,
    onSelectPhoto: (PhotoHeader) -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    val timelineItems = remember(state.browsePhotos) {
        buildTimelineItems(state.browsePhotos)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(GalleryBlack)
            .statusBarsPadding()
    ) {
        // Minimalist üst çubuk
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (state.browsingAlbum != null) {
                IconButton(onClick = onBackFromAlbum) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Geri",
                        tint = GalleryTextPrimary
                    )
                }
                Text(
                    text = state.browsingAlbum,
                    color = GalleryTextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            } else {
                Spacer(Modifier.weight(1f))
            }

            IconButton(onClick = onOpenSearch) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "Ara",
                    tint = GalleryTextPrimary,
                    modifier = Modifier.size(24.dp)
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Menü",
                        tint = GalleryTextPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                GalleryOverflowMenu(
                    expanded = menuExpanded,
                    isIndexing = state.indexing.isRunning,
                    onDismiss = { menuExpanded = false },
                    onStartOrStopIndex = {
                        menuExpanded = false
                        if (state.indexing.isRunning) onStopIndexing() else onRequestIndexGallery()
                    },
                    onOpenSettings = {
                        menuExpanded = false
                        onOpenSettings()
                    }
                )
            }
        }

        if (state.allPhotosCount == 0 && !state.indexing.isRunning) {
            EmptyGalleryView(
                onRequestIndexGallery = onRequestIndexGallery,
                onLoadDemoGallery = onLoadDemoGallery
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                contentPadding = PaddingValues(bottom = 104.dp)
            ) {
                // Geniş "Fotoğraflar" başlığı ve ortalanmış özet (yalnızca ana akışta)
                if (state.browsingAlbum == null) {
                    item(span = { GridItemSpan(4) }) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, bottom = 18.dp)
                        ) {
                            Text(
                                text = "Fotoğraflar",
                                color = GalleryTextPrimary,
                                fontSize = 34.sp,
                                fontWeight = FontWeight.Light,
                                letterSpacing = (-0.5).sp,
                                modifier = Modifier.padding(horizontal = 20.dp)
                            )

                            Spacer(Modifier.height(26.dp))

                            // Ortalanmış sade özet satırları (referans ekran görüntüsüyle birebir)
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "${formatCountTr(state.allPhotosCount)} fotoğraf",
                                    color = Color(0xFFE5E5EA),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Normal
                                )
                                Spacer(Modifier.height(6.dp))

                                if (state.indexing.isRunning) {
                                    val frac = if (state.indexing.total > 0) {
                                        (state.indexing.processed.toFloat() / state.indexing.total.toFloat())
                                            .coerceIn(0f, 1f)
                                    } else 0f
                                    LinearProgressIndicator(
                                        progress = { frac },
                                        color = GalleryAccentBlue,
                                        trackColor = GalleryCardElevated,
                                        modifier = Modifier
                                            .width(160.dp)
                                            .height(2.5.dp)
                                            .clip(CircleShape)
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable(onClick = onStopIndexing)
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "İndeksleniyor ${state.indexing.processed}/${state.indexing.total} • Durdur",
                                            color = GalleryTextSecondary,
                                            fontSize = 12.sp
                                        )
                                    }
                                } else {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable(onClick = onOpenSettings)
                                            .padding(horizontal = 10.dp, vertical = 3.dp)
                                    ) {
                                        if (!state.isNeuralModelReady) {
                                            Icon(
                                                imageVector = Icons.Rounded.Error,
                                                contentDescription = null,
                                                tint = GalleryStatusRed,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = "Nöral model kurulu değil  Ayarlar",
                                                color = GalleryTextSecondary,
                                                fontSize = 13.sp
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(GalleryStatusGreen)
                                            )
                                            Spacer(Modifier.width(7.dp))
                                            val unindexed = (state.allPhotosCount - state.neuralIndexedCount).coerceAtLeast(0)
                                            val statusLabel = if (unindexed > 0) {
                                                "$unindexed fotoğraf nöral indekslenmedi  Yönet"
                                            } else {
                                                "Türkçe arama hazır  Yönet"
                                            }
                                            Text(
                                                text = statusLabel,
                                                color = GalleryTextSecondary,
                                                fontSize = 13.sp
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.ChevronRight,
                                            contentDescription = null,
                                            tint = GalleryTextSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    item(span = { GridItemSpan(4) }) {
                        Text(
                            text = "${formatCountTr(state.browsePhotos.size)} fotoğraf",
                            color = GalleryTextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }
                }

                // Tarihe göre gruplanmış fotoğraf kareleri
                items(
                    items = timelineItems,
                    key = { item ->
                        when (item) {
                            is TimelineGridItem.DateHeader -> "hdr_${item.label}"
                            is TimelineGridItem.PhotoTile -> "img_${item.photo.id}"
                        }
                    },
                    span = { item ->
                        when (item) {
                            is TimelineGridItem.DateHeader -> GridItemSpan(4)
                            is TimelineGridItem.PhotoTile -> GridItemSpan(1)
                        }
                    }
                ) { item ->
                    when (item) {
                        is TimelineGridItem.DateHeader -> {
                            Text(
                                text = item.label,
                                color = GalleryTextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 18.dp,
                                    bottom = 8.dp
                                )
                            )
                        }
                        is TimelineGridItem.PhotoTile -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .background(Color(0xFF141416))
                                    .clickable { onSelectPhoto(item.photo) }
                            ) {
                                AsyncImage(
                                    model = item.photo.contentUri,
                                    contentDescription = item.photo.displayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Sade, parlamasız, yerel galeri tarzı Türkçe arama ekranı.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NativeSearchScreen(
    state: MainUiState,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onSelectResult: (SearchResult) -> Unit,
    onRemoveSearchHistory: (String) -> Unit,
    onClearSearchHistory: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    val gridState = rememberLazyGridState()

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    LaunchedEffect(state.results) {
        if (state.results.isNotEmpty()) {
            gridState.scrollToItem(0)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(GalleryBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Üst arama çubuğu: geri oku + çerçevesiz koyu gri hap arama alanı
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Geri",
                    tint = GalleryTextPrimary
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(GalleryCard)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = GalleryTextSecondary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (state.query.isEmpty()) {
                        Text(
                            text = "Fotoğraflarda ara...",
                            color = GalleryTextSecondary,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = state.query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            color = GalleryTextPrimary,
                            fontSize = 15.sp
                        ),
                        cursorBrush = SolidColor(GalleryTextPrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                    )
                }
                if (state.query.isNotEmpty()) {
                    IconButton(
                        onClick = onClearQuery,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Temizle",
                            tint = GalleryTextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        if (state.query.isBlank()) {
            // Önerilen ve son aramalar
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text(
                    text = "Önerilen aramalar",
                    color = GalleryTextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SAMPLE_PROMPTS.forEach { prompt ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .background(GalleryCard)
                                .clickable { onQueryChange(prompt) }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = prompt,
                                color = Color(0xFFE5E5EA),
                                fontSize = 13.sp
                            )
                        }
                    }
                }

                if (state.benchmarkLogs.isNotEmpty()) {
                    Spacer(Modifier.height(24.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Son aramalar",
                            color = GalleryTextSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Tümünü temizle",
                            color = Color(0xFF6E6E73),
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onClearSearchHistory)
                                .padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    state.benchmarkLogs.take(6).forEach { log ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onQueryChange(log.query) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                tint = GalleryTextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = log.query,
                                color = GalleryTextPrimary,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${log.resultCount} sonuç",
                                color = Color(0xFF636366),
                                fontSize = 12.sp
                            )
                            Spacer(Modifier.width(4.dp))
                            IconButton(
                                onClick = { onRemoveSearchHistory(log.query) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Sil",
                                    tint = Color(0xFF58585D),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Sonuç özet satırı (yapay zekâ ikonu/parıltı yok, sade sayı + süre)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${state.results.size} fotoğraf",
                    color = GalleryTextSecondary,
                    fontSize = 13.sp
                )
                Text(
                    text = String.format(Locale.US, "%.0f ms", state.lastLatencyMs),
                    color = Color(0xFF636366),
                    fontSize = 12.sp
                )
            }

            if (state.results.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "\"${state.query}\" için sonuç bulunamadı",
                            color = GalleryTextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Farklı bir Türkçe ifade deneyebilirsiniz",
                            color = GalleryTextSecondary,
                            fontSize = 13.sp
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(state.results, key = { it.photo.id }) { result ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .background(Color(0xFF141416))
                                .clickable { onSelectResult(result) }
                        ) {
                            AsyncImage(
                                model = result.photo.contentUri,
                                contentDescription = result.photo.displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            // Yalnızca arama sonuçlarında sağ altta çok sade yüzde etiketi
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(5.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.Black.copy(alpha = 0.58f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "%${result.scorePercent}",
                                    color = Color(0xFFE5E5EA),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Tam ekran saf siyah yerel fotoğraf görüntüleyici.
 */
@Composable
fun PhotoFullScreenViewer(
    result: SearchResult,
    isFromSearch: Boolean,
    onDismiss: () -> Unit
) {
    var showInfo by remember { mutableStateOf(false) }
    val photo = result.photo
    val dateStr = remember(photo.dateTakenMillis) {
        if (photo.dateTakenMillis > 0L) {
            SimpleDateFormat("d MMMM yyyy, HH:mm", Locale.forLanguageTag("tr-TR"))
                .format(Date(photo.dateTakenMillis))
        } else "-"
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(GalleryBlack)
        ) {
            AsyncImage(
                model = photo.contentUri,
                contentDescription = photo.displayName,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { showInfo = !showInfo }
            )

            // Üst yarı saydam kontrol çubuğu
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Geri",
                        tint = GalleryTextPrimary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = dateStr,
                        color = GalleryTextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = photo.bucketName,
                        color = GalleryTextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { showInfo = !showInfo }) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = "Ayrıntılar",
                        tint = if (showInfo) GalleryAccentBlue else GalleryTextPrimary
                    )
                }
            }

            // Ayrıntı bilgi kartı (ⓘ butonuna veya fotoğrafa dokununca açılır)
            AnimatedVisibility(
                visible = showInfo,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                    color = GalleryCard
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = photo.displayName,
                            color = GalleryTextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        HorizontalDivider(color = GalleryHairline)
                        InfoLine("Albüm", photo.bucketName)
                        InfoLine("Tarih", dateStr)
                        if (photo.width > 0 && photo.height > 0) {
                            InfoLine("Çözünürlük", "${photo.width} × ${photo.height}")
                        }
                        if (isFromSearch) {
                            InfoLine("Eşleşme Puanı", "%${result.scorePercent}")
                        }
                        if (photo.dominantColorsTr.isNotBlank()) {
                            InfoLine("Baskın Renkler", photo.dominantColorsTr)
                        }
                        if (photo.sceneTagsTr.isNotBlank()) {
                            InfoLine("Sahne Etiketleri", photo.sceneTagsTr)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = GalleryTextSecondary,
            fontSize = 13.sp
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            color = GalleryTextPrimary,
            fontSize = 13.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun EmptyGalleryView(
    onRequestIndexGallery: () -> Unit,
    onLoadDemoGallery: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "Fotoğraflar",
                color = GalleryTextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.Light
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Cihazınızdaki fotoğrafları çevrimdışı olarak indeksleyip Türkçe ifadelerle arayabilirsiniz.",
                color = GalleryTextSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = onRequestIndexGallery,
                colors = ButtonDefaults.buttonColors(
                    containerColor = GalleryTextPrimary,
                    contentColor = GalleryBlack
                ),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
            ) {
                Text("Galeriyi İndeksle", fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onLoadDemoGallery,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
            ) {
                Text("12 Örnek Fotoğraf Yükle", color = GalleryTextPrimary)
            }
        }
    }
}

private fun buildTimelineItems(photos: List<PhotoHeader>): List<TimelineGridItem> {
    if (photos.isEmpty()) return emptyList()
    val trLocale = Locale.forLanguageTag("tr-TR")
    val nowCal = Calendar.getInstance()
    val todayYear = nowCal.get(Calendar.YEAR)
    val todayDay = nowCal.get(Calendar.DAY_OF_YEAR)

    val dayMonthFmt = SimpleDateFormat("d MMMM", trLocale)
    val monthYearFmt = SimpleDateFormat("d MMMM yyyy", trLocale)

    val cal = Calendar.getInstance()
    val result = ArrayList<TimelineGridItem>(photos.size + 32)
    var lastHeader: String? = null

    for (photo in photos) {
        val ts = photo.dateTakenMillis
        val label = if (ts <= 0L) {
            "Diğer"
        } else {
            cal.timeInMillis = ts
            val y = cal.get(Calendar.YEAR)
            val d = cal.get(Calendar.DAY_OF_YEAR)
            when {
                y == todayYear && d == todayDay -> "Bugün"
                y == todayYear && d == todayDay - 1 -> "Dün - ${dayMonthFmt.format(Date(ts))}"
                y == todayYear -> dayMonthFmt.format(Date(ts))
                else -> monthYearFmt.format(Date(ts))
            }
        }
        if (label != lastHeader) {
            result.add(TimelineGridItem.DateHeader(label))
            lastHeader = label
        }
        result.add(TimelineGridItem.PhotoTile(photo))
    }
    return result
}
