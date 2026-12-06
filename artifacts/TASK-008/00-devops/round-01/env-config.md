# Переменные окружения: TASK-008, раунд 01 (доработка DEC-011)

## Таблица переменных (`.env.example`)

| Переменная | Default (`.env.example`) | Где используется | Заполнено | Комментарий |
|---|---|---|---|---|
| `PROJECT_GROUP` | `net.tyt.process` | `<image>`, Jib | ✅ | не менять |
| `PROJECT_VERSION` | `0.0.1-SNAPSHOT` | `<image>`, Jib | ✅ | совпадает с `project.version` модулей |
| `KAFKA_IMAGE` | `apache/kafka:3.9.1` | `services.kafka.image` | ✅ | не менять |
| `KAFKA_BOOTSTRAP_SERVERS` | `kafka:29092` | `process-model.environment`, `process-engine.environment` | ✅ | **внутренний** адрес брокера в сети compose — это ключевое значение для DEC-011 |
| `GATEWAY_PORT` | `8080` | `process-gateway.ports` | ✅ | наружный порт |
| `MODEL_PORT` | `8081` | `process-model.ports` | ✅ | наружный порт |
| `ENGINE_PORT` | `8082` | `process-engine.ports` | ✅ | наружный порт |
| `KAFKA_EXT_PORT` | `9092` | `kafka.ports` | ✅ | наружный порт Kafka |

## Правила валидации (из дизайна/решений)

- `KAFKA_BOOTSTRAP_SERVERS` для сервисов в **контейнерах** должен указывать на внутренний адрес брокера `kafka:29092`, а **не** `localhost:9092` — иначе внутри контейнера это будет сам контейнер и брокер недоступен.
- Дефолт в `application.yml` (`${KAFKA_BOOTSTRAP_SERVERS:localhost:9092}`) подходит для запуска **с хоста**, но **не** для контейнера; потому в `docker-compose.yml` env переопределяется на `kafka:29092`.
- Брокер Kafka стартует до потребителей/продюсеров: `depends_on: kafka: service_healthy` у `process-model` и `process-engine`.
- Секретов нет (NFR-04) — `.env.example` и docker-compose не содержат секретов.

## Что изменено (DEC-011)

На `process-model` добавлен env `KAFKA_BOOTSTRAP_SERVERS: ${KAFKA_BOOTSTRAP_SERVERS:-kafka:29092}` и `depends_on: kafka: {condition: service_healthy}`. Раньше переменная у `process-model` отсутствовала — consumer использовал дефолт `localhost:9092` (внутри контейнера недоступен), события движка не потреблялись.
