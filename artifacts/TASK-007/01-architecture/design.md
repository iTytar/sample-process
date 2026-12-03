# Design: TASK-007 — боковое меню «Задачи / Процессы», список процессов и добавление процесса с загрузкой BPMN

- Роль: architect
- Раунд: 01
- Ревизия: 1 (2026-12-03)
- Входы: `00-intake/requirements.md` (FR-01..07, NFR-01..06, AC-01..07),
  `00-intake/decisions.md` (DEC-001..004), `00-intake/questions.md` (Q-MGR-01..04),
  `artifacts/TASK-006/01-architecture/design.md` (эталон UI: модал/инлайн, без изменений контракта),
  `artifacts/TASK-003/01-architecture/design.md` (эталон process-engine: standalone-ядро, ADR-005 «не маскировать»),
  `artifacts/TASK-002/01-architecture/design.md` (эталон process-model: DTO/ApiError/конвенции),
  `artifacts/TASK-004/01-architecture/design.md` (эталон UI/gateway: маршруты, same-origin),
  код `process-engine/src/main/java/net/tyt/process/engine/**`, `process-engine/src/main/resources/application.yml`,
  `process-engine/pom.xml`, `process-gateway/src/main/resources/application.yml`, `process-gateway/pom.xml`,
  `process-ui/frontend/src/**`, `process-ui/frontend/package.json`, `process-ui/frontend/vite.config.ts`,
  `AGENTS.md`, `references/stacks/java-spring.md`, `references/stacks/frontend-react.md`
- Статус: READY_FOR_DEVELOPMENT (см. `step.json`)

## История ревизий

- **Ревизия 1** (2026-12-03): исходный дизайн. Реализует DEC-001..DEC-004.
  Новые ADR-001..005. Изменения локализуются в `process-engine`
  (REST список+деплой), `process-gateway` (маршрут), `process-ui/frontend`
  (боковое меню + раздел «Процессы» + модал загрузки BPMN). Контракт
  существующего `POST /api/v1/processes/{processKey}/start` **не ломается**
  (NFR-05, ограничения requirements.md).

---

## 1. Контекст и цели

После TASK-004/TASK-006 `process-ui` — SPA (React + TS + Vite), отдаётся
gateway'ем на `GET /`, данные — через `process-gateway` (same-origin,
относительные пути, без CORS, ADR-004 TASK-004/ADR-003 TASK-006). Приложение —
одностраничный список задач (`App.tsx`), обращается к `process-model` (8081)
через `POST /api/v1/tasks`, `PUT .../state`, `GET /api/v1/tasks?page=..`.

`process-engine` (порт **8082**, standalone-ядро Camunda 7.24, ADR-001 TASK-003)
публикует `POST /api/v1/processes/{processKey}/start` (TASK-003), автодеплоит
`bpmn/sample-process.bpmn` (`config/EngineDeployer`). **Нет** эндпоинтов списка
определений и деплоя BPMN по файлу. Через gateway движок **не доступен**: общий
маршрут `/api/v1/**` → model (8081) перехватывает все запросы, и движок (8082)
наружу не выведен (DEC-003).

Цель задачи — добавить в UI **левое боковое меню** с разделами «Задачи» и
«Процессы» (DEC-004), а для раздела «Процессы» — данные из `process-engine`:
**список загруженных в Camunda процессов** (process definitions, DEC-001) и
**добавление процесса** — деплой BPMN по файлу (DEC-002).

Для этого:
1. **process-engine** — два новых эндпоинта: `GET /api/v1/processes` (список
   определений) и `POST /api/v1/processes` (деплой BPMN по файлу), без ломки
   существующего `POST .../{processKey}/start` (ограничения requirements.md).
2. **process-gateway** — специфичный маршрут `/api/v1/processes/**` → engine (8082)
   **перед** общим `/api/v1/**` → model (8081) (DEC-003).
3. **process-ui/frontend** — боковое меню слева «Задачи / Процессы» (нативно,
   DEC-004), раздел «Процессы»: список + кнопка «Добавить процесс» (модал
   загрузки BPMN + опц. имя); существующий раздел «Задачи» (TASK-006: модал
   создания + инлайн-смена состояния) **не регрессирует** (FR-02).

### Архитектурные соображения

- **Единый DTO определений.** Список (GET) и результат деплоя (POST) возвращают
  данные одного определения Camunda → вводится **один** `dto/ProcessDefinition`
  (record), переиспользуемый в обоих ответах (ADR-001). Минимум DTO, консистентно
  с ADR-008 TASK-002 (по одному DTO на понятие).
- **Вывод движка через gateway — конфигурация, а не код.** Добавляется только
  маршрут в `process-gateway/src/main/resources/application.yml` (ADR-003), без
  Maven-зависимости и без `@CrossOrigin` (same-origin, NFR-03).
- **«Не маскировать» ошибки движка** (ADR-005 TASK-003) сохраняется: невалидный/
  повреждённый BPMN → **400**, прочие ошибки движка → **500** с фиксированным
  сообщением (детали — в лог). Для 400 вводится точечный перевод parse-ошибки
  Camunda, а не глухое «съедание» `ProcessEngineException` (ADR-002).
- **UI строится на существующих нативных примитивах** (TASK-006): переиспользуется
  `components/Modal` и паттерн `ApiError`; новых зависимостей нет (NFR-02, ADR-004/005).
- Изменения **локализованы**: `process-engine/**`, `process-gateway` (конфиг),
  `process-ui/frontend/**`; `process-model` и контракт `POST .../start` не
  затрагиваются (NFR-05).

---

## 2. Границы решения и что вне scope

Входит:

- **process-engine**: `GET /api/v1/processes` (список определений), `POST
  /api/v1/processes` (деплой BPMN по файлу), DTO `ProcessDefinition`, перевод
  ошибок в `GlobalExceptionHandler` (400 parse / 400 невалидная заявка / 500),
  unit-тесты сервиса/контроллера (зона разработчика) и контракт для IT-тестов
  (зона тестировщика).
- **process-gateway**: маршрут `/api/v1/processes/**` → `http://localhost:8082`
  в `application.yml` **перед** общим `/api/v1/**` → 8081 (ADR-003). Без CORS.
- **process-ui/frontend**: боковое меню (`Sidebar`), раздел «Процессы»
  (`ProcessListView` + `ProcessCreateModal`), `api/processesApi.ts`,
  `types/process.ts`, композиция в `App.tsx`, стили в `styles.css`. Раздел
  «Задачи» (TASK-006) не меняется функционально.

Вне scope (requirements.md + решения DEC-001..004):

- отображение запущенных **инстансов** процессов (только определения, DEC-001);
- аутентификация/авторизация;
- редактирование/удаление существующих определений, выгрузка моделей, диаграммы;
- сторонние UI-библиотеки и иконочные наборы (нативно, NFR-02);
- история состояний / другие разделы меню;
- пагинация списка процессов (полный список — ADR-001; процессов в standalone-контуре
  немного, см. §11);
- CORS-настройки (same-origin, NFR-03);
- рефакторинг существующего раздела «Задачи» и `api/tasksApi.ts` / `types/task.ts`
  (переиспользуются как есть, ADR-005).

---

## 3. Компоненты и их ответственность

### 3.1 process-engine (порт 8082, standalone-ядро Camunda)

| Класс/файл | Ответственность | Изменения |
|---|---|---|
| `controller/ProcessController` | `GET /api/v1/processes` (список) + `POST /api/v1/processes` (деплой). Тонкий (NFR-06): все проверки/логика → в `ProcessService` | добавить 2 эндпоинта; `POST .../{processKey}/start` — **без изменений** |
| `service/ProcessService` | `listProcesses()` (ProcessDefinitionQuery) и `deployProcess(file, name)` (DeploymentBuilder). Перевод parse-ошибок → `InvalidBpmnException` (400) | расширить сервис |
| `dto/ProcessDefinition` | record: `processKey, name, version, deploymentTime, deploymentId, resourceName` | **новый** |
| `exception/InvalidBpmnException` | `extends RuntimeException` → 400 (невалидный/повреждённый BPMN, неверный файл) | **новый** |
| `exception/GlobalExceptionHandler` | добавить `@ExceptionHandler(InvalidBpmnException)` → 400; `MissingServletRequestPartException`/`MaxUploadSizeExceededException` → 400 | расширить |
| `dto/ApiError`, `dto/StartProcessResponse` | без изменений (переиспользуются) | — |

### 3.2 process-gateway (порт 8080)

| Файл | Ответственность | Изменения |
|---|---|---|
| `src/main/resources/application.yml` | маршрут `process-engine-api`/`processes` → 8082 **до** `process-model-api` → 8081 | добавить маршрут (ADR-003); общий маршрут сохраняется |

### 3.3 process-ui/frontend

| Компонент | Ответственность | Изменения |
|---|---|---|
| `App.tsx` | Корневая композиция: состояние `activeView` (`tasks`/`processes`), рендер `Sidebar`; при `tasks` — существующий список задач (без регресса); при `processes` — `ProcessListView` + модал | рефакторинг (ADR-004): ввести разделы; задачи-логика/и-хок **не меняются по существу** |
| `components/Sidebar.tsx` | Постоянное боковое меню слева «Задачи / Процессы»; подсветка текущего раздела (FR-01) | **новый** |
| `components/ProcessListView.tsx` | Таблица процессов (ключ/имя/версия/время деплоя) + кнопка «Добавить процесс» + состояния (загрузка/ошибка/пусто) | **новый** |
| `components/ProcessCreateModal.tsx` | Модал загрузки BPMN: файл (обязат.), опц. имя; `POST /api/v1/processes` (multipart); после успеха — закрыть + обновить список; ошибки — в модале | **новый** (на базе существующего `Modal`) |
| `api/processesApi.ts` | `listProcesses()`, `uploadProcess(file, name?)`; переиспользует `ApiError` из `tasksApi` | **новый** |
| `types/process.ts` | `ProcessDefinition` (зеркало DTO) | **новый** |
| `api/tasksApi.ts`, `types/task.ts` | без изменений (ADR-005) | — |
| `styles.css` | стили сайдбара, разделов, процессов | добавить классы (нативные) |

---

## 4. API-контракт process-engine

Базовый путь `/api/v1/processes` (Tomcat/MVC, JSON UTF-8). Даты — ISO-8601 UTC
с `Z` (ADR-003 TASK-002). Новые эндпоинты; существующий
`POST /api/v1/processes/{processKey}/start` (202/400/404) — **без изменений**.

### 4.1 `GET /api/v1/processes` — список загруженных определений

| Метод | Путь | Описание | Успех | Ошибки |
|---|---|---|---|---|
| GET | `/api/v1/processes` | Список process definitions (**последняя версия** каждого ключа), по убыванию времени деплоя | `200` `ProcessDefinition[]` | 500 |

- Через `RepositoryService.createProcessDefinitionQuery().latestVersion()`
  (только актуальная версия каждого `processKey`) +
  `.orderByDeploymentTime().desc()` (новые сверху). Пагинации нет — полный список
  (ADR-001).
- `data.deploymentTime` — `java.util.Date` из Camunda → маппится в `Instant`
  (UTC) для JSON ISO-8601 с `Z` (конвенция ADR-003 TASK-002).

`dto/ProcessDefinition` (record) — ответ одного определения (используется и в
GET-массиве, и в POST-ответе):

```json
{
  "processKey": "sampleProcess",
  "name": "Sample process (task event audit)",
  "version": 1,
  "deploymentTime": "2026-12-03T10:00:00.123Z",
  "deploymentId": "8d...-uuid",
  "resourceName": "sample-process.bpmn"
}
```

| Поле | Тип | Ограничения | Описание |
|---|---|---|---|
| `processKey` | `String` | обяз. | ключ определения (`processDefinition.getKey()`) |
| `name` | `String` | может быть `null` | имя (`getName()`), опц. |
| `version` | `int` | обяз. | версия определения (`getVersion()`) |
| `deploymentTime` | `Instant` | обяз. | время деплоя (`getDeploymentTime()` → `Instant`) |
| `deploymentId` | `String` | обяз. | идентификатор деплоя (`getDeploymentId()`) |
| `resourceName` | `String` | опц. | имя BPMN-ресурса (`getResourceName()`) |

Поля `processKey`, `name`, `version`, `deploymentTime` покрывают FR-03
(ключ/имя/версия/время); `deploymentId`, `resourceName` — служебные, полезны для
однозначности и отображения. Ошибки — единый `ApiError` через
`GlobalExceptionHandler` (ошибки выполнения запроса → 500).

### 4.2 `POST /api/v1/processes` — деплой BPMN по файлу

| Метод | Путь | Описание | Успех | Ошибки |
|---|---|---|---|---|
| POST | `/api/v1/processes` | Деплой BPMN (`multipart/form-data`): `file` (обязат., `.bpmn`/`.bpmn20.xml`), `name` (опц.) | `201` `ProcessDefinition` | 400, 500 |

Тело — **`multipart/form-data`** (Spring MVC):
- `file` — `MultipartFile`, обязательный (`@RequestPart("file")`); расширение
  `.bpmn` или `.bpmn20.xml` (проверка в сервисе); непустой контент;
- `name` — `String`, опциональный (`@RequestParam(value="name", required=false)`),
  необязательный; пустой/blank → `null`.

Деплой через `RepositoryService`:

```java
DeploymentBuilder builder = repositoryService.createDeployment()
        .name(displayName)                    // опц. имя или имя файла по умолчанию
        .addInputStream(resourceName, file.getInputStream())
        .enableDuplicateFiltering();          // идемпотентность (ADR-002)
Deployment deployed = builder.deploy();
```

После деплоя возвращается информация о (актуальном) определении — через
`processDefinitionQuery` по `processKey`/`deploymentId` → `dto.ProcessDefinition`.
Дефолтное имя деплоя, если `name` не передан: имя файла (resourceName).

Коды ошибок (единый `ApiError`, `GlobalExceptionHandler`):

| Код | Условие | Источник |
|---|---|---|
| `400` | файл не передан / пустой / расширение не `.bpmn`/`.bpmn20.xml` | `InvalidBpmnException` / `MissingServletRequestPartException` |
| `400` | **невалидный/повреждённый BPMN** — parse-ошибка Camunda | `InvalidBpmnException` (перевод parse → 400, ADR-002) |
| `400` | превышение размера загрузки | `MaxUploadSizeExceededException` |
| `500` | прочие ошибки движка/внутренние — **не маскируются** | generic `Exception` → 500 (существующий обработчик) |

**«Не маскировать» (ADR-002, наследует ADR-005 TASK-003):** parse-ошибка
невалидного BPMN — это ошибка **запроса клиента** (400), а не сбой движка.
Поэтому в `ProcessService.deployProcess` parse-ошибка Camunda ловится точечно
(тип исключения деплоя невалидной модели) и переводится в
`InvalidBpmnException` → 400 с сообщением «Некорректный BPMN-файл». Любая другая
`ProcessEngineException` (конфигурация/DI/выполнение) **не перехватывается**
в сервисе и уходит в generic-обработчик → 500 (фиксированное сообщение, детали —
ERROR-лог). Глухой перевод «любой ошибки движка → 400» запрещён — он скрыл бы
реальную причину.

> **Тип parse-исключения Camunda** (точный FQCN), которое возникает при деплое
> повреждённого/невалидного BPMN, подтверждается при реализации (как факт,
> аналогично Q-DEV-01/03 TASK-003): если это не `org.camunda.bpm.engine.ProcessEngineException`
> с parse-признаком, а отдельный класс (например, исключение BPMN-модели), —
> разработчик фиксирует фактический тип в `changes.md` и при сомнении задаёт
> вопрос менеджеру (паттерн «не чинить молча»). Замысел зафиксирован: parse →
> 400, прочие двигательные сбои → 500.

### 4.3 Валидация (Bean Validation + сервисные проверки)

- `MultipartFile file` — не `null`, непустой контент; расширение в
  `{.bpmn, .bpmn20.xml}` (сервис, → `InvalidBpmnException` 400).
- `name` — опц.; `maxLength` (например, 255) по необходимости → 400 при
  превышении (или обрезка; принято `@Size(max=255)` → 400, консистентно).
- Парт-параметр `file` проверяется в сервисе (путь/парт нельзя аннотировать
  `@Valid`-полями — тот же приём, что `processKey` в ADR-005 TASK-003).

---

## 5. Модель данных, миграции, транзакционные границы

- **Схемы БД приложения нет.** `process-engine` работает с **собственной
  персистентностью движка Camunda** — таблицы `ACT_*` (repository, deployment,
  process definition и др.) в файловом H2 `jdbc:h2:file:./data/h2/engine`.
  Схема создаётся движком при старте (`databaseSchemaUpdate=true`,
  `ProcessEngineConfig`, ADR-001 TASK-003); **миграции приложения не нужны**
  (это не `ddl-auto` JPA — JPA в engine нет, только `spring-boot-starter-jdbc`).
- **Транзакционные границы:** список (read) и деплой (write) — на уровне движка;
  сервисные методы читают/пишут через `RepositoryService`. Деплой BPMN не
  требует пользовательской транзакции — он атомарен на уровне движка (деплой —
  единица работы `RepositoryService`).
- Добавления/изменения **миграций не предусмотрено**; `data/` в корневом
  `.gitignore` (DEC-008 TASK-002) — файлы H2 движка не коммитятся.

---

## 6. Безопасность и разграничение доступа

- Аутентификация/авторизация — вне scope (requirements.md).
- Секретов нет (NFR-04): файловый H2 с пустым паролем (локальная БД, нет сети);
  маршрут gateway — конфигурация без секретов; UI — только контракт/тестовые данные.
- Наружу через gateway — только `/api/v1/*`; `process-engine` (8082) напрямую из
  браузера не доступен (same-origin, NFR-03): браузер ходит на gateway (8080),
  тот проксирует на сервере. Cross-origin-запроса не возникает → `@CrossOrigin`/
  CORS-фильтры **не добавляются** (наследуется ADR-004 TASK-004 §9.2).
- Логи — без PII и секретов; сообщения ошибок пользователю — на русском, без
  стектрейсов (NFR-06, ADR-005 TASK-003).

---

## 7. Конфигурация и секреты

### 7.1 process-gateway — маршрут (ADR-003)

`process-gateway/src/main/resources/application.yml`:

```yaml
spring:
  cloud:
    gateway:
      routes:
        - id: process-engine-processes   # DEC-003: /api/v1/processes/** → движок (8082),
          order: -1                      # ДО общего /api/v1/** → model (8081)
          uri: http://localhost:8082
          predicates:
            - Path=/api/v1/processes/**
        - id: process-model-api          # DEC-001 (TASK-004): /api/v1/** → model (8081)
          uri: http://localhost:8081
          predicates:
            - Path=/api/v1/**
```

- **Порядок обязателен** (ADR-003): специфичный маршрут `/api/v1/processes/**`
  объявляется **первым** и получает явный `order: -1`, чтобы гарантированно
  выигрывать у общего `/api/v1/**` (Spring Cloud Gateway сопоставляет маршруты по
  возрастанию `order`; при одинаковом `order` — по порядку объявления, но явное
  значение снимает неоднозначность). Общий маршрут модели — сохраняется
  (покрывает `/api/v1/tasks/**`).
- `http://`, а не `lb://` (локальный одиночный сервис, без Discovery) — как в
  TASK-004 (DEC-001).
- Порт 8082 задан конфигурацией (не хардкод в коде).
- **Это конфигурация, а не Maven-зависимость** — в `process-gateway/pom.xml`
  **ничего не добавляется** (NFR-05, ADR-002 TASK-001): `process-engine` остаётся
  независимым модулем.

### 7.2 Секреты

Секретов нет (NFR-04). `process-engine`/`process-ui` конфигурации без новых
секретов; multipart-лимиты — при необходимости (дефолт Boot 1 MB достаточен для
BPMN; если нет — `spring.servlet.multipart.max-file-size`, без секретов).

---

## 8. Наблюдаемость

- `process-engine`: `/actuator/health`, `/actuator/info` (без изменений, TASK-003 §11).
  Логи — Logback (default); для ошибок: parse-ошибка деплоя → INFO/WARN
  (сообщение для сценария 400 не является сбоем), прочие `ProcessEngineException` /
  внутренние → **ERROR** со стектрейсом в лог (детали наружу не отдаются,
  `ApiError.message` — фиксированный, ADR-002/ADR-005 TASK-003).
- `process-gateway`: health/info (без изменений).
- `process-ui` (клиент): метрики/трейсинг фронтенда — вне scope (как
  TASK-004 §11/TASK-006 §9). Ошибки API отображаются в UI: в модале загрузки и в
  списке процессов (error-блоки) — это наблюдаемость для пользователя.

---

## 9. Поведение UI

### 9.1 Боковое меню и разделы (FR-01, DEC-004)

`App.tsx` получает состояние `activeView: 'tasks' | 'processes'` (по умолчанию
`'tasks'`). Слева — постоянный `Sidebar` (нативные кнопки «Задачи» / «Процессы»,
текущий пункт подсвечен классом `active`). Справа — контент:

- `activeView === 'tasks'` — **существующий** раздел задач TASK-006 (список,
  модал создания, инлайн-смена состояния) — **без функционального регресса**
  (FR-02): вся логика/хок данных и компоненты `TaskListView`/`TaskCreateForm`/
  `StateChangeControl`/`Modal` сохраняются как есть, переносятся в условно
  рендеримую секцию.
- `activeView === 'processes'` — `ProcessListView` (список определений) +
  кнопка «Добавить процесс» (открывает `ProcessCreateModal`).

### 9.2 Раздел «Процессы» (FR-03, DEC-001)

При первом выборе «Процессы» вызывается `listProcesses()` =
`GET /api/v1/processes` (same-origin, относительный путь). Отображается таблица:
ключ, имя, версия, время деплоя (поля `ProcessDefinition` из `types/process.ts`).
Состояния: `loading` («Загрузка…»), ошибка верхнего уровня (error-блок с
`ApiError.message`), пустой список («Процессы не найдены»). Обновление — повторным
`listProcesses()` (например, после деплоя и по кнопке перезагрузки, если введена).

### 9.3 Добавление процесса — модал деплоя BPMN (FR-04, FR-05, DEC-002)

Кнопка **«Добавить процесс»** (над таблицей, `type="button"`) открывает
`ProcessCreateModal` (поверх списка, на базе существующего `Modal` — overlay,
затемнение, крестик, Esc, клик по фону — ADR-001 TASK-006). Поля:

- **файл** — `<input type="file" accept=".bpmn,.bpmn20.xml">`, **обязательный**;
- **имя** — опциональное текстовое поле (≤255), пустое → `null`.

Отправка → `uploadProcess(file, name)` = `POST /api/v1/processes`
(`FormData`: `file`, при наличии `name`; `Content-Type` **не** задавать вручную —
границу multipart выставляет браузер). После **201** → `onCreated()` → закрыть
модал + `refresh()` (перезапрос списка). Новое определение видно в списке (AC-04).

### 9.4 Ошибки в модале (FR-06, AC-05)

Ошибки (`ApiError.message`, коды 400/404/500) отображаются в error-блоке **внутри
модала**; модал **не закрывается**. Отсутствие файла в форме проверяется
клиентом (`required`, `file != null`) и сервером (400); неверное расширение —
клиентский `accept` + серверный 400.

---

## 10. Нефункциональные требования — как достигаются

| NFR | Механизм | Проверка |
|---|---|---|
| NFR-01 (`./mvnw -B verify` — BUILD SUCCESS, включая фронтенд-сборку) | Backend — существующие модули (фронтенд-сборка в `process-ui` уже настроена, ADR-003 TASK-004); `process-ui` — нативные TS-компоненты без новых зависимостей | `./mvnw -B verify` (гейт Testing); `npm run build` в `process-ui/frontend` |
| NFR-02 (без новых UI-библиотек; backend — по необходимости) | `Sidebar`/`ProcessListView`/`ProcessCreateModal` — нативные React/TS/CSS (ADR-004); `package.json` **не расширяется**; backend — только multipart (встроенный Spring MVC) и Camunda (уже есть), **новых зависимостей нет** | git diff `package.json`/`pom.xml` пуст (кроме необходимого); `npm run build` без доустановок |
| NFR-03 (доступ — через gateway, same-origin, без CORS) | UI использует относительные пути `/api/v1/processes`; gateway проксирует на сервере; `@CrossOrigin`/CORS **не добавляются** (ADR-003, наследует ADR-004 TASK-004) | код `processesApi.ts` — относительные пути без абсолютных URL/порта; review конфигурации |
| NFR-04 (нет секретов/реальных данных) | файловый H2 с пустым паролем (лок, не секрет); маршрут и UI — без секретов; тестовые данные — сгенерированные | code review; `grep` по `src/**` — отсутствие секретов/`http://` (кроме gateway-маршрута `http://localhost`) |
| NFR-05 (модули/контракты не регрессируют; локализация правок) | правки **только** в `process-engine`, `process-gateway` (config), `process-ui/frontend`; `process-model` и `POST .../start` — не изменяются (ADR-005); `tasksApi`/типы задач — как есть | git diff ограничен этими зонами; существующий `POST .../start` контракт сохранён (IT-проверка) |
| NFR-06 (конвенции: тонкий контроллер, явный сервис, единый `GlobalExceptionHandler`, DTO) | `ProcessController` тонкий → `ProcessService` (DI верными конструкторами, без `@Value`); ошибки — через единый `ApiError`/`GlobalExceptionHandler`; DTO record, маппинг явный | review кода (DI, отсутствие `@Value`, контроллер без логики) |

---

## 11. Критерии приёмки — способ проверки

| AC | Способ проверки |
|---|---|
| AC-01 (меню слева «Задачи/Процессы»; выбор «Задачи» — существующий список задач, без регресса) | Ручной сценарий + разбор разметки/сборка: слева видны пункты «Задачи» и «Процессы», активный подсвечен; выбор «Задачи» отображает таблицу задач с пагинацией, модалом создания и инлайн-сменой состояния (как изначально). Нет регресса TASK-006 — см. task list-компоненты без изменений. `npm run build` без ошибок |
| AC-02 (выбор «Процессы» — список определений из backend с полями ключ/имя/версия/время) | Ручной: выбор «Процессы» → `GET /api/v1/processes` (через gateway) → таблица с колонками ключ/имя/версия/время; данные — из `process-engine` (подтверждается при поднятом движке; контракт — §4.1). Проверка типов `types/process.ts` ↔ `dto.ProcessDefinition` |
| AC-03 (кнопка «Добавить процесс» — модал с выбором BPMN (+опц.имя)) | Ручной: клик по кнопке → модал с `input type=file` (accept `.bpmn,.bpmn20.xml`) + опц. имя; `npm run build` без ошибок |
| AC-04 (валидный BPMN → деплой; модал закрывается, список обновляется — новый процесс виден) | Ручной: выбрать валидный `.bpmn`, отправить → `POST /api/v1/processes` → **201**; модал закрыт, список перезапрошен, новое определение видно (ключ/имя/версия/время). Подтверждение в IT-проверке движка |
| AC-05 (ошибки 4xx/5xx/отсутствие файла отображаются в модале) | Ручной: отправить повреждённый `.bpmn` → 400 → сообщение в модале, модал не закрыт; не выбрать файл → клиентская валидация; искусственный 500 → сообщение. Серверный 400/500 — контракт §4.2 |
| AC-06 (`./mvnw -B verify` BUILD SUCCESS; существующие `*IT` model/engine не регрессируют) | Тестировщик в TESTING: `./mvnw -B verify` (failsafe `*IT`); `process-model`/`process-engine` IT — без изменений контрактов; существующий `POST .../start` — 202/400/404 не сломан (новый контракт его не пересекает: разные пути) |
| AC-07 (эндпоинты `process-engine` доступны через gateway; GET список, POST деплой; same-origin без CORS) | Разбор конфигурации gateway (ADR-003, §7.1): маршрут `/api/v1/processes/**` → 8082 до общего `/api/v1/**` → 8081; IT-проверка маршрутизации (при поднятых сервисах): `GET /api/v1/processes` и `POST /api/v1/processes` через gateway → корректный ответ; CORS-конфигурации нет (same-origin) |

---

## 12. Трассировка требований

| Требование | Где | Задачи |
|---|---|---|
| FR-01 (меню слева, подсветка) | design.md §9.1, ADR-004 | T-10 (Sidebar, App) |
| FR-02 (раздел «Задачи» без регресса) | design.md §9.1, §2 | T-10 (App) |
| FR-03 (список процессов: ключ/имя/версия/время) | design.md §4.1, §9.2 | T-01..T-05 (backend), T-10/T-11 (UI) |
| FR-04 (кнопка «Добавить процесс», модал) | design.md §9.3 | T-10/T-11 (UI) |
| FR-05 (деплой BPMN → POST engine; после успеха закрыть+обновить) | design.md §4.2, §9.3 | T-01..T-05 (backend), T-11 (UI) |
| FR-06 (ошибки отображаются в модале) | design.md §9.4 | T-11 (UI), T-04 (backend 400) |
| FR-07 (эндпоинты через gateway) | design.md §7.1, ADR-003 | T-09 (gateway) |
| NFR-01..NFR-06 | §10 | T-01..T-11 |
| AC-01..AC-07 | §11 | T-01..T-11 (IT — тестировщик) |

---

## 13. ADR

| ADR | Тема |
|---|---|
| ADR-001 | Список определений process-engine через `ProcessDefinitionQuery.latestVersion()` + сортировка по `deploymentTime` desc; единый DTO `ProcessDefinition`; без пагинации |
| ADR-002 | Деплой BPMN по файлу (`POST /api/v1/processes`, multipart) через `RepositoryService.createDeployment().addInputStream` + `enableDuplicateFiltering`; parse-ошибка → 400 (`InvalidBpmnException`), прочие ошибки движка → 500 («не маскировать», наследует ADR-005 TASK-003) |
| ADR-003 | Маршрут gateway `/api/v1/processes/**` → process-engine (8082) перед общим `/api/v1/**` → model (8081) — конфигурация, без CORS и Maven-зависимости |
| ADR-004 | UI: боковое меню и раздел «Процессы» нативно (без библиотек); переиспользование существующего `Modal` и нативных компонентов |
| ADR-005 | Переиспользование существующих `api/tasksApi.ts` (в т.ч. `ApiError`) и `types/task.ts`; новые `api/processesApi.ts`, `types/process.ts` — без изменения контракта задач |

---

## 14. Риски и снижение

| Риск | Влияние | Снижение |
|---|---|---|
| Тип parse-исключения Camunda при деплое повреждённого BPMN точно не известен | Неверный перевод 400/500 | Дизайн фиксирует замысел (parse → 400, прочие → 500); при реализации уточняется фактический тип и, при сомнении, вопрос менеджеру (паттерн «не чинить молча», ADR-002) |
| Gateway — мультипарт-форвардинг (multipart/form-data при деплое) | Body деплоя режется/не проходит через WebFlux-gateway | Проверка в IT-сценарии деплоя через gateway; при проблеме — настройка форвардинга (вопрос менеджеру, не «чинить молча») |
| Порядок маршрутов gateway (специфичный vs общий) | `/api/v1/processes/**` уходит в model (8081) вместо engine (8082) | Явный `order: -1` + объявление специфичного маршрута первым (ADR-003, §7.1); проверка конфигурации и IT |
| Существующий `POST .../start` пересекается с новым `POST /api/v1/processes` | Конфликт маппинга контроллера | Разные пути (`/processes` коллекция vs `/processes/{key}/start`); Spring MVC разводит по пути. Существующий эндпоинт **не изменяется** (NFR-05). Проверка IT |
| Регресс раздела «Задачи» при рефакторинге `App.tsx` | Потеря модала/инлайн-смены | `App.tsx` сохраняет существующую логику задач (хом данных, модал, инлайн) без изменения; секции разделяются условным рендером (`activeView`); компоненты задач не меняются (ADR-004). Проверка — сборка + ручной сценарий AC-01 |
| Нативное меню без библиотек — неединообразие стиля | Разнобой вёрстки | Классы именно в `styles.css`, единый стиль с существующим (сайдбар — flex-навигация, активный пункт — класс `active`); без иконочной библиотеки (нативный текст) |
| Деплой по `enableDuplicateFiltering` — повторный деплой идентичного BPMN | Возврат существующего деплоя, а не новой версии (не является ошибкой) | Задокументировано как идемпотентный успех (ADR-002); UI показывает результат (обновление списка); расхождения с FR-06 «дубликат» — см. Q-ARCH-01 |

---

## 15. Открытые вопросы

См. `questions-to-manager.md` (Q-ARCH-01..0N). Решения, принятые архитектором и
покрытые ADR: полный список без пагинации (ADR-001), идемпотентный деплой
(ADR-002), порядок маршрутов (ADR-003), нативные компоненты (ADR-004),
переиспользование ApiError (ADR-005).
