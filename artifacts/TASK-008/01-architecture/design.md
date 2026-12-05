# Design: TASK-008 — передача задачи в процесс и проставление статуса из события движка (consumer), иконка «Запуск» в UI

- Роль: architect
- Раунд: 01
- Ревизия: 1 (2026-12-05)
- Входы: `00-intake/requirements.md` (FR-01..FR-07, NFR-01..NFR-06, AC-01..AC-07),
  `00-intake/decisions.md` (DEC-001..DEC-004),
  `00-intake/questions.md` (Q-MGR-01..04),
  эталонные дизайны: `artifacts/TASK-003/01-architecture/design.md`
  (process-engine: standalone-ядро Camunda, CloudEvents, ADR-002/003/005, DEC-013/014/016/017/018),
  `artifacts/TASK-002/01-architecture/design.md` (process-model: Task/TaskState, DTO, ADR-006/007/008),
  `artifacts/TASK-004/01-architecture/design.md` (UI/gateway, same-origin),
  `artifacts/TASK-006/01-architecture/design.md` (модал/инлайн),
  `artifacts/TASK-007/01-architecture/design.md` (список процессов/деплой, маршруты gateway),
  код: `process-engine/src/main/java/net/tyt/process/engine/**`, `process-engine/pom.xml`,
  `process-engine/src/main/resources/application.yml`,
  `process-model/src/main/java/net/tyt/process/model/**`, `process-model/pom.xml`,
  `process-model/src/main/resources/application.yml`,
  `process-gateway/src/main/resources/application.yml`,
  `process-ui/frontend/src/**`, `AGENTS.md`,
  `references/stacks/java-spring.md`, `references/stacks/frontend-react.md`
- Статус: READY_FOR_DEVELOPMENT (см. `step.json`)

## История ревизий

- **Ревизия 1** (2026-12-05): исходный дизайн. Реализует DEC-001..DEC-004.
  Новые ADR-001..006. Изменения локализуются в `process-engine` (расширение запуска +
  businessKey + событие завершения), `process-model` (Kafka-потребитель), `process-ui/frontend`
  (иконка «Запуск» + модал). `process-gateway` — без изменений (маршрут `/api/v1/processes/**`
  → engine уже есть, TASK-007).

---

## 1. Контекст и цели

`process-model` (8081) хранит задачи с историей состояний (Task + TaskState, начальное
«СОЗДАНА»), `process-engine` (8082, standalone-ядро Camunda 7.24) запускает процессы и
публикует CloudEvents-события в Kafka `task-events`, `process-gateway` (8080) маршрутизирует
`/api/v1/tasks/**` → model и `/api/v1/processes/**` → engine, `process-ui` — SPA (React+TS+Vite)
с разделами «Задачи»/«Процессы».

Сейчас **задача не связана с процессом**: `POST /api/v1/processes/{processKey}/start` не
принимает id задачи, в событиях нет `businessKey`, `process-model` не подписан на события,
а статус задачи меняется **вручную** через инлайн-редактор `StateChangeControl` (TASK-006).

### Цели (по DEC-001..004, FR-01..07)

1. **FR-01/FR-02**: в списке задач вместо ручной смены статуса — **иконка «Запуск»**,
   отображаемая **только** для задач «СОЗДАНА».
2. **FR-03**: по клику — модал выбора процесса (список загруженных в Camunda) и запуск,
   **передавая задачу в процесс**: `businessKey = id задачи` + processVariable `taskId` (DEC-002).
3. **FR-04**: статус задачи обновляется **из события движка** (Kafka-потребитель в
   `process-model`, корреляция по `businessKey`) — DEC-001/DEC-003.
4. **FR-05**: ручная смена статуса в UI удаляется (DEC-004).
5. **FR-06**: ошибки запуска/обработки — в UI.
6. **FR-07**: после запуска список обновляется; статусы меняются по мере событий.

Стек/инфраструктура — **без изменений** (NFR-02): та же Camunda/Kafka/React; новых
UI-библиотек нет.

## 2. Границы решения и что вне scope

Входит:

- **process-engine**: расширение `POST .../{processKey}/start` (опциональный `taskId`),
  `businessKey` в `TaskEventPayload`, событие `PROCESS_COMPLETED` (процесс-level listener),
  маппинг/валидация; unit-тесты + контракт для IT.
- **process-model**: Kafka-потребитель (`spring-boot-starter-kafka`), зеркальный контракт
  CloudEvents, сервис применения события к задаче (idempotent), `sourceEventId` в
  `TaskState`, настройка маппинга события→состояния; unit-тесты + контракт для IT.
- **process-ui/frontend**: иконка «Запуск», `LaunchProcessModal`, `startProcess` в
  `processesApi`; удаление `StateChangeControl` из строки списка.
- **process-gateway**: **без изменений** (маршрут `/api/v1/processes/**` → engine уже
  есть, TASK-007/ADR-003; новый контракт запуска — тот же путь).

Вне scope (requirements.md + решения DEC):

- аутентификация/авторизация, отображение диаграмм/инстансов;
- другие разделы меню/функциональность задач;
- сторонние UI-библиотеки и иконочные наборы (нативно, NFR-02);
- переработка механизма событий движка (только расширение: businessKey + событие
  завершения, ADR-002/003);
- удаление `PUT /api/v1/tasks/{id}/state` (остаётся для обратной совместимости,
  ограничение requirements.md); меняется только способ его вызова из UI (удаляется);
- маршрутизация gateway (без изменений).

## 3. Компоненты и их ответственность

### 3.1 process-engine (порт 8082)

| Класс/файл | Ответственность | Изменения |
|---|---|---|
| `controller/ProcessController` | расширить `start` приёмом опц. тела `StartProcessRequest` | добавить `@RequestBody(required=false)`; `GET`/деплой `POST` — без изменений |
| `dto/StartProcessRequest` | record: `taskId` (UUID, опц.) | **новый** |
| `service/ProcessService` | `startProcess(processKey, taskId)`: бизнес-ключ+переменная при наличии `taskId`; при `null` — прежнее поведение | расширить |
| `event/TaskEventPayload` | добавить поле `businessKey` (String, nullable) | добавить поле в record |
| `event/TaskEvent` | добавить значение `PROCESS_COMPLETED("process-completed")` | расширить enum |
| `listener/TaskEventPublishingListener` (node) | `businessKey` из `execution.getVariable("taskId")` | заполнить businessKey |
| `listener/TaskEventPublishingTaskListener` (task) | `businessKey` из `delegateTask.getVariable("taskId")` | заполнить businessKey |
| `listener/ProcessCompletionListener` (новый) | process-level `end` → `PROCESS_COMPLETED` | **новый** |
| `bpmn/sample-process.bpmn` | добавить process-level `executionListener end` | правка BPMN |
| `dto/ApiError`, `dto/StartProcessResponse`, `GlobalExceptionHandler`, `EngineProperties` | без изменений | — |

### 3.2 process-model (порт 8081)

| Класс/файл | Ответственность | Изменения |
|---|---|---|
| `event/CloudEvent`, `event/TaskEventPayload` | зеркальный контракт CloudEvents (businessKey в `data`) | **новые** |
| `kafka/TaskEventConsumer` | `@KafkaListener` на `task-events`, парсинг, корреляция по businessKey, вызов сервиса, ручной ack | **новый** |
| `kafka/KafkaTaskEventConsumerConfig` | бин `KafkaListenerContainerFactory` при необходимости (иначе автоконфигурация) | опц. |
| `service/TaskEventService` (новый, или расширение `TaskService`) | `applyProcessEvent(taskId, stateText, eventId)` — идемпотентный append состояния | **новый** |
| `domain/TaskState` | поле `sourceEventId` (String, nullable) — дедупликация по событию | добавить поле |
| `TaskProperties` | `task.eventStateMapping` (Map<String,String>, по умолчанию пустая) | расширить |
| `pom.xml` | `spring-boot-starter-kafka` | добавить зависимость |
| `application.yml` | `spring.kafka.*` (consumer), `process-model.kafka.topic` | добавить |
| `dto/TaskState` | **без изменений** (контракт задач не меняется; `sourceEventId` — внутреннее) | — |

### 3.3 process-ui/frontend

| Компонент | Ответственность | Изменения |
|---|---|---|
| `components/TaskListView.tsx` | ячейка «Состояние»: только текст состояния + иконка «Запуск» при «СОЗДАНА» | заменить `StateChangeControl` на `LaunchControl` |
| `components/LaunchControl.tsx` | иконка «Запуск» (▶) для «СОЗДАНА»; клик → `onLaunch(taskId)` | **новый** (или инлайн в TaskListView) |
| `components/LaunchProcessModal.tsx` | выбор процесса (`listProcesses`), запуск (`startProcess`), ошибки в модале | **новый** |
| `App.tsx` | состояние `launchTaskId`; рендер модала; после запуска `refreshCurrent()` | расширить |
| `api/processesApi.ts` | добавить `startProcess(processKey, taskId)` | расширить |
| `api/tasksApi.ts`, `types/task.ts` | без изменений (контракт задач, NFR-05) | — |
| `components/StateChangeControl.tsx` | не используется в строке (удаляется из списка) | удалить из строки |

### 3.4 process-gateway

| Файл | Изменения |
|---|---|
| `src/main/resources/application.yml` | **без изменений** (маршрут `/api/v1/processes/**` → 8082 уже определён ранее общего `/api/v1/**` → 8081, TASK-007/ADR-003). |

## 4. API-контракт

### 4.1 process-engine — расширение запуска (ADR-001)

| Метод | Путь | Описание | Успех | Ошибки |
|---|---|---|---|---|
| POST | `/api/v1/processes/{processKey}/start` | Запуск процесса по ключу. **Опциональное** тело `StartProcessRequest { taskId }`. Если `taskId` задан → `businessKey = taskId` + processVariable `taskId`; если нет — прежнее поведение (без привязки) | **202** `StartProcessResponse(processInstanceId)` | 400 (пустой processKey / невалидный taskId), 404 (процесс не задеплоен), 500 |

`dto/StartProcessRequest` (record):

```json
{ "taskId": "0f8fad5b-d9cb-469f-a165-70867728950e" }
```

| Поле | Тип | Валидация |
|---|---|---|
| `taskId` | `UUID` | опциональный; невалидное значение в JSON → 400 (ошибка типа) |

Семантика в `ProcessService.startProcess(String processKey, UUID taskId)`:

- `processKey == null/blank` → `IllegalArgumentException` (400);
- определение не задеплоено → `ProcessNotFoundException` (404);
- `taskId != null` → `runtimeService.startProcessInstanceByKey(processKey, taskId.toString(),
  Map.of("taskId", taskId.toString()))`;
- `taskId == null` → `runtimeService.startProcessInstanceByKey(processKey)` (обратная
  совместимость NFR-05).

**Обратная совместимость (NFR-05/AC-06):** существующие вызовы без тела (и без
`taskId`) продолжают работать → `202`. Контракт расширяется добавлением опционального
тела, не ломая прежних клиентов.

### 4.2 process-model — публичный контракт задач (без изменений)

Контракт задач (TASK-002) **не меняется** (NFR-05): `POST /tasks`, `GET /tasks`,
`GET /tasks/{id}`, `GET /tasks/{id}/history`, `GET /tasks/{id}/state`, `PUT /tasks/{id}/state`
(остаётся в API, но из UI больше не вызывается). `dto.TaskState` — без нового поля
(`sourceEventId` — внутреннее для дедупликации, в DTO не выводится).

## 5. Событийная модель (тема, формат, корреляция, дедупликация, идемпотентность)

### 5.1 Тема и формат

- Топик — **`task-events`** (`process-engine.kafka.topic` = `task-events`, DEC-005).
- Формат — **CloudEvents v1.0.1, structured** (JSON, `application/cloudevents+json`,
  `datacontenttype=application/json`), как в TASK-003 §9.2.

### 5.2 Типы событий (расширение на 1)

| Уровень | `data.eventType` | `type` | `data.taskId` | `data.businessKey` |
|---|---|---|---|---|
| node | `STARTED` | `net.tyt.process.task.started` | `null` | id задачи (из переменной `taskId`) |
| node | `COMPLETED` | `net.tyt.process.task.completed` | `null` | id задачи |
| task | `TASK_CREATED` | `net.tyt.process.task.task-created` | не-null | id задачи |
| task | `TASK_COMPLETED` | `net.tyt.process.task.task-completed` | не-null | id задачи |
| **process** | **`PROCESS_COMPLETED`** | **`net.tyt.process.task.process-completed`** | `null` | id задачи |

`PROCESS_COMPLETED` — новое событие завершения процесса (ADR-003). Для процессов,
запущенных **без** `taskId`, `data.businessKey = null` — такие события потребитель
пропускает.

### 5.3 Корреляция с задачей (ADR-002)

- `data.businessKey` == id доменной задачи == `businessKey` процесса == processVariable
  `taskId` (устанавливается на старте, ADR-001).
- Потребитель коррелирует событие с задачей **по `data.businessKey`** (DEC-003).

### 5.4 Дедупликация / идемпотентность (ADR-004)

- Kafka: at-least-once + ручной `ack`; повторная доставка при рестарте/ребалансе.
- Дедупликация по **`CloudEvent.id`** → `TaskState.sourceEventId`:
  `applyProcessEvent` в транзакции: если `(task_id, sourceEventId)` уже записано →
  idempotent skip; иначе append `seq = max+1` с `sourceEventId`.
- `UNIQUE (task_id, seq)` сохраняется (ADR-006 TASK-002) — защита от конкурентной
  вставки одного `seq`; `seq = max+1` — корректный порядок истории (AC-04).
- События с `businessKey = null`/несуществующей задачей → **пропуск** (WARN-лог).

### 5.5 Порядок событий для процесса с одним user-task (после изменений)

`STARTED → TASK_CREATED → TASK_COMPLETED → COMPLETED → PROCESS_COMPLETED` (5 событий;
в TASK-003 IT ожидал 4 — контракт IT обновляется, см. tasks.md).

## 6. Модель данных, миграции, транзакционные границы

### 6.1 process-model

- `domain/TaskState` получает поле **`sourceEventId`** (String, **nullable**) — дедупликация
  по id события. В DTO не выводится (контракт задач без изменений).
- Схема — Hibernate `ddl-auto=update` (ADR-007 TASK-002): добавление **nullable-колонки**
  поддерживается; данные существующей истории не затрагиваются.
- **Транзакционные границы**: `applyProcessEvent` — `@Transactional` (write):
  проверка существования события (после вставки) + проверка задачи + append записи —
  атомарно. Конфликт `UNIQUE (task_id, seq)`/`(task_id, sourceEventId)` (параллельность)
  → через существующий `DataIntegrityViolationException` → ERROR-лог (ограничение,
  приложение — один потребитель на партицию, ключ `processInstanceId`).

### 6.2 process-engine

- Схемы приложения нет — собственная персистентность Camunda (`ACT_*`, файловый H2).
  Миграций не требуется.

## 7. Безопасность и разграничение доступа

- Аутентификация/авторизация — вне scope.
- Доступ к API — через `process-gateway` same-origin, относительные пути, без CORS (NFR-03);
  `startProcess` в UI вызывает `POST /api/v1/processes/{key}/start` (тот же маршрут).
- Секретов нет (NFR-04): локальные H2 с пустыми паролями; Kafka `bootstrap-servers` через
  переменную окружения (без секретов); тестовые данные — сгенерированные.
- Логи — без PII: логируем `processInstanceId`, `taskId`, `eventType`, `businessKey`
  (идентификаторы), не `name`/`assignee`.

## 8. Конфигурация и секреты

### 8.1 process-engine — `application.yml`

Без новых секретов. Добавляется **событие завершения** — только code/BPMN, без
конфигурации. `process-engine.kafka.*` — без изменений.

### 8.2 process-model — `application.yml`

```yaml
spring:
  kafka:
    bootstrap-servers: ${KAFKA_BOOTSTRAP_SERVERS:localhost:9092}
    consumer:
      group-id: ${PROCESS_MODEL_KAFKA_GROUP_ID:process-model}
      auto-offset-reset: earliest
      key-deserializer: org.apache.kafka.common.serialization.StringDeserializer
      value-deserializer: org.apache.kafka.common.serialization.StringDeserializer
      enable-auto-commit: false
process-model:
  kafka:
    topic: task-events
  task:
    event-state-mapping: {}   # ADR-005: пустая мапа — state = eventType по умолчанию
```

Секретов нет. Переопределение переменными окружения (`KAFKA_BOOTSTRAP_SERVERS`,
`PROCESS_MODEL_KAFKA_GROUP_ID`, `PROCESS_MODEL_KAFKA_TOPIC`).

### 8.3 process-ui

`package.json`, `vite.config.ts`, `process-ui/pom.xml` — **без изменений** (NFR-02).

## 9. Наблюдаемость

- `process-model`: `/actuator/health`, `/actuator/info` (как TASK-002). Метрики Micrometer
  (`jvm`, `http`, `kafka`) — собираются, наружу не экспонируются. Логи: потребитель
  логирует INFO факт применяемого события (taskId, eventType, seq) и WARN пропуски
  (businessKey null / задача не найдена) — без PII.
- `process-engine`: `/actuator/health`, `/actuator/info` (без изменений). Для события
  завершения — INFO-лог.
- `process-ui` (клиент): метрики/трейсинг — вне scope (как TASK-006 §9); ошибки API —
  в модале/слое (это наблюдаемость для пользователя, AC-07).

## 10. Нефункциональные требования — как достигаются

| NFR | Механизм | Проверка |
|---|---|---|
| NFR-01 (`./mvnw -B verify` — BUILD SUCCESS, включая фронтенд) | `process-model` — spring-boot-starter-kafka (из BOM 4.2.0); `process-engine` — без новых зависимостей; `process-ui` — нативные TS-компоненты без новых зависимостей | `./mvnw -B verify` (гейт Testing); `npm run build` в `process-ui/frontend` |
| NFR-02 (без новых UI-библиотек; backend `spring-kafka` только для потребителя model) | `process-ui` — нативно; `process-model` — `spring-boot-starter-kafka` (допустимо, Kafka уже у движка); `process-engine` — без новых зависимостей | git diff `package.json`/`pom.xml` (только process-model pom); `npm run build` без доустановок |
| NFR-03 (доступ — через gateway, same-origin, без CORS) | `startProcess` — относительный путь `/api/v1/processes/{key}/start`; gateway проксирует на сервере; `@CrossOrigin`/CORS не добавляются | код `processesApi.ts` — относительные пути; review конфигурации |
| NFR-04 (без секретов/реальных данных) | локальные H2 с пустым паролем; «секреты» Kafka — через env; тестовые данные — сгенерированные | code review; `grep` по `src/**` — отсутствие секретов/`http://` (кроме gateway-маршрута) |
| NFR-05 (контракты не регрессируют; локализация) | `PUT .../state` и список/создание задач — без изменений; `POST .../start` — расширен опц. телом (обратная совместимость); правки только в `process-engine`, `process-model`, `process-ui/frontend`; `process-gateway` — без изменений | git diff ограничен зонами; существующие IT проходят; контракт `start` сохранён (IT) |
| NFR-06 (конвенции: тонкий контроллер, сервис, единый `GlobalExceptionHandler`, DTO, `@ConfigurationProperties`) | `ProcessController`/`TaskController` тонкие → сервисы; ошибки через `ApiError`/`GlobalExceptionHandler`; `TaskProperties` для маппинга; DI конструктором, без `@Value` | review кода |

## 11. Критерии приёмки — способ проверки

| AC | Способ проверки |
|---|---|
| AC-01 (иконка «Запуск» только для «СОЗДАНА») | Ручной + разбор `TaskListView`/`LaunchControl`: иконка (▶) видна в строках, где `currentState.state === 'СОЗДАНА'`; в прочих состояниях — только текст. `npm run build` без ошибок |
| AC-02 (клик → модал выбора процесса из Camunda) | Ручной: клик по иконке → `LaunchProcessModal` открывается, `listProcesses()` отдаёт список загруженных определений (`ProcessDefine` из `processesApi`); `npm run build` |
| AC-03 (запуск передаёт задачу: businessKey = id + переменная; успех → 202/200, список обновляется) | Ручной + IT движка: `POST /api/v1/processes/{key}/start` с телом `{ taskId }` → **202** + `StartProcessResponse`; в БД/событии `businessKey`/`processVariable taskId` = id задачи; UI после успеха перезапрашивает текущую страницу (FR-07). Плюс юнит: `ProcessService.startProcess` вызывает `startProcessInstanceByKey(key, taskId, {taskId})` |
| AC-04 (статус задачи из события движка; при завершении финальное состояние; сценарий с embedded Kafka) | IT: поднять `process-model` + `process-engine` с `@EmbeddedKafka`; создать задачу («СОЗДАНА»); запустить процесс с `taskId`; завершить user-task → потребить события → статус задачи изменился (по `data.eventType`), при `PROCESS_COMPLETED` — финальное состояние; проверка `history`/`state`. End-to-end c Kafka |
| AC-05 (ручная смена отсутствует; список без регресса) | Ручной + разбор: в строке нет `StateChangeControl`/инлайн-редактора; создание, пагинация, разделы TASK-007 — без изменений; удаление инлайн-редактора подтверждается разметкой; `npm run build` |
| AC-06 (`./mvnw -B verify` BUILD SUCCESS; существующие IT не регрессируют; контракт `start` обратно совместим) | Тестировщик в TESTING: `./mvnw -B verify` (failsafe `*IT`); `process-model`/`process-engine`/`process-gateway` IT — без регресса; вызов `start` без тела → 202 (обратная совместимость); `start` c `taskId` → 202 |
| AC-07 (ошибки запуска/обработки отображаются пользователю) | Ручной: пустой выбор процесса / нет процессов / ошибка движка / искусственный 500 → `ApiError.message` в error-блоке модала, модал не закрывается |

## 12. Трассировка требований

| Требование | Где | ADR | Задачи |
|---|---|---|---|
| FR-01/FR-02 (иконка «Запуск» для «СОЗДАНА») | §3.3, §11 | ADR-006 | T-09, T-10 (UI) |
| FR-03 (модал выбора процесса + запуск с задачей) | §4.1, §3.3 | ADR-001, ADR-006 | T-01..T-03 (engine), T-10 (UI) |
| FR-04 (статус из события; завершение) | §5, §6.1 | ADR-002, ADR-003, ADR-005, ADR-004 | T-01..T-07, T-08..T-10 |
| FR-05 (ручная смена удаляется) | §3.3 | ADR-006 | T-10 (UI) |
| FR-06 (ошибки в UI) | §3.3, §9 | ADR-006 | T-10 (UI) |
| FR-07 (обновление списка после запуска) | §3.3 | ADR-006 | T-10 (UI) |
| NFR-01..NFR-06 | §10 | — | T-01..T-10 |
| AC-01..AC-07 | §11 | — | T-01..T-10 (IT — тестировщик) |

## 13. ADR

| ADR | Тема | Статус |
|---|---|---|
| ADR-001 | Расширение запуска процесса: `businessKey = id` + processVariable `taskId`; опц. тело `StartProcessRequest` на существующем `POST .../start` (обратная совместимость) | Proposed |
| ADR-002 | Корреляция события↔задача через `businessKey` в `data` CloudEvent (источник — processVariable `taskId`) | Proposed |
| ADR-003 | Детекция завершения процесса: process-level `executionListener end` → новое событие `PROCESS_COMPLETED` | Proposed |
| ADR-004 | Kafka-потребитель в `process-model` (topic `task-events`, корреляция по businessKey, ручной ack, дедупликация по event id) | Proposed |
| ADR-005 | Маппинг «событие→состояние»: конфигурируемый, default = имя `eventType` (из события, DEC-001) | Proposed |
| ADR-006 | UI: иконка «Запуск» для «СОЗДАНА» + модал выбора процесса вместо инлайн-редактора | Proposed |

## 14. Риски и снижение

| Риск | Влияние | Снижение |
|---|---|---|
| Конкретные человекочитаемые **метки** состояний не зафиксированы в DEC (DEC-001 — только «из события») | Могут потребоваться доработки контракта состояний | ADR-005: дефолт = имя `eventType`, метки конфигурируемы; **Q-ARCH-01** менеджеру |
| **Источник businessKey в task-уровневом слушателе** (`DelegateTask.getVariable("taskId")`) — не проверен на Camunda 7.24 | Возможная недоступность переменной в task-слушателе | ADR-002 фиксирует замысел; при реализации проверяется фактом и, при сомнении, — вопрос менеджеру (паттерн «не чинить молча») |
| **Добавление события `PROCESS_COMPLETED`** может трактоваться как «переработка механизма событий» (вне scope) | Несогласованность с ограничением requirements.md | ADR-003 обосновывает как расширение списка событий (аналогия DEC-018); **Q-ARCH-02** менеджеру |
| `ddl-auto=update` не гарантирует добавление **уникального** индекса `(task_id, sourceEventId)` на существующую таблицу | Дедупликация только на уровне приложения | `sourceEventId` nullable; дедупликация в транзакции + последовательная обработка на потребителе партиции; ограничение зафиксировано (ADR-004, §6.1) |
| Процесс, запущенный **без** `taskId`, порождает события с `businessKey=null`, потребитель их пропускает | Статус задачи не меняется для «ручного» запуска | Ожидаемо; AC-04 покрывает сценарий с `taskId`; WARN-лог для диагностики |
| UI сравнивает с **литералом `'СОЗДАНА'`**, а начальное состояние конфигурируемо | Рассинхронизация константы | Отражено как замечание (ADR-006); **Q-ARCH-03** менеджеру |
| Повторная доставка события → дубль записи состояния | «Раздувание» истории | Дедупликация по `sourceEventId` (ADR-004) |
| `process-model` отныне зависит от Kafka | Падение при недоступном брокере | Ленивый `KafkaListenerContainerFactory`/автоконфигурация; для тестов `@EmbeddedKafka`; health не зависит от Kafka (актуатор) |

## 15. Открытые вопросы

См. `questions-to-manager.md` (Q-ARCH-01..Q-ARCH-03). Решения, принятые архитектором и
покрытые ADR: расширение запуска (ADR-001), корреляция по businessKey (ADR-002),
событие завершения (ADR-003), потребитель+идентификация (ADR-004), маппинг состояния
(ADR-005), иконка «Запуск» (ADR-006).
