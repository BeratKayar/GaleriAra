package com.ktu.galeriara.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ktu.galeriara.ui.MainUiState
import java.util.Locale

@Composable
fun ModelAndStatsScreen(
    state: MainUiState,
    onDownloadModel: () -> Unit,
    onCancelDownload: () -> Unit,
    onDeleteModel: () -> Unit,
    onForceReindex: () -> Unit,
    onScheduleWorkManager: () -> Unit,
    onLoadDemoGallery: () -> Unit,
    onClearDemoGallery: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Model & Performans Ölçümü",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        // 1. SigLIP 2 ONNX Cihaz İçi Nöral Model Kartı
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            )
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (state.isNeuralModelReady) Icons.Rounded.CheckCircle else Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "SigLIP 2 Çok Dilli ONNX Motoru",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (state.isNeuralModelReady) {
                                String.format(Locale.US, "Kurulu ve Hazır (%.1f MB)", state.modelDiskSizeMb)
                            } else {
                                "İndirilmedi • Şu an Hızlı Türkçe Ön-İndeks aktif"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Google SigLIP 2 (siglip2-base-patch16-224 INT8 ONNX), Türkçe istemleri doğrudan 768 boyutlu ortak görsel-metin vektör uzayına eşler. Fotoğraflar yalnızca ön-indekslemede kodlanır; arama anında yalnızca kosinüs benzerliği hesaplanır.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(12.dp))

                if (state.modelDownload.isDownloading) {
                    Text(
                        text = state.modelDownload.currentFileLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { state.modelDownload.progressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                    )
                    Spacer(Modifier.height(4.dp))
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
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onCancelDownload, modifier = Modifier.fillMaxWidth()) {
                        Text("İndirmeyi İptal Et")
                    }
                } else if (!state.isNeuralModelReady) {
                    state.modelDownload.errorMessage?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    Button(
                        onClick = onDownloadModel,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("SigLIP 2 ONNX Modelini İndir")
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onForceReindex,
                            modifier = Modifier.weight(1f),
                            enabled = !state.indexing.isRunning
                        ) {
                            Text("Kaldığı Yerden İndeksle")
                        }
                        OutlinedButton(onClick = onDeleteModel) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Sil", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        // 2. Canlı Ön-İndeks ve Performans Ölçümleri Kartı
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            )
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Ön-İndeks ve Arama Metrikleri",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(Modifier.height(10.dp))
                MetricLine("Aktif Arama Motoru", state.activeEngineMode.labelTr)
                MetricLine("Toplam İndekslenmiş Fotoğraf", "${state.allPhotosCount} adet")
                MetricLine("768-dim Nöral Vektörlü Fotoğraf", "${state.neuralIndexedCount} adet")
                MetricLine(
                    "Yerel İndeks Veritabanı Boyutu",
                    String.format(Locale.US, "%.1f KB (Room SQLite)", state.databaseSizeKb)
                )
                MetricLine(
                    "Son İndeksleme Süresi",
                    if (state.indexing.lastDurationMs > 0) "${state.indexing.lastDurationMs} ms" else "Henüz çalışmadı"
                )
                MetricLine(
                    "Fotoğraf Başına Ort. Analiz",
                    if (state.indexing.avgMsPerPhoto > 0) {
                        String.format(Locale.US, "%.1f ms / fotoğraf", state.indexing.avgMsPerPhoto)
                    } else "-"
                )
                val avgSearchMs = if (state.benchmarkLogs.isNotEmpty()) {
                    state.benchmarkLogs.map { it.latencyMs }.average()
                } else 0.0
                MetricLine(
                    "Ortalama Sorgu Gecikmesi",
                    if (avgSearchMs > 0) String.format(Locale.US, "%.2f ms", avgSearchMs) else "-"
                )

                if (state.benchmarkLogs.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Son Türkçe Sorgu Ölçümleri",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    state.benchmarkLogs.take(5).forEach { log ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "\"${log.query}\" (${log.resultCount} sonuç)",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = String.format(Locale.US, "%.2f ms", log.latencyMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // 3. İndeksleme Araçları & Test Veri Seti
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            )
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "İndeks Yönetimi ve Test Galerisi",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                FilledTonalButton(
                    onClick = onScheduleWorkManager,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Arka Plan İndeksleme Başlat (WorkManager)")
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onLoadDemoGallery,
                        modifier = Modifier.weight(1f),
                        enabled = !state.indexing.isRunning
                    ) {
                        Text("Demo Yükle")
                    }
                    OutlinedButton(
                        onClick = onClearDemoGallery,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Demo Temizle")
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun MetricLine(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold
        )
    }
}
