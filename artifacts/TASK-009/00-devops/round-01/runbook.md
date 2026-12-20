# Runbook: TASK-009 (devops, round-01)

Сценарии поднятия/остановки контура для TASK-009. Команды выполняются из корня проекта.

## Полная сборка (фронтенд + backend)

```bash
./mvnw -B verify                       # unit + integration (Java) + npm ci + npm run build (фронт)
```

**Примечание на 2026-12-06:** шаг падает на `npm ci` с `E401 Unable to authenticate ... Sonatype Nexus`
из-за недоступности внутреннего реестра `ppod-npm-trusted` (см. `infra-report.md`, DEC-010).
До восстановления доступа к Nexus полная сборка **не проходит**.

Сборка backend-модулей (всё равно подтягивает `process-ui` через зависимость `process-gateway`):
```bash
./mvnw -B -pl process-engine,process-gateway,process-model -am verify
```

## Сборка образов сервисов (Jib) + поднятие стенда

```bash
# 1) Собрать образы сервисов (Jib dockerBuild). Проект использует docker build, registry не используется.
./mvnw -pl process-model  jib:dockerBuild
./mvnw -pl process-engine jib:dockerBuild
./mvnw -pl process-gateway jib:dockerBuild

# 2) Переопределения окружения (по желанию; docker compose читает .env в корне автоматически)
cp .env.example .env   # и отредактируйте при необходимости

# 3) Поднять стенд
docker compose up -d

# Проверка готовности (healthcheck у process-model, process-engine, process-gateway, kafka)
docker compose ps
```

## Остановка стенда

```bash
# Остановить и удалить контейнеры + сеть process-stack (данные остаются в ./.data/)
docker compose down

# Полная очистка данных стенда (тома/данные) — при необходимости
docker compose down -v
```

## Проверка зелёного окружения

```bash
docker compose config --quiet && echo OK                 # валидация compose-конфига
docker compose ps                                         # статус сервисов
curl -s http://localhost:8080/actuator/health           # gateway
curl -s http://localhost:8082/actuator/health           # engine
curl -s http://localhost:8081/actuator/health           # model
```

## Переменные окружения (`.env.example`)

| Переменная | По умолчанию | Назначение |
|---|---|---|
| `PROJECT_GROUP` | `net.tyt.process` | группа образов сервисов |
| `PROJECT_VERSION` | `0.0.1-SNAPSHOT` | версия/тег образов |
| `KAFKA_IMAGE` | `apache/kafka:3.9.1` | образ брокера Kafka |
| `KAFKA_BOOTSTRAP_SERVERS` | `kafka:29092` | внутренний адрес брокера для сервисов |
| `GATEWAY_PORT` | `8080` | внешний порт gateway |
| `MODEL_PORT` | `8081` | внешний порт process-model |
| `ENGINE_PORT` | `8082` | внешний порт process-engine |
| `KAFKA_EXT_PORT` | `9092` | внешний порт Kafka |

Секретов в `.env.example` нет (NFR-03); `.env` не коммитится.

> Примечание: в проекте нет каталога `docker/` (отдельного TLS-стенда EWS/`ews-tls`/`generate-keystores.sh` в этой задаче не используется) — к TASK-009 стенд только через корневой `docker-compose.yml`.
