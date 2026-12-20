# Задачи разработки — TASK-009, round-01

Основа: `design.md` (ревизия 1), ADR-001..005, `00-intake/decisions.md`
(DEC-001..004). Все backend-команды — **из корня проекта** (NFR-01), через
`./mvnw`; фронтенд-команды — из `process-ui/frontend`, `npm run build`/
`npx tsc --noEmit`.

## Зоны записи

- **Backend (process-engine, разработчик):** `process-engine/src/main/**`,
  `process-engine/src/test/**` (**кроме `*IT.java`** — зона тестировщика),
  `process-engine/pom.xml` (при необходимости — **не требуется, backend-зависимостей
  нет**), `artifacts/TASK-009/02-development/**`.
- **Frontend:** `process-ui/frontend/src/**`, `process-ui/frontend/package.json`,
  `process-ui/frontend/package-lock.json` (через `frontend`/разработчик — см.
  регламент FRONTEND_DEVELOPMENT).
- **Gateway:** `process-gateway/**` — **без изменений** (маршрут
  `/api/v1/processes/**` уже покрывает новые эндпоинты, NFR-05).
- **Запрещено:** `*IT.java`, `src/test/resources/it/**`, корневой `pom.xml`,
  модули вне указанных, `process-model`, `process-gateway` (вне задачи),
  `artifacts/00-intake/**`, `artifacts/01-architecture/**`.

Правила: DI только через конструктор, без `@Value`; DTO record; контроллер
тонкий (NFR-06); ошибки — через единый `ApiError`/`GlobalExceptionHandler`;
не «чинить молча» — вопросы в `questions-to-manager.md`.

> **TASK-009 — backend (process-engine) выполняется разработчиком; UI-часть
> (process-ui/frontend + bpmn-io) выполняется фронтендовым агентом (шаг
> FRONTEND_DEVELOPMENT)** в соответствии с регламентом. Задачи ниже помечены
> `[backend]`, `[ui]`.

---

## Backend: process-engine

## T-01 [backend]: DTO `ProcessBpmnDto` + сервисные методы `getProcessBpmn`/`deleteProcess`

- Зависимости: —
- Действия (design.md §4.1, §4.2, ADR-002/003):
  - `dto/ProcessBpmnDto.java` — record
    `(String processKey, int version, String deploymentId, String resourceName,
    String bpmnXml)` (Javadoc с полями; маппинг из Camunda явный).
  - `service/ProcessService`:
    - `ProcessBpmnDto getProcessBpmn(String processKey)` — пустой/blank → 400
      (`IllegalArgumentException`); `latestVersion()` → не найдено →
      `ProcessNotFoundException` → 404; `repositoryService.getProcessModel(
      processDefinitionId)` → строка UTF-8 → DTO; прочие ошибки движка —
      **не перехватывать** → 500;
    - `void deleteProcess(String processKey)` — пустой/blank → 400; собрать все
      `deploymentId` по ключу (через `createProcessDefinitionQuery()
      .processDefinitionKey(key).list()`); пусто → `ProcessNotFoundException` → 404;
      для каждого `repositoryService.deleteDeployment(id, true)`; прочие ошибки
      движка — **не перехватывать** → 500.
- Критерии готовности:
  - `./mvnw -B -pl process-engine test` → BUILD SUCCESS (существующие unit-тесты
    не падают);
  - DTO record, маппинг явный; в `ProcessService` нет `@Value`; DI через конструктор;
    никаких новых backend-зависимостей в `pom.xml` (Camunda уже есть).
- Ожидаемые тесты: покрываются в T-03 (unit).

## T-02 [backend]: эндпоинты `GET /{key}/bpmn` и `DELETE /{key}` в контроллере

- Зависимости: T-01
- Действия (design.md §4.1, §4.2, ADR-002/003):
  - `controller/ProcessController`:
    - `@GetMapping("/{processKey}/bpmn")` → `getProcessBpmn(processKey)` →
      `200 ProcessBpmnDto`;
    - `@DeleteMapping("/{processKey}")` → `deleteProcess(processKey)` → `204`
      (`ResponseEntity.noContent()` / `void`).
  - Существующие `GET /processes`, `POST /processes`, `POST .../{key}/start` —
    **без изменений** (NFR-05).
- Критерии готовности:
  - `./mvnw -B -pl process-engine test` → BUILD SUCCESS;
  - контроллер тонкий (без бизнес-логики), DI через конструктор; `git diff` не
    затрагивает сигнатуры существующих эндпоинтов.
- Ожидаемые тесты: `ProcessControllerTest` (см. T-03).

## T-03 [backend]: unit-тесты сервиса/контроллера (без Spring-контекста)

- Зависимости: T-01, T-02
- Действия (design.md §4, §11; папка разработчика):
  - `ProcessServiceTest` (Mockito: `RepositoryService`):
    - `getProcessBpmn`: пустой/blank ключ → `IllegalArgumentException` (400);
      не найден → `ProcessNotFoundException` (404); найден — `latestVersion()` и
      `getProcessModel` вызваны, DTO содержит корректные поля и `bpmnXml`
      (AC-03);
    - `deleteProcess`: пустой/blank → 400; нет деплоев → 404; несколько
      `deploymentId` → каждый удалён с `deleteDeployment(id, true)` (AC-04);
      прочие `ProcessEngineException` **не перехватывается** (→ 500);
  - `ProcessControllerTest` (MockMvc + mock `ProcessService`): GET `.../bpmn` →
    200 + DTO; не найден → 404; пустой ключ → 400; DELETE → 204; удаление
    несуществующего → 404.
- Критерии готовности:
  - `./mvnw -B -pl process-engine test` → BUILD SUCCESS (unit без Spring-контекста,
    без `./data/h2`, без сети/брокера);
  - unit-тесты не зависят от порядка и внешних сетей.
- AC: FR-03/FR-04, AC-03/AC-04 (частично, unit), AC-05 (частично).

## T-04 [backend]: проверка `GlobalExceptionHandler` + финальная сборка

- Зависимости: T-01..T-03
- Действия (design.md §4, §8, ADR-002/003, наследует ADR-005 TASK-003):
  - **Изменений в `GlobalExceptionHandler` не требуется** — убедиться, что
    `ProcessNotFoundException` → 404, `IllegalArgumentException` → 400, generic →
    500 уже обрабатываются (для новых эндпоинтов). Если новый тип ошибки движка
    нужно явно перевести в 500 — проверить, что он **не** маскируется под 4xx.
  - `./mvnw -B -pl process-engine verify` → BUILD SUCCESS (unit; failsafe без
    `*IT` от разработчика — «No tests to run» допустимо);
  - задокументировать в `02-development/round-01/changes.md`: фактический метод
    получения BPMN-ресурса (`getProcessModel` vs `getResourceAsStream`) и
    маппинг 400/404/500;
  - описать контракт для IT-тестов (зона тестировщика): GET `.../bpmn` (валидный →
    200; несуществующий ключ → 404; пустой ключ → 400), DELETE `.../{key}`
    (валидный → 204 + список пуст; повторный → 404; 500 — искусственный);
    существующий `POST .../start` → 202/400/404 и `POST /processes` → 201/400 —
    не сломаны (NFR-05).
- Критерии готовности:
  - `./mvnw -B -pl process-engine verify` → BUILD SUCCESS;
  - `changes.md` заполнен; git-diff в области `process-engine/**`;
    нет `data/**`/`target/**` в git.
- AC: FR-04/FR-05/FR-06, AC-06 (частично — сборка), NFR-01 (частично).

---

## UI: process-ui/frontend (шаг FRONTEND_DEVELOPMENT)

## T-05 [ui]: зависимость bpmn-io + базовые типы

- Зависимости: —
- Действия (design.md §7.2, ADR-004, NFR-02):
  - `package.json`: в `dependencies` добавить **only** `bpmn-js`, `bpmn-moddle`,
    `camunda-bpmn-js`, `diagram-js` (явные версии, совместимые с Camunda 7.x);
    `npm i` → обновить `package-lock.json`.
  - `types/process.ts`: добавить `ProcessBpmn` (процессКей, version,
    deploymentId, resourceName, bpmnXml) — зеркало `dto.ProcessBpmnDto`.
- Критерии готовности:
  - `npm install`/`npm ci` в `process-ui/frontend` → успех; `npm run build` без
    ошибок (AC-08); `npx tsc --noEmit` без ошибок;
  - git diff `package.json` — **только** bpmn-io (ADR-004, NFR-02).
- AC: FR-01, AC-08, NFR-02.

## T-06 [ui]: `api/processesApi.ts` — `getProcessBpmn`/`deleteProcess`

- Зависимости: T-05
- Действия (design.md §9.1, ADR-002/003, NFR-03):
  - `api/processesApi.ts`: добавить
    - `getProcessBpmn(processKey): Promise<ProcessBpmn>` — `GET
      /api/v1/processes/{key}/bpmn` (относительный путь, без CORS),
      переиспользовать `ApiError`/`parseResponse`;
    - `deleteProcess(processKey): Promise<void>` — `DELETE
      /api/v1/processes/{key}`; `checkResponse` (успех — 204, `response.ok`);
      не-JSON/без тела — корректная обработка.
  - Пути — относительные; `ApiError` — импорт из `./tasksApi`.
- Критерии готовности:
  - `npx tsc --noEmit` без ошибок; `npm run build` без ошибок;
  - пути относительные (без порта/абсолютного URL); `deleteProcess` корректно
    обрабатывает 204 и 404.
- AC: FR-04/FR-06, AC-04/AC-07, NFR-03.

## T-07 [ui]: `ProcessEditorModal` — встроенный моделлер (create/edit)

- Зависимости: T-05, T-06
- Действия (design.md §9.2, ADR-001/004/005, DEC-002/003):
  - `components/ProcessEditorModal.tsx` (новый, на базе существующего `Modal`);
    props `{ mode: 'create'|'edit', initialBpmn?, resourceName?, processKey?,
    onCancel, onSaved }`;
  - инициализация `bpmn-js` (bpmn-js + camunda-bpmn-js + diagram-js); при `edit` —
    `bpmnJS.importXML(initialBpmn)`; при `create` — пустая/стартовая диаграмма;
  - кнопка **«Загрузить в систему»**: `bpmnJS.saveXML({ format: true })` →
    `new File([xml], fileName, { type:'application/xml' })` → `uploadProcess(file)`.
    `fileName` — `resourceName` (edit) или fallback `processKey + '.bpmn'`/`'process.bpmn'`
    (create), обязательно `.bpmn`/`.bpmn20.xml` (ADR-001, ADR-002 TASK-007);
  - доп. загрузка `.bpmn`-файла: `<input type="file" accept=".bpmn,.bpmn20.xml">`
    → `importXML` текста файла → деплой той же кнопкой (DEC-002);
  - после `201` → `onSaved()` (закрыть + обновить список); ошибки
    (невалидная схема → 400, 404, 500) — внутри панели, панель не закрывается (AC-05);
  - импорт CSS bpmn-js (`bpmn-js/dist/assets/*.css`, `.../bpmn-font/css/bpmn-embedded.css`);
    стили — под классом `.process-editor`;
  - существующий `ProcessCreateModal` — заменить/переиспользовать (ADR-005).
- Критерии готовности:
  - `npm run build` → успех; `npx tsc --noEmit` без ошибок;
  - моделлер рендерится, схемы импортируются, сохранение в `uploadProcess` с
    корректным `File`/именем; ошибки отображаются в панели.
- AC: FR-01/FR-02/FR-05, AC-01/AC-02/AC-05, ADR-001/005.

## T-08 [ui]: кнопки «Редактировать»/«Удалить» в `ProcessListView` + композиция `App.tsx`

- Зависимости: T-06, T-07
- Действия (design.md §9.1, §9.4, ADR-003/005):
  - `ProcessListView.tsx`: новая колонка «Действия» с **нативными** текстовыми
    кнопками **«Редактировать»** и **«Удалить»** на каждую строку; props
    `onEdit(process)`/`onDelete(process)`; другие колонки/состояния — без изменений;
  - `App.tsx`: состояния
    `editor: { mode, processKey?, initialBpmn?, resourceName? } | null` и
    `deleteKey: string | null`; обработчики:
    - `onEdit` — `getProcessBpmn(key)` → открыть редактор в `edit` с `initialBpmn`;
      ошибка загрузки → error-блок в списке, редактор не открывается;
    - `onDelete` — открыть нативный `Modal` подтверждения («Удалить процесс
      {key}? Все версии и инстансы будут удалены безвозвратно.»), кнопки
      «Удалить»/*«Отмена»*; по «Удалить» → `deleteProcess(key)` → 204 → закрыть +
      `refresh()`; `404` → сообщение + перезапрос списка; иные ошибки → error-блок;
    - рендер `ProcessEditorModal` (create/edit) поверх списка; логика «Задачи» —
      без изменений.
  - `styles.css`: классы панели моделлера, кнопок, подтверждения — нативные.
- Критерии готовности:
  - `npm run build` → успех; `npx tsc --noEmit` без ошибок;
  - «Редактировать» открывает моделлер с загруженным BPMN и деплоит новую версию;
    «Удалить» подтверждает и каскадно удаляет, список обновляется; ошибки 404/500
    отображаются, действие не молчит (AC-05);
  - раздел «Процессы» (существующий деплой по файлу) и раздел «Задачи» — без
    регресса; `package.json` не расширяется сверх bpmn-io.
- AC: FR-01/03/04/05, AC-01/02/03/04/05, NFR-02/03.

---

## Соответствие задач критериям приёмки (IT — зона тестировщика)

| AC | Дизайн | Unit (разработчик) | IT (тестировщик) |
|---|---|---|---|
| AC-01 | §9.2, §11 | T-05/T-07 (моделлер, сборка) | — |
| AC-02 | §9.2, §11 | T-07 (onSaved) | после деплоя определение видно в списке |
| AC-03 | §4.1, §9.1, §11 | T-03 (getProcessBpmn), T-08 | `GET /api/v1/processes/{key}/bpmn` → 200 + XML последней версии |
| AC-04 | §4.2, §9.1, §11 | T-03 (deleteProcess), T-08 | `DELETE /api/v1/processes/{key}` → 204, список пуст; повторный → 404; инстансы/история удалены |
| AC-05 | §4, §9.4, §11 | T-03/T-04 (400/404/500), T-07/T-08 | невалидная схема → 400; отсутствующий процесс → 404; 500 без маскировки |
| AC-06 | §10 | T-04 (verify) | `./mvnw -B verify` → BUILD SUCCESS; существующие `*IT` не регрессируют; `POST .../start`/`POST /processes` не сломаны |
| AC-07 | §7.1, §11 | T-06 (пути) | gateway: `GET .../bpmn` и `DELETE .../` доступны; same-origin без CORS |
| AC-08 | §10, ADR-004 | T-05 (bpmn-io собирается) | `npm run build` → успех; git diff `package.json` — только bpmn-io |

## Запреты на раунд

- Не создавать `*IT.java` и `src/test/resources/it/**` (зона тестировщика).
- Не изменять `process-gateway` (конфиг маршрута уже покрывает новые пути),
  `process-model`, существующий `POST /api/v1/processes` и
  `POST /api/v1/processes/{processKey}/start` (NFR-05).
- Не вводить backend-зависимости сверх Camunda (в `process-engine/pom.xml` —
  без изменений).
- Не маскировать `ProcessEngineException` под 4xx (ADR-002/003) — кроме
  контрактных 400/404 (`IllegalArgumentException`, `ProcessNotFoundException`).
- Не добавлять внешние UI-библиотеки сверх bpmn-io (NFR-02, ADR-004);
  `package.json` — только bpmn-io; иконочные/кнопочные наборы — запрещены.
- Не добавлять CORS/`@CrossOrigin` (NFR-03).
- Не коммитить `data/**`, `target/**`, `node_modules/`, `dist/`.
- Не использовать `@Value`; DI только через конструктор (NFR-06).
