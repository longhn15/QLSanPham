---
applyTo: "{src/main/java/**/entity/**/*.java,src/main/java/**/repository/**/*.java,src/main/resources/**/*.sql,src/main/resources/application*.yml,src/main/resources/application*.yaml,src/main/resources/application*.properties}"
---

# 30 - Database / SQL Server / JPA Rule

## 1. Database context

Source snapshot uses Microsoft SQL Server through `mssql-jdbc` and Spring Data JPA/Hibernate. Do not replace SQL Server or assume MySQL syntax.

Before changing persistence, inspect:
- Entity mappings and owning side of relationships.
- Repository derived queries, JPQL/native SQL.
- Actual schema/migration scripts and database constraints available in repo.
- `application.yml` AND `application.properties` (both exist in supplied snapshot and contain overlapping datasource/JPA settings).
- Existing data and callers that depend on field names/statuses.

Do not assume the source ZIP contains the complete live database schema.

## 2. Entity mapping

- Keep relationship ownership, `mappedBy`, cascade and fetch strategy explicit and justified.
- Avoid `CascadeType.ALL`/`REMOVE` on relationships where deleting a parent could erase historical order data.
- Avoid Lombok `@Data` on bidirectional JPA entities because generated `toString/equals/hashCode` can recurse or trigger lazy loading.
- Avoid returning Entity directly from REST endpoints.
- Use `LAZY` for associations by default where appropriate; fetch required data intentionally via DTO projection, `@EntityGraph`, join fetch or query.
- Do not access lazy relationships outside transaction accidentally.
- Consider snapshot fields in OrderDetail (e.g. product name/price at purchase) so order history remains meaningful after catalog edits. Do not add columns without migration/backward-compatibility analysis.

## 3. SQL Server correctness

- Use SQL Server-compatible types, identity/sequence behavior, pagination and locking syntax.
- Validate generated SQL for SQL Server; do not copy MySQL-only syntax such as `ON DUPLICATE KEY UPDATE`.
- Use database constraints for invariants that must survive concurrent requests: unique keys, not-null, foreign keys, check constraints where suitable.
- Use `BigDecimal`/DECIMAL for currency; choose precision/scale intentionally.
- Add indexes based on actual query filters, joins and sort patterns, not speculation.
- Review execution plan and row counts for performance-sensitive queries.

## 4. Repository and query design

- Keep data access in Repository/DAO layer.
- Avoid N+1; verify with SQL logging/test and use focused fetch strategies.
- Paginate potentially large result sets.
- Avoid loading all records to filter/sort in Java when SQL can do it safely.
- Avoid broad native query unless needed; bind parameters, never concatenate untrusted input into SQL.
- Ensure query filters include ownership/tenant scope where relevant.

## 5. Transactions and concurrency

- A database transaction protects only participating database operations; it does not automatically include Redis/WebSocket/external systems.
- Understand isolation level and lock scope before changing it.
- For stock decrement, use a conditional atomic update (e.g. update stock only where stock >= requested quantity) or a correctly implemented lock strategy; verify affected row count.
- Ensure order creation, order details, stock changes and cart cleanup commit/rollback according to one documented business flow.
- Handle optimistic locking conflicts explicitly; do not blindly retry non-idempotent operations.
- Prevent duplicate order/stock restoration on repeated requests or status transitions.

## 6. Migration and configuration safety

- Never rely on `ddl-auto=update` as a production migration strategy.
- Prefer an explicit migration tool (Flyway/Liquibase) only after confirming project setup and migration baseline; do not introduce it without task scope.
- Never drop/truncate/recreate tables or alter existing data destructively without explicit approval and backup/rollback plan.
- If both YAML and properties configure the same keys, identify which source wins in the active Spring Boot config loading order and remove duplication only as an explicit, tested change.
- Do not commit credentials. Use environment variables/secrets and document required variable names.

## 7. Verification

- Run compile/tests relevant to changed mappings and repositories.
- Integration tests should use a compatible SQL Server environment when SQL Server-specific behavior matters; do not claim H2 proves SQL Server semantics.
- For schema changes, report migration, backup, rollback and existing-data impact.
