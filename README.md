# Java Learning – Microservices Lab

Java 21 / Spring Boot 3.4 / Maven / Docker Compose. Kubernetes, Istio, Eureka yok.
Bu bir eğitim ortamıdır; gerçek ödeme, HA veya güvenli internet deployment'ı değildir.

## İlk kurulum (Windows CMD / PowerShell)

Gerekenler: Git, Docker Desktop ve Docker Compose v2. Python, Git Bash veya WSL üzerinde komut çalıştırmak gerekmez.
Docker'a yaklaşık 8–12 GB RAM ayırın. İlk build internetten image ve dependency indirir.

### 1. Keycloak ve PostgreSQL'i başlat

```text
git clone https://github.com/onurclaude/java-learning.git
cd java-learning
docker compose up -d keycloak
docker compose logs keycloak
```

Keycloak hazır olduktan sonra aşağıdaki adımları bir kez çalıştır. İlk kurulumda yalnızca master realm vardır.
Her komut Windows terminalinde doğrudan Docker CLI ile resmi Keycloak Admin CLI'yi çağırır.
`kcadm.sh` Keycloak image'ındaki resmi executable'dır; projeye ait bir shell scripti değildir.

### 2. Keycloak CLI oturumu aç

Parola sorulduğunda mevcut master admin parolasını gir (yerel varsayılan: admin).
Bütün komutlar container içinde aynı oturum dosyasını kullanır.

```text
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh config credentials --server http://localhost:8080 --realm master --user admin --config /tmp/lab-admin.config
```

### 3. Realm oluştur

```text
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh create realms -s realm=lab -s enabled=true -s sslRequired=none -s registrationAllowed=true -s duplicateEmailsAllowed=false -s verifyEmail=false -s bruteForceProtected=true --config /tmp/lab-admin.config
```

### 4. Uygulama rollerini oluştur ve USER rolünü varsayılan yap

```text
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh create roles -r lab -s name=USER --config /tmp/lab-admin.config
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh create roles -r lab -s name=ADMIN --config /tmp/lab-admin.config
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh add-roles -r lab --rname default-roles-lab --rolename USER --config /tmp/lab-admin.config
```

### 5. Login client ve User Service service account oluştur

```text
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh create clients -r lab -s clientId=lab-cli -s enabled=true -s protocol=openid-connect -s publicClient=true -s directAccessGrantsEnabled=true -s standardFlowEnabled=false --config /tmp/lab-admin.config
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh create clients -r lab -s clientId=user-service-admin -s enabled=true -s protocol=openid-connect -s publicClient=false -s serviceAccountsEnabled=true -s standardFlowEnabled=false -s directAccessGrantsEnabled=false -s secret=local-user-service-secret --config /tmp/lab-admin.config
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh add-roles -r lab --uusername service-account-user-service-admin --cclientid realm-management --rolename manage-users --config /tmp/lab-admin.config
```

`local-user-service-secret` yalnızca yerel varsayılandır. .env içinde KEYCLOAK_USER_SERVICE_SECRET değiştirilmişse
client oluşturma komutunda aynı değeri kullan. Service account sadece realm-management/manage-users yetkisini alır.
Master admin parolası uygulama servisine verilmez.

### 6. Eğitim kullanıcısını oluştur

Bu hesap smoke testlerinde ve sipariş örneklerinde kullanılır. Parolası yalnızca yerel lab içindir.

```text
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh create users -r lab -s username=learner -s enabled=true -s firstName=Lab -s lastName=Learner -s email=learner@example.invalid -s emailVerified=true --config /tmp/lab-admin.config
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh set-password -r lab --username learner --new-password learner --config /tmp/lab-admin.config
```

### 7. Yapılandırmayı kontrol et ve servisleri başlat

```text
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh get realms/lab --config /tmp/lab-admin.config
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh get roles -r lab --config /tmp/lab-admin.config
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh get clients -r lab -q clientId=user-service-admin --config /tmp/lab-admin.config
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh get users -r lab -q username=learner --config /tmp/lab-admin.config
docker compose exec keycloak rm -f /tmp/lab-admin.config
docker compose up -d --build
docker compose ps
```

[Swagger UI](http://localhost:28080/swagger-ui.html) üzerinden User API ile kayıt/giriş yap.
Realm, client, rol ve kullanıcı oluşturma tamamen CLI ile yapılır; realm JSON dosyası veya otomatik import kullanılmaz.
Keycloak ayarları PostgreSQL volume'unda kalıcıdır; sonraki başlatmalarda 2–6. adımlar tekrar çalıştırılmaz.
Business servisler host'a doğrudan açılmaz; yayınlanan portlar loopback'e bağlıdır.

| Arayüz | URL |
|---|---|
| Gateway | http://localhost:28080 |
| Swagger UI | http://localhost:28080/swagger-ui.html |
| Keycloak | http://localhost:28180 (admin/admin) |
| Jaeger | http://localhost:26686 |
| Prometheus | http://localhost:29090 |
| Grafana | http://localhost:23000 (admin/admin) |

## Keycloak: kullanıcı kaydı ve kimlik doğrulama

Keycloak kendi PostgreSQL container'ını (`keycloak-db`, database/user: `keycloak`) kullanır.
`keycloak-db-data` adlı kalıcı volume kullanıcıları, credential hash'lerini, realm, client ve rol bilgilerini saklar.
Port dışarı açılmaz. Keycloak şemasını Keycloak yönetir; business servisler bu DB'ye bağlanmaz.

### Alternatif: Keycloak Account Console (yönetim ve OIDC deneyi)

1. Tarayıcıda http://localhost:28180/realms/lab/account/ adresini aç, **Sign in** ve ardından **Register** bağlantısını seç.
2. Kullanıcı adı, ad, soyad, e-posta ve parola bilgilerini doldur. Keycloak formu doğrudan kendi veritabanında kullanıcı oluşturur.
3. Kaydı tamamlayınca Account Console açılır. Admin Console'da `lab -> Users` üzerinden yeni kullanıcıyı görebilirsin.
4. Normal uygulama akışında aşağıdaki User Service login endpoint'ini kullan.

Tarayıcı Account Console, Keycloak'un kendi Authorization Code + PKCE akışını kullanır.
`lab-cli` direct grant yalnızca yerel curl/smoke deneyleri içindir; gerçek uygulamada Authorization Code + PKCE kullanılır.
Self-registration açık, e-posta benzersizliği ve brute-force koruması etkin; SMTP/e-posta doğrulaması bu yerel ortamda kapalı.
Uygulama servisleri kullanıcı parolası tutmaz. Gateway mevcut JWT imza ve issuer kontrolünü sürdürür.
Uygulama rolleri USER ve ADMIN'dir. Sipariş ve ödeme erişimi JWT sub ile kullanıcı bazında sınırlandırılır; tenant izolasyonu ayrı bir konudur. İnternete açmayın.

### Eski H2 kurulumundan PostgreSQL'e geçiş

```text
git pull
docker compose up -d --build
```

Eski Keycloak H2 verileri `keycloak-data` volume'unda bırakılır; otomatik olarak PostgreSQL'e taşınmaz.
Yeni PostgreSQL boşsa yukarıdaki ilk kurulum CLI adımlarını uygula. Önceden oluşturulmuş H2 kullanıcılarının
PostgreSQL'e taşınması ayrı bir veri migration işlemidir; eski volume'u silme. Mevcut PostgreSQL realm'leri korunur.
`docker compose down -v` tüm DB volume'larını siler; normal durdurmada `docker compose down` kullan.

### İsteğe bağlı kayıt ve kalıcılık testi

```bash
python scripts/keycloak_smoke.py
```

CI ayrıca `python scripts/keycloak_smoke.py --recreate` çalıştırır: gerçek kayıt formunu doldurur,
yeni kullanıcıyla JWT alır, Gateway'e erişir, PostgreSQL'de kullanıcı kaydını doğrular ve Keycloak container'ını
yeniden oluşturarak aynı hesabın devam ettiğini test eder. `--recreate` yalnızca test ortamında kullanılmalıdır.

## User Service

`user-service` kendi PostgreSQL veritabanına (`user-db`, `user-data`) sahiptir.
Normal uygulama istemcisi Keycloak'a doğrudan gitmez. Kayıt, giriş ve token yenileme Gateway üzerinden yapılır.

```powershell
Invoke-RestMethod -Method Post -Uri http://localhost:28080/api/users/register -ContentType "application/json" -Body '{"username":"onur-demo","email":"onur@example.invalid","firstName":"Onur","lastName":"Demo","password":"DemoPassword123!"}'
```

User Service, Keycloak Admin REST API üzerinden confidential service account (client credentials)
ile identity oluşturur; Keycloak UUID'sini kendi profil tablosunda primary key olarak saklar.
Parola yalnızca Keycloak'a gönderilir, User DB'de tutulmaz. Master admin yalnızca yerel konfigürasyon CLI'sinde
kullanılır; User Service'in yetkisi realm-management/manage-users ile sınırlıdır.
İlk kurulum ve mevcut realm değişiklikleri Keycloak'un resmi Admin CLI'si ile uygulanır.
Yerel secret varsayılanı sadece lab içindir.

Kayıt başarılı olduğunda HTTP 201 ile mevcut profil alanlarına ek olarak `access_token`, `refresh_token`,
`token_type`, `expires_in` ve `refresh_expires_in` döner. Ayrı giriş isteği gerekmez.
Kayıt tamamlanıp token üretimi başarısız olursa hesap korunur; HTTP 503 sonrası login endpoint'i tekrar denenebilir.

```powershell
# Login (önceden kayıtlı kullanıcılar dahil)
$login = Invoke-RestMethod -Method Post -Uri http://localhost:28080/api/users/login -ContentType "application/json" -Body '{"username":"onur-demo","password":"DemoPassword123!"}'
# Refresh
Invoke-RestMethod -Method Post -Uri http://localhost:28080/api/users/refresh -ContentType "application/json" -Body (@{refresh_token=$login.refresh_token} | ConvertTo-Json)
```

Login ve refresh HTTP 200 ile token alanlarını döndürür. Yanlış parola/geçersiz refresh token HTTP 401,
kimlik sağlayıcısı erişim hatası HTTP 503 döndürür. Üç endpoint de bearer token gerektirmez.
User Service token'ı kendi üretmez; Keycloak'un token endpoint'ini arka planda çağırır.
Bu JSON parola akışı mevcut `lab-cli` direct grant ile **yalnızca yerel eğitim ortamı** içindir.
Production'da Resource Owner Password Credentials kullanılmamalı; Authorization Code + PKCE veya BFF tercih edilmeli.
Swagger UI'da User API üzerinden kayıt/giriş yapılabilir; dönen access token Authorize alanına girilir.
Token response cache'lenmez; parola ve token loglanmamalıdır.

`GET /api/users/me`, `PUT /api/users/me` (body: `{"displayName":"Onur"}`) ve
`DELETE /api/users/me` geçerli JWT gerektirir; kullanıcı kimliği body/header değil JWT sub claim'inden gelir.
User Service JWT'yi Gateway'den bağımsız doğrular. Keycloak native kayıt veya learner kullanıcısı
ilk profil erişiminde yerel profil ile eşleştirilir. Display name User DB'de, identity/parola Keycloak'ta yönetilir.

Kayıt sırasında yerel insert başarısız ve commit olmadığı doğrulanırsa Keycloak kaydı silinerek telafi edilir.
Kesin başarısızlıkta silme isteği `user_deletions` tablosunda kalıcı olarak tutulur ve tekrar denenir.
Belirsiz kayıt sonucu otomatik olarak başka bir hesabı silmez; log üzerinden incelenir, başarılı login sonrası profil ilk erişimde tamamlanabilir.
Hesap silme önce yerel tombstone kaydı oluşturur, sonra Keycloak ve profil silinir. Arıza halinde HTTP 503 döner ve worker devam eder. Login/refresh ve profil erişimi silme isteği bulunan hesabı reddeder.
Admin service-account access token'ı süresi dolana kadar bellekte tekrar kullanılır. Profil sorgusunda Keycloak kimlik durumu kontrolü korunur. İki DB arasında atomik transaction yoktur.
Silinmiş hesabın daha önce alınmış JWT'si diğer servislerde süresi dolana kadar geçerli olabilir.
Gateway register/login/refresh için IP bazlı Redis rate limit (5/s, burst 20) uygular; Keycloak brute-force koruması da açıktır. Redis limiter'ın hata anındaki davranışı ve proxy/IP güveni production için ayrıca ele alınmalıdır. E-posta doğrulama, API audience ve tenant yetkilendirmesi production için ayrıca gereklidir.

İsteğe bağlı CI testi `python scripts/user_smoke.py`: kayıt token'ı, duplicate/invalid kayıt, anonim erişim reddi, login, refresh, profil,
DB'de parola olmaması ve hesap silme senaryolarını test eder.

## Rol bazlı yetkilendirme (RBAC)

Keycloak realm rolleri tek yetki kaynağıdır. `USER` rolü `default-roles-lab` composite rolüne eklenir;
yeni kayıt ve mevcut default-role sahipleri otomatik USER alır. `ADMIN` asla public registration'dan atanmaz.
Kullanıcıların kendi User DB tablosunda ayrı bir rol kopyası tutulmaz.
JWT `realm_access.roles` içindeki USER/ADMIN, Spring Security ROLE_USER/ROLE_ADMIN authority'lerine çevrilir;
servis hesabı token'ları uygulama rolü vermez (`azp`: lab-cli veya account-console).

| API | Yetki |
|---|---|
| POST /api/users/register, /login, /refresh | Public |
| GET /api/users/me/roles | USER / ADMIN |
| GET /api/products/**, /api/orders/**, /api/payments/** | USER / ADMIN |
| POST /api/orders | USER / ADMIN |
| PUT /api/products/{id} | ADMIN |
| Kendi profil işlemleri | USER / ADMIN |

Gateway ve tüm business servisler JWT imzasını, issuer ve uygulama rolünü doğrular.
Order/Payment servisleri kullanıcı kimliğini JWT sub alanından alır; yalnızca sahip olunan kayıtlar okunabilir.
ADMIN rolü de müşteri sipariş/ödeme sahipliği kontrolünü atlamaz. Order Service Product Service'e doğrulanmış kullanıcı token'ını iletir; Product Service fiyatı doğrudan PostgreSQL'den okur. Kafka ve DB erişimleri local trusted network varsayımıyla kalır.

### Mevcut kurulum — güncelleme ve yönetim (Windows CMD / PowerShell)

```text
git pull
docker compose up -d --build --remove-orphans
```

Bu komut mevcut uygulama image'larını günceller, volume'ları ve CLI ile oluşturulmuş realm'i korur.
Mevcut `lab` realm'inde eksik rol/client varsa aşağıdaki CLI adımları bir defa uygulanır.
Realm hiç yoksa ilk kurulum bölümünü uygula. Normal restart sırasında yönetim işlemleri tekrar yapılmaz.
Önceden oluşturulmuş kullanıcıları korumak için `docker compose down -v` çalıştırma.

#### 1. Yönetim oturumu aç

Windows host'tan Docker CLI ile container içindeki resmi Keycloak Admin CLI çağrılır. Parola sorulduğunda
mevcut master admin parolanı gir. Bütün yönetim komutlarında aynı `--config /tmp/lab-admin.config` dosyası
kullanılır. Oturum dosyası Windows'ta değil container içindedir.

```text
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh config credentials --server http://localhost:8080 --realm master --user admin --config /tmp/lab-admin.config
```

#### 2. Yalnızca eski realm'de eksik roller varsa

Önce mevcut rolleri listele. `USER` ve `ADMIN` yoksa sadece eksik olanı oluştur:

```text
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh get roles -r lab --config /tmp/lab-admin.config
```

```text
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh create roles -r lab -s name=USER --config /tmp/lab-admin.config
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh create roles -r lab -s name=ADMIN --config /tmp/lab-admin.config
```

USER rolünü default role'e ekle (henüz ekli değilse):

```text
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh add-roles -r lab --rname default-roles-lab --rolename USER --config /tmp/lab-admin.config
```

#### 3. Yalnızca eski realm'de eksik service account varsa

Service account client'ını kontrol etmek için:

```text
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh get clients -r lab -q clientId=user-service-admin --config /tmp/lab-admin.config
```

Client yoksa aşağıdaki komutu çalıştır; secret, Compose'taki KEYCLOAK_USER_SERVICE_SECRET ile eşleşmelidir.
Varsayılan secret yalnızca yerel lab içindir:

```text
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh create clients -r lab -s clientId=user-service-admin -s enabled=true -s protocol=openid-connect -s publicClient=false -s serviceAccountsEnabled=true -s standardFlowEnabled=false -s directAccessGrantsEnabled=false -s secret=local-user-service-secret --config /tmp/lab-admin.config
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh add-roles -r lab --uusername service-account-user-service-admin --cclientid realm-management --rolename manage-users --config /tmp/lab-admin.config
```

Client mevcutsa yeniden oluşturma. Gerekiyorsa Admin Console üzerinden service account ayarını ve secret'ı
kontrol et, ardından yukarıdaki manage-users rolünü ata. Master realm admin ile uygulama ADMIN rolü farklıdır.

#### 4. ADMIN rolü yönetimi (isteğe bağlı)

Kullanıcıya ADMIN vermek için (onur-demo yerine mevcut kullanıcı adını yaz):

```text
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh add-roles -r lab --uusername onur-demo --rolename ADMIN --config /tmp/lab-admin.config
```

ADMIN kaldırmak için:

```text
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh remove-roles -r lab --uusername onur-demo --rolename ADMIN --config /tmp/lab-admin.config
```

Rol değişikliğinden sonra yeniden login/refresh ile yeni JWT al. Eski JWT süresi dolana kadar önceki rollerini
içerebilir.

#### 5. Yönetim oturumunu kapat

Yönetim tamamlanınca container içindeki CLI oturum dosyasını temizle:

```text
docker compose exec keycloak rm -f /tmp/lab-admin.config
```

Buradaki `kcadm.sh` Keycloak'un Docker image'ındaki resmi Linux executable'ıdır; Windows'ta Bash çalıştırmaz.
Public API'de rol verme endpoint'i yoktur. CI geçici hesap ile USER/ADMIN erişim kontrolünü doğrular.

## Sipariş

V2 Flyway migration'ları mevcut kayıtları korur. Önceki sürümde sahibi kaydedilmemiş sipariş/ödemelerin `user_id` alanı NULL kalır; bu kayıtlar müşteri API'sinden 404 döner. Sahiplik tahmin edilmez. Yeni siparişlerde JWT sub, DB ve Kafka event'lerinde taşınır. Idempotency `(user_id, request_key)` bazlıdır. Geçiş sırasında çalışan eski servisleri durdurup birlikte güncelle; mixed-version rolling upgrade desteklenmez.

Windows PowerShell örneği (Python veya Bash gerekmez):

```powershell
$login = Invoke-RestMethod -Method Post -Uri http://localhost:28080/api/users/login -ContentType "application/json" -Body '{"username":"learner","password":"learner"}'
$headers = @{ Authorization = "Bearer $($login.access_token)" }
Invoke-RestMethod -Uri http://localhost:28080/api/products/1 -Headers $headers
$headers["Idempotency-Key"] = "order-001"
$headers["X-Correlation-ID"] = "demo-001"
$order = Invoke-RestMethod -Method Post -Uri http://localhost:28080/api/orders -Headers $headers -ContentType "application/json" -Body '{"productId":1,"quantity":1,"simulateDecline":false}'
Invoke-RestMethod -Uri "http://localhost:28080/api/orders/$($order.orderId)" -Headers $headers
```

Swagger UI üzerinden de aynı API'ler çağrılabilir.

Akış: Gateway -> Order -> Product (Feign, sadece katalog/price) -> Order DB + Outbox -> Kafka -> Product reserve -> Payment -> Order confirmation.
Ödeme reddinde Product reservation release -> Order CANCELLED. Kafka key orderId; her servis ayrı consumer group. Payment gerçek ödeme yapmaz.

## Mimari

Business servisler hexagonal (ports & adapters) yapıdan klasik **Layered Architecture**'a döndürüldü:
`controller -> service -> repository`.

## Portlar

Makinedeki diğer Docker projeleriyle çakışmasın diye host portları değiştirildi: Gateway 8080 → 28080,
Keycloak 8180 → 28180, Jaeger 16686 → 26686, Prometheus 9090 → 29090, Grafana 3000 → 23000.
Container içi portlar aynı kaldı.

## Kod formatı

Her kod doğru formatlanmış yazılmalı. Commit'ten önce IntelliJ `Ctrl+Alt+L` uygulayın: 4 boşluk girinti,
120 karakter satır sınırı, her ifade ayrı satırda. `.editorconfig` aynı Java/Python girinti ve satır sınırını tanımlar;
YAML ve JSON 2 boşlukla yazılır.

## Öğrenme notları

- Her servis kendi PostgreSQL'ini kullanır; Flyway migration, HikariCP. SQL atomic stock update, kullanıcı bazlı unique key ile idempotency, row lock ile state transition. Para integer minor unit. DB transaction sırasında HTTP çağrısı yapılmaz.
- Klasik Layered Architecture: controller -> service -> repository. İş kuralları, transaction ve Saga state transition service katmanında; model/DTO sadece veri taşır. Feign client, Redis cache, Kafka consumer/producer ve config ayrı paketlerde; Hexagonal port/adapter ve Rich Domain Model yok. Repository'ler doğrudan JdbcTemplate kullanan Spring bileşenleridir. Outbox SQL repository'de, yayınlama messaging katmanındadır.
- Transactional outbox aynı local transaction içinde yazılır. Relay tek event'i atomik lease ile claim eder; Kafka I/O sırasında DB transaction/kilit açık tutulmaz. Başarılı ack sonrası published_at güncellenir; hata retry/backoff, process crash lease expiry ile kurtarılır. Aggregate başına önceki unpublished event tamamlanmadan sonraki claim edilmez. At-least-once delivery ve duplicate mümkündür; CDC yok.
- CQRS-lite: orders write model, order_view read projection, aynı DB/transaction. Ayrı read DB veya async projection yok.
- Redis cache-aside: TTL + jitter, SET NX/PX ile instance'lar arası lease, Lua ile token kontrollü cache fill/release, bounded wait + DB fallback. Update ve invalidation kaydı aynı PostgreSQL transaction'ındadır; Redis hatasında worker eviction'ı tekrar dener. Invalidation eski fill lease'ini iptal eder. Katalog kısa süre stale olabilir; sipariş fiyatı ve stok authoritative DB'den alınır.
- TraceID/SpanID OpenTelemetry Java agent ile W3C traceparent; outbox trace context DB'ye yazılır, relay span parent'ını geri yükler. CorrelationID Gateway'de başlar veya geçerli client değeri korunur; Kafka event payload'da taşınır. TraceID ve correlation ID farklı amaç taşır.
- Resilience4j circuit breaker, Feign connect/read timeout, Gateway Redis rate limit (order + auth), Kafka retry ve consumer başına DLT. Saga recovery, stale order için orijinal ORDER_CREATED event'ini yeniden yayınlar; Product/Payment kalıcı sonuçlarını tekrar üretir, stok veya ödeme ikinci kez uygulanmaz. 120 saniye timeout, durum başına 5 retry. Genel DLT otomatik replay yapılmaz; hatalı payload veya tükenen saga manuel incelenir. Redis gateway limiter ayrı fail-closed policy içermez. Gerçek ödeme recovery bu lab kapsamında değil.
- Observability: agent -> OTel Collector -> Jaeger/Loki; Micrometer -> Prometheus -> Grafana. Outbox pending/publish, Saga recovery ve cache hata metrikleri için Prometheus alert kuralları var; Alertmanager teslimatı yok. Sampling local %100; production ayarı değil.
- Security: JWT signature/issuer ve USER/ADMIN RBAC Gateway ve tüm business servislerde; lab realm password grant yalnızca yerel demo. Order/Payment ownership JWT sub ile doğrulanır; internal fiyat endpoint'i de JWT gerektirir. Kafka/DB trusted network varsayımıyla çalışır. Tenant authorization, audience validation, mTLS, gerçek secret yönetimi eklenmedi.

## mTLS — mevcut durum ve doğru uygulama örneği

Mevcut Order -> Product iletişimi HTTP + kullanıcı JWT'sidir; mTLS **uygulanmış değildir**.
Aşağıdaki örnek Spring Boot 3.4 ve OpenFeign ile mTLS'in nasıl uygulanacağını gösterir. Çalışan Compose
konfigürasyonu değiştirilmemiştir; bu örnek tek başına hazır bir deployment değildir.

### Product Service (sunucu)

```yaml
server:
  port: 8443
  ssl:
    enabled: true
    client-auth: need
    key-store: file:/certs/product.p12
    key-store-type: PKCS12
    key-store-password: ${PRODUCT_KEYSTORE_PASSWORD}
    trust-store: file:/certs/product-trust.p12
    trust-store-type: PKCS12
    trust-store-password: ${PRODUCT_TRUSTSTORE_PASSWORD}
```

`client-auth: need` geçerli istemci sertifikasını zorunlu kılar. Product sertifikasının SAN alanında
`product-service` bulunmalı. Product truststore yalnızca izin verilen istemci sertifikalarına veya uygun CA'ya
güvenmeli; ortak CA kullanılıyorsa servis kimliği yetkilendirmesi ayrıca yapılmalıdır.

### Order Service (istemci)

```yaml
spring:
  ssl:
    bundle:
      jks:
        order:
          keystore:
            location: file:/certs/order.p12
            type: PKCS12
            password: ${ORDER_KEYSTORE_PASSWORD}
          truststore:
            location: file:/certs/order-trust.p12
            type: PKCS12
            password: ${ORDER_TRUSTSTORE_PASSWORD}
```

```java
import feign.Client;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.annotation.Bean;

public class ProductFeignTlsConfig {

    @Bean
    public Client productFeignClient(SslBundles sslBundles) {
        SSLContext sslContext = sslBundles
                .getBundle("order")
                .createSslContext();

        return new Client.Default(
                sslContext.getSocketFactory(),
                HttpsURLConnection.getDefaultHostnameVerifier()
        );
    }
}
```

Bu sınıf sadece Product Feign client konfigürasyonu olarak verilir; genel component scan'e dahil edilmez.
Mevcut Authorization header ve ortam değişkeni korunur:

```java
@FeignClient(
        name = "product",
        url = "${PRODUCT_URL}",
        configuration = ProductFeignTlsConfig.class
)
public interface ProductClient {

    @GetMapping("/internal/products/{id}")
    ProductResponse get(
            @PathVariable("id") long id,
            @RequestHeader("Authorization") String authorization
    );
}
```

mTLS kullanılırken `PRODUCT_URL=https://product-service:8443` ayarlanır. Sertifikalar uygulama image'ına
ve Git'e konmaz; Docker read-only mount ve ayrı parolalar kullanılır. Sertifika üretimi Java'nın resmi
`keytool` CLI'siyle yapılabilir; özel bootstrap scripti gerekmez.

Product'ın ana portu mTLS'e geçirilirse Gateway'in Product bağlantısı da istemci sertifikası gerektirir.
Prometheus scrape ve healthcheck için ayrı, korunan management portu veya uygun TLS ayarları gerekir.
Sertifika zinciri, hostname verification, JWT ve yetkilendirme korunmalıdır.
Geçerli istemci sertifikasıyla başarı ve sertifikasız/güvenilmeyen sertifikayla bağlantı reddi test edilmeden
mTLS tamamlandı denmez.

Referans: [Spring Boot 3.4 SSL bundles](https://docs.spring.io/spring-boot/3.4/reference/features/ssl.html),
[Spring Cloud OpenFeign](https://docs.spring.io/spring-cloud-openfeign/reference/spring-cloud-openfeign.html).

## Operasyon ve hata kurtarma

- Mevcut kurulumdan geçişte `docker compose stop api-gateway order-service product-service payment-service user-service` ardından `git pull` ve `docker compose up -d --build` kullan. Flyway migration'ları verileri korur. Keycloak CLI adımlarını tekrarlama; volume silme.
- Kafka volume izinleri doğrudan `chown` ile düzeltilir. Postgres, Redis, Kafka ve uygulama healthcheck'leri Compose `CMD` kullanır. `docker compose ps` ile kontrol et.
- MVC servislerinde RFC 9457 ProblemDetail desteği etkin; Gateway/Spring Security 401/403 hata gövdeleri henüz ortak sözleşmeye taşınmadı.
- DLT incelemesi, örneğin Order Service için doğrudan Kafka CLI ile yapılır:

```text
docker compose exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --list
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic order-events.order-service.DLT --from-beginning --max-messages 10 --timeout-ms 10000 --property print.key=true
```

DLT kayıtlarını körlemesine geri yayınlama; event payload/key ve hata nedenini incele. Saga recovery sadece bilinen order event zincirini tekrar sürer. Recovery denemeleri dolarsa Prometheus `saga_recovery_exhausted` alarmı ve DB kayıtlarıyla incele. DLT kayıtları otomatik silinmez.

## Deneyler

1. İsteğe bağlı otomatik test (başlatma için gerekmez): `python scripts/smoke.py` – success, duplicate key, failed payment ve stock compensation.
2. `docker compose stop kafka` ardından sipariş gönder; order DB outbox tablosunda pending satırları incele. `docker compose start kafka` ile recovery.
3. `docker compose stop product-service` ile order circuit breaker; aynı endpoint'e yeni idempotency key'lerle istek gönder. Sonra start.
4. `docker compose stop redis` ile product cache fallback (gateway order limiter ayrı etkilenir). Yeniden başlat.
5. Jaeger'da api-gateway trace'ini aç; HTTP, JDBC, Kafka ve outbox.publish span'larını incele. Grafana Explore Loki: service_name etiketiyle logları bul.
6. PromQL: `sum(rate(http_server_requests_seconds_count[1m])) by (application)`, `sum(rate(catalog_cache_requests_total[1m])) by (result)`, `hikaricp_connections_active`, `jvm_memory_used_bytes`.
7. `mvn verify`: unit test, WireMock HTTP hata/timeout ve Circuit Breaker testi, Docker varsa PostgreSQL concurrent stock ve Redis lease/fencing Testcontainers testleri. CI integration testlerin skip edilmediğini doğrular.
8. DB: `docker compose exec order-db psql -U lab -d orderdb`, `select * from outbox order by created_at desc;`, `explain analyze select * from order_view where status='CONFIRMED';`.

## JMeter performans testi (isteğe bağlı)

`performance/catalog-load.jmx` Gateway üzerinden katalog okuma yükünü test eder; sipariş/ödeme oluşturmaz.
Apache JMeter 5.6.3 ve Java kuruluysa Windows terminalinden resmi JMeter CLI çalıştırılabilir.
Önce User Service login ile geçerli USER access token al; TOKEN_HERE yerine geçici token'ı yaz:

```text
jmeter -n -t performance/catalog-load.jmx -JaccessToken=TOKEN_HERE -Jthreads=10 -Jramp=5 -Jduration=30 -l catalog-results.jtl -e -o catalog-report
```

Token komut geçmişinde görünebilir; yalnızca yerel demo hesabı kullan. Test başlamadan token'ın yeterli süre geçerli olduğundan emin ol. Her çalıştırmada yeni rapor klasörü kullan. JMeter raporunda p95/p99, throughput ve hata oranına, Prometheus/Grafana'da HTTP latency, cache hit/miss ve DB pool saturation değerlerine bak. Bu yük planı CI'da performans SLA doğrulaması olarak çalıştırılmıyor.

## GitLab

GitHub reposunu GitLab'e import et veya mirror kur. İlk deploy öncesinde hedef Docker host'ta yukarıdaki Keycloak CLI kurulumunu bir kez tamamla (mevcut realm varsa yeniden oluşturma). Container Registry aç, Docker-in-Docker çalıştırabilen privileged runner ile image job'larını, ayrı güvenilir Docker host'ta `lab-shell` tag'li shell runner ile manuel deploy job'ını çalıştır. Shell runner Bash, Python 3, curl, Docker Compose v2 gerektirir. Pipeline commit SHA tag'iyle 5 image üretir ve deploy eder. Deployment loopback'te kalır; uzaktan erişim için SSH tunnel veya güvenli reverse proxy gerekir. Önceki commit SHA ile IMAGE_TAG değiştirip compose pull/up yaparak app rollback denenebilir; DB migration rollback otomatik değildir. GitLab runner kurulumu ve gerçek deployment yapılmadı.

## Kapsam ve sonraki laboratuvarlar

Mevcut: dört business service + gateway, DB, Kafka, outbox, Saga, CQRS-lite, Redis, Keycloak, Resilience4j, OTel, Jaeger, Loki, Prometheus, Grafana, GitLab pipeline taslağı.
Sonraki: Debezium CDC, full CQRS async projection, ArchUnit, tail sampling, genişletilmiş failure testleri, Alertmanager, güvenli CI/deploy. CI ayrıca iki kullanıcı izolasyonu, Kafka kesintisi ve stale Saga replay testlerini çalıştırır. `python scripts/smoke.py --recovery` sadece atılabilir test DB'sinde çalıştırılmalıdır; test bilinçli olarak sipariş durumunu değiştirir.
Her push için GitHub Actions Microservices CI Maven, Testcontainers, Compose ve smoke testlerini çalıştırır. En güncel commit için Actions sonucunu kontrol edin; bu bir production-ready sistem değildir.



## Bağımsız JPA eğitim servisi

`jpa-lab-service` kendi PostgreSQL veritabanı ve ayrı Compose projesiyle çalışır. Mevcut Gateway, Keycloak CLI,
Kafka, Redis ve business servislerden bağımsızdır. Ayrıntılar, ilişkiler ve API örnekleri:
[jpa-lab-service/README.md](jpa-lab-service/README.md).
