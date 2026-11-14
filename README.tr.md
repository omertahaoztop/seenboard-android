# focusdeck-android

[English](README.md) · **Türkçe**

Sunucu kipinde çalışan [focusdeck](https://github.com/omertahaoztop/focusdeck) için Android istemcisi. Terminaldeki panonun aynısını gösterir. Not eklersin, işi bitirirsin, öğeyi bir kutudan ötekine taşırsın. Hatırlatıcılar Google servisleri olmadan çalar. Katlanır telefon düşünülerek yapıldı: dar dış ekranda sekmeli liste, iç ekranda masaüstündeki ızgara.

Android 8.0 (API 26) ve üstü gerekir. Arayüz cihaz dilini izler, Türkçe ya da İngilizce.

| Kapalı | Açık |
|---|---|
| ![Kapalı ekran: sekmeli liste](docs/screenshots/folded.png) | ![Açık ekran: kutu ızgarası](docs/screenshots/unfolded.png) |

Ekran görüntülerindeki veriler uydurmadır.

## Ne yapar

- **Pano:** sunucudaki profilin kutuları ve öğeleri. Dar ekranda kutular başlıklarının ` · ` işaretinden önceki kısmına göre sekmelere ayrılır. Geniş ekranda profildeki ızgara düzeni kullanılır. Aşağı çekince (ya da yenile düğmesiyle) yeniden yüklenir. Uygulama açıkken her kutu kendi `refresh` süresinde yenilenir, arka planda hiç yoklama yapılmaz.
- **Bitirme:** öğeyi sola kaydır. Öğe kaybolur ve 5 saniye boyunca "Geri al" düğmesi görünür. `done` ancak bu süre dolunca ve yalnız bir kez gider. Eklentisi `done` desteklemeyen kutuda kaydırma bir şey yapmaz.
- **Taşıma ve sıralama:** öğeye uzun basıp başka bir kutuya sürükle, kendi kutusunda sürükleyince sırası değişir. Uzun basıp parmağını kıpırdatmadan kaldırırsan "Bitti" ile "Taşı…" seçenekleri açılır.
- **Not:** `+` düğmesi `focusdeck capture` ile aynı söz dizimini kullanan bir alan açar (`// açıklama  #etiket  @kimden  yarın 9:00`). Bağlantı yoksa not kuyrukta bekler, sonra aynı idempotency anahtarıyla gönderilir. Böylece hiçbir not iki kez eklenmez.
- **Hatırlatıcılar:** uygulama hatırlatıcıları 15 dakikada bir ve açılışta eşitler, önündeki 24 saat için tam zamanlı alarm kurar. Bildirime dokununca ilgili öğe açılır.

## Kurulum

[Son sürümden](https://github.com/omertahaoztop/focusdeck-android/releases/latest) `focusdeck-<sürüm>.apk` ile `focusdeck-<sürüm>.apk.sha256` dosyalarını indirip denetle:

```sh
sha256sum -c focusdeck-0.1.0.apk.sha256
```

Sürümde bir derleme kaynağı kanıtı (attestation) da var:

```sh
gh attestation verify focusdeck-0.1.0.apk --repo omertahaoztop/focusdeck-android
```

Her sürüm aynı anahtarla imzalanır. `apksigner verify --print-certs focusdeck-0.1.0.apk` komutu şu sertifika SHA-256 özetini göstermeli:

```
041fb6443120ca9b22ca21dd76f61c66b2db8064cfcc09fc340c377bc4385abb
```

`adb install focusdeck-0.1.0.apk` ile kur ya da dosyayı telefonda açıp o kaynaktan kuruluma izin ver.

## Bağlanma

İlk açılışta uygulama sunucu adresini ve token'ı sorar.

- **Adres:** `focusdeck server`'a ulaşılan URL, örneğin `https://deck.example.com`. Release derlemesi yalnız `https://` kabul eder. Debug derlemesi `localhost`, `127.0.0.1` ve `10.0.2.2` (emülatörden bakınca bilgisayarın kendisi) için `http://` adresine de izin verir.
- **Token:** sunucudaki `token_file` dosyasının içeriği (bkz. [Sunucu](https://github.com/omertahaoztop/focusdeck/blob/main/README.tr.md#sunucu)). Android Keystore'daki bir anahtarla şifrelenir, yalnız `Authorization` başlığında gönderilir. Uygulama yedeklemeye kapalıdır.

Sunucu 401 dönerse uygulama token'ı unutup bu ekrana geri döner. Telefon kaybolursa sunucudaki `token_file` dosyasına yeni bir token yaz, `focusdeck server`'ı yeniden başlat ve yeni token'ı öbür istemcilere dağıt.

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
