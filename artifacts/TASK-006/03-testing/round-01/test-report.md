# Test report: TASK-006 — 03-testing, round-01

- Роль: tester
- Раунд: 01
- Дата: 2026-12-03
- База: `00-intake/requirements.md`, `01-architecture/design.md` (§11),
  `review.md` (APPROVED), `02-frontend/round-01/{changes.md, self-check.md}`,
  `01-architecture/adr/*`, `00-intake/decisions.md` (DEC-001..005).

## Окружение

| Параметр | Значение |
|---|---|
| ОС | Linux (x86_64) |
| Java | OpenJDK 25.0.3 (maximized) — проект конфигурируется на Java 21 (pom `java.version=21`); сборка на JDK 25 прошла без ошибок компиляции |
| Maven | `mvn` (дистрибутив) — Maven Wrapper `./mvnw` присутствует в корне |
| Node/npm (локально) | node v18.20.8 (системный) — **не** используется для сборки фронтенда: frontend-maven-plugin скачивает и использует собственную сборку Node v22.11.0 в `process-ui/target/node` |
| Сеть | доступна — Node/npm-артефакты подтянуты frontend-maven-plugin в `process-ui/target` |

> Примечание: в задаче упоминалось, что сеть может отсутствовать для скачивания
> Node в `target`. Фактически сеть доступна: `mvn -B verify` полностью отработал,
> frontend-сборка (frontend-maven-plugin) прошла успешно. Ограничение по сети
> **не возникло**, вопрос менеджеру не требуется.

## Прогнанные команды (выполнил tester)

| Команда | Результат |
|---|---|
| `mvn -B verify` (из корня) | **BUILD SUCCESS** — Reactor: `process-parent` SUCCESS, `process-ui` SUCCESS (6.158 s), `process-gateway` SUCCESS (51.155 s), `process-model` SUCCESS (13.699 s), `process-engine` SUCCESS (33.846 s). Общее время 01:45 min |
| `git status --short` / `git diff --stat` (сфера изменений) | Изменён **только** `process-ui/frontend/src/**`: `App.tsx`, `components/Modal.tsx` (новый), `TaskCreateForm.tsx`, `TaskListView.tsx`, `StateChangeControl.tsx`, `styles.css`. `api/tasksApi.ts`, `types/task.ts`, `package.json`, `package-lock.json`, `vite.config.ts`, `process-ui/pom.xml`, backend `src/main`/`src/test`, корневой `pom.xml` — **без изменений** (NFR-05, ADR-003) |
| `grep -c "process-ui" process-ui/target/classes/static/index.html` | `1` — сгенерированный фронтенд содержит маркер `process-ui` (подтверждает контракт `GatewayWebIT` GET `/`) |

## Результаты интеграционных backend-тестов (failsafe `*IT` — не изменялись)

| Модуль | Тест | Tests run | Failures/Errors |
|---|---|---|---|
| process-gateway | `GatewayWebIT` (в т.ч. `GET /` → `text/html` содержит `process-ui`; `GET /actuator/health`) | 2 | 0 |
| process-model | `PersistenceIT` | 1 | 0 |
| process-model | `TaskApiIT` | 21 | 0 |
| process-model | `TaskListIT` | 12 | 0 |
| process-engine | `ProcessLifecycleEventsIT` | 1 | 0 |
| process-engine | `ProcessStartApiIT` | 3 | 0 |
| **Итого** | | **40** | **0** |

Все backend-`*IT` зелёные, контракт API и backend-код не менялись → **регресс backend
отсутствует** (подтверждение AC-06).

> Примечание: в логе process-engine присутствуют `WARN/ERROR` от встроенного
> Kafka-тест-кита при завершении (`LogDirFailureChannel: Error while renaming dir
> for __cluster_metadata-0 ... NoSuchFileException`). Это шум очистки временного
> каталога Kafka на shutdown, **не** падение теста: соответствующие `*IT`
> (`ProcessLifecycleEventsIT`, `ProcessStartApiIT`) завершились с `Failures: 0,
> Errors: 0`, модуль `SUCCESS`. Критерию не влияет.

## Матрица покрытия критериев приёмки

| AC | Способ проверки | Результат | Статус |
|---|---|---|---|
| AC-01 | Контрактная: код `App.tsx`/`Modal.tsx` + сборка | Кнопка `new-task-btn` в `.section-head` рядом с `<h2>`; клик → `isCreateOpen=true` → рендер `Modal` (overlay+панель+форма). Сборка успешна | ✅ |
| AC-02 | Контрактная: код `TaskCreateForm.tsx`/`App.tsx` + сборка | Поля `name`(required,maxLength=255)/`urgency`(select 4)/`assignee`; `createTask`=`POST /api/v1/tasks`; 201 → `closeCreate`+`refreshFromCreate()`=`load(0)` | ✅ |
| AC-03 | Контрактная: код `Modal.tsx` | Крестик `modal-close`; Esc через `document keydown` (add/remove); клик по фону `event.target===currentTarget`; на панели не всплывает; POST в ветке закрытия не вызывается | ✅ |
| AC-04 | Контрактная: код `TaskListView.tsx`/`StateChangeControl.tsx` + сборка | В каждой строке иконка `state-icon`; клик → `editing=true` → инлайн-редактор (input maxLength=100 + Сохранить/Enter). Сборка успешна | ✅ |
| AC-05 | Контрактная: код `StateChangeControl.tsx`/`App.tsx` | `changeState`=`PUT /api/v1/tasks/{id}/state`; 200 → `onChanged()`=`refreshCurrent()`=`load(currentPage)`; режим→«просмотр» | ✅ |
| AC-06 | **Выполняемое**: `./mvnw -B verify` | BUILD SUCCESS; process-ui собран в `target/classes/static` (содержит `process-ui`); all backend `*IT` 0 failures; контракт/backend не менялись | ✅ |
| AC-07 | Контрактная: код `TaskCreateForm.tsx`/`StateChangeControl.tsx`/`tasksApi.ts` | Модал: `ApiError.message` в `.error` (catch, модал не закрывается); инлайн-редактор: `ApiError.message` в `.state-error`; 400/404/500 через `checkResponse` | ✅ |

**Покрытие AC: 7/7.**

## Дополнительные подтверждения

- NFR-05 / ADR-003: сфера изменений ограничена `process-ui/frontend/src/**`;
  `api/tasksApi.ts`, `types/task.ts`, `package.json`, `vite.config.ts`, `pom.xml`,
  backend `src/main`/`src/test` — без диффа (git).
- NFR-02: новых зависимостей нет — `package.json` не расширялся; только
  `"build": "vite build"` в скриптах (нет `test`-скрипта → frontend-юнит-тестов нет,
  вне scope). Модал/иконки — нативные (✕/✎).
- NFR-04: секретов/реальных данных в новых/изменённых файлах нет.
- `DEC-005`: способ отмены инлайн-редактора — кнопка «Отмена» (отклонение от
  design.md §4.4) — согласовано менеджером, не является дефектом.

## Ограничения проверки

- UI-сценарии AC-01..05, AC-07 подтверждены **контрактной проверкой по коду** и
  успешной сборкой; **полный ручной прогон** в браузере (клики, DevTools/сеть,
  фактическая отдача через gateway) — вне зоны суб-агента-тестировщика и
  выполняется менеджером/пользователем на шаге DELIVERY (как предусмотрено
  requirements и `self-check.md`). Frontend-юнит-тестов нет (вне scope).

## Вердикт

**PASS**.

Все AC-01..07 подтверждены (AC-06 — фактическим прогоном `./mvnw -B verify`;
остальные — контрактной проверкой + успешной сборкой). Регресса backend нет
(контракт/backend-код не менялись, backend `*IT` зелёные). Открытых дефектов
`blocker`/`major` нет, `minor` — нет. Согласованный `minor`-вариант отмены
(`DEC-005`) не влечёт нарушений критериев.
