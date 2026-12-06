# Изменения (DONE/READY): TASK-008, раунд 01 — доработка DEC-011

## Проблема (DEC-011)

В корневом `docker-compose.yml` у сервиса `process-model` отсутствовали env `KAFKA_BOOTSTRAP_SERVERS` и `depends_on: kafka`. Consumer process-model использовал дефолт `${KAFKA_BOOTSTRAP_SERVERS:localhost:9092}` из `process-model/src/main/resources/application.yml`, а `localhost:9092` внутри контейнера — сам контейнер → брокер недоступен → события движка (`task-events`) не потреблялись → статус задачи в live-стенде не обновлялся. У `process-engine` env был задан, у `process-model` — нет.

## Что изменено

### `docker-compose.yml` (корень) — единственный изменённый файл

**Сервис `process-model`** — добавлено:
- `environment.KAFKA_BOOTSTRAP_SERVERS: ${KAFKA_BOOTSTRAP_SERVERS:-kafka:29092}` — внутренний адрес брокера (по аналогии с `process-engine`, FR-04/DEC-011).
- `depends_on.kafka: {condition: service_healthy}` — consumer стартует после готовности брокера.

**Шапка файла** — добавлен раздел «Порядок запуска»: сначала `./mvnw -pl <mod> jib:dockerBuild` для `process-model`/`process-engine`/`process-gateway`, затем `docker compose up -d`; пояснён порядок готовности (kafka → model/engine → gateway).

**Без изменений** у `process-model`: `image`, `container_name`, `ports`, `volumes` (`.data/h2`), `healthcheck`, `networks`. Остальные сервисы (`kafka`, `process-engine`, `process-gateway`) не модифицировались.

## Проверки

### YAML-валидность
- `python3 -c "import yaml; yaml.safe_load(...)"` → `YAML OK`.
- `docker compose config --quiet` → `COMPOSE CONFIG OK`.

### Разрешённая конфигурация (`docker compose config`)
У `process-model` резолвится:
```yaml
environment:
  KAFKA_BOOTSTRAP_SERVERS: kafka:29092
depends_on:
  kafka:
    condition: service_healthy
    required: true
```
`services`: `['kafka', 'process-model', 'process-engine', 'process-gateway']` — набор сервисов не изменился.

### Не выполнялось
- `./mvnw -pl <mod> jib:dockerBuild` и `docker compose up -d` — запуск стенда не выполнялся (рабочее окружение ограничено; полный live-стенд поднимает пользователь по `runbook.md`).
- `./mvnw -B verify` — не требовалось: `src/**`, `pom.xml` не изменялись (DEC-011 — только инфраструктура docker-compose).

## Итог сервиса `process-model`

| Параметр | Было | Стало |
|---|---|---|
| `environment.KAFKA_BOOTSTRAP_SERVERS` | отсутствовал | `kafka:29092` (из `${KAFKA_BOOTSTRAP_SERVERS:-kafka:29092}`) |
| `depends_on.kafka` | отсутствовал | `condition: service_healthy` |
| `ports` | `8081:8081` | без изменений |
| `volumes` | `./.data/h2:/app/data/h2` | без изменений |
| `healthcheck` | wget actuator/health | без изменений |
| `networks` | `process-net` | без изменений |

После фикса consumer `process-model` подключается к `kafka:29092` и потребляет `task-events` после готовности брокера → статус задачи обновляется из событий движка (FR-04/AC-04).
