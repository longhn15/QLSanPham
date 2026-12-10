---
applyTo: "{src/main/java/**/config/Redis*.java,src/main/java/**/service/**/*Redis*.java,src/main/java/**/*Cache*.java,src/main/resources/application*.yml,src/main/resources/application*.properties}"
---

# 40 - Redis / Cache Rule

## 1. Current source status

The supplied source includes `spring-boot-starter-data-redis`, a currently empty `RedisConfig`, and a `RedisService` whose implementation is commented out. Do not describe Redis as implemented until a real connection and business path are present and tested. Re-check current workspace before each task.

## 2. Start with a cache use case

Before adding Redis, answer:
- Which data is read frequently and changes relatively infrequently?
- Which source is authoritative (SQL Server or Redis)?
- What stale-data window is acceptable?
- What is the cache key and its version/tenant scope?
- What invalidates the cache?
- What happens when Redis is unavailable?

For ordinary product/catalog reads, Cache-Aside is a reasonable candidate if measurement supports it:
1. Read cache.
2. On miss, read SQL Server.
3. Populate cache with bounded TTL.
4. Return data.
5. On update/delete, invalidate or refresh affected keys after DB commit.

Do not cache every query by default.

## 3. Key, value and TTL design

- Use namespaced, predictable keys, e.g. `product:{id}:v1`; adapt to actual domain and query parameters.
- Include filters/sort/page in list cache keys if caching paginated results.
- Avoid caching JPA Entity graphs or lazy proxies directly; prefer stable DTO/serialization format.
- Define TTL and memory policy; avoid unbounded keys and oversized values.
- Consider cache stampede for hot keys only when relevant; use locking/request coalescing carefully.
- Never cache passwords, session secrets or sensitive user-specific data without a justified security design.

## 4. Invalidation and consistency

- Database remains source of truth for product price and stock unless an explicitly designed inventory architecture says otherwise.
- Invalidate/update cache after successful DB commit, not before commit.
- Cover create/update/delete/category changes and all dependent list/detail keys.
- Document acceptable staleness and race conditions.
- A cache hit must never bypass authorization or ownership checks.
- Do not let stale cached price determine checkout amount.

## 5. Redis versus inventory/Flash Sale

Cache and stock coordination are different problems.
- Cache-Aside improves read latency; it does not guarantee stock correctness.
- `DECR` followed by increment compensation is not a complete distributed inventory transaction: process crash, duplicate request, timeout and DB failure can desynchronize stock.
- If Redis participates in stock reservation, define reservation ID/idempotency, expiry, atomic Lua/script or transaction semantics, DB reconciliation, cancellation/expiry release, retry and recovery.
- Never oversell: final reservation/decrement must be atomic and verified.
- Do not add Redis lock or distributed lock without proving why a database-level atomic update/lock is insufficient.

## 6. Failure behavior and operations

- Set connect/read timeout and bounded retry policy; avoid retry storms.
- Decide fail-open vs fail-closed per use case. Catalog cache can often fall back to DB; inventory reservation may need fail-closed.
- Do not swallow Redis errors silently; log key context without logging sensitive values.
- Configure credentials/network access securely; Redis should not be publicly exposed.
- Monitor hit/miss, latency, memory, evictions and connection failures when operational tooling exists.

## 7. Verification

Test cache miss, hit, TTL expiry, update/delete invalidation, concurrent reads/writes and Redis unavailable behavior. Verify SQL query count or latency before claiming performance improvement. Report measured method and environment; do not invent percentages.
