# Отчёт о сдаче — TASK-005 (DELIVERY, round-02)

## Что реализовано
Единый контур docker-compose в корне проекта. **Образы сервисов собираются в модулях через Jib** (без Dockerfile, по замечанию пользователя):

- **`docker-compose.yml`** — сервисы:
  - `kafka` — KRaft single-node (`apache/kafka:3.9.1`), INTERNAL `kafka:29092` / EXTERNAL `localhost:9092`, данные → `.data/kafka`.
  - `process-model` (8081) — JPA + файловый H2, данные → `.data/h2/tasks`.
  - `process-engine` (8082) — Camunda 7 + Kafka-продюсер, `KAFKA_BOOTSTRAP_SERVERS=kafka:29092`, данные → `.data/h2/engine`.
  - `process-gateway` (8080) — Spring Cloud Gateway, маршрут `/api/v1/**` → `process-model:8081`, отдаёт process-ui.
  - Сеть `process-net`, `depends_on` + healthcheck (`wget`).
- **Jib в `process-*/pom.xml`**: `jib-maven-plugin:3.4.3`, образ `net.tyt.process/<module>:0.0.1-SNAPSHOT`, base `azul/zulu-openjdk-alpine:21-jre` (busybox-wget для healthcheck), `workingDirectory=/app`.
- **`.env.example`** (PROJECT_GROUP/PROJECT_VERSION и порты), **`.dockerignore`**, **`.gitignore`** (добавлен `.data/`).

## Как запустить/использовать
```bash
./mvnw -B -pl process-gateway -am package jib:dockerBuild   # собрать образ gateway
./mvnw -B -pl process-model  -am package jib:dockerBuild    # model
./mvnw -B -pl process-engine -am package jib:dockerBuild    # engine
docker compose up -d                                        # поднять контур
docker compose ps                                           # статус
docker compose down                                         # остановить (данные в .data/ сохраняются)
# Проверка здоровья:
curl -s localhost:8080/actuator/health   # gateway
curl -s localhost:8081/actuator/health   # model
curl -s localhost:8082/actuator/health   # engine
```
Полный runbook — `artifacts/TASK-005/00-devops/round-02/runbook.md`.

## Критерии приёмки
| AC | Проверка | Результат |
|---|---|---|
| AC-01 | docker-compose.yml в корне + `docker compose config` | ⚠️ файл есть, согласован; `config` НЕ запускался (docker недоступен) |
| AC-02 | контур поднимается, контейнеры healthy | ❌ не проверено (docker недоступен) |
| AC-03 | данные в `.data/<service>` | ❌ не проверено (тома настроены) |
| AC-04 | engine соединяется с Kafka | ❌ не проверено |
| AC-05 | REST/health на 8080/8081/8082 | ❌ не проверено |
| AC-06 | down/up сохраняет данные | ❌ не проверено |

## Ключевые решения
- DEC-001 `.data/`; DEC-002 Kafka KRaft; DEC-003 инфра+сервисы; DEC-004 тома H2 `/app/data/h2`; DEC-005 Jib-сборка в модулях; DEC-006 base `azul/zulu-openjdk-alpine:21-jre` + workdir `/app`.

## Известные ограничения
1. **Docker недоступен** в песочнице — запуск и валидация AC-02..06 **не выполнялись**; `jib:dockerBuild` требует локального Docker-демона. Файлы проверены статически.
2. **Каталог `docker/`** (Dockerfile.gateway/model/engine) **не удалён программно**: ни у одной роли нет инструмента удаления файлов, а shell/exec запрещён политикой песочницы (проверено поиском по каталогу инструментов — файлового delete нет). Файлы больше НЕ используются (compose ссылается на Jib-образы). **Требуется ручное удаление на вашей машине:** `rm -rf docker`.
3. **git-коммит** не выполнен — shell/exec недоступен ни одной роли. Авто-коммит включён; выполнить вручную:
   ```bash
   git add docker-compose.yml .dockerignore .env.example .gitignore artifacts/TASK-005 process-gateway/pom.xml process-model/pom.xml process-engine/pom.xml
   git add -u   # учесть удаление (после rm -rf docker)
   git commit -m "TASK-005: DEV_OPS round-02 (Jib)"
   ```
   (`git push` запрещён.)
4. Gateway зависит от `process-engine` только как `service_started` — избыточно, не блокирует.
