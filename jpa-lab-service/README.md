# JPA Lab Service

Java 21, Spring Boot 3.4, Spring Data JPA, Hibernate, PostgreSQL 16, Flyway.
Klasik controller → service → repository → entity. Bu servis yalnızca yerel eğitim için, kimlik doğrulamasız,
loopback'e bağlıdır; production'a doğrudan açılmaz. Mevcut mikroservislerin DB'lerine, Gateway, Keycloak, Kafka veya Redis'e bağlanmaz.

## Çalıştırma (repo kökünden, Windows CMD / PowerShell)

Önce mevcut Docker portlarını `docker ps -a` ile kontrol et. Varsayılan 28280 doluysa
`JPA_LAB_PORT` ortam değişkenini boş bir porta ayarla.

```text
docker compose -f jpa-lab-service/compose.yaml up -d --build
docker compose -f jpa-lab-service/compose.yaml ps
docker compose -f jpa-lab-service/compose.yaml logs -f jpa-lab-service
```

- Swagger UI: http://localhost:28280/swagger-ui/index.html
- Health: http://localhost:28280/actuator/health
- Prometheus metrikleri: http://localhost:28280/actuator/prometheus (ayrı bir Prometheus kurulumu gerekmez).
- DB CLI: `docker compose -f jpa-lab-service/compose.yaml exec jpa-lab-db psql -U lab -d jpalab`

Durdurma: `docker compose -f jpa-lab-service/compose.yaml stop`.
Normal güncellemede aynı up komutu yeterli; volume silme. DB yalnızca loopback'te 25432 portundan
açılır (`JPA_DB_PORT` ile değiştirilebilir).
Keycloak CLI komutlarına veya diğer Compose projesine ihtiyaç yoktur.

## Şema

| İlişki | JPA | Foreign key |
| --- | --- | --- |
| Publisher -> Book | OneToMany / ManyToOne | books.publisher_id |
| Book -> Author | ManyToMany | book_authors.book_id, author_id (bileşik PK) |
| Member -> MemberProfile | OneToOne | members.profile_id (UNIQUE, NOT NULL) |
| Member -> Loan | OneToMany / ManyToOne | loans.member_id |
| Book -> Loan | ManyToOne (Loan tarafı) | loans.book_id |

V1 tabloları, FK/index/unique/check constraint'leri oluşturur. V2 yalnızca ilk migration'da örnek veri
ekler: 10 yayınevi, 30 yazar, 100 kitap (iki yazar/kitap), 20 üye/profil, 20 aktif ve 20 iade edilmiş ödünç kayıt.
İlk 20 kitabın kullanılabilir stoku 4, diğerlerinin 5. Sequence değerleri seed sonrasında güncellenir.
Kitap ISBN ve üye email tekil; aktif üye-kitap kredisi PostgreSQL partial unique index ile tekil.
Her ödünç alma veya iade ile stok aynı DB transaction'ında güncellenir.

## API (base: /api/library)

| Method | Endpoint | İşlem |
| --- | --- | --- |
| GET / POST | /publishers | Liste / oluştur |
| GET / POST | /authors | Liste / oluştur |
| GET / POST | /books | Sayfalı detay listesi / oluştur |
| GET | /books/{id} | Kitap detayı |
| PUT | /books/{id}/title | Dirty checking ile başlık değiştir |
| GET / POST | /members | Sayfalı profil listesi / oluştur |
| GET | /members/{id} | Profil detayı |
| PUT | /members/{id}/profile | Profil güncelle |
| GET / POST | /loans | Sayfalı liste / ödünç al |
| PUT | /loans/{id}/return | İade (tekrar çağrı stok artırmaz) |

Liste parametreleri: page=0, size=20 (en çok 100), id ASC. Response DTO'ları entity döndürmez.
Swagger ile POST /books örneği:

```json
{
  "title": "Java Persistence",
  "isbn": "9781111111111",
  "publisherId": 1,
  "authorIds": [1, 2],
  "totalCopies": 3
}
```

POST /members örneği:

```json
{
  "name": "Test Member",
  "email": "test@example.invalid",
  "phone": "5551234567",
  "address": "Test address"
}
```

POST /loans örneği:

```json
{
  "memberId": 1,
  "bookId": 50
}
```

GET örneği: `curl.exe "http://localhost:28280/api/library/books?page=0&size=20"`.

## Başlangıç davranışı (hatasız baseline hedefi)

- Tüm ilişkiler açıkça LAZY, open-in-view false. Member -> Profile cascade persist, diğerlerinde ortak entity'lere
  cascade remove yok. DTO dönüşümü transaction içinde.
- CatalogService kitap listesinde önce ID sayfası, ardından publisher ve authors fetch join; sıralama korunur.
  Dolu bir 20'lik sayfa için 3 SQL statement hedeflenir (ID sayfası, count, detay). Son sayfada count atlanabilir.
  Collection fetch join üzerine doğrudan pagination yapılması Hibernate ayarı ile engellenir.
- Member ve Loan sayfalarında to-one EntityGraph; count sorgusu ayrı.
- Sınıf düzeyinde readOnly transaction, yazma metotlarında normal transaction. Stok ve loan insert/return atomik.
- Pessimistic book lock ile son stokta yarış engellenir; return işlemi önce loan sonra book lock alır.
  Book @Version ile stale entity update kontrolü; başlık update dirty checking gösterir.
- Hibernate SQL log ve statistics yerel eğitim için varsayılan açık; bind parametre logu kapalı.
  `JPA_SQL_LOG=OFF` ve `JPA_STATISTICS=false` ortam değişkenleriyle kapatılabilir.

Daha sonra kullanıcı istediğinde N+1, fetch join, EntityGraph, batch fetch, DTO projection, lazy initialization,
transaction propagation/isolation, rollback rules, self-invocation, dirty checking, locking, indeks ve code review
senaryolarını bu temel üzerinden ayrı ayrı çalışabiliriz. Kasıtlı hatalar henüz eklenmedi.

## Test

Docker çalışıyorken repo kökünden `mvn -B -pl jpa-lab-service -am verify`. Testcontainers ayrı PostgreSQL kullanır;
normal lab DB'sine dokunmaz. LibraryIntegrationTest SQL sayısı, rollback, stok yarışı, cascade/dirty checking,
idempotent iade ve HTTP validation testlerini içerir.
