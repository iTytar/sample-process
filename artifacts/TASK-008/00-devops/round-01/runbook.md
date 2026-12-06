# Runbook — порядок запуска локального стенда (TASK-008, DEC-011)

Порядок сборки и запуска полного стека: `kafka` + `process-model` + `process-engine` + `process-gateway`.

## 1. Сборка образов сервисов (Jib)

Каждый образ собирается в своём модуле из корня проекта. Порт/приложение поднимаются из пружинных модулей.

```bash
./mvnw -pl process-model jib:dockerBuild
./mvnw -pl process-engine jib:dockerBuild
./mvnw -pl process-gateway jib:dockerBuild
```

Образы именуются `net.tyt.process/process-<service>:0.0.1-SNAPSHOT` (совпадает с `${PROJECT_GROUP}/${PROJECT_VERSION}` в docker-compose). Образы должны существовать **до** `docker compose up`.

## 2. Запуск всего стенда

```bash
set -a && . ./.env && set +a    # подхватить переопределения из .env (опционально, если он создан)
docker compose up -d
```

Проверка:

```bash
docker compose ps               # все сервисы должны быть running/healthy
docker compose logs -f kafka    # брокер готов (KafkaRaftServer startup)
```

## 3. Порядок готовности внутри стека

- `kafka` → `process-model` (consumer) и `process-engine` (producer): `depends_on: kafka: {condition: service_healthy}` — consumer/producer стартуют только после того, как брокер поднялся **и** прошёл `healthcheck`.
- `process-model` и `process-engine` → `process-gateway`: `depends_on: process-model: service_healthy`, `process-engine: service_started`.

## 4. Адреса сервисов

| Сервис | Внутри сети compose | Наружу |
|---|---|---|
| Kafka | `kafka:29092` (INTERNAL) | `localhost:9092` (EXTERNAL) |
| process-model | `process-model:8081` | `localhost:8081` |
| process-engine | `process-engine:8082` | `localhost:8082` |
| process-gateway | `process-gateway:8080` | `localhost:8080` |

## 5. Проверка подключения consumer к Kafka (DEC-011)

Если раньше процесс обновлялся из событий движка, а теперь нет — в первую очередь проверь `KAFKA_BOOTSTRAP_SERVERS` у `process-model`:

```bash
docker compose exec process-model env | grep KAFKA_BOOTSTRAP_SERVERS   # должно быть kafka:29092
docker compose logs process-model | grep -i kafka                       # consumer должен подключиться к kafka:29092
```

При запуске **с хоста** (вне контейнера, `./mvnw spring-boot:run`) используется дефолт `localhost:9092` из `application.yml` — это корректно для хоста.

## 6. Остановка

```bash
docker compose down
```

Данные остаются в `./.data/` (DEC-001) и переживают `down/up`; `down` без `-v` не удаляет bind-mount `.data/`.
