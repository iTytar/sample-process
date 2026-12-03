# Изменения — TASK-005, DEV_OPS, round-05 (REWORK DEF-001/DEF-002)

## docker-compose.yml
### DEF-001 (DEC-009) — тома H2
- `process-model`: заменить `- ./.data/h2/tasks:/app/data/h2/tasks` → `- ./.data/h2:/app/data/h2`.
- `process-engine`: заменить `- ./.data/h2/engine:/app/data/h2/engine` → `- ./.data/h2:/app/data/h2`.
- Удалены старые монтирования на подкаталоги `tasks`/`engine`.

### DEF-002 (DEC-010) — маршрут gateway
- `process-gateway` `environment`: добавлен `SPRING_CONFIG_ADDITIONAL_LOCATION: /config/gateway-routes.yml`.
- `process-gateway` `volumes`: добавлен `- ./gateway-routes.yml:/config/gateway-routes.yml:ro`.
- (Удалены прежние нерабочие env `SPRING_CLOUD_GATEWAY_ROUTES_0_ID/_URI/_PREDICATES_0`.)

## Новый файл
- `gateway-routes.yml` (корень) — определяет маршрут `process-model-api` `/api/v1/**` → `http://process-model:8081`
  с корректным префиксом `spring.cloud.gateway.server.webflux.routes` (Spring Cloud Gateway 2026 / Boot 4.2).

## НЕ изменено (по ограничениям)
- `src/main/**`, `pom.xml`, существующие `application.yml` — не трогались.
- Jib-конфигурация, `.env.example`, `.dockerignore`, `.gitignore` — не менялись.

## Примечание по исследованию DEF-002
- Краткий вывод: причина — префикс маршрутов `spring.cloud.gateway.server.webflux.routes`, а не
  `spring.cloud.gateway.routes`; env-переопределение индекса `routes[0]` на список не работало.
- Надёжное решение — внешний конфиг-файл через `SPRING_CONFIG_ADDITIONAL_LOCATION` (без правок конфигов приложения).
