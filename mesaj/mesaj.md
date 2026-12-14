# Sorun: Hesap silme bazen 503 dönüyor, CI başarısız

## Durum

- Commit: `9b1f071` (Improve saga recovery, outbox leases, distributed cache, account cleanup and operational tests)
- Başarısız CI çalışması: <https://github.com/onurclaude/java-learning/actions/runs/49172079673>
- Başarısız adım: `User service registration, login, refresh, RBAC, profile and deletion`

## Hata

`scripts/user_smoke.py`:

```
RuntimeError: DELETE http://localhost:28080/api/users/me: expected 204, got 503
```

Aynı çalışmanın Keycloak logu:

```
org.hibernate.StaleObjectStateException: Row was updated or deleted by another transaction
[org.keycloak.models.jpa.entities.UserEntity#6720d2af-5c41-4450-8f8e-a3f4b2eb43d2]
```

## Olası sebep (kod ve loglardan çıkarım, yerelde tekrar üretilmedi)

Aynı kullanıcıyı iki iş aynı anda siliyor:

1. `UserService.delete` önce `users.queueDeletion(id)` çağırıyor. `user_deletions.next_attempt_at` varsayılanı
   `now()` olduğu için kayıt hemen işlenmeye hazır oluyor.
2. `UserService.delete` ardından `completeDeletion(id)` ile Keycloak'tan siliyor.
3. 5 saniyede bir çalışan `UserService.retryDeletions` tam bu arada kaydı görürse aynı kullanıcıyı o da siliyor.
4. Keycloak isteklerden birine hata dönüyor. `KeycloakClient.delete` yalnızca 404'ü başarılı sayıyor, diğer
   hataları 503'e çeviriyor.

Zamanlamaya bağlı olduğu için her çalışmada görülmeyebilir. CI'ı yeniden çalıştırıp geçmesi düzeldiği anlamına gelmez.

## Önerilen düzeltme (uygulanmadı, denenmedi)

- `queueDeletion` içinde `next_attempt_at` değerini ileri al (örneğin `now() + interval '30 seconds'`). Böylece arka plan
  işi yalnızca yarım kalan silmeleri alır. Süre, Keycloak isteklerinin toplam timeout'undan uzun olmalı.
- `pendingDeletions` kayıtları sahiplenmeden okuyor. Birden çok `user-service` instance'ı çalışacaksa outbox'taki gibi
  lease kullan.
- `KeycloakClient.delete` içinde yutulan hatanın HTTP durum kodunu logla. Şu an 503'ün asıl sebebi `user-service`
  logunda görünmüyor. Token veya secret loglanmamalı.

## Henüz doğrulanmayanlar

CI bu adımda durduğu için sonraki adımlar `9b1f071` ve `bf35371` için hiç çalışmadı:

- `python scripts/smoke.py` (sipariş, idempotency, stok iadesi)
- `python scripts/smoke.py --recovery` (Kafka kesintisi ve Saga kurtarma, yalnızca atılabilir test veritabanında)
- Gözlem arayüzlerinin kontrolü

## Doğrulama

1. Silme isteği ile `retryDeletions` işinin çakışmasını kapsayan bir test ekle.
2. Silmenin `204` döndüğünü, kullanıcının Keycloak'tan ve `users` tablosundan kalktığını kontrol et.
3. CI'ın bütün adımlarının geçtiğini doğrula.
