# Ritim

YouTube Music ve canlı radyolarla çalışan, Spotify tarzı arayüze sahip, hesap gerektirmeyen online müzik uygulaması. Jetpack Compose, Material 3 (Material You) ve Media3 ile yazıldı.

- **Paket:** `com.android.ritim`
- **En düşük Android sürümü:** 11 (API 30)
- **Lisans:** GPL-3.0 (NewPipe Extractor nedeniyle)

## Özellikler

- **Ana sayfa:**
  - Dinleme geçmişine göre "… gibi" önerileri
  - Bölgendeki popüler şarkılar
  - Son çalınanlar
  - YouTube Music'in ana sayfası, listeleri ve yeni çıkanları
  - Aşağı çekerek yenileme
- **Arama:**
  - Yazarken öneriler
  - Şarkı, albüm, sanatçı ve çalma listesi filtreleri
  - Arama geçmişi
- **Sayfalar:**
  - Albüm, sanatçı ve çalma listesi sayfaları
  - Online çalma listesini kitaplığa kaydetme
- **Şu an çalıyor:**
  - Kapak renginden gelen arka plan
  - Kapağı kaydırarak şarkı değiştirme, aşağı kaydırarak kapatma
  - İnce ilerleme çubuğu
  - Karıştırma ve tekrarlama durumu nokta ile gösterilir
- **Sıra:**
  - Sıradaki olarak çal, sıraya ekle, sıradan kaldır
  - Sıra bitince benzer şarkılar otomatik eklenir
- **Kitaplık:**
  - Beğenilen şarkılar
  - Dinleme geçmişi
  - Cihazda tutulan çalma listeleri
- **Çevrimdışı dinleme:**
  - Şarkıyı menüden, albüm ya da listeyi indirme düğmesinden indir
  - Kitaplık > İndirilenler ekranından internetsiz dinle
- **Radyo:**
  - Bölgendeki popüler canlı radyo istasyonları ve istasyon arama
  - Favori istasyonlar
  - Radio Browser üzerinden
- **Dinleme:** crossfade (1-12 sn), ses seviyesi dengeleme, çalma hızı (0,5x-2x),
  Wi-Fi ve mobil veri için ayrı ses kalitesi, ekolayzır, uyku zamanlayıcı, şarkı sözleri
- **Keşif:** ruh hali ve türler (YouTube Music)
- **Kolaylık:** sırada ve çalma listelerinde sürükle-bırak, kaldığın yerden devam,
  ana ekran widget'ı, Android Auto
- **Arka planda çalma:** Bildirim ve kilit ekranı kontrolleriyle.
- **Bozuk akışlar:** Süresi dolan akış adresi (403) bir kez yeniden alınır, çalınamayan şarkı atlanır.
- **Ayarlar:**
  - Bölge ve dil
  - Otomatik oynatma
  - Tema (sistem, koyu, açık)
  - Dinamik renk
  - Tam siyah

## Termux'ta derleme

Ortam Twelve için kurulanla aynı: JDK 21, Android SDK (platform 36, build-tools), `~/.gradle/gradle.properties` içinde `android.aapt2FromMavenOverride`.

```sh
git clone https://github.com/ozturkmutlu65/Ritim-Music
cd Ritim-Music
export JAVA_HOME=$PREFIX/lib/jvm/java-21-openjdk
echo "sdk.dir=$HOME/android-sdk" > local.properties
cp ../android_packages_apps_Twelve/keystore.properties .   # imzalama (isteğe bağlı)
./gradlew assembleRelease
```

APK şurada oluşur: `app/build/outputs/apk/release/app-release.apk`.

`keystore.properties` içinde `storeFile`, `storePassword`, `keyAlias` ve `keyPassword` bulunur. Bu dosya commit edilmez.

## ROM'a ekleme

APK'yı recovery üzerinden `/product/app/Ritim/Ritim.apk` olarak kopyala. İzinler `0644` olmalı.
