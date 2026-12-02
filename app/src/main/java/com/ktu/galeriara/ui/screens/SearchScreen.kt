package com.ktu.galeriara.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.ktu.galeriara.search.SearchResult
import com.ktu.galeriara.ui.IndexLimitOption
import com.ktu.galeriara.ui.MainUiState
import java.text.SimpleDateFormat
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

@Composable
fun SearchScreen(
    state: MainUiState,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onRequestIndexGallery: () -> Unit,
    onStopIndexing: () -> Unit,
    onSelectAlbum: (String?) -> Unit,
    onSelectLimit: (IndexLimitOption) -> Unit,
    onLoadDemoGallery: () -> Unit,
    onSelectResult: (SearchResult?) -> Unit,
    onDismissBanner: () -> Unit
) {
    var showIndexOptions by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(10.dp))

        // Üst başlık + İndeksleme ayarları & Başlat/Durdur
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "GaleriAra",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                val subtitle = if (state.neuralIndexedCount > 0) {
                    "${state.neuralIndexedCount} SigLIP 2 nöral • ${state.allPhotosCount} toplam kayıt"
                } else {
                    "${state.allPhotosCount} ön-indekslenmiş fotoğraf"
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = { showIndexOptions = !showIndexOptions }) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = "Albüm ve Adet Filtresi",
                        tint = if (showIndexOptions) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
                if (state.indexing.isRunning) {
                    IconButton(onClick = onStopIndexing) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = "İndekslemeyi Durdur",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                } else {
                    IconButton(onClick = onRequestIndexGallery) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "İndekslemeyi Başlat / Devam Et",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // Açılır-kapanır Albüm ve Fotoğraf Limiti Seçici
        AnimatedVisibility(visible = showIndexOptions) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                )
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "İndeksleme Kapsamı (Kaldığın yerden devam eder)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )

                    // Limit çipleri
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IndexLimitOption.entries.forEach { opt ->
                            FilterChip(
                                selected = state.selectedLimit == opt,
                                onClick = { onSelectLimit(opt) },
                                label = { Text(opt.label) }
                            )
                        }
                    }

                    // Albüm çipleri
                    if (state.availableAlbums.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                FilterChip(
                                    selected = state.selectedAlbum == null,
                                    onClick = { onSelectAlbum(null) },
                                    label = { Text("Tüm Albümler") }
                                )
                            }
                            items(state.availableAlbums) { album ->
                                FilterChip(
                                    selected = state.selectedAlbum == album.name,
                                    onClick = { onSelectAlbum(album.name) },
                                    label = { Text("${album.name} (${album.count})") }
                                )
                            }
                        }
                    }

                    Button(
                        onClick = {
                            showIndexOptions = false
                            onRequestIndexGallery()
                        },
                        enabled = !state.indexing.isRunning,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        val scopeText = state.selectedAlbum ?: "Tüm Albümler"
                        Text("İndeksle ($scopeText • ${state.selectedLimit.label})")
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Türkçe doğal dil istem arama kutusu
        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            placeholder = {
                Text(
                    text = "Türkçe istem yazın: örn. sahilde gün batımı, araba...",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(Icons.Rounded.Search, contentDescription = null)
            },
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    IconButton(onClick = onClearQuery) {
                        Icon(Icons.Rounded.Close, contentDescription = "Temizle")
                    }
                }
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
            )
        )

        Spacer(Modifier.height(8.dp))

        // Hızlı Türkçe örnek istem çipleri
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            items(SAMPLE_PROMPTS) { prompt ->
                AssistChip(
                    onClick = { onQueryChange(prompt) },
                    label = { Text(prompt, style = MaterialTheme.typography.labelMedium) }
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        // Canlı indeksleme ilerleme + Durdur butonu + tahmini süre
        AnimatedVisibility(visible = state.indexing.isRunning) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                )
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "İndeksleniyor: ${state.indexing.processed} / ${state.indexing.total}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            val remaining = (state.indexing.total - state.indexing.processed).coerceAtLeast(0)
                            val etaText = if (state.indexing.avgMsPerPhoto > 1.0 && remaining > 0) {
                                val etaSec = ((remaining * state.indexing.avgMsPerPhoto) / 1000.0).toInt()
                                val min = etaSec / 60
                                val sec = etaSec % 60
                                if (min > 0) " • Kalan ~$min dk $sec sn" else " • Kalan ~$sec sn"
                            } else ""
                            Text(
                                text = "${state.indexing.newlyIndexed} yeni, ${state.indexing.skippedCached} hazır$etaText",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(
                            onClick = onStopIndexing,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Durdur", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    val frac = if (state.indexing.total > 0) {
                        state.indexing.processed.toFloat() / state.indexing.total.toFloat()
                    } else 0f
                    LinearProgressIndicator(
                        progress = { frac.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                    )
                    if (state.indexing.currentFileName.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = state.indexing.currentFileName,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Bilgilendirme mesajı
        AnimatedVisibility(visible = state.statusBanner != null) {
            state.statusBanner?.let { msg ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = msg,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        IconButton(onClick = onDismissBanner, modifier = Modifier.size(24.dp)) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Kapat",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        // Arama metrik şeridi
        if (state.allPhotosCount > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (state.neuralIndexedCount > 0) Icons.Rounded.AutoAwesome else Icons.Rounded.Memory,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (state.query.isBlank()) {
                            "İndekslenmiş fotoğraflar (${state.allPhotosCount})"
                        } else {
                            "${state.results.size} eşleşme • ${if (state.neuralIndexedCount > 0) "SigLIP 2" else "Hızlı İndeks"}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium
                    )
                }

                if (state.query.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Speed,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = String.format(Locale.US, "%.1f ms", state.lastLatencyMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Ana içerik: Boş durum veya Fotoğraf Izgarası
        when {
            state.allPhotosCount == 0 && !state.indexing.isRunning -> {
                EmptyIndexPlaceholder(
                    onRequestIndexGallery = onRequestIndexGallery,
                    onLoadDemoGallery = onLoadDemoGallery
                )
            }
            state.results.isEmpty() && state.query.isNotBlank() -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "\"${state.query}\" için eşleşme bulunamadı",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Farklı bir Türkçe ifade deneyin veya üstten ayar (🎛) ikonuyla daha fazla fotoğraf indeksleyin.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            else -> {
                val gridState = rememberLazyGridState()
                val topResultKey = state.results.firstOrNull()?.photo?.id
                LaunchedEffect(state.query, topResultKey, state.results.size) {
                    gridState.scrollToItem(0, 0)
                }
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    items(state.results, key = { it.photo.id }) { item ->
                        PhotoGridCard(
                            result = item,
                            showScore = state.query.isNotBlank(),
                            onClick = { onSelectResult(item) }
                        )
                    }
                }
            }
        }
    }

    state.selectedResult?.let { selected ->
        PhotoDetailDialog(
            result = selected,
            showScore = state.query.isNotBlank(),
            onDismiss = { onSelectResult(null) }
        )
    }
}

@Composable
private fun EmptyIndexPlaceholder(
    onRequestIndexGallery: () -> Unit,
    onLoadDemoGallery: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
            )
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Rounded.Collections,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(52.dp)
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Ön-İndeks Henüz Oluşturulmadı",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Fotoğraflar bir kez analiz edilerek Türkçe arama indeksine kaydedilir. Sonrasında arama sırasında anlık sorgu yapılır.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(18.dp))
                Button(
                    onClick = onRequestIndexGallery,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Cihaz Galerisini İndeksle")
                }
                Spacer(Modifier.height(8.dp))
                FilledTonalButton(
                    onClick = onLoadDemoGallery,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Demo Galeri Yükle (12 Örnek Sahne)")
                }
            }
        }
    }
}

@Composable
private fun PhotoGridCard(
    result: SearchResult,
    showScore: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
    ) {
        AsyncImage(
            model = result.photo.contentUri,
            contentDescription = result.photo.displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                    )
                )
                .padding(horizontal = 6.dp, vertical = 5.dp)
        ) {
            val subtitle = if (showScore && result.matchedReasons.isNotEmpty()) {
                result.matchedReasons.joinToString(" • ")
            } else {
                result.photo.bucketName
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (showScore) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp),
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.72f)
            ) {
                Text(
                    text = "%${result.scorePercent}",
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF5EEAD4),
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun PhotoDetailDialog(
    result: SearchResult,
    showScore: Boolean,
    onDismiss: () -> Unit
) {
    val photo = result.photo
    val dateFmt = SimpleDateFormat("dd MMMM yyyy, HH:mm", Locale.forLanguageTag("tr-TR"))

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(22.dp)),
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = photo.displayName,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Kapat")
                    }
                }

                AsyncImage(
                    model = photo.contentUri,
                    contentDescription = photo.displayName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black.copy(alpha = 0.15f))
                )

                Spacer(Modifier.height(12.dp))

                if (showScore) {
                    Text(
                        text = "Eşleşme Skoru: %${result.scorePercent} (${result.matchedReasons.joinToString(", ").ifEmpty { "anlamsal benzerlik" }})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                }

                DetailRow("Albüm / Klasör", photo.bucketName)
                DetailRow("Tarih", if (photo.dateTakenMillis > 0) dateFmt.format(Date(photo.dateTakenMillis)) else "-")
                DetailRow("Çözünürlük", "${photo.width} × ${photo.height} px")
                DetailRow("Baskın Türkçe Renkler", photo.dominantColorsTr.ifBlank { "-" })
                DetailRow("Ön-İndeks Etiketleri", photo.sceneTagsTr.ifBlank { "-" })
                DetailRow("Zaman & Mevsim İndeksi", photo.timeAndSeasonTr.ifBlank { "-" })
                DetailRow(
                    "Vektör Gömme Durumu",
                    if (photo.indexedWithNeural) {
                        "768-dim SigLIP 2 ONNX + 32-dim Görsel İmza"
                    } else {
                        "32-dim Görsel İmza + Türkçe İndeks"
                    }
                )

                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Kapat")
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column(modifier = Modifier.padding(vertical = 3.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}
