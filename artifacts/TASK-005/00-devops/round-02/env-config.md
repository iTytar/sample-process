# Переменные окружения — TASK-005, DEV_OPS, round-02

## Имена образов (Jib) и связка с compose
| Переменная | Default | Использование | Назначение |
|---|---|---|---|
| PROJECT_GROUP | net.tyt.process | ${PROJECT_GROUP} в image: сервисов | группа/реестр образов (совпадает с project.groupId) |
| PROJECT_VERSION | 0.0.1-SNAPSHOT | ${PROJECT_VERSION} в image: сервисов | версия образа (совпадает с project.version) |
| KAFKA_IMAGE | apache/kafka:3.9.1 | kafka.image | образ брокера (KRaft, DEC-002) |
| KAFKA_BOOTSTRAP_SERVERS | kafka:29092 | process-engine.env | внутренний адрес брокера (FR-04) |
| GATEWAY_PORT / MODEL_PORT / ENGINE_PORT / KAFKA_EXT_PORT | 8080 / 8081 / 8082 / 9092 | ports | публикуемые порты наружу (FR-03) |

Итоговые образы сервисов (должны совпадать с `to.image` Jib в POM):
- `net.tyt.process/process-gateway:0.0.1-SNAPSHOT`
- `net.tyt.process/process-model:0.0.1-SNAPSHOT`
- `net.tyt.process/process-engine:0.0.1-SNAPSHOT`

## Связки портов
- 8080 → process-gateway (localhost:8080)
- 8081 → process-model (localhost:8081)
- 8082 → process-engine (localhost:8082)
- 9092 → kafka EXTERNAL (localhost:9092)
- Внутри сети: kafka:29092 (INTERNAL), process-model:8081

## Правила валидации
- Никаких секретов в коммитимых файлах (NFR-03).
- Каталог данных `.data/` (DEC-001), подкаталог на сервис.
- Пути H2 `./data/h2/...` → `/app/data/h2/...` (DEC-004). В Jib-конфиге задан рабочий каталог
  `container.workingDirectory=/app`, поэтому дефолтные пути application.yml раскрываются корректно.
- Образы сервисов не должны собираться через `build:` в compose — только по имени `image:`.
- Base-образ Jib — `azul/zulu-openjdk-alpine:21-jre` (содержит busybox-wget) для рабочего healthcheck.
