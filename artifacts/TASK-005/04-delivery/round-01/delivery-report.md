# Отчёт о сдаче — TASK-005 (DELIVERY, round-01)

## Что реализовано
Создан единый контур docker-compose в корне проекта для инфраструктуры и сервисов приложения:

- **`docker-compose.yml`** — сервисы:
  - `kafka` — KRaft single-node (официальный образ `apache/kafka:3.9.1`), двойной listener INTERNAL (`kafka:29092`) / EXTERNAL (`localhost:9092`). Данные → `.data/kafka`.
  - `process-model` (8081) — JPA + файловый H2, данные → `.data/h2/tasks`.
  - `process-engine` (8082) — Camunda 7 + Kafka-продюсер, `KAFKA_BOOTSTRAP_SERVERS=kafka:29092`, данные → `.data/h2/engine`.
  - `process-gateway` (8080) — Spring Cloud Gateway, маршрут `/api/v1/**` → `process-model:8081` (env-переопределением), отдаёт process-ui.
  - Сеть `process-net`, `depends_on` с healthcheck.
- **Multi-stage Dockerfile** для каждого модуля (`docker/Dockerfile.gateway|model|engine`): сборка `./mvnw -pl <module> -am -Dmaven.test.skip=true package`, runtime JRE 21, рабочий каталог `/app`, в runtime добавлен `wget` (для healthcheck).
- **`.dockerignore`**, **`.env.example`** (без секретов).

## Как запустить/использовать
```bash
docker compose up -d            # собрать образы + поднять контур
docker compose ps               # статус
docker compose down             # остановить (данные в .data/ сохраняются)
docker compose build            # пересобрать после изменения исходников
# Проверка здоровья:
curl -s localhost:8080/actuator/health   # gateway
curl -s localhost:8081/actuator/health   # model
curl -s localhost:8082/actuator/health   # engine
```
Полный runbook — `artifacts/TASK-005/00-devops/round-01/runbook.md`.

## Критерии приёмки
| AC | Проверка | Результат |
|---|---|---|
| AC-01 | docker-compose.yml в корне + `docker compose config` | ⚠️ файл есть, синтаксис просмотрен; `config` НЕ запускался (docker недоступен) |
| AC-02 | контур поднимается, контейнеры healthy | ❌ не проверено (docker недоступен) |
| AC-03 | данные в `.data/<service>` | ❌ не проверено (конфигурация томов есть) |
| AC-04 | engine соединяется с Kafka, топик доступен | ❌ не проверено |
| AC-05 | REST/health на 8080/8081/8082 | ❌ не проверено |
| AC-06 | down/up сохраняет данные | ❌ не проверено |

## Ключевые решения
- DEC-001: каталог данных `.data/` (исключён в `.dockerignore`; ADD `data/` уже где-то есть, но `.data/` не покрыто `.gitignore`).
- DEC-002: Kafka KRaft single-node. DEC-003: инфраструктура + сервисы. DEC-004: файловые H2 через тома `/app/data/h2/...` без правок конфигов.

## Известные ограничения
1. **Docker недоступен** в песочнице — запуск и валидация AC-02..06 **не выполнялись**. Файлы проверены статически (чтение/согласованность). Требуется прогон `docker compose up -d` на машине с docker.
2. **`.gitignore`** — обновлён devops (после выдачи прав): строка `.data/` добавлена рядом с `data/`. Данные стенда исключены из git.
3. **git-коммит** не выполнен — shell/exec недоступен ни одной роли в этой песочнице (permission denied), `user.name`/`user.email` не проверялись, данные не выдумывались. Авто-коммит включён, но должен быть исполнен средой/пользователем вручную:
   ```bash
   git add docker-compose.yml docker .dockerignore .env.example .gitignore artifacts/TASK-005
   git commit -m "TASK-005: DEV_OPS round-01"
   ```
4. Gateway зависит от `process-engine` только как `service_started` — избыточно, но не блокирует.
