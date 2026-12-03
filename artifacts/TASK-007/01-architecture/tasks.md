# Задачи разработки — TASK-007, round-01

Основа: `design.md` (ревизия 1), ADR-001..005, `00-intake/decisions.md`
(DEC-001..004). Все backend-команды — **из корня проекта** (NFR-01), через
`./mvnw`; фронтенд-команды — из `process-ui/frontend`, `npm run build`/
`npx tsc --noEmit`.

## Зоны записи

- **Backend (process-engine, разработчик):** `process-engine/src/main/**`,
  `process-engine/src/test/**` (**кроме `*IT.java`** — зона тестировщика),
  `process-engine/pom.xml` (при необходимости), `artifacts/TASK-007/02-development/**`.
- **Gateway (конфигурация):** `process-gateway/src/main/resources/application.yml`.
- **Frontend:** `process-ui/frontend/src/**`, `process-ui/frontend/styles.css`
  (через `frontend`/разработчик — см. регламент FRONTEND_DEVELOPMENT).
- **Запрещено:** `*IT.java`, `src/test/resources/it/**`, корневой `pom.xml`,
  модули вне указанных, `process-model`, `artifacts/00-intake/**`,
  `artifacts/01-architecture/**`.

Правила: DI только через конструктор, без `@Value`; DTO record; контроллер
тонкий (NFR-06); ошибки — через единый `ApiError`/`GlobalExceptionHandler`;
не «чинить молча» — вопросы в `questions-to-manager.md`.

> **TASK-007 — backend (process-engine) и конфигурация gateway выполняются
> разработчиком; UI-часть (process-ui/frontend) выполняется фронтендовым
> агентом (шаг FRONTEND_DEVELOPMENT)** в соответствии с регламентом. Задачи
> ниже помечены `[backend]`, `[gateway]`, `[ui]`.

---

## Backend: process-engine

## T-01 [backend]: DTO `ProcessDefinition` + сервисные методы `listProcesses`/`deployProcess`

- Зависимости: —
- Действия (design.md §4.1, §4.2, ADR-001/002):
  - `dto/ProcessDefinition.java` — record
    `(String processKey, String name, int version, Instant deploymentTime,
    String deploymentId, String resourceName)` (Javadoc с полями, маппинг из
    `org.camunda.bpm.engine.repository.ProcessDefinition` явный).
  - `exception/InvalidBpmnException.java` — `extends RuntimeException`
    (→ 400, сообщение «Некорректный BPMN-файл»).
  - `service/ProcessService`: добавить
    `List<dto.ProcessDefinition> listProcesses()` и
    `dto.ProcessDefinition deployProcess(MultipartFile file, String name)`.
- Критерии готовности:
  - `./mvnw -B -pl process-engine test` → BUILD SUCCESS (существующие unit-тесты
    не падают);
  - DTO record, маппинг явный; в `ProcessService` нет `@Value`; DI через конструктор.
- Ожидаемые тесты: покрываются в T-03 (unit).

## T-02 [backend]: эндпоинты `GET/POST /api/v1/processes` в контроллере

- Зависимости: T-01
- Действия (design.md §4, ADR-001/002):
  - `controller/ProcessController` — `@GetMapping` (без пути) →
    `listProcesses()` → `200 ProcessDefinition[]`; `@PostMapping`
    (`multipart/form-data`): `@RequestPart("file") MultipartFile`,
    `@RequestParam(value="name", required=false) String name`,
    `@Valid`/проверка `name @Size(max=255)` → `deployProcess(file,name)` →
    `201 ProcessDefinition`. Существующий `POST .../{processKey}/start` —
    **без изменений** (NFR-05).
  - `server.servlet.multipart`-лимиты — при необходимости (дефолт Boot 1 MB;
    если BPMN > 1 MB — настроить, без секретов).
- Критерии готовности:
  - `./mvnw -B -pl process-engine test` → BUILD SUCCESS;
  - контроллер тонкий (без бизнес-логики), DI через конструктор; существующий
    `start` эндпоинт не изменён (`.git diff` не затрагивает его сигнатуру).
- Ожидаемые тесты: `ProcessControllerTest` (см. T-03).

## T-03 [backend]: unit-тесты сервиса/контроллера (без Spring-контекста)

- Зависимости: T-01, T-02
- Действия (design.md §4, §12.1; папка разработчика):
  - `ProcessServiceTest` (Mockito: `RepositoryService`):
    - `listProcesses`: задан `latestVersion()` + сортировка по `deploymentTime`
      desc; DTO маппится (поля, `deploymentTime` → `Instant`); пусто → `[]`
      (AC-02);
    - `deployProcess`: `createDeployment().addInputStream(resourceName, stream)`
      + `enableDuplicateFiltering` + `deploy()` вызваны; имя деплоя = переданное
      или имя файла (AC-04); после деплоя возвращается `dto.ProcessDefinition`;
    - parse-ошибка Camunda → `InvalidBpmnException` (400); прочая
      `ProcessEngineException` **не перехватывается** (→ 500) (AC-05, «не
      маскировать», ADR-002);
    - пустой/`null` файл, неверное расширение → `InvalidBpmnException` (400).
  - `ProcessControllerTest` (MockMvc + mock `ProcessService`): GET → 200 массив;
    POST `multipart` → 201 + `ProcessDefinition`; отсутствующий файл → 400;
    повреждённый BPMN → 400; `name` > 255 → 400.
- Критерии готовности:
  - `./mvnw -B -pl process-engine test` → BUILD SUCCESS (unit без Spring-контекста,
    без `./data/h2`, без сети/брокера);
  - unit-тесты не зависят от порядка и внешних сетей.
- AC: FR-05, AC-02 (частично, unit), AC-04 (частично), AC-05 (частично).

## T-04 [backend]: `GlobalExceptionHandler` — обработчики 400 (InvalidBpmn, missing part, размер)

- Зависимости: T-01
- Действия (design.md §4.2, ADR-002):
  - `exception/GlobalExceptionHandler` — добавить:
    - `@ExceptionHandler(InvalidBpmnException.class)` → 400 + `ex.getMessage()`;
    - `@ExceptionHandler(MissingServletRequestPartException.class)` → 400
      («Не указан файл BPMN»);
    - `@ExceptionHandler(MaxUploadSizeExceededException.class)` → 400
      («Слишком большой файл»);
  - `IllegalArgumentException` / `ProcessNotFoundException` / generic (500) —
    **существующие**, без изменений; **не** оборачивать `ProcessEngineException`
    в 400 целиком (ADR-002).
- Критерии готовности:
  - `./mvnw -B -pl process-engine test` → BUILD SUCCESS;
  - `ApiError` формат сохранён (timestamp/status/error/message/fields);
    стектрейсы наружу не отдаются (NFR-06).
- Ожидаемые тесты: покрываются в T-03 (контроллер) при необходимости;
  доп. — на усмотрение разработчика (unit).
- AC: FR-06, AC-05 (backend-часть), NFR-06.

## T-05 [backend]: финальная сборка process-engine + контракт для IT (зона тестировщика)

- Зависимости: T-01..T-04
- Действия (design.md §11, §12, §14):
  - `./mvnw -B -pl process-engine verify` → BUILD SUCCESS (unit; failsafe без
    `*IT` от разработчика — «No tests to run» допустимо);
  - задокументировать в `02-development/round-01/changes.md` фактический тип
    parse-исключения Camunda (ADR-002) и маппинг 400/500;
  - описать контракт для IT-тестов (зона тестировщика): GET список, POST деплой
    (валидный → 201; повреждённый → 400; пустой файл → 400; 500 — искусственный),
    существующий `POST .../start` → 202/400/404 (не сломан, NFR-05).
- Критерии готовности:
  - `./mvnw -B -pl process-engine verify` → BUILD SUCCESS;
  - `changes.md` заполнен; git-diff в области `process-engine/**`;
    нет `data/**`/`target/**` в git.
- AC: FR-05, AC-06 (частично — сборка), NFR-01 (частично).

---

## Gateway (конфигурация)

## T-09 [gateway]: маршрут `/api/v1/processes/**` → engine (8082) перед `/api/v1/**` → model (8081)

- Зависимости: —
- Действия (design.md §7.1, ADR-003, DEC-003):
  - `process-gateway/src/main/resources/application.yml`: добавить маршрут
    `process-engine-processes` (`order: -1`, `Path=/api/v1/processes/**` →
    `http://localhost:8082`) **перед** существующим `process-model-api`
    (`Path=/api/v1/**` → 8081). Общий маршрут — сохранить.
- Критерии готовности:
  - конфигурация валидна (YAML), порядок маршрутов — специфичный первым с
    `order: -1` (ADR-003);
  - CORS-настройки **не добавлены**; Maven-зависимостей в
    `process-gateway/pom.xml` **не добавлено** (NFR-05);
  - git-diff — только `process-gateway/src/main/resources/application.yml`.
- Ожидаемые тесты: `GatewayWebIT` (тестировщик) — `GET /api/v1/processes` через
  gateway → корректный ответ движка (при поднятых сервисах); `/` и `/actuator/**`
  — без изменений.
- AC: FR-07, AC-07, NFR-03, NFR-05.

---

## UI: process-ui/frontend (шаг FRONTEND_DEVELOPMENT)

## T-10 [ui]: боковое меню + разделы в `App.tsx` (без регресса «Задачи»)

- Зависимости: —
- Действия (design.md §9.1, ADR-004):
  - `App.tsx`: состояние `activeView: 'tasks'|'processes'` (по умолчанию
    `'tasks'`); рендер `Sidebar` слева + условный контент: `tasks` — существующий
    раздел задач (список, модал создания, инлайн-смена состояния, пагинация) —
    **без функциональных изменений**; `processes` — `ProcessListView`.
  - `components/Sidebar.tsx` (новый): нативные кнопки «Задачи»/«Процессы»,
    активная — класс `active` (FR-01); колбэк выбора.
  - `styles.css`: классы сайдбара, раскладки (левая колонка + контент),
    активного пункта — нативные.
- Критерии готовности:
  - `npm run build` в `process-ui/frontend` → успех; `npx tsc --noEmit` без ошибок;
  - «Задачи» открывается по умолчанию и показывает существующий список
    задач (модал/инлайн не сломаны, FR-02); «Процессы» переключает контент;
  - `api/tasksApi.ts`, `types/task.ts`, компоненты задач — **без изменений**
    (ADR-005); `package.json` не расширен (NFR-02).
- AC: FR-01, FR-02, AC-01.

## T-11 [ui]: раздел «Процессы» — список, модал загрузки BPMN

- Зависимости: T-10
- Действия (design.md §9.2-9.4, ADR-001/002/004/005):
  - `types/process.ts` (новый): `ProcessDefinition` (processKey, name, version,
    deploymentTime, deploymentId, resourceName).
  - `api/processesApi.ts` (новый): `listProcesses()`, `uploadProcess(file, name?)`;
    импорт `ApiError` из `./tasksApi`; относительные пути `/api/v1/processes`;
    `uploadProcess` — `FormData` без ручного `Content-Type`.
  - `components/ProcessListView.tsx` (новый): таблица определений
    (ключ/имя/версия/время) + кнопка «Добавить процесс» + состояния
    (loading/error/empty).
  - `components/ProcessCreateModal.tsx` (новый): на базе существующего `Modal`;
    поле файла (`accept=".bpmn,.bpmn20.xml"`, обязат.) + опц. имя; отправка →
    `uploadProcess`; после 201 → закрыть + обновить список; ошибки —
    в модале (не закрывать).
- Критерии готовности:
  - `npm run build` → успех; `npx tsc --noEmit` без ошибок;
  - выбор «Процессы» → `GET /api/v1/processes` → таблица (AC-02);
  - «Добавить процесс» → модал; валидный BPMN → 201 → закрыть + список обновлён
    (AC-03/04); ошибки (400/500/отсутствие файла) — в модале (AC-05);
  - единый `ApiError` для задач/процессов (импорт из `tasksApi`); пути relative (NFR-03);
  - `package.json` не расширен; `tasksApi`/`types/task.ts` не изменены (ADR-005).
- AC: FR-03/04/05/06, AC-02/03/04/05.

---

## Соответствие задач критериям приёмки (IT — зона тестировщика)

| AC | Дизайн | Unit (разработчик) | IT (тестировщик) |
|---|---|---|---|
| AC-01 | §9.1, §11 | T-10 (сборка, разметка) | — |
| AC-02 | §4.1, §9.2, §11 | T-03 (listProcesses), T-11 | `GET /api/v1/processes` через gateway → корректный список |
| AC-03 | §9.3, §11 | T-11 (модал) | — |
| AC-04 | §4.2, §9.3, §11 | T-03 (deploy), T-11 | `POST /api/v1/processes` (валидный BPMN) → 201; определение видно в списке |
| AC-05 | §4.2, §9.4, §11 | T-03/T-04 (400/500), T-11 (модал) | повреждённый BPMN → 400; пустой файл → 400; 500 без маскировки |
| AC-06 | §10 | T-05 (verify) | `./mvnw -B verify` → BUILD SUCCESS; существующие `*IT` model/engine не регрессируют; `POST .../start` → 202/400/404 |
| AC-07 | §7.1, §9.2, §11 | T-09 (config) | gateway: `GET`/`POST /api/v1/processes` доступны; same-origin без CORS |

## Запреты на раунд

- Не создавать `*IT.java` и `src/test/resources/it/**` (зона тестировщика).
- Не вводить межмодульные `net.tyt.process`-зависимости (DEC-005/ADR-004).
- **Не изменять** существующий `POST /api/v1/processes/{processKey}/start`
  (контракт 202/400/404, ADR-005 TASK-003) и `process-model` (NFR-05).
- Не маскировать `ProcessEngineException` (кроме parse-ошибки BPMN) под 400
  (ADR-002); не «чинить молча» расхождение дизайна — вопрос менеджеру.
- Не добавлять UI-библиотеки (NFR-02, ADR-004); `package.json`/`pom.xml` — без
  новых зависимостей (кроме необходимого).
- Не добавлять CORS/`@CrossOrigin` (NFR-03, ADR-003).
- Не коммитить `data/**`, `target/**`, `node_modules/`, `dist/`.
- Не использовать `@Value`; DI только через конструктор (NFR-06).
