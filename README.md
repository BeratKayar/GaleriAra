# GaleriAra

**GaleriAra**, Android cihazlardaki yerel fotoğraf galerisinde **Türkçe doğal dil istemleriyle** (ör. *"sahilde gün batımı"*, *"karlı kış dağı"*, *"halı saha"*, *"masada sıcak kahve"*, *"Anıtkabir"*) tamamen çevrimdışı ve milisaniyeler içinde arama yapabilen, yerel OLED koyu galeri arayüzüne sahip bir Kotlin + Jetpack Compose uygulamasıdır.

## Öne Çıkan Özellikler

- **Tek Seferlik Artımlı Ön-İndeksleme:** Cihaz galerisi `MediaStore` ve `ExifInterface` üzerinden artımlı olarak taranır; yalnızca yeni veya değişen fotoğraflar 4'lü paralel ön-yükleme ve `batch=4` ONNX çıkarımıyla analiz edilerek yerel Room SQLite veritabanına indekslenir. İndeksleme istendiği anda duraklatılıp kaldığı yerden devam ettirilebilir; albüm veya fotoğraf limiti (`Son 300`, `Son 1.000`, `Tümü`) seçilebilir.
- **Sıfır Dinamik Tarama ile Anlık Arama:** Arama aşamasında hiçbir fotoğraf yeniden açılmaz, `Bitmap` çözülmez veya ML Kit gibi dinamik görüntü servisleri çağrılmaz. Sorgular doğrudan önceden oluşturulmuş yerel indeks ve RAM'deki `NeuralVectorCache` (200'lü sayfalı yükleme, `CursorWindow` taşma korumalı) üzerinde çalışır.
- **Çift Katmanlı Arama Motoru:**
  - **Hızlı Çevrimdışı Türkçe İndeks (Kurulumsuz Aktif):** 48×48 HSV 16 renk kanalı histogramı, üst/orta/alt mekânsal sahne analizi, aydınlatma/kontrast profili, EXIF tarih/mevsim/gün dilimi çıkarımı ve 32 boyutlu görsel imza.
  - **Cihaz İçi SigLIP 2 Çok Dilli ONNX Motoru (İsteğe Bağlı):** Uygulama içinden tek tıkla indirilebilen INT8 nicelemeli `siglip2-base-patch16-224` görsel ve metin kodlayıcıları, XNNPACK hızlandırması ve akış tabanlı (`JsonReader`) Gemma BPE tokenizer ile 768 boyutlu ortak vektör uzayında kosinüs benzerliği.
- **Türkçe Doğal Dil İşleme ve Görsel Şablon Köprüsü:** Türkçe `İ/I` duyarlı küçük harf dönüşümü, karakter katlama (*"gun batimi"* = *"gün batımı"*), çekim eki soyma (*"sahildeki"* → *"sahil"*, *"dağlarda"* → *"dağ"*), 36+ çok kelimeli kalıp ve 280+ kavram/Türk simge yapısı içeren çevrimdışı `TurkishToVisualEnglish` köprüsü.
- **Karşıtsal UI/OCR Bastırma ve Z-Skoru Kalibrasyonu:** Görsel aramalarda alakasız ekran görüntüsü, sohbet ve belgeleri bastıran negatif UI vektörü; her sorgunun galeri dağılımına uyarlanan Z-skoru + artış payı (excess) ve tepe güven kapısı ile gürültüsüz sıralama.
- **Yerel OLED Galeri Arayüzü:** Saf siyah (`#000000`) arka plan, tarih gruplu 4 sütunlu **Fotoğraflar** sekmesi, sabitlenenler ve 3 sütunlu kapaklı **Albümler** sekmesi, yüzen alt hap menü, tekli/toplu silinebilen son aramalarla sade **Arama** ekranı ve tam ekran fotoğraf görüntüleyici.
- **Dahili Demo Galeri & Performans Paneli:** Boş cihaz/emülatörlerde anında test için 12 örnek sahne üretici ve canlı indeksleme/sorgu gecikme ölçüm ekranı.

## Mimari ve Teknoloji Yığını

| Katman | Teknoloji |
| :--- | :--- |
| Dil & Arayüz | Kotlin 2.3, Jetpack Compose, Material 3, Coil 3 |
| Yerel İndeks Veritabanı | Room 2.8 (KSP), SQLite BLOB vektör depolama, `NeuralVectorCache` |
| Cihaz İçi Yapay Zekâ | ONNX Runtime Android 1.32 + XNNPACK (`SigLIP 2` INT8 ONNX + akışlı Gemma SentencePiece tokenizer) |
| Arka Plan İşleme | WorkManager 2.10 + Kotlin Coroutines |
| Medya & Meta Veri | Android MediaStore, ExifInterface |

## Proje Yapısı

```text
app/src/main/java/com/ktu/galeriara/
├── data/db/        # Room veritabanı, PhotoIndexEntity, FloatVectorCodec ve NeuralVectorCache
├── indexing/       # MediaStore tarayıcı, batch=4 artımlı ön-indeksleyici, WorkManager ve Demo üretici
├── ml/             # SigLIP 2 ONNX çıkarım motoru, akışlı SentencePiece tokenizer, model indirici, HSV çıkarıcı
├── nlp/            # Türkçe normalizasyon/kök bulma (TurkishTextProcessor) ve görsel şablon köprüsü (TurkishToVisualEnglish)
├── search/         # Ön-indekslenmiş çift katmanlı Türkçe arama, UI/OCR bastırma ve Z-skoru kalibrasyon motoru
└── ui/             # Yerel OLED Compose ekranları (Fotoğraflar, Albümler, Arama, Ayarlar & Ölçüm) ve MainViewModel
```

## Kurulum ve Çalıştırma

### Gereksinimler
- Android Studio (AGP 9.5+ / Gradle 9.6+)
- Android SDK 37 (Android 8.0 / API 26+ cihaz veya emülatör)

### Derleme ve Test
```bash
# Debug APK derleme
./gradlew assembleDebug

# Bağlı cihaza yükleme
./gradlew installDebug

# Birim testlerini çalıştırma
./gradlew testDebugUnitTest
```

Android Studio ile proje kök klasörünü açıp cihaz veya emülatör seçerek **Run** ile doğrudan başlatabilirsiniz.

## Lisans

MIT
