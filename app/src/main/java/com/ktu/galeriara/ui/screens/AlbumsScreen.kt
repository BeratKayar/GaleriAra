package com.ktu.galeriara.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.ktu.galeriara.ui.AlbumCardInfo
import com.ktu.galeriara.ui.MainUiState
import com.ktu.galeriara.ui.theme.GalleryBlack
import com.ktu.galeriara.ui.theme.GalleryCard
import com.ktu.galeriara.ui.theme.GalleryCardElevated
import com.ktu.galeriara.ui.theme.GalleryTextPrimary
import com.ktu.galeriara.ui.theme.GalleryTextSecondary

@Composable
fun AlbumsScreen(
    state: MainUiState,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAlbum: (String?) -> Unit,
    onRequestIndexGallery: () -> Unit,
    onStopIndexing: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    val pinnedItems = remember(state.indexedAlbums, state.allPhotosCount, state.browsePhotos) {
        val list = ArrayList<PinnedAlbumUi>()
        if (state.allPhotosCount > 0) {
            list.add(
                PinnedAlbumUi(
                    title = "Tüm fotoğraflar",
                    albumKey = null,
                    count = state.allPhotosCount,
                    coverUri = state.browsePhotos.firstOrNull()?.contentUri,
                    icon = Icons.Rounded.Collections
                )
            )
        }
        val preferred = listOf("camera", "kamera", "screenshots", "ekran", "whatsapp", "download")
        val picked = LinkedHashSet<String>()
        for (kw in preferred) {
            val match = state.indexedAlbums.firstOrNull {
                it.name !in picked && it.name.lowercase().contains(kw)
            }
            if (match != null && list.size < 4) {
                picked.add(match.name)
                list.add(
                    PinnedAlbumUi(
                        title = match.name,
                        albumKey = match.name,
                        count = match.count,
                        coverUri = match.coverUri,
                        icon = iconForAlbum(match.name)
                    )
                )
            }
        }
        for (album in state.indexedAlbums) {
            if (list.size >= 4) break
            if (album.name !in picked) {
                picked.add(album.name)
                list.add(
                    PinnedAlbumUi(
                        title = album.name,
                        albumKey = album.name,
                        count = album.count,
                        coverUri = album.coverUri,
                        icon = iconForAlbum(album.name)
                    )
                )
            }
        }
        list
    }

    val previewUris = remember(state.browsePhotos) {
        state.browsePhotos.take(3).map { it.contentUri }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(GalleryBlack)
            .statusBarsPadding()
    ) {
        // Minimalist HyperOS üst aksiyon çubuğu
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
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

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            // Üst özet kartı ("On this day" tarzı sade koyu kart)
            item {
                SmartSearchBannerCard(
                    allCount = state.allPhotosCount,
                    neuralCount = state.neuralIndexedCount,
                    isIndexing = state.indexing.isRunning,
                    processed = state.indexing.processed,
                    total = state.indexing.total,
                    previewUris = previewUris,
                    onClick = onOpenSearch
                )
            }

            // Sabitlenenler (2 sütunlu yatay kartlar)
            if (pinnedItems.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeaderRow(title = "Sabitlenenler", onClick = { onOpenAlbum(null) })
                        val rows = pinnedItems.chunked(2)
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            rows.forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    pair.forEach { item ->
                                        PinnedAlbumCard(
                                            item = item,
                                            modifier = Modifier.weight(1f),
                                            onClick = { onOpenAlbum(item.albumKey) }
                                        )
                                    }
                                    if (pair.size == 1) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Albümler (3 sütunlu kare kapak ızgarası)
            if (state.indexedAlbums.isNotEmpty()) {
                item {
                    SectionHeaderRow(title = "Albümler", onClick = null)
                }
                val albumRows = state.indexedAlbums.chunked(3)
                items(albumRows.size) { rowIndex ->
                    val rowAlbums = albumRows[rowIndex]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowAlbums.forEach { album ->
                            AlbumGridTile(
                                album = album,
                                modifier = Modifier.weight(1f),
                                onClick = { onOpenAlbum(album.name) }
                            )
                        }
                        repeat(3 - rowAlbums.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            } else {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "Henüz albüm yok",
                                color = GalleryTextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Sağ üst menüden galeriyi indeksleyin",
                                color = GalleryTextSecondary,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class PinnedAlbumUi(
    val title: String,
    val albumKey: String?,
    val count: Int,
    val coverUri: String?,
    val icon: ImageVector
)

private fun iconForAlbum(name: String): ImageVector {
    val lower = name.lowercase()
    return when {
        lower.contains("camera") || lower.contains("kamera") -> Icons.Rounded.CameraAlt
        lower.contains("screenshot") || lower.contains("ekran") -> Icons.Rounded.Screenshot
        else -> Icons.Rounded.Folder
    }
}

@Composable
private fun SmartSearchBannerCard(
    allCount: Int,
    neuralCount: Int,
    isIndexing: Boolean,
    processed: Int,
    total: Int,
    previewUris: List<String>,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(GalleryCard)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Akıllı Arama",
                color = GalleryTextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(4.dp))
            val desc = when {
                isIndexing -> "Fotoğraflar indeksleniyor ($processed / $total)..."
                allCount == 0 -> "Fotoğraflarınızı indeksleyip Türkçe arayabilirsiniz."
                neuralCount > 0 -> "${formatCountTr(neuralCount)} fotoğraf çevrimdışı Türkçe aramaya hazır."
                else -> "${formatCountTr(allCount)} fotoğraf hızlı Türkçe aramaya hazır."
            }
            Text(
                text = desc,
                color = GalleryTextSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (previewUris.isNotEmpty()) {
            Spacer(Modifier.width(12.dp))
            Row(
                modifier = Modifier
                    .width(96.dp)
                    .height(66.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(GalleryCardElevated),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                AsyncImage(
                    model = previewUris[0],
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .weight(1.25f)
                        .fillMaxHeight()
                )
                if (previewUris.size >= 2) {
                    Column(
                        modifier = Modifier
                            .weight(0.75f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        AsyncImage(
                            model = previewUris[1],
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                        if (previewUris.size >= 3) {
                            AsyncImage(
                                model = previewUris[2],
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeaderRow(title: String, onClick: (() -> Unit)?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = GalleryTextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold
        )
        if (onClick != null) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = GalleryTextSecondary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun PinnedAlbumCard(
    item: PinnedAlbumUi,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(GalleryCard)
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(GalleryCardElevated),
            contentAlignment = Alignment.Center
        ) {
            if (item.coverUri != null) {
                AsyncImage(
                    model = item.coverUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = GalleryTextSecondary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Spacer(Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                color = GalleryTextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = GalleryTextSecondary,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = item.count.toString(),
                    color = GalleryTextSecondary,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun AlbumGridTile(
    album: AlbumCardInfo,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(GalleryCard),
            contentAlignment = Alignment.Center
        ) {
            if (album.coverUri != null) {
                AsyncImage(
                    model = album.coverUri,
                    contentDescription = album.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = GalleryTextSecondary,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = album.name,
            color = GalleryTextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = album.count.toString(),
            color = GalleryTextSecondary,
            fontSize = 12.sp
        )
    }
}

@Composable
fun GalleryOverflowMenu(
    expanded: Boolean,
    isIndexing: Boolean,
    onDismiss: () -> Unit,
    onStartOrStopIndex: () -> Unit,
    onOpenSettings: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = GalleryCard
    ) {
        DropdownMenuItem(
            text = {
                Text(
                    text = if (isIndexing) "İndekslemeyi durdur" else "Galeriyi indeksle",
                    color = GalleryTextPrimary,
                    fontSize = 14.sp
                )
            },
            onClick = onStartOrStopIndex
        )
        DropdownMenuItem(
            text = {
                Text(
                    text = "Ayarlar ve model yönetimi",
                    color = GalleryTextPrimary,
                    fontSize = 14.sp
                )
            },
            onClick = onOpenSettings
        )
    }
}

internal fun formatCountTr(n: Int): String {
    return String.format(java.util.Locale.forLanguageTag("tr-TR"), "%,d", n)
}
