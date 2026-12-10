---
applyTo: "{Dockerfile,**/Dockerfile,docker-compose.yml,compose.yml,compose.yaml,**/compose*.yml,**/compose*.yaml,src/main/resources/application*.yml,src/main/resources/application*.yaml,src/main/resources/application*.properties,.env*,**/.env*}"
---

# 60 - Docker / Deploy / Operations Rule

## 1. Inspect before assuming

The supplied QLSanPham ZIP did not include Dockerfile/Compose files. First inspect the actual repository. Do not claim Docker is configured until files build and containers run.

Current technology context: Java 21, Spring Boot 4.0.1, SQL Server JDBC, Redis dependency, Thymeleaf. A local SQL Server may run outside Docker; Compose can optionally orchestrate backend, SQL Server and Redis if that matches the user's environment.

## 2. Configuration and secrets

- Externalize DB URL, username/password, Redis host/port/password, active profile and other environment-specific values.
- Commit `.env.example` with placeholders only; keep real `.env` out of Git.
- Do not print secrets in logs or reports.
- Review both `application.yml` and `application.properties`; remove duplicate/conflicting settings only after checking precedence and behavior.
- Separate development and deployment settings deliberately; do not blindly disable Thymeleaf cache or enable verbose SQL in production.
- Use least-privilege DB credentials; avoid `sa` for application runtime where feasible.

## 3. Container design

- Prefer reproducible multi-stage build when useful; use a Java 21 runtime compatible with built artifact.
- Do not run as root unless justified.
- Use named volumes for persistent SQL Server data; understand Redis persistence requirements based on whether Redis is disposable cache or durable state.
- Use private internal networks for DB/Redis; publish only required ports.
- Configure health checks and startup readiness. `depends_on` alone may not mean service is ready.
- Configure restart policy, resource limits only when justified by target environment.
- Do not put secrets in Dockerfile layers or image build args.
- Do not destroy volumes or reset database while debugging without explicit approval.

## 4. SQL Server and Redis runtime

- Use service DNS names from containers, not `localhost`, for container-to-container connections.
- Distinguish host-run backend config from container-run backend config.
- Verify SQL Server license/EULA acceptance and required environment variables for the selected image.
- Verify SQL Server readiness before app starts; ensure database creation/migration strategy is explicit.
- Redis should be reachable only on intended network; configure auth if exposed beyond isolated local dev network.
- If Redis is only cache, define behavior when it is empty/lost. If it stores reservation state, persistence/recovery requirements are different and must be documented.

## 5. Verification

Run relevant commands only if files/tooling exist:

```bash
docker compose config
docker compose build
docker compose up -d
docker compose ps
docker compose logs --tail=200
```

Do not report `docker compose config PASS` if command was not run. Do not claim deployment verified from a successful image build alone. Record container health, application startup, DB connectivity and a representative API/UI smoke test.
