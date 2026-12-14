# CLAUDE.md

Java 21 / Spring Boot 3.4 / Maven / Docker Compose ile mikroservis öğrenme projesi. Ayrıntılar `README.md` içinde.

## Mimari: Layered Architecture

Business servisler (`order-service`, `product-service`, `payment-service`, `user-service`) hexagonal (ports & adapters) yapıdan
klasik katmanlı mimariye döndürüldü. Akış: `controller -> service -> repository`.

- `controller`: HTTP giriş noktası.
- `service`: iş kuralları, transaction ve Saga state geçişleri.
- `repository`: `JdbcTemplate` ile SQL.
- `model`, `dto`: yalnızca veri taşır.
- `client`, `cache`, `messaging`, `config`: Feign, Redis, Kafka ve ayarlar.

Yeni kodda port/adapter arayüzü veya rich domain model ekleme.

## Portlar

Makinedeki diğer Docker projeleriyle çakışmasın diye host portları değiştirildi. Container içi portlar aynı.

| Arayüz | Host portu | Eski |
|---|---|---|
| Gateway | 28080 | 8080 |
| Keycloak | 28180 | 8180 |
| Jaeger | 26686 | 16686 |
| Prometheus | 29090 | 9090 |
| Grafana | 23000 | 3000 |

Eski portlara geri dönme. Yeni port açmadan önce `docker ps -a` ile dolu ve tanımlı portlara bak.

## Kod formatı (zorunlu)

Her kod doğru formatlanmış yazılmalı; commit'ten önce IntelliJ `Ctrl+Alt+L` uygula.

- 4 boşluk girinti, satır sınırı 120 karakter.
- Tek satırda birden fazla ifade, metot gövdesi veya sınıf yazma.
- Uzun parametre listeleri, zincirleme çağrılar ve ternary ifadeleri alt satırlara bölünür.
- SQL gibi uzun string'ler sırf satır sınırı için parçalanmaz.
- Sohbette ve README'deki Java örneklerinde de aynı 4 boşluk, satır sınırı ve çok satırlı formatı kullan.
- Mevcut örneklerde JWT Authorization header'ını ve ortam bazlı URL konfigürasyonunu kaybetme.
- mTLS mevcut projede uygulanmış değildir; README'deki örneği aktif yapılandırma gibi sunma.

## Keycloak

Keycloak kendi PostgreSQL container'ını (`keycloak-db`) ve `keycloak-db-data` volume'unu kullanır.
Normal istemci User Service register/login/refresh endpoint'lerini Gateway üzerinden çağırır; User DB'de parola tutma.
Eski H2 volume'unu silme, migration otomatik değildir. Lab direct grant yalnızca yerel API deneyi içindir; production için Authorization Code + PKCE/BFF.

User Service kendi PostgreSQL'ini kullanır; kayıt Keycloak Admin REST API üzerinden ve sınırlı service account ile yapılır.
User DB'de parola tutulmaz; profil işlemleri JWT sub ile yetkilendirilir.
Register profil + Keycloak token'larını, login/refresh yalnız token'ları döndürür.
Keycloak realm USER default, ADMIN yalnız yönetici ataması. JWT realm_access.roles -> ROLE_*; ürün PUT ADMIN.
Gateway ve tüm business servisler JWT ve rol kontrolü yapar. Order/Payment ownership JWT sub üzerinden DB sorgusunda uygulanır. Idempotency kullanıcı bazlıdır; Kafka event'inde userId taşınır. Eski owner'sız kayıtları tahminle bir kullanıcıya atama. Sipariş fiyatı cache değil Product DB'den alınır.

## Veri tutarlılığı ve hata kurtarma

- Flyway ile ileri migration kullan; mevcut V1 dosyalarını değiştirme, volume silme. Mixed-version geçiş desteklenmiyor.
- Outbox business transaction'ına dahil, relay Kafka I/O sırasında DB transaction/kilit tutmaz; lease + backoff kullanır.
- Saga retry yalnızca immutable order event'ini yeniden sürer. Product/Payment persisted sonucu tekrar üretir; ikinci kez stok/ödeme uygulama.
- Redis cache lease token ile Lua fencing, DB fallback, durable invalidation. Sipariş fiyatında cache kullanma.
- User deletion ve kesin başarısız registration compensation durable retry. Belirsiz identity sonucu tahminle silinmez.
- Kafka consumer başına ayrı DLT; körlemesine otomatik replay yok. Testleri CI'da skip etme.

## Windows ve CLI kuralları (zorunlu)

- İlk kurulumda `docker compose up -d keycloak` sonrası realm, client, service account, roller ve eğitim kullanıcısı resmi Keycloak CLI komutlarıyla oluşturulur. Realm JSON veya `--import-realm` kullanma.
- CLI kurulumu tamamlandıktan sonra normal başlatma `docker compose up -d --build` ile yapılır.
- Windows CMD ve PowerShell'de çalışabilen doğrudan resmi Docker/Keycloak CLI komutlarını kullan.
- Başlatma, kurulum veya yönetim için özel Python, Bash veya PowerShell scripti/sarmalayıcı oluşturma.
- Python yalnızca test otomasyonunda kullanılabilir; normal kullanıcıdan Python çalıştırmasını isteme.
- Keycloak Admin CLI yalnızca Docker container içinde `docker compose exec keycloak /opt/keycloak/bin/kcadm.sh` ile çağrılır.
- README'deki yönetim komutlarının tamamında aynı `--config /tmp/lab-admin.config` oturum dosyasını kullan.
- İlk kurulum ile mevcut realm güncellemesini ayrı anlat; mevcut realm'i tekrar oluşturma, kullanıcı verisini silme.
- Kod/konfigürasyon değişiklikleriyle beraber README ve CLAUDE.md dosyalarını güncelle; sohbet mesajı tek başına yeterli değildir.
- Tamamlandı demeden önce CI sonucunu kontrol et, başarısız veya bekleyen testleri açıkça belirt.

## Doğrulama (CI/test, normal başlatma için gerekli değil)

`mvn -B verify`, ardından README'deki doğrudan CLI ile ilk kurulum (realm mevcut değilse), `docker compose up -d --build` ve `python scripts/smoke.py` ve `python scripts/keycloak_smoke.py` ve `python scripts/user_smoke.py`. CI ayrıca WireMock, Redis Testcontainers ve atılabilir DB'de `python scripts/smoke.py --recovery` çalıştırır. CI Keycloak kalıcılığını ayrıca `--recreate` ile doğrular.


## Bağımsız JPA eğitim servisi

- `jpa-lab-service` klasik layered architecture ile Spring Data JPA/Hibernate kullanır; mevcut JdbcTemplate
  business servislerinden bağımsızdır. Kendi Compose projesi, veritabanı ve volume'u vardır.
- Diğer servislerle HTTP/Kafka bağlantısı, Keycloak bağımlılığı veya ortak veritabanı ekleme.
- Varsayılan host portu 28280 (loopback); `JPA_LAB_PORT` ile değiştirilebilir. Mevcut portlara dokunma.
- Flyway schema + örnek veri; Hibernate ddl-auto validate, open-in-view false; DTO mapping transaction içinde.
- Başlangıç kodu doğru çalışan baseline olmalı. Kullanıcı ayrıca istediğinde N+1 veya transaction hatası senaryoları
  oluştur; bu hataları normal akışa habersiz ekleme.
- Ayrı README ve doğrudan Docker CLI kullan; özel yönetim scripti ekleme.
