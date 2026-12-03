# TASK-005 — Тест-план (03-testing, round-01)

## Цель
Независимая функциональная проверка docker-стенда TASK-005: контур `kafka` + `process-gateway` +
`process-model` + `process-engine` поднимается одной командой, сервисы здоровы, REST-эндпоинты отвечают,
данные попадают в каталог данных `.data/`, данные переживают `down`/`up`.

## Что проверяется (матрица AC → тест)

| Критерий | Тест | Тип | Что проверяем |
|---|---|---|---|
| AC-01 | `docker compose config` | shell/конфиг | Compose-файл валиден, все переменные разрешаются |
| AC-02 | `docker compose up -d` затем `docker compose ps` | e2e/инфра | Все 4 контейнера `Up` и `healthy` |
| AC-03 | `ls -R .data/kafka`, `ls -la .data/h2/tasks`, `ls -la .data/h2/engine` | e2e/данные | Данные Kafka и H2-БД появляются в `.data/<service>/...` |
| AC-04 | `kafka-topics.sh --list/--create` + лог движка | e2e/инфра | Kafka доступна, топик `task-events` доступен/создаётся; engine получает `KAFKA_BOOTSTRAP_SERVERS` |
| AC-05 | `curl :8080/8081/8082/actuator/health`; `curl :8080/` | e2e/API | Health-эндпоинты → `{"status":"UP"}`; gateway отвечает на 8080 |
| AC-06 | POST задачу → `docker compose down` → `up` → GET | e2e/pers | Данные переживают `down`+`up`; данные остаются в `.data/` |
| — | `curl :8080/api/v1/tasks` | e2e/роутинг | Маршрут gateway `/api/v1/**` к process-model |

## Окружение
- Docker 25.0.5~astra1, Docker Compose 2.20.2~astra1.
- Рабочий каталог: `/home/region.cbr.ru/69tytaria/projects/github/sample-process`.
- Каталог данных: `.data/` (DEC-001).
- Образы: `apache/kafka:3.9.1`; `net.tyt.process/{gateway,model,engine}:0.0.1-SNAPSHOT` (Jib).
