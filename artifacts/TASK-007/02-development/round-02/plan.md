# План: разработчик — TASK-007, 02-development, раунд 02 (REWORK, DEF-001)

- Причина раунда: устранение дефекта **DEF-001** (blocker, AC-07) по решению **DEC-009**.
- Основа: `00-intake/decisions.md` (DEC-009, DEC-010), `01-architecture/design.md` §7.1, `01-architecture/adr/ADR-003`, `03-testing/round-01/defects.md`.
- Зона записи (ограничение менеджера): только `process-gateway/src/main/resources/application.yml` и артефакты `02-development/round-02/`.

## Закрываемая задача

- **DEF-001** (дефект, часть 1 — standalone-конфигурация gateway).

## Порядок

1. В `process-gateway/src/main/resources/application.yml` сменить префикс маршрутов
   `spring.cloud.gateway.routes` → `spring.cloud.gateway.server.webflux.routes`
   (актуальный для Spring Cloud Gateway 2026 / Boot 4.2, DEC-010).
2. Сохранить оба маршрута в прежнем порядке:
   - `process-engine-processes` (`order: -1`, `Path=/api/v1/processes/**` → `http://localhost:8082`) **до** общего;
   - `process-model-api` (`Path=/api/v1/**` → `http://localhost:8081`) **после**.
   (Соответствие design §7.1 / ADR-003 — специфичный маршрут первым, `order: -1`.)
3. Порты `server`, `management` и остальное — **без изменений**.
4. Проверка сборки: `./mvnw -B -pl process-gateway verify`.
5. Обновить артефакты `02-development/round-02/`.

## Затрагиваемые файлы

- `process-gateway/src/main/resources/application.yml`
- `02-development/round-02/{plan,changes,self-check,questions-to-manager,step.json}`

## Вне scope (часть 2, зона devops)

- `gateway-routes.yml` (боевой compose-маршрут `process-engine-processes`) — зона devops;
  НЕ трогается в этом раунде.
- `docker-compose.yml`, `*IT.java`, `01-architecture/**`, `03-testing/**`, `pom.xml` — не изменяются.
