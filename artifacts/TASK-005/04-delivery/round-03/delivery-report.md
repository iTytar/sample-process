# Отчёт о сдаче — TASK-005 (DELIVERY, round-03)

## Что реализовано
Единый контур `docker-compose.yml` (корень): kafka (KRaft), process-gateway (8080), process-model (8081), process-engine (8082); данные в `.data/`. Образы сервисов собираются в модулях через **Jib по эталону `oe-sodskb`** (DEC-007).

**Ключевое изменение (DEC-007):** `jib-maven-plugin` централизован в родительском `pom.xml` (pluginManagement), а `dockerBuild` привязан к **фазе `install`**. Поэтому `mvn install` автоматически собирает образы в локальный Docker-демон, и `docker compose up` находит их **без ручного `jib:dockerBuild`** — это и было причиной «compose не может найти образы».

## Состав
- Каркас Jib в `pom.xml` (родитель): version `3.4.0`, executions `docker-build`@`install` / `registry-build`@`deploy`, `from=azul/zulu-openjdk-alpine:21-jre`, `to=net.tyt.process/<module>:0.0.1-SNAPSHOT`, `workingDirectory=/app`, `jvmFlags -Xms256m -Xmx1g`, `jib.docker.skip=false`, `jib.registry.skip=true`.
- Модули `process-gateway/model/engine`: только `<skip>false</skip>` (без version, без mainClass — Jib берёт из манифеста Boot-репакета). `process-ui` Jib не объявляет.
- Образы: `net.tyt.process/process-gateway|model|engine:0.0.1-SNAPSHOT` — совпадают с `image:` в compose.
- `.env.example` (`PROJECT_GROUP`/`PROJECT_VERSION`, порты), `.dockerignore`, `.gitignore` (`.data/`).

## Как собрать и запустить
```bash
./mvnw -B install          # образы собираются автоматически на фазе install (Jib dockerBuild)
docker compose up -d       # контур поднимается, образы уже есть в демоне
docker compose ps          # статус
docker compose down        # остановить (данные в .data/ сохраняются)
```
По одному модулю: `./mvnw -B -pl process-engine -am install`. `jib:dockerBuild` требует Docker-демон; `jib:build` — registry (у нас skip).

## Критерии приёмки
| AC | Проверка | Результат |
|---|---|---|
| AC-01 | docker-compose.yml + `docker compose config` | ⚠️ файл есть, согласован; config не запускался (нет docker) |
| AC-02..06 | запуск/здоровье/данные/перезапуск | ❌ не проверено (нет docker/демона) |

## Известные ограничения
1. Docker недоступен в песочнице — запуск и AC-02..06 проверяются на вашей машине.
2. git-коммит и удаление каталога `docker/` — вы уже удалили папку; коммит выполнить вручную (нет shell у ролей):
   ```bash
   git add -A && git commit -m "TASK-005: DEV_OPS round-03 (Jib по oe-sodskb)"
   ```
3. Каталог `docker/` удалён пользователем — Q-DEVOPS-02 закрыт.

## Артефакты
- `artifacts/TASK-005/00-devops/round-03/` (infra-report, env-config, runbook, changes, step.json), `00-intake/decisions.md` (DEC-005..007), `04-delivery/round-03/delivery-report.md`, `manifest.json`, `history.md`.
