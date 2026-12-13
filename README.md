# Java Learning – Microservices Lab

Java 21 / Spring Boot 3.4 / Maven / Docker Compose. Kubernetes, Istio, Eureka yok.
Bu bir eğitim ortamıdır; gerçek ödeme, HA veya güvenli internet deployment'ı değildir.

## Başlat

```bash
git clone https://github.com/onurclaude/java-learning.git
cd java-learning
docker compose up -d --build
docker compose ps
python scripts/smoke.py
```

Docker Desktop / Compose v2 yeterlidir. Test ve mevcut realm konfigürasyonu için Python 3 gerekir; Windows CMD veya PowerShell desteklenir, WSL/Git Bash gerekmez.
İlk build internetten image ve dependency indirir. Uygulamalar 28080 gateway dışında host'a açılmaz; bütün yayınlanan portlar loopback'e bağlı.
Docker'a yaklaşık 8–12 GB RAM ayırmak iyi bir başlangıçtır.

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
Uygulama rolleri USER ve ADMIN'dir. Tenant bazlı ve kullanıcıya ait sipariş izolasyonu henüz uygulanmadı; internete açmayın.

### Mevcut kurulumdan PostgreSQL'e geçiş

```bash
git pull
docker compose up -d --build
```

Eski Keycloak H2 verileri `keycloak-data` volume'unda bırakılır; otomatik olarak PostgreSQL'e taşınmaz.
Yeni PostgreSQL ilk açılışta `realm.json` içeriğiyle başlar. Önceden oluşturulmuş H2 kullanıcılarını korumak gerekiyorsa
Keycloak realm export/import ile ayrıca taşı; eski volume'u silme. Var olan PostgreSQL realm'lerinde startup import
mevcut realm'i üzerine yazmaz; Admin Console > Realm settings > Login > User registration ayarını kontrol et.
`docker compose down -v` tüm DB volume'larını siler; normal durdurmada `docker compose down` kullan.

### Kayıt ve kalıcılık testi

```bash
python scripts/keycloak_smoke.py
```

CI ayrıca `python scripts/keycloak_smoke.py --recreate` çalıştırır: gerçek kayıt formunu doldurur,
yeni kullanıcıyla JWT alır, Gateway'e erişir, PostgreSQL'de kullanıcı kaydını doğrular ve Keycloak container'ını
yeniden oluşturarak aynı hesabın devam ettiğini test eder. `--recreate` yalnızca test ortamında kullanılmalıdır.

## User Service

`user-service` kendi PostgreSQL veritabanına (`user-db`, `user-data`) sahiptir.
Normal uygulama istemcisi Keycloak'a doğrudan gitmez. Kayıt, giriş ve token yenileme Gateway üzerinden yapılır.

```bash
curl -X POST http://localhost:28080/api/users/register \
  -H 'Content-Type: application/json' \
  -d '{"username":"onur-demo","email":"onur@example.invalid","firstName":"Onur","lastName":"Demo","password":"DemoPassword123!"}'
```

User Service, Keycloak Admin REST API üzerinden confidential service account (client credentials)
ile identity oluşturur; Keycloak UUID'sini kendi profil tablosunda primary key olarak saklar.
Parola yalnızca Keycloak'a gönderilir, User DB'de tutulmaz. Master admin yalnızca yerel konfigürasyon CLI'sinde
kullanılır; User Service'in yetkisi realm-management/manage-users ile sınırlıdır.
İlk kurulum realm.json ile yapılır; mevcut realm konfigürasyonu için portable CLI kullanılır.
Yerel secret varsayılanı sadece lab içindir.

Kayıt başarılı olduğunda HTTP 201 ile mevcut profil alanlarına ek olarak `access_token`, `refresh_token`,
`token_type`, `expires_in` ve `refresh_expires_in` döner. Ayrı giriş isteği gerekmez.
Kayıt tamamlanıp token üretimi başarısız olursa hesap korunur; HTTP 503 sonrası login endpoint'i tekrar denenebilir.

```bash
# Login (önceden kayıtlı kullanıcılar dahil)
curl -X POST http://localhost:28080/api/users/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"onur-demo","password":"DemoPassword123!"}'

# Refresh (önceki cevaptaki refresh_token ile)
curl -X POST http://localhost:28080/api/users/refresh \
  -H 'Content-Type: application/json' \
  -d '{"refresh_token":"REFRESH_TOKEN"}'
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
Belirsiz timeout veya başarısız telafi durumları loglanır; otomatik reconciliation henüz yok.
Hesap silmede önce Keycloak sonra profil silinir; iki DB arasında atomik transaction yoktur.
Silinmiş hesabın daha önce alınmış JWT'si diğer servislerde süresi dolana kadar geçerli olabilir.
Auth rate limit, e-posta doğrulama, API audience ve tenant yetkilendirmesi production için ayrıca gereklidir.

`python scripts/user_smoke.py`: kayıt token'ı, duplicate/invalid kayıt, anonim erişim reddi, login, refresh, profil,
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

Gateway ve Product Service ürün güncelleme yetkisini ayrı ayrı kontrol eder.
User Service kendi profil erişimini de doğrular. Order/Payment ve internal ürün endpoint'i trusted Docker network
varsayımıyla çalışmaya devam eder; order/payment nesne bazlı yetkilendirme henüz yoktur.

Mevcut kurulumu veritabanlarını silmeden güncelle:

```bash
git pull
docker compose up -d keycloak
python scripts/lab.py configure-keycloak
docker compose up -d --build
```

Konfigürasyon CLI'si mevcut realm'e eksik rolleri ekler. ADMIN vermek için Keycloak Admin Console > lab > Users >
ilgili kullanıcı > Role mapping > Assign role > ADMIN seç. Master realm admin hesabı ile uygulama ADMIN rolü farklıdır.
Alternatif olarak Windows CMD/PowerShell üzerinden:
```
python scripts/lab.py grant-admin onur-demo
python scripts/lab.py revoke-admin onur-demo
```
Rol değişikliğinden sonra yeniden login/refresh ile yeni JWT al. Daha önce üretilen JWT süresi dolana kadar eski
rolleri içerebilir. CI geçici bir kayıtla USER için 403, ADMIN için 204 ve yeni token'da rol iptalini doğrular.
Public API'de rol verme endpoint'i yoktur.

Windows CMD / PowerShell üzerinde mevcut realm'i güncellemek ve servisleri başlatmak için alternatif:
```
python scripts/lab.py start
```
Bu CLI doğrudan `docker compose exec -T keycloak /opt/keycloak/bin/kcadm.sh` çağırır.
`kcadm.sh`, Keycloak'un Linux container içindeki resmi CLI dosyasıdır; host üzerinde Bash çalıştırılmaz.
İlk kurulumda `docker compose up -d --build` realm import ile yeterli olmalıdır.
Python komutu Windows'ta `py`, Linux'ta `python3` olarak da kullanılabilir.
CI smoke testleri Python standard library ile çalışır.

## Sipariş

```bash
TOKEN=$(curl -fsS http://localhost:28080/api/users/login \
 -H 'Content-Type: application/json' -d '{"username":"learner","password":"learner"}' \
 | python3 -c 'import json,sys;print(json.load(sys.stdin)["access_token"])')
curl -H "Authorization: Bearer $TOKEN" http://localhost:28080/api/products/1
curl -X POST http://localhost:28080/api/orders -H "Authorization: Bearer $TOKEN" \
 -H "Content-Type: application/json" -H "Idempotency-Key: order-001" -H "X-Correlation-ID: demo-001" \
 -d '{"productId":1,"quantity":1,"simulateDecline":false}'
# Response 202 + orderId. Replace ID in GET:
curl -H "Authorization: Bearer $TOKEN" http://localhost:28080/api/orders/ID
```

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

- Her servis kendi PostgreSQL'ini kullanır; Flyway migration, HikariCP. SQL atomic stock update, unique key ile idempotency, row lock ile state transition. Para integer minor unit. DB transaction sırasında HTTP çağrısı yapılmaz.
- Klasik Layered Architecture: controller -> service -> repository. İş kuralları, transaction ve Saga state transition service katmanında; model/DTO sadece veri taşır. Feign client, Redis cache, Kafka consumer/producer ve config ayrı paketlerde; Hexagonal port/adapter ve Rich Domain Model yok. Repository'ler doğrudan JdbcTemplate kullanan Spring bileşenleridir. Outbox SQL repository'de, yayınlama messaging katmanındadır.
- Transactional outbox tüm servislerde yerel business transaction ile yazılır; polling relay Kafka ack'ten sonra published_at günceller. Crash aralığında duplicate mümkündür; business idempotency gerekir. Debezium CDC henüz kullanılmıyor.
- CQRS-lite: orders write model, order_view read projection, aynı DB/transaction. Ayrı read DB veya async projection yok.
- Redis cache-aside: immutable olmayan katalog verisi, TTL + jitter, JVM içi striped lock, update sonrası eviction ve DB fallback. Stok DB'den okunur. Çok instance için distributed single-flight yok; failed eviction ve cross-instance race TTL boyunca stale veri bırakabilir.
- TraceID/SpanID OpenTelemetry Java agent ile W3C traceparent; outbox trace context DB'ye yazılır, relay span parent'ını geri yükler. CorrelationID Gateway'de başlar veya geçerli client değeri korunur; Kafka event payload'da taşınır. TraceID ve correlation ID farklı amaç taşır.
- Resilience4j circuit breaker, Feign connect/read timeout, gateway Redis rate limiter (order route), Kafka retry + DLT. Redis gateway limiter için ayrı failure policy yok. Otomatik DLT replay, saga timeout/reconciliation ve real payment recovery henüz yok.
- Observability: agent -> OTel Collector -> Jaeger/Loki; Micrometer -> Prometheus -> Grafana. Sampling local %100; production ayarı değil.
- Security: JWT signature/issuer gateway'de; lab realm password grant yalnızca yerel demo; internal servisler trusted network varsayımıyla çalışır. USER/ADMIN RBAC Gateway, User ve Product servislerinde uygulanır. Tenant authorization, audience validation, mTLS, gerçek secret yönetimi eklenmedi.

## Deneyler

1. `python scripts/smoke.py` – success, duplicate key, failed payment ve stock compensation.
2. `docker compose stop kafka` ardından sipariş gönder; order DB outbox tablosunda pending satırları incele. `docker compose start kafka` ile recovery.
3. `docker compose stop product-service` ile order circuit breaker; aynı endpoint'e yeni idempotency key'lerle istek gönder. Sonra start.
4. `docker compose stop redis` ile product cache fallback (gateway order limiter ayrı etkilenir). Yeniden başlat.
5. Jaeger'da api-gateway trace'ini aç; HTTP, JDBC, Kafka ve outbox.publish span'larını incele. Grafana Explore Loki: service_name etiketiyle logları bul.
6. PromQL: `sum(rate(http_server_requests_seconds_count[1m])) by (application)`, `sum(rate(catalog_cache_requests_total[1m])) by (result)`, `hikaricp_connections_active`, `jvm_memory_used_bytes`.
7. `mvn verify`: OrderService unit test; Docker varsa Testcontainers ile concurrent stock test. Docker yoksa integration test skip edilir.
8. DB: `docker compose exec order-db psql -U lab -d orderdb`, `select * from outbox order by created_at desc;`, `explain analyze select * from order_view where status='CONFIRMED';`.

## GitLab

GitHub reposunu GitLab'e import et veya mirror kur. Container Registry aç, Docker-in-Docker çalıştırabilen privileged runner ile image job'larını, ayrı güvenilir Docker host'ta `lab-shell` tag'li shell runner ile manuel deploy job'ını çalıştır. Shell runner Bash, Python 3, curl, Docker Compose v2 gerektirir. Pipeline commit SHA tag'iyle 5 image üretir ve deploy eder. Deployment loopback'te kalır; uzaktan erişim için SSH tunnel veya güvenli reverse proxy gerekir. Önceki commit SHA ile IMAGE_TAG değiştirip compose pull/up yaparak app rollback denenebilir; DB migration rollback otomatik değildir. GitLab runner kurulumu ve gerçek deployment yapılmadı.

## Kapsam ve sonraki laboratuvarlar

Mevcut: dört business service + gateway, DB, Kafka, outbox, Saga, CQRS-lite, Redis, Keycloak, Resilience4j, OTel, Jaeger, Loki, Prometheus, Grafana, GitLab pipeline taslağı.
Sonraki: Debezium CDC, full CQRS async projection, WireMock, ArchUnit, JMeter load plan, tail sampling, distributed cache locks, integration test genişletme, dashboards/alerts, güvenli CI/deploy.
Her push için GitHub Actions Microservices CI Maven, Testcontainers, Compose ve smoke testlerini çalıştırır. En güncel commit için Actions sonucunu kontrol edin; bu bir production-ready sistem değildir.

