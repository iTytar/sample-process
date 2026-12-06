# Инфраструктура: TASK-008, раунд 01 (доработка DEC-011)

## Версии окружения

| Компонент | Версия | Источник |
|---|---|---|
| java | `java -version` | окружение хоста (в контейнерах — JRE 21 через Jib runtime) |
| Maven | Maven Wrapper `./mvnw` | `mvnw` + `.mvn/wrapper/` |
| Docker | `docker` доступен | `/usr/bin/docker` |
| Docker Compose | `2.20.2~astra1` | `docker compose version` |

## Переменные окружения

- Источник — `.env.example` (корень проекта); docker compose автоматически читает `.env`.
- Секретов нет (NFR-04). Все значения — дефолты/переопределения портов и образов.

## Актуальные значения (из `.env.example`)

| Переменная | Значение | Назначение |
|---|---|---|
| `PROJECT_GROUP` | `net.tyt.process` | группа образов Jib |
| `PROJECT_VERSION` | `0.0.1-SNAPSHOT` | версия образов |
| `KAFKA_IMAGE` | `apache/kafka:3.9.1` | образ брокера |
| `KAFKA_BOOTSTRAP_SERVERS` | `kafka:29092` | внутренний адрес брокера для consumer/producer |
| `GATEWAY_PORT` | `8080` | наружный порт gateway |
| `MODEL_PORT` | `8081` | наружный порт process-model |
| `ENGINE_PORT` | `8082` | наружный порт process-engine |
| `KAFKA_EXT_PORT` | `9092` | наружный порт Kafka (EXTERNAL listener) |

## EWS-стенд

`docker-compose.yml` (корень) — локальный стенд стека: `kafka` (KRaft single-node) + `process-model` + `process-engine` + `process-gateway`. TLS-хранилищ/`ews-tls` в этой задаче нет (Кafka — PLAINTEXT, DEC-002). В доработке DEC-011 активность стенда не проверялась запуском (см. ограничения).

## Конфигурация Kafka (из `docker-compose.yml`, брокер)

- Двойной listener: `INTERNAL://0.0.0.0:29092` (для сервисов в сети compose) и `EXTERNAL://0.0.0.0:9092` (наружу, localhost).
- `KAFKA_ADVERTISED_LISTENERS`: `INTERNAL://kafka:29092,EXTERNAL://localhost:9092`.
- Single-node KRaft, без Zookeeper (DEC-002).

## Ограничения окружения

- Запуск всего стенда (`docker compose up -d`) и сборка образов Jib (`./mvnw -pl <mod> jib:dockerBuild`) в этом окружении **не выполнялись** — доступен только `docker compose config` (валидация YAML). Фактический `docker compose up` выполняет пользователь при предъявлении live-стенда; команды и порядок описаны в `runbook.md`.
