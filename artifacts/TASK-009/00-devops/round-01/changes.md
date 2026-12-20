# Changes: TASK-009 (devops, round-01)

Роль: devops. Что сделано по аудиту и очистке окружения + по проверке сборки.

## Очистка окружения (аудит → снято)

### Docker

| Что | Было | Сделано |
|---|---|---|
| `process-stack` (project) | контейнеры `process-engine`, `process-model`, `process-gateway`, `process-kafka` — все `Exited (143)` (уже остановлены) | `docker compose down` → контейнеры остановлены и **удалены**, сеть `process-stack_process-net` **удалена** (EXIT=0) |
| Сеть `process-stack_process-net` | существовала (пустая, compose-project=process-stack) | **удалена** |
| Томов compose | не используется (bind-mount `./.data/*`) | ничего удалять не потребовалось |

Итог: ни одного контейнера/сети стенда TASK-009 не осталось (`docker ps -a` → пусто по процесс-контейнерам).

### Процессы

`ps aux | grep -E 'java|npm|vite|node|tomcat'`:
- Никаких процессов, поднятых для TASK-009 (engine/model/gateway/kafka/UI), не обнаружено.
- Оставил без изменений (вне TASK-009): `java -jar /app/app.jar` (root, порты 8051/8054) — фоновые инфраструктурные процессы, не относящиеся к задаче.

### Временные файлы / генерируемые данные

- `.data/` (Kafka KRaft-стор + файловая H2 движка `engine.mv.db`/`tasks.mv.db`) — генерируемые данные стенда, **gitignored** (`/.gitignore`, строка 9: `.data/`). Оставлены на месте (не temp-файлы задачи), но **не коммитятся**. Удаление при полном сносе стенда: `docker compose down -v` + удаление `.data/`.
- `process-ui/frontend/node_modules/`, `process-ui/frontend/dist/` — генерируемые, **gitignored** (`process-ui/frontend/.gitignore`: `node_modules/`, `dist/`). Оставлены (нужны для пояснений по сборке фронта).
- `target/`, `process-ui/target/` — сборочный мусор, **gitignored** (`target/`). Оставлены.
- Никаких явных временных каталогов, созданных в ходе этой задачи, не создавалось (кроме `/tmp/opencode/*.log` для логов сборки — вне репозитория, в рабочем каталоге очистке не подлежит).

## Что изменено по инфраструктуре

**Изменений инфраструктуры/конфигов не вносилось** — devops в рамках пред-сдачи не меняет сборку/реестры/конфиги кода без указания менеджера. Падение `npm ci` (E401 к Nexus) зафиксировано как известная инфраструктурная проблема (DEC-010), а не исправлено молча.

## Затронутые файлы (только артефакты devops)

- `artifacts/TASK-009/00-devops/round-01/infra-report.md` (новый)
- `artifacts/TASK-009/00-devops/round-01/runbook.md` (новый)
- `artifacts/TASK-009/00-devops/round-01/changes.md` (новый)
- `artifacts/TASK-009/00-devops/round-01/questions-to-manager.md` (новый)
- `artifacts/TASK-009/00-devops/round-01/step.json` (новый)
