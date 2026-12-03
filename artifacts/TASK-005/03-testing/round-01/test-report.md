# TASK-005 — Тест-отчёт (03-testing, round-01)

## Окружение
- Хост: рабочая директория `/home/region.cbr.ru/69tytaria/projects/github/sample-process`.
- Docker 25.0.5~astra1, Docker Compose 2.20.2~astra1.
- Образы: `apache/kafka:3.9.1`; `net.tyt.process/process-{gateway,model,engine}:0.0.1-SNAPSHOT` (Jib).
- Каталог данных: `.data/` (DEC-001).

## Прогнанные команды
```bash
docker compose config
docker compose up -d
docker compose ps
curl -s localhost:8080/actuator/health
curl -s localhost:8081/actuator/health
curl -s localhost:8082/actuator/health
docker compose exec kafka /opt/kafka/bin/kafka-topics.sh --list --bootstrap-server kafka:29092
docker compose exec kafka /opt/kafka/bin/kafka-topics.sh --create --bootstrap-server kafka:29092 --topic task-events --partitions 1 --replication-factor 1
docker compose logs process-engine | grep -i kafka
ls -R .data/kafka ; ls -la .data/h2/tasks ; ls -la .data/h2/engine
curl -s -o /dev/null -w '%{http_code}' localhost:8080/
curl -s -w ' [HTTP=%{http_code}]\n' localhost:8080/api/v1/tasks
curl -s -w ' [HTTP=%{http_code}]\n' localhost:8081/api/v1/tasks
docker compose exec process-gateway wget -qO- --timeout=3 http://process-model:8081/api/v1/tasks
docker compose down
```

## Результаты по критериям приёмки

| AC | Критерий | Результат | Комментарий |
|---|---|---|---|
| AC-01 | `docker compose config` валиден | ✅ PASS | `docker compose config` завершилась успешно; все `${}`-переменные разрешились в значения по умолчанию. |
| AC-02 | `up -d` без ошибок, все контейнеры `Up/running` и `healthy` | ✅ PASS | Все 4 контейнера: kafka, process-gateway, process-model, process-engine → `Up (healthy)`. |
| AC-03 | Данные Kafka и H2 появляются в `.data/<service>/...` | ❌ FAIL | Kafka — данные появились в `.data/kafka/` (`meta.properties`, `__cluster_metadata-0`, ...). **H2 — НЕТ**: каталоги `.data/h2/tasks` и `.data/h2/engine` остаются пустыми, `.mv.db` пишутся в слой контейнера. → **DEF-001**. |
| AC-04 | Kafka доступна; топик `task-events` доступен/создаётся; engine получает `KAFKA_BOOTSTRAP_SERVERS` | ✅ PASS (с оговоркой) | `kafka-topics --list` (без ошибок), ручное `--create`/`--list` топика `task-events` → успех, подтверждает работоспособность брокера. У engine в окружении `KAFKA_BOOTSTRAP_SERVERS=kafka:29092` (подтверждено `docker compose exec process-engine env`). Топик не создавался автоматически, т.к. продюсер ленивый и стартует только при публикации события (комментарий в `application-test.yml`); отдельный лог Kafka в движке отсутствует (подключение ленивое). |
| AC-05 | model/engine отвечают на 8081/8082, gateway — на 8080 (health) | ✅ PASS | Все три health-эндпоинта → `{"groups":["liveness","readiness"],"status":"UP"}`. `curl localhost:8080/` → HTTP 200 (UI gateway). Маршрут `/api/v1/**` → см. ниже (связан с DEF-002). |
| AC-06 | down + повторный up сохраняет данные в `.data/` | ❌ FAIL | При проверке создана задача в модели (`totalElements:1`). После `docker compose down` и повторного `up` список задач пуст (`totalElements:0`) → H2-данные **не** пережили перезапуск, т.к. не попали в `.data/`. → **DEF-001**. |

## Дополнительная проверка — маршрут gateway (не входит в AC, но проверено)
- `curl localhost:8080/` (UI) → HTTP 200 ✅.
- `curl localhost:8080/api/v1/tasks` → **HTTP 404** (ответ самого gateway `{"status":404,"error":"Not Found",...}`).
- `curl localhost:8081/api/v1/tasks` → **HTTP 200** (тело `{"content":[],...}`).
- Изнутри gateway-контейнера `wget http://process-model:8081/api/v1/tasks` → HTTP 200, тело корректно.
- **Вывод:** маршрут `process-gateway` `/api/v1/**` к `process-model` **не срабатывает** — gateway отдаёт собственную 404, а не проксирует в модель. → **DEF-002**.

## Итоговая матрица покрытия
- AC-01 ✅ · AC-02 ✅ · AC-03 ❌ · AC-04 ✅ · AC-05 ✅ · AC-06 ❌
- Покрытие критериев: **4/6** (AC-01, AC-02, AC-04, AC-05 — подтверждены), AC-03 и AC-06 — **не подтверждены** (DEF-001).

## Вердикт: **FAIL**

### Обоснование
Вердикт `FAIL`, так как:
1. **DEF-001 (blocker)** — H2-БД не попадают в каталог данных `.data/` (AC-03 ❌) и данные теряются при
   перезапуске (AC-06 ❌). Задача, созданная при проверке, была потеряна после `down`/`up`.
2. **DEF-002 (major)** — маршрут gateway к process-model не работает (`/api/v1/**` отдаёт 404 самого gateway).

Согласно гейту `Testing`, вердикт `PASS` возможен только если все `AC-...` подтверждены и нет открытых
`blocker`/`major`. Поскольку открыты `DEF-001 (blocker)` и `DEF-002 (major)`, вердикт — **FAIL**.

### Примечания
- AC-04 подтверждён «с оговоркой»: работоспособность брокера подтверждена, engine получает корректный
  bootstrap-адрес, но фактическая публикация события в Kafka и автосоздание топика в рамках данного
  теста не проверялись (продюсер ленивый; требует запуска бизнес-процесса). Отдельного лога подключения к
  Kafka в движке нет. Это **не** является дефектом (соответствует заложенному ленивому поведению), но
  оставлено для сведения менеджера.
- Каталог `.data/` **сохранён** (не удалялся), но для H2 он фактически пуст.
