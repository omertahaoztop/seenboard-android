# seenboard-android

[English](README.md) · **Türkçe**

Sunucu kipinde çalışan [Seenboard](https://github.com/omertahaoztop/seenboard) için Android istemcisi. Terminaldeki panonun aynısını gösterir. Not eklersin, işi bitirirsin, öğeyi bir kutudan ötekine taşırsın. Hatırlatıcılar Google servisleri olmadan çalar. Katlanır telefon düşünülerek yapıldı: dar dış ekranda sekmeli liste, iç ekranda masaüstündeki ızgara.

Android 8.0 (API 26) ve üstü gerekir. Arayüz cihaz dilini izler, Türkçe ya da İngilizce.

| Kapalı | Açık |
|---|---|
| ![Kapalı ekran: sekmeli liste](docs/screenshots/folded.png) | ![Açık ekran: kutu ızgarası](docs/screenshots/unfolded.png) |

Ekran görüntülerindeki veriler uydurmadır.

## Ne yapar

- **Pano:** sunucudaki profilin kutuları ve öğeleri. Dar ekranda kutular başlıklarının ` · ` işaretinden önceki kısmına göre sekmelere ayrılır. Geniş ekranda profildeki ızgara düzeni kullanılır. Aşağı çekince (ya da yenile düğmesiyle) yeniden yüklenir. Uygulama açıkken her kutu kendi `refresh` süresinde yenilenir, arka planda hiç yoklama yapılmaz.
- **Bitirme:** öğeyi sola kaydır. Öğe kaybolur ve 5 saniye boyunca "Geri al" düğmesi görünür. `done` ancak bu süre dolunca ve yalnız bir kez gider. Eklentisi `done` desteklemeyen kutuda kaydırma bir şey yapmaz.
- **Taşıma ve sıralama:** öğeye uzun basıp başka bir kutuya sürükle, kendi kutusunda sürükleyince sırası değişir. Uzun basıp parmağını kıpırdatmadan kaldırırsan "Bitti" ile "Taşı…" seçenekleri açılır.
- **Not:** `+` düğmesi `seenboard capture` ile aynı söz dizimini kullanan bir alan açar (`// açıklama  #etiket  @kimden  yarın 9:00`). Bağlantı yoksa not kuyrukta bekler, sonra aynı idempotency anahtarıyla gönderilir. Böylece hiçbir not iki kez eklenmez.
- **Hatırlatıcılar:** uygulama hatırlatıcıları 15 dakikada bir ve açılışta eşitler, önündeki 24 saat için tam zamanlı alarm kurar. Bildirime dokununca ilgili öğe açılır.

## Kurulum

[Son sürümden](https://github.com/omertahaoztop/seenboard-android/releases/latest) `seenboard-<sürüm>.apk` ile `seenboard-<sürüm>.apk.sha256` dosyalarını indirip denetle:

```sh
sha256sum -c seenboard-0.1.0.apk.sha256
```

Sürümde bir derleme kaynağı kanıtı (attestation) da var:

```sh
gh attestation verify seenboard-0.1.0.apk --repo omertahaoztop/seenboard-android
```

Her sürüm aynı anahtarla imzalanır. `apksigner verify --print-certs seenboard-0.1.0.apk` komutu şu sertifika SHA-256 özetini göstermeli:

```
41e56e9777b6118691c018e20c5e0e43a2b8495bc54ac53fa634ba4d19ff49c5
```

`adb install seenboard-0.1.0.apk` ile kur ya da dosyayı telefonda açıp o kaynaktan kuruluma izin ver.

## Bağlanma

İlk açılışta uygulama sunucu adresini ve token'ı sorar.

- **Adres:** `seenboard server`'a ulaşılan URL, örneğin `https://seenboard.example.com`. Release derlemesi yalnız `https://` kabul eder. Debug derlemesi `localhost`, `127.0.0.1` ve `10.0.2.2` (emülatörden bakınca bilgisayarın kendisi) için `http://` adresine de izin verir.
- **Token:** sunucudaki `token_file` dosyasının içeriği (bkz. [Sunucu](https://github.com/omertahaoztop/seenboard/blob/main/README.tr.md#sunucu)). Android Keystore'daki bir anahtarla şifrelenir, yalnız `Authorization` başlığında gönderilir. Uygulama yedeklemeye kapalıdır.

Sunucu 401 dönerse uygulama token'ı unutup bu ekrana geri döner. Telefon kaybolursa sunucudaki `token_file` dosyasına yeni bir token yaz, `seenboard server`'ı yeniden başlat ve yeni token'ı öbür istemcilere dağıt.

## Derleme

JDK 21 ile Android SDK (platform 36, build-tools 37) gerekir.

```sh
./gradlew assembleDebug
./gradlew lint testDebugUnitTest
```

İmzalı release derlemesi keystore bilgisini ortam değişkenlerinden okur:

```sh
SIGNING_KEYSTORE_PATH=... SIGNING_STORE_PASSWORD=... SIGNING_KEY_ALIAS=... SIGNING_KEY_PASSWORD=... ./gradlew assembleRelease
```

Bu değişkenler yoksa `assembleRelease` imzasız bir APK üretir. `v*` biçiminde bir etiket gönderilince release iş akışı APK'yı derleyip imzalar, kanıtını üretir ve yayımlar.

## Lisans

MIT
