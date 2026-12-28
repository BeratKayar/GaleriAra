package com.ktu.galeriara.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ktu.galeriara.ui.IndexLimitOption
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
import java.util.Locale

/**
 * Yerel HyperOS Ayarlar görünümünde Model, İndeks Kapsamı ve Performans ekranı.
 */
@Composable
fun ModelAndStatsScreen(
    state: MainUiState,
    onBack: () -> Unit,
    onDownloadModel: () -> Unit,
    onCancelDownload: () -> Unit,
    onDeleteModel: () -> Unit,
    onForceReindex: () -> Unit,
    onStopIndexing: () -> Unit,
    onSelectAlbum: (String?) -> Unit,
    onSelectLimit: (IndexLimitOption) -> Unit,
    onScheduleWorkManager: () -> Unit,
    onLoadDemoGallery: () -> Unit,
    onClearDemoGallery: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(GalleryBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Üst başlık çubuğu
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Geri",
                    tint = GalleryTextPrimary
                )
            }
            Text(
                text = "Ayarlar ve İndeks",
                color = GalleryTextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.Medium
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // 1. Nöral Arama Modeli (SigLIP 2)
            SettingsGroup(title = "NÖRAL ARAMA MODELİ") {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "SigLIP 2 Çok Dilli ONNX",
                                color = GalleryTextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = if (state.isNeuralModelReady) {
                                    String.format(Locale.US, "Kurulu • %.1f MB", state.modelDiskSizeMb)
                                } else {
                                    "İndirilmedi • Hızlı Türkçe indeks aktif"
                                },
                                color = if (state.isNeuralModelReady) GalleryStatusGreen else GalleryTextSecondary,
                                fontSize = 13.sp
                            )
                        }
                        if (state.isNeuralModelReady && !state.modelDownload.isDownloading) {
                            IconButton(onClick = onDeleteModel) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Modeli sil",
                                    tint = GalleryStatusRed
                                )
                            }
                        }
                    }

                    if (state.modelDownload.isDownloading) {
                        Text(
                            text = state.modelDownload.currentFileLabel,
                            color = GalleryTextPrimary,
                            fontSize = 13.sp
                        )
                        LinearProgressIndicator(
                            progress = { state.modelDownload.progressFraction },
                            color = GalleryAccentBlue,
                            trackColor = GalleryCardElevated,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape)
                        )
                        Text(
                            text = if (state.modelDownload.totalMb > 0f) {
                                String.format(
                                    Locale.US,
                                    "%.1f MB / %.1f MB (%%%d)",
                                    state.modelDownload.downloadedMb,
                                    state.modelDownload.totalMb,
                                    (state.modelDownload.progressFraction * 100).toInt()
                                )
                            } else {
                                String.format(Locale.US, "%.1f MB indirildi...", state.modelDownload.downloadedMb)
                            },
                            color = GalleryTextSecondary,
                            fontSize = 12.sp
                        )
                        DarkPillButton(
                            text = "İndirmeyi İptal Et",
                            onClick = onCancelDownload,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else if (!state.isNeuralModelReady) {
                        state.modelDownload.errorMessage?.let { err ->
                            Text(text = err, color = GalleryStatusRed, fontSize = 12.sp)
                        }
                        Button(
                            onClick = onDownloadModel,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GalleryTextPrimary,
                                contentColor = GalleryBlack
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                        ) {
                            Text("SigLIP 2 Modelini İndir", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // 2. İndeksleme Kapsamı & Kontrol
            SettingsGroup(title = "İNDEKSLEME KAPSAMI") {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Fotoğraf Limiti",
                        color = GalleryTextSecondary,
                        fontSize = 12.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IndexLimitOption.entries.forEach { opt ->
                            SelectablePill(
                                text = opt.label,
                                selected = state.selectedLimit == opt,
                                onClick = { onSelectLimit(opt) }
                            )
                        }
                    }

                    if (state.availableAlbums.isNotEmpty()) {
                        Text(
                            text = "Albüm Filtresi",
                            color = GalleryTextSecondary,
                            fontSize = 12.sp
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(vertical = 2.dp)
                        ) {
                            item {
                                SelectablePill(
                                    text = "Tüm Albümler",
                                    selected = state.selectedAlbum == null,
                                    onClick = { onSelectAlbum(null) }
                                )
                            }
                            items(state.availableAlbums) { album ->
                                SelectablePill(
                                    text = "${album.name} (${album.count})",
                                    selected = state.selectedAlbum == album.name,
                                    onClick = { onSelectAlbum(album.name) }
                                )
                            }
                        }
                    }

                    if (state.indexing.isRunning) {
                        val frac = if (state.indexing.total > 0) {
                            (state.indexing.processed.toFloat() / state.indexing.total.toFloat()).coerceIn(0f, 1f)
                        } else 0f
                        LinearProgressIndicator(
                            progress = { frac },
                            color = GalleryAccentBlue,
                            trackColor = GalleryCardElevated,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape)
                        )
                        Text(
                            text = "İşlenen: ${state.indexing.processed} / ${state.indexing.total} (${state.indexing.newlyIndexed} yeni)",
                            color = GalleryTextSecondary,
                            fontSize = 12.sp
                        )
                        DarkPillButton(
                            text = "İndekslemeyi Durdur",
                            textColor = GalleryStatusRed,
                            onClick = onStopIndexing,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Button(
                            onClick = onForceReindex,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GalleryTextPrimary,
                                contentColor = GalleryBlack
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                        ) {
                            val scope = state.selectedAlbum ?: "Tümü"
                            Text("İndeksle ($scope • ${state.selectedLimit.label})", fontWeight = FontWeight.SemiBold)
                        }
                    }

                    DarkPillButton(
                        text = "Arka Planda İndeksle (WorkManager)",
                        onClick = onScheduleWorkManager,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // 3. Performans ve İstatistikler
            SettingsGroup(title = "PERFORMANS VE İSTATİSTİKLER") {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    SettingsMetricRow("Arama Motoru", state.activeEngineMode.labelTr)
                    HorizontalDivider(color = GalleryHairline)
                    SettingsMetricRow("Toplam İndekslenmiş", "${formatCountTr(state.allPhotosCount)} fotoğraf")
                    HorizontalDivider(color = GalleryHairline)
                    SettingsMetricRow("Nöral Vektörlü (768-dim)", "${formatCountTr(state.neuralIndexedCount)} fotoğraf")
                    HorizontalDivider(color = GalleryHairline)
                    SettingsMetricRow(
                        "Veritabanı Boyutu",
                        String.format(Locale.US, "%.1f KB", state.databaseSizeKb)
                    )
                    HorizontalDivider(color = GalleryHairline)
                    SettingsMetricRow(
                        "Fotoğraf Başına Analiz",
                        if (state.indexing.avgMsPerPhoto > 0) {
                            String.format(Locale.US, "%.1f ms", state.indexing.avgMsPerPhoto)
                        } else "-"
                    )
                    val avgSearchMs = if (state.benchmarkLogs.isNotEmpty()) {
                        state.benchmarkLogs.map { it.latencyMs }.average()
                    } else 0.0
                    HorizontalDivider(color = GalleryHairline)
                    SettingsMetricRow(
                        "Ort. Sorgu Gecikmesi",
                        if (avgSearchMs > 0) String.format(Locale.US, "%.1f ms", avgSearchMs) else "-"
                    )
                }
            }

            if (state.benchmarkLogs.isNotEmpty()) {
                SettingsGroup(title = "SON ARAMA ÖLÇÜMLERİ") {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        state.benchmarkLogs.take(5).forEachIndexed { idx, log ->
                            if (idx > 0) HorizontalDivider(color = GalleryHairline)
                            SettingsMetricRow(
                                "\"${log.query}\" (${log.resultCount})",
                                String.format(Locale.US, "%.1f ms", log.latencyMs)
                            )
                        }
                    }
                }
            }

            // 4. Test Galerisi
            SettingsGroup(title = "TEST GALERİSİ") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DarkPillButton(
                        text = "Demo Yükle",
                        onClick = onLoadDemoGallery,
                        enabled = !state.indexing.isRunning,
                        modifier = Modifier.weight(1f)
                    )
                    DarkPillButton(
                        text = "Demo Temizle",
                        onClick = onClearDemoGallery,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            color = GalleryTextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.5.sp,
            modifier = Modifier.padding(start = 6.dp)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(GalleryCard)
        ) {
            content()
        }
    }
}

@Composable
private fun SettingsMetricRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = GalleryTextSecondary,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            color = GalleryTextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun SelectablePill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) GalleryTextPrimary else GalleryCardElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp)
    ) {
        Text(
            text = text,
            color = if (selected) GalleryBlack else Color(0xFFE5E5EA),
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@Composable
private fun DarkPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    textColor: Color = GalleryTextPrimary,
    enabled: Boolean = true
) {
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(GalleryCardElevated.copy(alpha = if (enabled) 1f else 0.45f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = textColor.copy(alpha = if (enabled) 1f else 0.5f),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
    }
}
