# TASK-005 — Тест-план (03-testing, round-02)

## Цель
Повторная независимая проверка docker-стенда TASK-005 после доработки (DEV_OPS round-05):
- DEF-001 (blocker, AC-03/AC-06) — фикс тома H2 (DEC-009): монтирование родительского каталога
  `./.data/h2:/app/data/h2`.
- DEF-002 (major, AC-05) — фикс маршрута gateway (DEC-010): внешний конфиг `gateway-routes.yml`
  через `SPRING_CONFIG_ADDITIONAL_LOCATION`.

## Что проверяется (матрица AC → тест)

| Критерий | Тест | Тип | Что проверяем |
|---|---|---|---|
| AC-01 | `docker compose config` | shell/конфиг | Compose-файл валиден, переменные разрешаются |
| AC-02 | `docker compose up -d` → `docker compose ps` | e2e/инфра | Все 4 контейнера `Up`/`healthy` |
| AC-03 | `ls -la .data/h2`, host `.mv.db` | e2e/данные | `tasks.mv.db`, `engine.mv.db` в `.data/h2/` (родитель), не пустые |
| AC-04 | `kafka-topics.sh --list`; запуск процесса → событие; лог engine | e2e/инфра | Kafka доступна, топик `task-events` есть/создаётся; engine подключается к Kafka и публикует |
| AC-05 | health 8080/8081/8082/actuator/health; `curl :8080/` | e2e/API | Health → `{"status":"UP"}`; gateway отвечает на 8080 |
| AC-06 | POST задачу → `down` → `up` → GET | e2e/pers | Задача переживает `down`+`up`; данные в `.data/` |
| DEF-002 | `curl :8080/api/v1/tasks`, `POST` через gateway | e2e/роутинг | Маршрут `/api/v1/**` к process-model работает (не 404) |

## Окружение
- Docker 25.0.5~astra1, Docker Compose 2.20.2~astra1.
- Рабочий каталог: `/home/region.cbr.ru/69tytaria/projects/github/sample-process`.
- Каталог данных: `.data/` (DEC-001). Образы: `apache/kafka:3.9.1`, `net.tyt.process/{gateway,model,engine}:0.0.1-SNAPSHOT`.
