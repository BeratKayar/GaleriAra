# GaleriAra

**GaleriAra**, Android cihazlardaki yerel fotoğraf galerisinde **Türkçe doğal dil istemleriyle** (ör. *"sahilde gün batımı"*, *"karlı kış dağı"*, *"gece yıldızlı gökyüzü"*, *"masada sıcak kahve"*) tamamen çevrimdışı ve milisaniyeler içinde arama yapabilen bir Kotlin + Jetpack Compose uygulamasıdır.

## Öne Çıkan Özellikler

- **Tek Seferlik Artımlı Ön-İndeksleme:** Cihaz galerisi `MediaStore` ve `ExifInterface` üzerinden artımlı olarak taranır; yalnızca yeni veya değişen fotoğraflar analiz edilerek yerel Room SQLite veritabanına indekslenir.
- **Sıfır Dinamik Tarama ile Anlık Arama:** Arama aşamasında fotoğraflar yeniden açılmaz veya harici görüntü etiketleme servislerine gönderilmez. Sorgular doğrudan önceden oluşturulmuş yerel indeks ve vektörler üzerinde çalışır.
- **Çift Katmanlı Arama Motoru:**
  - **Hızlı Çevrimdışı Türkçe İndeks (Kurulumsuz Aktif):** HSV renk histogramı, üst/orta/alt mekânsal sahne analizi, aydınlatma/kontrast profili, EXIF tarih/mevsim/gün dilimi çıkarımı ve 32 boyutlu görsel imza.
  - **Cihaz İçi SigLIP 2 Çok Dilli ONNX Motoru (İsteğe Bağlı):** Uygulama içinden tek tıkla indirilebilen INT8 nicelemeli `siglip2-base-patch16-224` görsel ve metin kodlayıcıları ile 768 boyutlu ortak vektör uzayında kosinüs benzerliği + hibrit sıralama.
- **Türkçe Doğal Dil İşleme:** Türkçe `İ/I` duyarlı küçük harf dönüşümü, karakter katlama (*"gun batimi"* = *"gün batımı"*), çekim eki soyma (*"sahildeki"* → *"sahil"*, *"dağlarda"* → *"dağ"*), durak kelime temizleme ve görsel kavram eş anlamlı genişletmesi.
- **Dahili Demo Galeri & Performans Paneli:** Boş cihaz/emülatörlerde anında test için 12 örnek sahne üretici ve canlı indeksleme/sorgu gecikme ölçüm ekranı.

## Mimari ve Teknoloji Yığını

| Katman | Teknoloji |
| :--- | :--- |
| Dil & Arayüz | Kotlin 2.3, Jetpack Compose, Material 3 |
| Yerel İndeks Veritabanı | Room 2.8 (KSP), SQLite BLOB vektör depolama |
| Cihaz İçi Yapay Zekâ | ONNX Runtime Android 1.32 (`SigLIP 2` INT8 ONNX + saf Kotlin SentencePiece tokenizer) |
| Arka Plan İşleme | WorkManager + Kotlin Coroutines |
| Medya & Görüntüleme | Android MediaStore, ExifInterface, Coil 3 |

## Proje Yapısı

```text
app/src/main/java/com/ktu/galeriara/
├── data/db/        # Room veritabanı, PhotoIndexEntity ve FloatVectorCodec
├── indexing/       # MediaStore tarayıcı, artımlı ön-indeksleyici, WorkManager ve Demo üretici
├── ml/             # SigLIP 2 ONNX çıkarım motoru, SentencePiece tokenizer, model indirici, HSV öznitelik çıkarıcı
├── nlp/            # Türkçe normalizasyon, kök bulma ve görsel kavram genişletici
├── search/         # Ön-indekslenmiş hibrit Türkçe arama ve sıralama motoru
└── ui/             # Jetpack Compose ekranları (Galeri Arama, Model & Ölçüm) ve ViewModel
```

## Kurulum ve Çalıştırma

### Gereksinimler
- Android Studio (AGP 9.5+ / Gradle 9.6+)
- Android SDK 37 (Android 8.0 / API 26+ cihaz veya emülatör)

### Derleme ve Test
```bash
# Debug APK derleme
./gradlew assembleDebug

# Birim testlerini çalıştırma
./gradlew testDebugUnitTest
```

Android Studio ile proje kök klasörünü açıp cihaz veya emülatör seçerek **Run** ile doğrudan başlatabilirsiniz.

## Lisans

MIT
