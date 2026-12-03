# Переменные окружения — TASK-005, DEV_OPS, round-01

## Таблица
| Переменная | Default | Куда | Назначение |
|---|---|---|---|
| KAFKA_IMAGE | apache/kafka:3.9.1 | kafka.image | образ брокера (KRaft, DEC-002) |
| KAFKA_BOOTSTRAP_SERVERS | kafka:29092 | process-engine.env | внутр. адрес брокера (FR-04) |
| GATEWAY_PORT | 8080 | process-gateway.ports | наружу (FR-03) |
| MODEL_PORT | 8081 | process-model.ports | наружу (FR-03) |
| ENGINE_PORT | 8082 | process-engine.ports | наружу (FR-03) |
| KAFKA_EXT_PORT | 9092 | kafka.ports | наружу (FR-03) |
| SPRING_CLOUD_GATEWAY_ROUTES_0_URI | http://process-model:8081 | process-gateway.env | маршрут к model в сети |

## Связки портов
- 8080 → process-gateway (localhost:8080)
- 8081 → process-model (localhost:8081)
- 8082 → process-engine (localhost:8082)
- 9092 → kafka EXTERNAL (localhost:9092)
- Внутри сети: kafka:29092 (INTERNAL), process-model:8081

## Правила валидации
- Никаких секретов в коммитимых файлах (NFR-03).
- Каталог данных `.data/` (DEC-001), подкаталог на сервис.
- Дефолтные пути H2 `./data/h2/...` → `/app/data/h2/...` (DEC-004).
