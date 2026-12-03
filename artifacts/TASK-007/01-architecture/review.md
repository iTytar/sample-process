# Review: TASK-007 — ARCHITECTURE_REVIEW, round-01

- Роль: architect
- Шаг: ARCHITECTURE_REVIEW, раунд 01
- Проверяемые входы: `01-architecture/design.md` (ревизия 1), `tasks.md` (T-01..T-05, T-09, T-10, T-11),
  `adr/ADR-001..005`, `00-intake/requirements.md`, `00-intake/decisions.md` (DEC-001..008),
  артефакты `02-development/round-01` и `02-frontend/round-01`, реализованный код.
- **Вердикт: APPROVED.**

---

## 1. Что проверено

### 1.1 Backend — process-engine (T-01..T-05)

| Проверка | Требование | Результат | Подтверждение |
|---|---|---|---|
| `GET /api/v1/processes` → 200 `ProcessDefinition[]`, `ProcessDefinitionQuery.latestVersion()` + `orderByDeploymentTime().desc()` | design §4.1, ADR-001 | ✅ соответствует | `ProcessService.listProcesses()` (строки 80-87) |
| Единый DTO `ProcessDefinition` (record, 6 полей), маппинг явный | ADR-001, ADR-008 TASK-002 | ✅ | `dto/ProcessDefinition.java`, `ProcessService.toDto()` (229-238) |
| `POST /api/v1/processes` (multipart `file` + опц. `name`) → 201 + DTO; `@RequestPart("file")`, `@RequestParam name required=false` | design §4.2, ADR-002 | ✅ | `ProcessController.deployProcess()` (56-62) |
| Деплой: `createDeployment().name().addInputStream().enableDuplicateFiltering().deploy()` | ADR-002, DEC-005 | ✅ | `ProcessService.deployProcess()` (143-147) |
| `InvalidBpmnException` → 400; `MissingServletRequestPartException`/`MaxUploadSizeExceededException` → 400 | design §4.2, T-04 | ✅ | `GlobalExceptionHandler` (40-59) |
| Прочие `ProcessEngineException` → 500, «не маскировать» | ADR-002, ADR-005 TASK-003 | ✅ | `deployProcess()` пробрасывает прочие ошибки (153); generic-обработчик → 500 (71-75) |
| Тонкий контроллер, DI через конструктор, без `@Value` | NFR-06, стек java-spring | ✅ | `ProcessController` (конструктор 36-38), `ProcessService` (39-42) |
| Существующий `POST .../{processKey}/start` — без изменений (202/400/404) | NFR-05, запреты | ✅ | `ProcessController.start()` (69-75) — сигнатура и поведение сохранены; `startProcess()` не изменён |
| Контракт для IT описан, `changes.md` заполнен | T-05 | ✅ | `02-development/round-01/changes.md` |

### 1.2 DEC-007 / DEC-008 (решения менеджера по ходу разработки)

| Проверка | Требование | Результат | Подтверждение |
|---|---|---|---|
| Файл-не-корректный-XML (базовый `ProcessEngineException` с причиной `SAXParseException`) → 400 | DEC-007 (вариант B) | ✅ | `isBpmnParseError()` (206-220): `ParseException` **или** цепочка причин с `SAXParseException`; unit-тест `deployProcessTranslatesSaxParseExceptionCauseToInvalidBpmn` (259-277) |
| Прочие сбои движка остаются 500 (без маскировки) | DEC-007, ADR-002 | ✅ | unit-тест `deployProcessDoesNotMaskOtherEngineException` (280-294) |
| `deploymentTime` из `Deployment` через `deploymentId` (обход отсутствия `getDeploymentTime()`); контракт DTO (`deploymentTime: Instant`, ISO-8601 UTC) сохранён | DEC-008 | ✅ | `processService.deploymentTime()` (99-106), `toDto()` (230); фактический тип зафиксирован в `changes.md` §«Расхождение с design.md §4.1» |

### 1.3 Gateway (T-09)

| Проверка | Требование | Результат | Подтверждение |
|---|---|---|---|
| Маршрут `process-engine-processes` (`order: -1`, `Path=/api/v1/processes/**` → `http://localhost:8082`) объявлен **перед** `process-model-api` (`/api/v1/**` → 8081) | DEC-003, ADR-003, design §7.1 | ✅ | `application.yml` (8-16) |
| Общий маршрут model сохранён; CORS/`@CrossOrigin`/Maven-зависимости не добавлены | NFR-03, NFR-05 | ✅ | в конфиге нет CORS; `changes.md` подтверждает, что `pom.xml` не изменён |

### 1.4 Frontend — process-ui (T-10, T-11)

| Проверка | Требование | Результат | Подтверждение |
|---|---|---|---|
| Нативное боковое меню «Задачи / Процессы», активный пункт подсвечен | FR-01, ADR-004 | ✅ | `Sidebar.tsx` (класс `active` + `aria-current`) |
| Состояние `activeView: 'tasks'|'processes'`, default `'tasks'`; условный рендер | design §9.1 | ✅ | `App.tsx` (21, 104, 146) |
| Раздел «Задачи» вынесен без изменения логики (список, модал создания, инлайн-смена, пагинация) | FR-02, ADR-004/005 | ✅ | `App.tsx` задач-логика (24-58, 104-145) сохранена; `tasksApi.ts`/`types/task.ts`/`Modal`/`TaskListView`/`TaskCreateForm`/`StateChangeControl` не изменены (подтверждено frontend `changes.md` + содержимое `tasksApi.ts` = контракт TASK-006) |
| Раздел «Процессы»: таблица ключ/имя/версия/время + состояния loading/error/empty + перезагрузка | FR-03, design §9.2 | ✅ | `ProcessListView.tsx` (таблица 38-57, состояния 27-60) |
| Кнопка «Добавить процесс» → модал на базе существующего `Modal`; файл (required, accept `.bpmn,.bpmn20.xml`) + опц. имя | FR-04, ADR-004 | ✅ | `App.tsx` (161-168), `ProcessCreateModal.tsx` (47-52) |
| `uploadProcess` — `FormData` без ручного `Content-Type`; относительный путь; ошибки — в модале | FR-05/06, design §9.3-9.4 | ✅ | `processesApi.ts` (21-37), `ProcessCreateModal.tsx` (30-40, 70) |
| `ApiError` переиспользован из `tasksApi`; `tasksApi`/`types/task.ts` не изменены | ADR-005 | ✅ | `processesApi.ts` (1), содержимое `tasksApi.ts` = контракт TASK-006 |
| `types/process.ts` — зеркало `dto.ProcessDefinition` (все 6 полей, `name`/`resourceName` nullable) | ADR-001, ADR-005 | ✅ | `types/process.ts` (7-15) |
| Без новых зависимостей (`package.json` не расширен) | NFR-02 | ✅ | frontend `changes.md`/`self-check.md` (npm ci по lock-файлу, без доустановок) |
| Пути относительные, без порта/CORS | NFR-03 | ✅ | `processesApi.ts` (9, 31) |

### 1.5 Сборка / тесты / артефакты

- `./mvnw -B verify` — BUILD SUCCESS (все модули) — `02-development/round-01/self-check.md`.
- Unit: `ProcessServiceTest` (14) + `ProcessControllerTest` (9); `*IT` (4/4) не регрессируют; существующий `POST .../start` контракт цел.
- `npm ci` / `npx tsc --noEmit` / `npm run build` — успех — `02-frontend/round-01/self-check.md`.
- Зона записи соблюдена: правки в `process-engine/**`, `process-gateway` (config), `process-ui/frontend/**`; `*IT.java`, `src/test/resources/it/**`, `process-model`, `pom.xml` (engine/gateway) не изменены. Временный `ParseExceptionProbeTest` и `scratch/` удалены (очистка описана).

---

## 2. Замечания (не нарушают контракт, но зафиксированы)

1. **N+1 в `listProcesses()`** — `deploymentTime()` делает отдельный `DeploymentQuery.singleResult()` на каждое определение (строки 99-106, вызывается из `toDto()` в цикле маппинга). Для контура ADR-001 (нет пагинации, определений немного) приемлемо, но при росте числа определений это потенциальная деградация. Не блокирует; при желании оптимизировать — отдельным решением.
2. **Fallback `Instant.EPOCH`** при `deployment == null` в `deploymentTime()` (строка 104). Молчаливый дефолт при отсутствии деплоя; в норме деплой всегда существует. Не блокирует.
3. **Валидация длины `name`** реализована в сервисе (`NAME_MAX_LENGTH=255`, `InvalidBpmnException` → 400), а не через `@Size(max=255)` как упоминает design §4.3. Поведение идентично контракту (400) и консистентно с принятым паттерном «парт/param нельзя аннотировать `@Valid`-полями» (design §4.3). Отклонение несущественное, вердикт не меняет.
4. **UI: живая проверка AC-02/04/05 (реальные данные движка)** отложена на TESTING — по регламенту корректно (см. frontend `self-check.md` «Известные ограничения»). Фронтенд-контракт проверен на типах/сборке.

---

## 3. Соответствие требованиям и критериям

- Все `FR-01..07` покрыты реализацией (см. таблицы §1). `NFR-01..06` — без нарушений.
- `AC-01..05` (UI) — контракт реализован, сборка зелёная; живое подтверждение данных — на этапе TESTING.
- `AC-06/AC-07` — зелёная сборка и корректная конфигурация gateway подтверждены; сквозная проверка маршрутизации/деплоя — зона тестировщика (IT), как и задумано.
- Никаких скрытых обходов транзакционности/безопасности: деплой — атомарная единица `RepositoryService` (design §5), CORS отсутствует, секретов нет.

---

## 4. Нарушения (violations)

**Не выявлено.** Существенных отклонений от `design.md`/ADR, требующих `REWORK`, нет. Все расхождения (DEC-007, DEC-008) оформлены решениями менеджера и реализованы корректно.

---

## 5. Итог

Реализация round-01 соответствует `design.md` (ревизия 1), `tasks.md` и `ADR-001..005`; решения менеджера DEC-007/DEC-008 выполнены. Backend (process-engine + gateway) и frontend (process-ui) собраны и протестированы, зоны записи соблюдены.

- **Вердикт: APPROVED.**
- Переход: TESTING (вердикт `APPROVED`), далее frontend-сборка подтверждена; насколько применимо — см. статус верхнего уровня.
- Открытые вопросы: **нет**.
