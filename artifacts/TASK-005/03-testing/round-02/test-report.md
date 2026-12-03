# TASK-005 — Тест-отчёт (03-testing, round-02)

## Окружение
- Хост: `/home/region.cbr.ru/69tytaria/projects/github/sample-process`.
- Docker 25.0.5~astra1, Docker Compose 2.20.2~astra1.
- Образы: `apache/kafka:3.9.1`; `net.tyt.process/process-{gateway,model,engine}:0.0.1-SNAPSHOT`.
- Каталог данных: `.data/` (DEC-001). Перед запуском `docker compose ps -a` — пусто (чистое окружение).

## Прогнанные команды
```bash
docker compose config
docker compose up -d
docker compose ps
curl -s localhost:8080/actuator/health
curl -s localhost:8081/actuator/health
curl -s localhost:8082/actuator/health
curl -s -o /dev/null -w '%{http_code}' localhost:8080/
curl -s -w '[HTTP=%{http_code}]' localhost:8080/api/v1/tasks
curl -s -X POST localhost:8080/api/v1/tasks -H 'Content-Type: application/json' -d '{"name":"via-gateway-r2","urgency":"MEDIUM"}'
curl -s localhost:8081/api/v1/tasks
docker compose exec kafka /opt/kafka/bin/kafka-topics.sh --list --bootstrap-server kafka:29092
curl -s -X POST localhost:8082/api/v1/processes/sampleProcess/start
docker compose logs process-engine | grep -i kafka
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka:29092 --topic task-events --from-beginning --max-messages 5 --timeout-ms 6000
ls -la .data/h2 ; ls -la .data/h2/*.mv.db
docker compose down ; docker compose up -d   # AC-06
docker compose ps
```

## Результаты по критериям приёмки

| AC | Критерий | Результат | Комментарий |
|---|---|---|---|
| AC-01 | `docker compose config` валиден | ✅ PASS | Успешная валидация; все `${}`-переменные разрешились. |
| AC-02 | `up -d` без ошибок, все контейнеры `Up`/`healthy` | ✅ PASS | kafka, process-gateway, process-model, process-engine → все `Up (healthy)`. |
| AC-03 | Данные Kafka и H2 в каталоге данных `.data/` | ✅ PASS | На хосте: `.data/h2/tasks.mv.db` (28672 B), `.data/h2/engine.mv.db` (294912 B) — присутствуют и не пустые; `.data/kafka/` наполнен. Ранее (round-01) эти файлы отсутствовали — фикс DEF-001 (DEC-009) подтверждён. |
| AC-04 | Kafka доступна; топик `task-events`; engine подключается к Kafka | ✅ PASS | `kafka-topics.sh --list` → `task-events` присутствует. После запуска процесса (`POST /api/v1/processes/sampleProcess/start` → `202`, instance id 101) лог engine показывает: `bootstrap.servers = [kafka:29092]`, `Instantiated an idempotent producer`, `Cluster ID: ...`. Потребление топика подтвердило **фактическую публикацию** 2 CloudEvents-сообщений (STARTED, TASK_CREATED) вида `type=net.tyt.process.task.started/task-created`. Наблюдалось автосоздание топика (metadata UNKNOWN_TOPIC_OR_PARTITION → создан). |
| AC-05 | Health-эндпоинты 8080/8081/8082; gateway на 8080 | ✅ PASS | Все три `/actuator/health` → `{"groups":["liveness","readiness"],"status":"UP"}`. `curl localhost:8080/` → HTTP 200 (UI). |
| AC-06 | down + повторный up сохраняет данные | ✅ PASS | Создано 2 задачи (`via-gateway-r2`, `persist-check-5`, `totalElements:2`). После `docker compose down` выявлены `tasks.mv.db`/`engine.mv.db` в `.data/h2/`, после повторного `up` → `totalElements:2`, обе задачи на месте. Ранее (round-01) данные терялись — фикс DEF-001 подтверждён. |

## Итоговая матрица покрытия
- AC-01 ✅ · AC-02 ✅ · AC-03 ✅ · AC-04 ✅ · AC-05 ✅ · AC-06 ✅
- Покрытие критериев: **6/6**.

## Подтверждение закрытия дефектов
- **DEF-001 (blocker)** — **закрыт (verified)**. H2-файлы теперь в `.data/h2/` (родитель, DEC-009),
  данные переживают `down`+`up`. AC-03 и AC-06 подтверждены.
- **DEF-002 (major)** — **закрыт (verified)**. Маршрут gateway работаeт: `GET localhost:8080/api/v1/tasks`
  → HTTP 200 с телом модели (прежние round-01: 404 от самого gateway); `POST` через gateway →
  HTTP 201, задача создана и видна в модели. AC-05 подтверждён.

## Вердикт: **PASS**

### Обоснование
Все критерии приёмки AC-01..AC-06 подтверждены; открытых `blocker`/`major` дефектов нет — оба ранее
выявленных дефекта (DEF-001, DEF-002) закрыты и подтверждены независимо. Новых дефектов при повторной
проверке не выявлено.

### Примечания
- При `docker compose up -d` в первые секунды `curl localhost:8080/...` иногда возвращал `000`
  (порт ещё биндился после старта). Это транзиентная задержка инициализации, а не дефект: после
  `healthy` и короткой паузы health/UI/маршрут отвечали `200`. диагностировано и не является регрессией.
- AC-04 подтверждён **фактической** публикацией (потребление 2 сообщений из `task-events`), что
  сильнее простой проверки доступности топика.
