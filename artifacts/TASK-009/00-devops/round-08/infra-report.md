# Infra Report: TASK-009, devops, round-08 (финальная DELIVERY-приёмка)

Роль: devops (финальное подтверждение чистой сборки перед приёмкой).
Дата: 2026-12-06 (GMT+7).
Цель: ответить на вопрос пользователя — **выполнялся ли `mvn clean install` перед приёмкой**. Выполнена
чистая полная сборка **с установкой** (`./mvnw -B clean install`), подтверждена установка модулей в
локальный Maven-репозиторий `~/.m2`, свежие артефакты (jar-ы, статика `process-ui` с фиксом
`ensureExecutable`/`ensureDiagram`), выполнена очистка окружения.

## КЛЮЧЕВОЙ ВЫВОД: чистый BUILD SUCCESS с установкой — подтверждён

`./mvnw -B clean install` (из корня проекта) → **BUILD SUCCESS**, **exit 0**. `clean` удалил `target/` у всех
модулей, `install` пересобрал ВСЁ с нуля (включая `process-ui`: `npm ci` → `npm run build` из внутреннего
Nexus `ppod-npm-trusted`) и установил модули в локальный Maven-репозиторий. Все **5 модулей** — SUCCESS.

```
Reactor Summary for process-parent 0.0.1-SNAPSHOT:
process-parent .......... SUCCESS [  0.242 s]
process-ui .............. SUCCESS [ 28.708 s]
process-gateway ......... SUCCESS [ 57.356 s]
process-model ........... SUCCESS [01:03 min]
process-engine .......... SUCCESS [01:40 min]
BUILD SUCCESS
Total time:  04:10 min
Finished at: 2026-12-06T16:09:19+07:00
```

Exit code 0. **BUILD SUCCESS (clean install)** подтверждён.

### Фронтенд (process-ui) — из внутреннего Nexus

| Шаг | Результат |
|---|---|
| `frontend:npm (npm-ci)` | успех (Node v22.11.0, npm 10.9.0; `npm ci` из `ppod-npm-trusted`, **ETARGET/E401 нет**) |
| `frontend:npm (npm-build)` | успех (`vite v5.4.21`, `npm run build`) |
| `resources:copy-resources` | `frontend/dist` -> `target/classes/static` (index.html + assets) |

### Суммарные результаты тестов (unit + IT) — не-регресс

| Категория | Модуль | Кол-во | Fail | Error | Skipped |
|---|---|---|---|---|---|
| **Unit** (surefire) | process-gateway | 1 | 0 | 0 | 0 |
| **Unit** (surefire) | process-model | 71 | 0 | 0 | 0 |
| **Unit** (surefire) | process-engine | 66 | 0 | 0 | 0 |
| **Unit ИТОГО** | | **138** | 0 | 0 | 0 |
| **Integration** (failsafe) | process-gateway | 2 | 0 | 0 | 0 |
| **Integration** (failsafe) | process-model | 54 | 0 | 0 | 0 |
| **Integration** (failsafe) | process-engine | 26 | 0 | 0 | 0 |
| **Integration ИТОГО** | | **82** | 0 | 0 | 0 |
| **ВСЕГО** | | **220** | **0** | **0** | **0** |

Итог **220 тестов** (138 unit + 82 IT), 0 failures/errors/skipped — **совпадает** с round-07/round-03
(не-регресс подтверждён). Интеграционные тесты тестировщика (`*IT.java`) — **26 в process-engine**
(ProcessLifecycleEventsIT, ProcessStartWithTaskIdIT, ProcessBpmnAndDeleteApiIT, ProcessesApiIT,
ProcessStartApiIT) — прошли.

### Установка в локальный Maven-репозиторий — подтверждена

`install` установил все модули в `~/.m2/repository/net/tyt/process/...` (свежие jar-ы):

```
~/.m2/repository/net/tyt/process/process-engine/0.0.1-SNAPSHOT/process-engine-0.0.1-SNAPSHOT.jar
~/.m2/repository/net/tyt/process/process-gateway/0.0.1-SNAPSHOT/process-gateway-0.0.1-SNAPSHOT.jar
~/.m2/repository/net/tyt/process/process-model/0.0.1-SNAPSHOT/process-model-0.0.1-SNAPSHOT.jar
~/.m2/repository/net/tyt/process/process-ui/0.0.1-SNAPSHOT/process-ui-0.0.1-SNAPSHOT.jar
```

## Свежие артефакты (после `clean`)

| Модуль | Артефакт | Размер | Время |
|---|---|---|---|
| process-engine | `target/process-engine-0.0.1-SNAPSHOT.jar` | 66 958 467 Б | 16:08 |
| process-gateway | `target/process-gateway-0.0.1-SNAPSHOT.jar` | 49 840 759 Б | 16:06 |
| process-model | `target/process-model-0.0.1-SNAPSHOT.jar` | 78 982 242 Б | 16:07 |
| process-ui | `target/process-ui-0.0.1-SNAPSHOT.jar` | 310 326 Б | 16:05 |

### Статика `process-ui` — свежая, фикс включён

В `process-ui/target/classes/static/` есть собранный бандл (fresh, 16:05):
- `index.html`; `assets/index-C2TtrUtt.js` (725 955 Б); `assets/index-DaoNXqBx.css` (114 991 Б);
- шрифты/спрайты bpmn-js: `bpmn-CfAG4AR5.svg`, `bpmn-GG2Gc6GC.eot`.

**Фикс DEC-013 (`ensureExecutable`/`ensureDiagram`) включён в бандл** — подтверждено маркерами в
`index-C2TtrUtt.js`: `isExecutable` (3), `historyTimeToLive` (1), `bpmndi:BPMNDiagram` (9),
`bpmndi:BPMNPlane` (14), `BPMNShape` (13). Функции были минифицированы (имена изменены), но строковые
маркеры генерации DI и установки `isExecutable` присутствуют.

### Jib-образы (built на `install`)

Jib `dockerBuild` на фазе `install` пересобрал образы сервисов в Docker-демон (все 3 — `Built image to
Docker daemon`):
`net.tyt.process/{process-gateway,process-model,process-engine}:0.0.1-SNAPSHOT` (и `latest`).

## Окружение (версии)

| Компонент | Версия |
|---|---|
| Java (runtime для Maven) | 25.0.3 (LTS), Oracle |
| Maven (обёртка `./mvnw`) | 3.9.16 |
| Node.js (Maven-контекст) | v22.11.0 (frontend-maven-plugin), npm 10.9.0 |
| Node.js / npm (хост) | v18.20.8 / 10.8.2 |
| Docker Engine / Compose | 25.0.5~astra1 / 2.20.2~astra1 |

## Credentials / конфигурация (значения НЕ раскрыты)

- Креды Nexus — из корневого `.env` (`USER`, `PASSWORD`); реестр — в `~/.npmrc` (registry ->
  `ppod-npm-trusted`, auth, `always-auth=true`, `strict-ssl=false`). `~/.npmrc` рабочий.
- Секреты в отчёты/артефакты **не выводились**; `.env` не изменялся; в git не попадает
  (`.gitignore:18:.env`).

## Очистка окружения — выполнена

- **Docker**: стек TASK-009 (`process-kafka/-model/-engine/-gateway`) **не поднимался** в этом раунде;
  `docker compose ps` (проект `process-stack`) — **пусто**. Оставшиеся контейнеры
  (`jira-mcp`, `ews-mcp`, `mcp-atlassian`, `qdrant`) — предсуществующая MCP-инфраструктура окружения,
  к TASK-009 отношения не имеют — не тронуты.
- **Процессы**: после сборки нет task-процессов (`java/npm/vite/node/mvn`); порты 8080/8081/8082/9092
  **свободны**. Два `root java -jar /app/app.jar --server.port=8051/8054` — предсуществующие
  (запущены 2026-12-02, это MCP-контейнеры), к TASK-009 и стенду отношения не имеют — не тронуты.
- **Гит-факты**: `.env` в `.gitignore` (`.gitignore:18:.env`), `node_modules/` в
  `process-ui/frontend/.gitignore`, `target/` (`.gitignore:2`), `.data/` (`.gitignore:9`),
  `dist/` (см. `process-ui/frontend/.gitignore`). Ни один из перечисленного не попадает в git.
- **Временные файлы**: временные логи `/tmp/opencode/task009-mvn-clean-install.log` и
  `/tmp/opencode/task009-verify.log` **удалены**. В `/tmp/opencode` временных `task009*` не осталось.
- **`target/` не удалялся** после чистого билда (для подтверждения артефактов). `node_modules` —
  генерируемые, в `.gitignore`, не удалялись. `~/.npmrc` — рабочий, оставлен.

## Изменения в конфигурации проекта — НЕ вносились

В этом раунде изменений в `Dockerfile`, `docker-compose.yml`, `docker/**`, `.env.example`,
`.github/workflows/**`, `scripts/**` — **нет**. Это чистое подтверждение сборки и очистка окружения.

## Вердикт

**READY** — чистый `./mvnw -B clean install` → **BUILD SUCCESS** (exit 0, Total 04:10), 5/5 модулей,
220 тестов (138 unit + 82 IT, 0 ошибок), установка в `~/.m2` подтверждена, свежие jar-ы + статика
`process-ui` с фиксом `ensureExecutable`/`ensureDiagram` на месте, очистка окружения выполнена.
Критерии **AC-06 / NFR-01 / AC-08** закрыты (как и в round-03/07).
