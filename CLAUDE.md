# CLAUDE.md

Java 21 / Spring Boot 3.4 / Maven / Docker Compose ile mikroservis öğrenme projesi. Ayrıntılar `README.md` içinde.

## Mimari: Layered Architecture

Business servisler (`order-service`, `product-service`, `payment-service`) hexagonal (ports & adapters) yapıdan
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

## Doğrulama

`mvn -B verify`, ardından `docker compose up -d --build` ve `bash scripts/smoke.sh`.
