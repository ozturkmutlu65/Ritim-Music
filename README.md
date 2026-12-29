# Rhythm

YouTube Music ve canlı radyolarla çalışan, Spotify tarzı arayüze sahip, hesap gerektirmeyen online müzik uygulaması. Jetpack Compose, Material 3 (Material You) ve Media3 ile yazıldı.

- **Paket:** `com.android.rhythm`
- **En düşük Android sürümü:** 11 (API 30)
- **Diller:** Telefonun dilini izler: Türkçe, İngilizce ve 17 dil daha (çevirisi olmayan dilde İngilizce)
- **Lisans:** GPL-3.0 (NewPipe Extractor nedeniyle)

## Ekran görüntüleri

| Ana sayfa | Şu an çalıyor | Sıra | Radyo |
|:---:|:---:|:---:|:---:|
| <img src="docs/screenshots/home.jpg" width="200" alt="Ana sayfa"> | <img src="docs/screenshots/player.jpg" width="200" alt="Şu an çalıyor"> | <img src="docs/screenshots/queue.jpg" width="200" alt="Sıra"> | <img src="docs/screenshots/radio.jpg" width="200" alt="Radyo"> |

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
