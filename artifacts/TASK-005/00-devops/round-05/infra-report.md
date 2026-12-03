# TASK-005 — Инфраструктурный отчёт (DEV_OPS, round-05)

- TASK: TASK-005
- Шаг: 00-devops, раунд 05 (REWORK по DEF-001/DEF-002)
- Статус: DONE
- Вердикт: READY
- Окружение: Docker 25.0.5, Compose 2.20.2, Astra Linux (доступ к docker ЕСТЬ). Образы сборки не требовались (все на месте).

## Исправлено
### DEF-001 (blocker, AC-03/AC-06) — тома H2 (DEC-009)
- **Причина:** H2 с URL `jdbc:h2:file:./data/h2/<name>` дописывает `.mv.db` к пути → файл создаётся в
  `/app/data/h2/<name>.mv.db` (родительский каталог), а не в смонтированном подкаталоге `/app/data/h2/<name>/`.
  Поэтому `.data/h2/tasks`/`.data/h2/engine` на хосте оставались пустые, `.mv.db` уходил в слой контейнера,
  данные терялись при `down`/`up`.
- **Правка compose:** `process-model` и `process-engine` теперь монтируют РОДИТЕЛЬСКИЙ каталог:
  - `process-model: - ./.data/h2:/app/data/h2`
  - `process-engine: - ./.data/h2:/app/data/h2`
  Старые монтирования на подкаталоги удалены.
- **Проверка:** `.data/h2/` на хосте содержит `tasks.mv.db` (24576 B) и `engine.mv.db` (147456 B).

### DEF-002 (major, AC-05) — маршрут gateway (DEC-010)
- **Причина:** Spring Cloud Gateway 2026 / Boot 4.2 использует префикс маршрутов
  `spring.cloud.gateway.server.webflux.routes` (не `spring.cloud.gateway.routes`). Из-за этого и
  `application.yml`, и env-переопределение `SPRING_CLOUD_GATEWAY_ROUTES_0_*` не регистрировали маршрут —
  gateway отдавал собственный 404.
- **Правка:** добавлен файл `gateway-routes.yml` (корень) с актуальным префиксом; в `process-gateway`
  добавлены `SPRING_CONFIG_ADDITIONAL_LOCATION=/config/gateway-routes.yml` и
  bind-mount `./gateway-routes.yml:/config/gateway-routes.yml:ro`.
- **Проверка:** `curl localhost:8080/api/v1/tasks` → **HTTP 200** с телом модели; через actuator
  `gatewayProperties.routes` маршрут зарегистрирован.

## Результаты проверки (фактические)
| Проверка | Результат |
|---|---|
| `docker compose config` | ✅ валиден |
| `docker compose up -d` → `ps` | ✅ все 4 сервиса Up (healthy) |
| health 8080/8081/8082 | ✅ `{"status":"UP"}` |
| DEF-001: `tasks.mv.db`/`engine.mv.db` в `.data/h2/` | ✅ на хосте, не пустые |
| DEF-001/AC-06: down+up, задача сохранена | ✅ `totalElements:1`, задача `persist-check-5` на месте |
| DEF-002: `curl localhost:8080/api/v1/tasks` | ✅ HTTP 200, тело модели |

## Изменённые/добавленные файлы
- `docker-compose.yml` — тома H2 (model, engine) → родитель `./.data/h2:/app/data/h2`; gateway: env
  `SPRING_CONFIG_ADDITIONAL_LOCATION` + volume `gateway-routes.yml`.
- `gateway-routes.yml` — новый файл (маршрут `/api/v1/**` → process-model, префикс spring.cloud.gateway.server.webflux.routes).
- `00-intake/decisions.md` — DEC-009, DEC-010.

## Очистка окружения (правило 8 AGENTS)
После проверок всё остановлено и удалено: `docker compose down`; контейнеры/сеть/тома отсутствуют
(`docker compose ps -a` пусто, `docker ps -a|grep process` 0, `docker network ls|grep process` 0,
`docker volume ls|grep process` 0). Каталог `./.data/` **сохранён** (DEC-001) — не мусор.
