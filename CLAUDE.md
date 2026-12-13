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

## Keycloak

Keycloak kendi PostgreSQL container'ını (`keycloak-db`) ve `keycloak-db-data` volume'unu kullanır.
Normal istemci User Service register/login/refresh endpoint'lerini Gateway üzerinden çağırır; User DB'de parola tutma.
Eski H2 volume'unu silme, migration otomatik değildir. Lab direct grant yalnızca yerel API deneyi içindir; production için Authorization Code + PKCE/BFF.

User Service kendi PostgreSQL'ini kullanır; kayıt Keycloak Admin REST API üzerinden ve sınırlı service account ile yapılır.
User DB'de parola tutulmaz; profil işlemleri JWT sub ile yetkilendirilir.
Register profil + Keycloak token'larını, login/refresh yalnız token'ları döndürür.
Keycloak realm USER default, ADMIN yalnız yönetici ataması. JWT realm_access.roles -> ROLE_*; ürün PUT ADMIN.
Gateway, User ve Product Service rol kontrolü yapar. Mevcut realm için doğrudan `docker compose exec keycloak /opt/keycloak/bin/kcadm.sh` komutlarını kullan; README'deki mevcut realm yönergelerine bak.
Windows CMD/PowerShell uyumu zorunlu: başlatma ve yönetim için yalnızca resmi Docker/Keycloak CLI kullan. Python/PowerShell/Bash sarmalayıcı veya özel başlatma scripti oluşturma. Python yalnızca isteğe bağlı CI testlerinde kullanılabilir.
Keycloak native CLI yalnız Docker Linux container içinde çağrılır.

## Doğrulama (CI/test, normal başlatma için gerekli değil)

`mvn -B verify`, ardından `docker compose up -d --build` ve `python scripts/smoke.py` ve `python scripts/keycloak_smoke.py` ve `python scripts/user_smoke.py`. CI Keycloak kalıcılığını ayrıca `--recreate` ile doğrular.
