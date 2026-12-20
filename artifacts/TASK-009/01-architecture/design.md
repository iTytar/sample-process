# Design: TASK-009 — встроенный Camunda-моделлер (bpmn-js), кнопки «Редактировать»/«Удалить» в списке процессов, backend-эндпоинты получения BPMN и каскадного удаления деплоя

- Роль: architect
- Раунд: 01
- Ревизия: 1 (2026-12-06)
- Входы: `00-intake/requirements.md` (FR-01..07, NFR-01..06, AC-01..08),
  `00-intake/decisions.md` (DEC-001..004), `00-intake/questions.md` (Q-MGR-01..04),
  `artifacts/TASK-007/00-intake/requirements.md` + `artifacts/TASK-007/01-architecture/design.md`
  (эталон раздела «Процессы», деплой BPMN, маршрут gateway, ADR-001..005),
  `artifacts/TASK-003/01-architecture/design.md` (эталон process-engine: standalone-ядро, ADR-005 «не маскировать»),
  `artifacts/TASK-002/01-architecture/design.md` (эталон process-model: DTO/ApiError/конвенции),
  `artifacts/TASK-006/01-architecture/design.md` (нативный модал/инлайн-паттерн),
  код `process-engine/src/main/java/net/tyt/process/engine/**`,
  `process-engine/src/main/resources/application.yml`, `process-engine/pom.xml`,
  `process-gateway/src/main/resources/application.yml`, `process-gateway/pom.xml`,
  `process-ui/frontend/src/**`, `process-ui/frontend/package.json`, `process-ui/frontend/vite.config.ts`,
  `AGENTS.md`, `references/stacks/java-spring.md`, `references/stacks/frontend-react.md`
- Статус: READY_FOR_DEVELOPMENT (см. `step.json`)

## История ревизий

- **Ревизия 1** (2026-12-06): исходный дизайн. Реализует DEC-001..DEC-004.
  Новые ADR-001..005. Изменения локализуются в `process-engine`
  (REST получение BPMN-ресурса + каскадное удаление), `process-ui/frontend`
  (моделлер bpmn-js + кнопки «Редактировать»/«Удалить»). Маршрут gateway и
  контракт деплоя `POST /api/v1/processes` **не меняются** (переиспользуются);
  существующий `POST /api/v1/processes/{processKey}/start` **не ломается** (NFR-05).

---

## 1. Контекст и цели

После TASK-007 раздел «Процессы» в `process-ui` — это `ProcessListView`
(таблица определений: ключ/имя/версия/время деплоя), кнопка «Добавить процесс» =
`ProcessCreateModal` (деплой BPMN по файлу через `POST /api/v1/processes`,
multipart), `api/processesApi.ts` (`listProcesses`, `uploadProcess`),
`types/process.ts` (`ProcessDefinition`). Данные — через `process-gateway`
(same-origin, без CORS). Backend `process-engine` (8082, standalone-ядро
Camunda 7.24) публикует `GET /api/v1/processes` (список), `POST
/api/v1/processes` (деплой по файлу), `POST /api/v1/processes/{processKey}/start`
(TASK-003/008). **Нет** эндпоинтов получения BPMN-ресурса и удаления деплоя.

Цель задачи — расширить раздел «Процессы» **встроенным Camunda-моделлером
(bpmn-io: `bpmn-js` + `bpmn-moddle` + `camunda-bpmn-js` + `diagram-js`)**,
кнопками **«Редактировать»** и **«Удалить»**, и соответствующими backend-
эндпоинтами `process-engine`:

1. **Создание** (DEC-002): в окне создания — встроенный моделлер; пользователь
   рисует BPMN-схему; кнопка **«Загрузить в систему»** деплоит её в Camunda.
   Загрузка готового файла сохраняется дополнительно.
2. **Редактирование** (DEC-003): кнопка «Редактировать» в строке списка открывает
   моделлер с предварительно загруженным **текущим** (последним) BPMN; после
   правок деплой создаёт **новую версию** (старая сохраняется).
3. **Удаление** (DEC-004): кнопка «Удалить» выполняет **каскадное удаление**
   (`repositoryService.deleteDeployment(id, cascade=true)`): все версии
   определения + инстансы + история.

### Архитектурные соображения

- **Деплой — переиспользование, а не новый эндпоинт (ADR-001).** Моделлер выдаёт
  BPMN-XML (строка). Frontend конвертирует её в `File` и отправляет существующим
  `POST /api/v1/processes` (multipart) — контракт деплоя **не меняется**, ломать
  его нельзя (NFR-05, ограничения requirements.md). Отдельный эндпоинт деплоя
  не вводится.
- **`process-engine` — два новых эндпоинта (ADR-002, ADR-003).**
  `GET /api/v1/processes/{processKey}/bpmn` (текущий BPMN-XML последней версии,
  для «Редактировать») и `DELETE /api/v1/processes/{processKey}` (каскадное
  удаление **всех** версий процесса по ключу). Оба — под существующим префиксом
  `/api/v1/processes/**` → gateway-маршрут **уже покрывает** их, поэтому
  конфигурация `process-gateway` **не меняется** (NFR-05).
- **«Не маскировать» (ADR-002/003, наследует ADR-005 TASK-003).** Отсутствующий
  процесс/деплой, пустой `processKey` → **4xx** (404/400, ошибка запроса
  клиента); прочие ошибки движка (чтение ресурса, каскадное удаление) → **500**
  с фиксированным сообщением, детали — ERROR-лог. Никакого глухого перевода
  `ProcessEngineException` в 4xx.
- **Моделлер — единственная внешняя UI-зависимость (NFR-02, ADR-004).** В
  `process-ui/frontend` добавляется только пакет bpmn.io
  (`bpmn-js`, `bpmn-moddle`, `camunda-bpmn-js`, `diagram-js`). Модал/кнопки/список/
  подтверждение удаления — **нативные** (React/TS/CSS), без иконочных библиотек.
- **Единый редактор create/edit (ADR-005).** Одна модальная панель
  `ProcessEditorModal` с bpmn-js обслуживает и создание (пустая схема), и
  редактирование (предзагрузка BPMN). Кнопки нативные.
- Изменения **локализованы**: `process-engine/**`, `process-ui/frontend/**`;
  `process-model`, `process-gateway` (конфиг), контракты деплоя и `start` **не
  затрагиваются** (NFR-05).

---

## 2. Границы решения и что вне scope

Входит:

- **process-engine**: `GET /api/v1/processes/{processKey}/bpmn` (текущий BPMN-XML
  последней версии определения) и `DELETE /api/v1/processes/{processKey}`
  (каскадное удаление всех версий), DTO `ProcessBpmnDto`, сервисные методы
  `getProcessBpmn`/`deleteProcess` с «не маскировать», unit-тесты сервиса/
  контроллера (зона разработчика) и контракт для IT-тестов (зона тестировщика).
- **process-ui/frontend**: зависимость bpmn-io; `ProcessEditorModal` (моделлер
  create/edit), кнопки «Редактировать»/«Удалить» + подтверждение удаления в
  `ProcessListView`, `getProcessBpmn`/`deleteProcess` в `api/processesApi.ts`,
  тип `ProcessBpmn` в `types/process.ts`, композиция в `App.tsx`, стили в
  `styles.css`. Раздел «Задачи» (TASK-006) и существующий раздел «Процессы»
  (деплой по файлу) **не регрессируют**.

Вне scope (requirements.md + решения DEC-001..004):

- аутентификация/авторизация;
- пагинация списка процессов (полный список, как TASK-007);
- экспорт/импорт диаграмм в отдельные файлы (кроме существующего деплоя по
  файлу, который сохраняется как доп. возможность — DEC-002);
- редактирование/удаление отдельных (не последних) версий; откат версий;
- история состояний / другие разделы меню;
- CORS/`@CrossOrigin` (same-origin, NFR-03);
- новые backend-зависимости (не нужны — Camunda уже в `process-engine`).

---

## 3. Компоненты и их ответственность

### 3.1 process-engine (порт 8082, standalone-ядро Camunda)

| Класс/файл | Ответственность | Изменения |
|---|---|---|
| `controller/ProcessController` | `GET /api/v1/processes/{processKey}/bpmn` (текущий BPMN-XML) + `DELETE /api/v1/processes/{processKey}` (каскадное удаление). Тонкий (NFR-06): логика → `ProcessService` | добавить 2 эндпоинта; `GET /processes`, `POST /processes`, `POST .../start` — **без изменений** |
| `service/ProcessService` | `getProcessBpmn(processKey)` (latestVersion → `getProcessModel` → DTO) и `deleteProcess(processKey)` (поиск всех деплоев процесса → `deleteDeployment(..., cascade=true)`). Пустой `processKey` → `IllegalArgumentException` (400); нет процесса/деплоев → `ProcessNotFoundException` (404) | расширить сервис |
| `dto/ProcessBpmnDto` | record: `processKey, version, deploymentId, resourceName, bpmnXml` | **новый** |
| `dto/ProcessDefinition` | без изменений (переиспользуется в списке) | — |
| `exception/GlobalExceptionHandler` | **изменений не требует**: `ProcessNotFoundException` → 404, `IllegalArgumentException` → 400, generic → 500 уже есть | — (проверить, что новые исключения идут в существующие обработчики) |
| `dto/ApiError`, `StartProcessRequest/Response` | без изменений | — |

### 3.2 process-gateway (порт 8080)

| Файл | Ответственность | Изменения |
|---|---|---|
| `src/main/resources/application.yml` | маршрут `/api/v1/processes/**` → 8082 **уже покрывает** `GET .../{key}/bpmn` и `DELETE .../{key}` (ADR-002/003) | **без изменений** (NFR-05) |

### 3.3 process-ui/frontend

| Компонент | Ответственность | Изменения |
|---|---|---|
| `App.tsx` | Состояние панели редактора: `editor: { mode, processKey, initialBpmn?, resourceName? } | null` + состояние удаления `deleteKey: string | null`. Обработчики `onEdit`/`onDelete`; рендер `ProcessEditorModal` (create/edit) и нативного `Modal` подтверждения удаления | расширить |
| `components/ProcessEditorModal.tsx` | Модальная панель с встроенным bpmn-js-моделлером (create: пустая схема; edit: предзагрузка BPMN). Кнопка **«Загрузить в систему»** — конвертация XML → `File` → `uploadProcess`. Доп. загрузка `.bpmn`-файла в моделлер (DEC-002). Ошибки — внутри панели | **новый** (расширение/замена `ProcessCreateModal`) |
| `components/ProcessListView.tsx` | Таблица + кнопки **«Редактировать»** и **«Удалить»** в каждой строке (нативные), колбэки `onEdit(process)`/`onDelete(process)` | расширить |
| `components/Modal.tsx` | Нативный модал-контейнер (переиспользуется для редактора и подтверждения удаления) | без изменений |
| `api/processesApi.ts` | `getProcessBpmn(processKey)`, `deleteProcess(processKey)`; переиспользует `ApiError`; относительные пути | расширить |
| `types/process.ts` | `ProcessBpmn` (зеркало `dto.ProcessBpmnDto`) | добавить |
| `styles.css` | стили панели моделлера, кнопок, подтверждения | добавить классы (нативные) |
| `package.json` | добавить bpmn-io (NFR-02): `bpmn-js`, `bpmn-moddle`, `camunda-bpmn-js`, `diagram-js` | **новая зависимость** (единственная, ADR-004) |

---

## 4. API-контракт process-engine

Базовый путь `/api/v1/processes` (Tomcat/MVC, JSON UTF-8). Даты — ISO-8601 UTC
с `Z`. Новые эндпоинты; существующие `GET/POST /api/v1/processes`,
`POST /api/v1/processes/{processKey}/start` — **без изменений** (NFR-05).

### 4.1 `GET /api/v1/processes/{processKey}/bpmn` — получение текущего BPMN-XML

| Метод | Путь | Описание | Успех | Ошибки |
|---|---|---|---|---|
| GET | `/api/v1/processes/{processKey}/bpmn` | BPMN-XML **последней версии** определения по ключу (для «Редактировать») | `200` `ProcessBpmnDto` | 400, 404, 500 |

- Ключ — путь (`@PathVariable`); пустой/blank → `IllegalArgumentException` → 400.
- Определение — через `RepositoryService.createProcessDefinitionQuery()
  .processDefinitionKey(processKey).latestVersion().singleResult()`; если не
  найдено → `ProcessNotFoundException(processKey)` → 404 (DEC-003: загрузка
  текущей схемы последней версии).
- BPMN-контент — через `RepositoryService.getProcessModel(processDefinitionId)`
  (стандартное API Camunda возвращает `InputStream` BPMN 2.0 XML) → читается в
  строку UTF-8 → поле `bpmnXml`.
- Поля `resourceName`/`processKey`/`version` возвращаются для однозначности и
  чтобы frontend мог задать корректное имя файла при обратном деплое.

`dto/ProcessBpmnDto` (record) — ответ одного ресурса:

```json
{
  "processKey": "sampleProcess",
  "version": 3,
  "deploymentId": "8d...-uuid",
  "resourceName": "sample-process.bpmn",
  "bpmnXml": "<?xml version=\"1.0\" ...><bpmn:definitions ...>..."
}
```

| Поле | Тип | Ограничения | Описание |
|---|---|---|---|
| `processKey` | `String` | обяз. | ключ определения |
| `version` | `int` | обяз. | версия определения (`getVersion()`) |
| `deploymentId` | `String` | обяз. | идентификатор деплоя последней версии |
| `resourceName` | `String` | может быть `null` | имя BPMN-ресурса (`getResourceName()`) |
| `bpmnXml` | `String` | обяз. | содержимое BPMN 2.0 XML (последняя версия) |

Ошибки — единый `ApiError` через `GlobalExceptionHandler`:

| Код | Условие | Источник |
|---|---|---|
| `400` | пустой/blank `processKey` | `IllegalArgumentException` |
| `404` | определение с ключом не задеплоено | `ProcessNotFoundException` |
| `500` | прочие ошибки движка (чтение ресурса, конфигурация) — **не маскируются** | generic → 500 |

**«Не маскировать»:** чтение BPMN-ресурса — это не ошибка клиента (кроме
отсутствующего процесса); `ProcessEngineException` при `getProcessModel`/запросе
**не перехватывается** → generic → 500 (реальная причина в ERROR-логе).

### 4.2 `DELETE /api/v1/processes/{processKey}` — каскадное удаление процесса

| Метод | Путь | Описание | Успех | Ошибки |
|---|---|---|---|---|
| DELETE | `/api/v1/processes/{processKey}` | Каскадное удаление **всех** версий определения (деплой(ев)) + инстансов + истории | `204 No Content` | 400, 404, 500 |

- Ключ — путь; пустой/blank → 400.
- Поиск **всех** деплоев, содержащих определение с ключом:
  `createDeploymentQuery()` по `list()` деплоев, отфильтрованных по наличию
  определения/ключу (через `createProcessDefinitionQuery().processDefinitionKey(key)`
  → множество `deploymentId`; либо `createDeploymentQuery().processDefinitionKey(key)`).
  Для **каждого** найденного `deploymentId` → `repositoryService.deleteDeployment(
  deploymentId, true)` (каскад: инстансы + история, DEC-004).
- Если деплоев/определений по ключу **нет** → `ProcessNotFoundException(processKey)`
  → 404 (в т.ч. случай «уже удалено» — повторный DELETE → 404, понятная ошибка).
- Успех — `204 No Content` (тело отсутствует).
- `processKey` — единственный параметр; каскадное удаление выполняется per
  deployment (`cascade=true`), покрывая все версии (ADR-003).

Коды ошибок (единый `ApiError`):

| Код | Условие | Источник |
|---|---|---|
| `400` | пустой/blank `processKey` | `IllegalArgumentException` |
| `404` | нет деплоя/определения по ключу (в т.ч. уже удалено) | `ProcessNotFoundException` |
| `500` | прочие ошибки движка при каскадном удалении — **не маскируются** | generic → 500 |

**«Не маскировать»:** ошибка `deleteDeployment` (нарушение целостности,
конфигурация) — не ошибка клиента → 500; отсутствие объекта удаления — 404
(это ошибка запроса: клиент указал несуществующий ключ).

### 4.3 Валидация

- `processKey` — путь, `@PathVariable`; пустой/blank проверяется в сервисе →
  `IllegalArgumentException` → 400 (тот же приём, что `processKey` в ADR-005
  TASK-003: путь-параметр нельзя аннотировать `@Valid`-полями).
- ENUM/констант на метод — не требуется (GET и DELETE различимы методом).

---

## 5. Модель данных, миграции, транзакционные границы

- **Схемы БД приложения нет.** `process-engine` работает с **собственной
  персистентностью движка Camunda** — таблицы `ACT_*` (deployment, process
  definition, runtime, history и др.) в файловом H2
  `jdbc:h2:file:./data/h2/engine`. Схема создаётся движком при старте
  (`databaseSchemaUpdate=true`); **миграции приложения не нужны** (аналогично
  TASK-007 §5).
- **Транзакционные границы:** чтение BPMN (read) и каскадное удаление (write) —
  на уровне движка (`RepositoryService`). Каскадное удаление каждого деплоя —
  атомарная операция движка; пользовательская транзакция не требуется
  (движок сам гарантирует согласованность `deleteDeployment(..., cascade=true)`
  с удалением инстансов и истории).
- Добавления/изменения **миграций не предусмотрено**; `data/` в корневом
  `.gitignore` — файлы H2 движка не коммитятся.

---

## 6. Безопасность и разграничение доступа

- Аутентификация/авторизация — вне scope (requirements.md).
- Секретов нет (NFR-04): файловый H2 с пустым паролем (локальная БД, не секрет);
  UI — только контракт/тестовые данные.
- Наружу через gateway — только `/api/v1/*`; `process-engine` (8082) напрямую из
  браузера не доступен (same-origin, NFR-03). Новые эндпоинты идут по
  существующему маршруту `/api/v1/processes/**` → 8082; `@CrossOrigin`/CORS
  **не добавляются** (наследуется ADR-004 TASK-004).
- Логи — без PII и секретов; сообщения ошибок пользователю — на русском, без
  стектрейсов (NFR-06, ADR-005 TASK-003).

---

## 7. Конфигурация и секреты

### 7.1 process-gateway — без изменений

Маршрут `/api/v1/processes/**` → 8082 (ADR-003 TASK-007) уже покрывает
`GET /api/v1/processes/{key}/bpmn` и `DELETE /api/v1/processes/{key}`.
**Ничего не добавляется** в `process-gateway` (NFR-05).

### 7.2 process-ui — зависимость bpmn-io

`process-ui/frontend/package.json` — `dependencies` добавляется **только**
bpmn.io (ADR-004, NFR-02):

```json
{
  "dependencies": {
    "react": "^18.3.1",
    "react-dom": "^18.3.1",
    "bpmn-js": "...",
    "bpmn-moddle": "...",
    "camunda-bpmn-js": "...",
    "diagram-js": "..."
  }
}
```

- Версии bpmn.io указываются явно (совместимая с Camunda 7.x, frontend-react.md).
- CSS моделлера (`bpmn-js/dist/assets/bpmn-js.css`, `.../bpmn-font/css/bpmn-embedded.css`)
  импортируется в `ProcessEditorModal` — это часть bpmn-io, не отдельная
  библиотека (NFR-02).

### 7.3 Секреты

Секретов нет (NFR-04). Multipart-лимиты деплоя — как в TASK-007 (дефолт Boot 1 MB
достаточен для BPMN). Новых секретов/`@Value` не вводится (NFR-06).

---

## 8. Наблюдаемость

- `process-engine`: `/actuator/health`, `/actuator/info` (без изменений). Логи —
  Logback. Ошибки: `ProcessNotFoundException`/`IllegalArgumentException` → INFO/WARN
  (контрактные 4xx, не сбой), прочие `ProcessEngineException`/внутренние — **ERROR**
  со стектрейсом (детали наружу не отдаются, `ApiError.message` — по контракту).
- `process-gateway`: health/info (без изменений).
- `process-ui` (клиент): ошибки API отображаются в редакторе и в списке
  (error-блоки); вкл. ошибки загрузки BPMN на «Редактировать» и каскадного
  удаления — наблюдаемость для пользователя. Метрики фронтенда — вне scope.

---

## 9. Поведение UI

### 9.1 Кнопки «Редактировать» и «Удалить» в списке (FR-03, FR-04, DEC-003, DEC-004)

`ProcessListView` добавляет в каждую строку таблицы (нативные кнопки, без
иконочных библиотек — NFR-02) столбец «Действия»:

- **«Редактировать»** — `onEdit(process)` → `App` вызывает `getProcessBpmn(
  process.processKey)` и открывает `ProcessEditorModal` в режиме `edit` с
  предзагруженным BPMN. Если загрузка BPMN завершилась ошибкой (404/500) —
  ошибка показывается в списке (error-блок), редактор не открывается.
- **«Удалить»** — `onDelete(process)` → `App` открывает нативный `Modal`
  подтверждения: «Удалить процесс {key}? Все версии и инстансы будут удалены
  безвозвратно.» Кнопки **«Удалить»**/*«Отмена»*. По подтверждению —
  `deleteProcess(process.processKey)` → 204 → закрыть модал + `refresh()` списка.
  При `404` (уже удалено) — показать сообщение и перезапросить список
  (AC-04: понятная ошибка); при прочих ошибках — error-блок в модале/списке,
  список не обновляется до успеха.

### 9.2 Панель моделлера `ProcessEditorModal` (FR-01, FR-02, FR-03, DEC-001/002/003)

Единый модальный редактор (на базе существующего `Modal`), обслуживает создание
и редактирование (`props { mode: 'create' | 'edit', initialBpmn?: string,
resourceName?: string, processKey?: string, onCancel, onSaved }`). Внутри —
**inстроенный bpmn-js-моделлер** (`bpmn-js` + `camunda-bpmn-js` + `diagram-js`):

- **create**: инициализация пустой (или стартовой) BPMN-схемы
  (`bpmn-js.createDiagram()` / `importXML` дефолтной диаграммы).
- **edit**: `bpmnJS.importXML(initialBpmn)` после открытия (DEC-003: загрузка
  текущей схемы последней версии).
- **«Загрузить в систему»** (FR-02): `bpmnJS.saveXML({ format: true })` →
  `const file = new File([xml], fileName, { type: 'application/xml' })` →
  `uploadProcess(file, name?)` (**переиспользование** `POST /api/v1/processes`,
  ADR-001). `fileName` — `resourceName` (для edit) либо `'<processKey>.bpmn'`/
  `'process.bpmn'` (для create) — обязательно с расширением `.bpmn`/`.bpmn20.xml`
  (серверная валидация, ADR-001, ADR-002 TASK-007). После `201` → `onSaved()` →
  закрыть + `refresh()`; ошибки (400/404/500) — в панели, панель не закрывается.
- **Доп. загрузка файла** (DEC-002): кнопка/поле `<input type="file"
  accept=".bpmn,.bpmn20.xml">` — выбранный файл **импортируется в моделлер**
  (`importXML` текста файла), затем деплоится той же кнопкой. Оба пути сходятся
  на «деплой текущего содержимого моделлера» (ADR-005).
- Поля/кнопки — нативные; ошибки — внутри панели (AC-05).

### 9.3 Композиция в `App.tsx`

App добавляет состояние `editor` (см. §3.3) и `deleteKey`. Рендер `Modal`
редактора и `Modal` подтверждения удаления поверх списка «Процессы». Логика
раздела «Задачи» (TASK-006) и существующий деплой по файлу — **без регресса**
(переиспользуются как есть).

### 9.4 Ошибки (FR-05, AC-05)

- «Редактировать»: ошибка загрузки BPMN → error-блок в списке; редактор не
  открывается.
- В редакторе: `saveXML`/`uploadProcess` ошибки (невалидная схема → 400,
  отсутствие процесса → 404, 5xx) → сообщение в панели, панель открыта.
- «Удалить»: `404` (уже удалено) → сообщение + перезапрос; прочие → error-блок,
  списки не обновляются до успеха.
- Действия не выполняются молча (ни одно `catch` не «проглатывает» ошибку).

---

## 10. Нефункциональные требования — как достигаются

| NFR | Механизм | Проверка |
|---|---|---|
| NFR-01 (`./mvnw -B verify` — BUILD SUCCESS, включая фронтенд-сборку) | Backend — существующие модули; фронтенд собирает bpmn-io через Vite (NFR-08, AC-08) | `./mvnw -B verify`; `npm run build` в `process-ui/frontend` |
| NFR-02 (только bpmn-io как внешняя UI-зависимость) | `package.json` — **только** `bpmn-js`/`bpmn-moddle`/`camunda-bpmn-js`/`diagram-js`; модал/кнопки/список/подтверждение — нативные (ADR-004) | git diff `package.json` — только bpmn-io; `npx tsc --noEmit`/`npm run build` без ошибок; в `styles.css` нет иконок |
| NFR-03 (доступ через gateway, same-origin, без CORS) | Относительные пути `/api/v1/processes`; gateway проксирует на сервере; `@CrossOrigin`/CORS не добавляются | код `processesApi.ts` — относительные пути; review конфигурации |
| NFR-04 (нет секретов/реальных данных) | файловый H2 с пустым паролем (не секрет); UI и DTO — без секретов; тестовые данные сгенерированы | code review; grep по `src/**` — нет секретов/`http://` (кроме gateway-маршрута) |
| NFR-05 (не регрессируют модули/контракты; локализация правок) | правки **только** в `process-engine`, `process-ui/frontend`; `process-model`, `process-gateway` (конфиг), `POST .../start`, контракт деплоя — **не изменяются** | git diff ограничен этими зонами; `POST .../start` и `POST /processes` сохраняются |
| NFR-06 (конвенции: тонкий контроллер, явный сервис, единый `GlobalExceptionHandler`, DTO) | `ProcessController` тонкий → `ProcessService` (DI конструктором, без `@Value`); ошибки — через единый `ApiError`/`GlobalExceptionHandler`; DTO record, маппинг явный | review кода (DI, отсутствие `@Value`, контроллер без логики) |

---

## 11. Критерии приёмки — способ проверки

| AC | Способ проверки |
|---|---|
| AC-01 (окно создания — встроенный моделлер; отрисовка/правка; «Загрузить в систему» → деплой) | Ручной: кнопка «Добавить процесс» → `ProcessEditorModal` с bpmn-js; нарисовать схему → «Загрузить в систему» → `POST /api/v1/processes` → 201, определение видно в списке. `npm run build` без ошибок (AC-08) |
| AC-02 (после деплоя окно закрывается, список обновляется) | Ручной: после 201 `onSaved()` → закрыть панель + `refresh()` → новое/изменённое определение видно |
| AC-03 (кнопка «Редактировать» — загрузка текущего BPMN в моделлер; после деплоя — новая версия) | Ручной: «Редактировать» → `GET /api/v1/processes/{key}/bpmn` → BPMN загружен в моделлер; изменить + деплой → в списке версия инкрементирована, старая сохранена (IT-проверка версий + ручной сценарий) |
| AC-04 (кнопка «Удалить» — каскадное удаление; несуществующий/уже удалённый — ошибка) | Ручной + IT: «Удалить» → подтверждение → `DELETE /api/v1/processes/{key}` → 204, список обновлён (процесс исчез); повторный DELETE того же ключа → 404 → понятное сообщение; удаление инстансов/истории — проверка движком |
| AC-05 (ошибки невалидной схемы/404/5xx отображаются; действие не молчит) | Ручной: невалидная схема → 400 в панели; «Редактировать» при отсутствующем процессе → 404 в списке; «Удалить» уже удалённого → 404 ⇒ сообщение |
| AC-06 (`./mvnw -B verify` — BUILD SUCCESS; существующие `*IT` не регрессируют) | Тестировщик в TESTING: `./mvnw -B verify` (failsafe `*IT`); `process-model`/`process-engine` IT — без регресса; `POST .../start` (202/400/404) и `POST /processes` (201/400) — не сломаны (разные пути) |
| AC-07 (эндпоинты `process-engine` доступны через gateway; same-origin без CORS) | Разбор конфигурации gateway (маршрут `/api/v1/processes/**` → 8082); IT: `GET .../{key}/bpmn` и `DELETE .../{key}` через gateway → корректный ответ; CORS-конфигурации нет |
| AC-08 (bpmn-io корректно собирается во фронтенд-сборке; NFR-02) | `npm run build` в `process-ui/frontend` → успех (Vite собирает bpmn-js и импортированный CSS); `npx tsc --noEmit` без ошибок; git diff `package.json` — только bpmn-io |

---

## 12. Трассировка требований

| Требование | Где | Задачи |
|---|---|---|
| FR-01 (встроенный моделлер в окне создания) | design.md §9.2, ADR-004/005 | T-05..T-08 (UI) |
| FR-02 (кнопка «Загрузить в систему» — деплой XML; после успеха закрыть+обновить) | design.md §9.2, §4 (переисп. `POST /processes`), ADR-001 | T-05..T-08 (UI) |
| FR-03 (кнопка «Редактировать» — загрузка последнего BPMN; деплой → новая версия) | design.md §9.1, §4.1, ADR-002/003 | T-01..T-04 (backend), T-05..T-08 (UI) |
| FR-04 (кнопка «Удалить» — каскадное удаление; после успеха обновление списка) | design.md §9.1, §4.2, ADR-003 | T-01..T-04 (backend), T-06..T-08 (UI) |
| FR-05 (ошибки отображаются; действие не молчит) | design.md §9.4, §4 | T-01..T-08 |
| FR-06 (новые backend-эндпоинты; существующий деплой сохраняется) | design.md §4, ADR-001/002/003 | T-01..T-04 |
| FR-07 (новые эндпоинты через gateway, same-origin) | design.md §7.1 (маршрут уже есть) | T-04 (контракт), IT |
| NFR-01..06 | §10 | T-01..T-08 |
| AC-01..AC-08 | §11 | T-01..T-08 (IT — тестировщик) |

---

## 13. ADR

| ADR | Тема |
|---|---|
| ADR-001 | Деплой схемы из моделлера — переиспользование `POST /api/v1/processes` (multipart): frontend конвертирует XML → `File`; новый эндпоинт деплоя не вводится, контракт деплоя не меняется |
| ADR-002 | `GET /api/v1/processes/{processKey}/bpmn` — JSON DTO `ProcessBpmnDto` (latestVersion → `getProcessModel`), 404 при отсутствии процесса, 400 при пустом ключе, «не маскировать» |
| ADR-003 | `DELETE /api/v1/processes/{processKey}` — каскадное удаление **всех** деплоев процесса по ключу (`deleteDeployment(cascade=true)`), 404 при отсутствии/уже удалён, «не маскировать» |
| ADR-004 | Единственная внешняя UI-зависимость — bpmn-io (bpmn-js/bpmn-moddle/camunda-bpmn-js/diagram-js); модал/кнопки/список/подтверждение — нативные; CSS моделлера импортируется из bpmn-js |
| ADR-005 | Единый нативный редактор `ProcessEditorModal` (create/edit) + предзагрузка BPMN на «Редактировать»; подтверждение удаления — нативный `Modal`; оба пути деплоя (моделлер и файл) сходятся на деплой текущего содержимого моделлера |

---

## 14. Риски и снижение

| Риск | Влияние | Снижение |
|---|---|---|
| bpmn-io добавляет реальный объём в бандл фронтенда (NFR-01/AC-06, `npm run build`) | Рост размера `dist/`, потенциальное превышение лимитов | Изолирование моделлера в `ProcessEditorModal`; проверка `npm run build` в TESTING (AC-08); без новых зависимостей сверх bpmn-io |
| Импорт CSS bpmn-js и шрифтов (bpmn-font) может конфликтовать с существующей вёрсткой | Разнобой стилей, ломка `styles.css` | Импортировать CSS bpmn-js локально в компоненте; стили панели — под классом `.process-editor`; проверка в ручном сценарии |
| Точное имя/расширение файла при конвертации XML → `File` на деплое | 400 при невалидном расширении (серверная валидация) | `fileName` всегда с `.bpmn`/`.bpmn20.xml` (использовать `resourceName`; fallback `<processKey>.bpmn`); ADR-001 |
| Каскадное удаление «всех версий» требует удаления **нескольких** деплоев (версии могут быть в разных деплоях) | Удаление только последнего деплоя оставит старые версии | `deleteProcess` находит **все** `deploymentId` по ключу и удаляет каждый с `cascade=true` (ADR-003); IT-проверка: после удаления список пуст, старых версий нет |
| Деплой мультиресурсного деплоя (один деплой содержит несколько определений) | Каскадное удаление по ключу затронет и другие определения того же деплоя | В контуре деплой всегда одного BPMN-ресурса (одно определение на деплой, ADR-001 TASK-007); задокументировано как ограничение. Вопрос менеджеру — Q-ARCH-01 |
| Повторный/конкурентный доступ к редактору (два пользователя правят одну схему) → конфликт версий | Перезапись/«двойное» инкрементирование версии | Вне scope (без многопользовательской блокировки); версия инкрементируется движком; задокументировано как ограничение |
| Тип API чтения BPMN (`getProcessModel` vs `getResourceAsStream`) может отличаться в Camunda 7.24 | Неверный способ получения XML | Замысел зафиксирован (получить BPMN 2.0 XML последней версии); фактический метод подтверждается при реализации, при сомнении — вопрос менеджеру (паттерн «не чинить молча») |
| Регресс раздела «Задачи»/существующего деплоя по файлу при рефакторинге `App.tsx`/`ProcessListView` | Потеря существующей функциональности | Логика задач не меняется; существующий деплой по файлу сохраняется (DEC-002) как доп. путь; рефакторинг минимален (ADR-005). Проверка — сборка + ручной сценарий AC-01/AC-02 |

---

## 15. Открытые вопросы

См. `questions-to-manager.md` (Q-ARCH-01). Решения, принятые архитектором и
покрытые ADR: переиспользование деплоя (ADR-001), JSON-контракт получения BPMN
(ADR-002), каскадное удаление по ключу (ADR-003), только bpmn-io как внешняя
UI-зависимость (ADR-004), единый нативный редактор create/edit и подтверждение
удаления (ADR-005).
