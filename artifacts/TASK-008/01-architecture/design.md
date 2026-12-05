# Design: TASK-008 — передача задачи в процесс и проставление статуса из события движка (consumer), иконка «Запуск» в UI

- Роль: architect
- Раунд: 01 (ревизия дизайна 2, цикл DELIVERY_REWORK round-03)
- Ревизия: 2 (2026-12-05)
- Входы: `00-intake/requirements.md` (FR-01..FR-07, NFR-01..NFR-06, AC-01..AC-07,
  доп. AC-08..AC-10 — ревизия 2, DEC-010),
  `00-intake/decisions.md` (DEC-001..DEC-010),
  `00-intake/questions.md` (Q-MGR-01..04),
  эталонные дизайны: как в ревизии 1 + `01-architecture/review.md` (round-01/02),
  код: `process-model/src/main/java/net/tyt/process/model/**`,
  `process-engine/src/main/java/net/tyt/process/engine/**`,
  `process-ui/frontend/src/**` (актуальное состояние после round-03).
- Статус: READY_FOR_DEVELOPMENT (пересмотр по DEC-010; см. `step.json`)

## История ревизий

- **Ревизия 1** (2026-12-05): исходный дизайн. Реализует DEC-001..DEC-004.
  Новые ADR-001..006. Изменения локализуются в `process-engine` (расширение запуска +
  businessKey + событие завершения), `process-model` (Kafka-потребитель), `process-ui/frontend`
  (иконка «Запуск» + модал). `process-gateway` — без изменений. **Реализована и согласована
  (APPROVED_BY_USER); выявила на сдаче round-03 дефект, устранённый настоящей ревизией.**
- **Ревизия 2** (2026-12-05): **пересмотр по DEC-010** (замечание пользователя на сдаче round-03:
  «состояние после запуска не меняется; исключить повторный запуск; добавить колонку идентификатора
  процесса»). Добавляет: переходное состояние **«НЕ ОПРЕДЕЛЕНО»**, хранение `processInstanceId`/
  `processKey` на задаче, логика `launchable = state==initial && processInstanceId==null`,
  колонка «процесс» в UI, вторая ветка корреляции событий (по `processInstanceId`), новый
  эндпоинт обратной связи, разбор причины «статус не меняется» (§5.6). **Новый ADR-007.**
  Решения reviзии 1 (ADR-001..006, DEC-001..009) сохраняются — переписывание принятых решений
  задним числом запрещено; ревизия 2 их только расширяет.
  **Дополнение ревизии 2 (замечание пользователя):** добавлено **debug-уровневое логирование
  получения и обработки событий** в process-model (§9, ADR-008) — для диагностики «опоздания»/
  отсутствия смены статуса (DEC-010).

---

## 1. Контекст и цели

`process-model` (8081) хранит задачи с историей состояний (Task + TaskState, начальное
«СОЗДАНА»), `process-engine` (8082, standalone-ядро Camunda 7.24) запускает процессы и
публикует CloudEvents-события в Kafka `task-events`, `process-gateway` (8080) маршрутизирует
`/api/v1/tasks/**` → model и `/api/v1/processes/**` → engine, `process-ui` — SPA (React+TS+Vite)
с разделами «Задачи»/«Процессы».

В ревизии 1 задача была связана с процессом по **`businessKey`** (== id задачи, processVariable
`taskId`), статус обновлялся из событий движка (Kafka-потребитель), ручная смена статуса из UI
удалена. **По итогам сдачи пользователь обнаружил:** после запуска процесса состояние задачи
**не меняется** (визуально «застряло» в «СОЗДАНА»), возможен **повторный запуск** по задаче,
и нет наглядного **идентификатора процесса** у задачи. Причина и устранение — §5.6.

### Цели (DEC-001..004 + DEC-010, FR-01..07, AC-01..10)

1. **FR-01/FR-02**: в списке задач вместо ручной смены статуса — **иконка «Запуск»**, доступная
   **только** для запускаемых задач.
2. **FR-03**: по клику — модал выбора процесса и запуск, **передавая задачу в процесс**
   (`businessKey = id задачи` + processVariable `taskId`) (DEC-002).
3. **FR-04**: статус задачи обновляется **из события движка** (Kafka-потребитель).
4. **FR-05**: ручная смена статуса в UI удаляется.
5. **FR-06/FR-07**: ошибки — в UI; после запуска список обновляется; статусы меняются по событиям.
6. **DEC-010/AC-08**: **исключить повторный запуск** — `launchable = state==initial &&
   processInstanceId==null`; после успешного запуска `processInstanceId`+`processKey`
   сохраняются на задаче; при повторной попытке — блокировка.
7. **DEC-010/AC-09**: **переходное состояние «НЕ ОПРЕДЕЛЕНО»** — устанавливается после нажатия
   «Старт» и между событием окончания текущего шага и началом следующего; устраняет
   «опоздание» смены статуса.
8. **DEC-010/AC-10**: **колонка «процесс»** в UI: `processInstanceId` + `processKey`, при
   отсутствии процесса — `-`; данные из контракта process-model.

Стек/инфраструктура — **без изменений** (NFR-02): та же Camunda/Kafka/React; новых
UI-библиотек нет.

## 2. Границы решения и что вне scope

Входит (расширение ревизии 1 на DEC-010):

- **process-engine**: **без изменений в ревизии 2** — контракт запуска уже передаёт
  `businessKey`/переменную `taskId` (ADR-001/002, ревизия 1). Дополнительной правки движка
  для DEC-010 не требуется.
- **process-model**: хранение `processInstanceId`/`processKey` на задаче (домен + DTO),
  обновление `launchable`-логики, новый эндпоинт обратной связи `POST /api/v1/tasks/{id}/process`,
  доработка потребителя (переходное «НЕ ОПРЕДЕЛЕНО» + резервная корреляция по `processInstanceId`),
  конфигурация `process-model.task.undefined-state`.
- **process-ui/frontend**: колонка «процесс» (`processInstanceId` + `processKey`), вызов
  эндпоинта обратной связи после `startProcess`, обновление `types/task.ts`/`tasksApi.ts`.
- **process-gateway**: **без изменений** (маршруты `/api/v1/tasks/**` → model и
  `/api/v1/processes/**` → engine уже определены).

Вне scope (ревизия 2 — без изменений от ревизии 1):

- аутентификация/авторизация, отображение диаграмм/инстансов;
- другие разделы меню/функциональность задач;
- сторонние UI-библиотеки и иконочные наборы;
- переработка механизма событий движка (только расширение — бизнес-ключ и событие завершения
  уже сделаны в ревизии 1);
- удаление `PUT /api/v1/tasks/{id}/state` (остаётся для обратной совместимости);
- маршрутизация gateway.

## 3. Компоненты и их ответственность

### 3.1 process-engine (порт 8082) — без изменений в ревизии 2

Ревизия 1 уже реализовала: `StartProcessRequest { taskId }`, `ProcessService.startProcess(key, taskId)`
с `businessKey`/переменной `taskId`, `TaskEventPayload.businessKey`, `PROCESS_COMPLETED`,
businessKey в node-/task-слушателях. В ревизии 2 движок не правится.

### 3.2 process-model (порт 8081) — изменения ревизии 2

| Класс/файл | Ответственность | Изменения в ревизии 2 |
|---|---|---|
| `domain/Task` | задача; два новых **nullable** поля | + поля `processInstanceId` (String), `processKey` (String) + геттеры; `toDto(boolean launchable)` берёт их из сущности и передаёт в DTO (сигнатура не меняется); `fromDto` их не читает (системные/внешние, как `id`/`createdAt`) |
| `domain/TaskState` | без изменений (переходное «НЕ ОПРЕДЕЛЕНО» — обычная строка состояния) | — |
| `dto/Task` | DTO задачи | + компоненты `processInstanceId` (String, nullable), `processKey` (String, nullable); `launchable` (boxed `Boolean`, DEC-009) остаётся |
| `dto/TaskProcessLink` | **новый** вход DTO эндпоинта обратной связи: `{ processKey, processInstanceId }` | **новый** (аналог `StartProcessRequest` движка) |
| `service/TaskService` | `launchable`-логика, список, обратная связь | + `isLaunchable(state, processInstanceId)` == state==initial **и** processInstanceId==null; `createTask` → `launchable = true` (processInstanceId==null); `getTask`/`listTasks` — учитывают `processInstanceId`; **новый** `associateProcess(id, link)` (пишет `processInstanceId`/`processKey` + append «НЕ ОПРЕДЕЛЕНО», 409 при повторной попытке) |
| `service/TaskEventService` | применение события к задаче | + переходное «НЕ ОПРЕДЕЛЕНО» для завершения шага (COMPLETED/TASK_COMPLETED); + запись `processInstanceId` на задачу как резервная ветка корреляции (если ещё null); + **DEBUG-лог** итоговой смены состояния/пропуска (ADR-008, §9) |
| `kafka/TaskEventConsumer` | потребитель | + вторая ветка корреляции по `processInstanceId` (если `businessKey` не разрешил задачу); вызов доработанного маппинга; + **DEBUG-лог** приёма/обработки события и результата корреляции (ADR-008, §9) |
| `TaskProperties` | конфигурация | + `task.undefinedState` (default `НЕ ОПРЕДЕЛЕНО`); `task.eventStateMapping` остаётся |
| `controller/TaskController` | REST | **новый** `POST /api/v1/tasks/{id}/process` |
| `exception/GlobalExceptionHandler` | ошибки | **новый** `CannotLaunchTwiceException`/`TaskAlreadyInProcessException` → **409** (и/или отдельный handler) |

### 3.3 process-ui/frontend — изменения ревизии 2

| Компонент | Ответственность | Изменения в ревизии 2 |
|---|---|---|
| `types/task.ts` | контракт задач | + `processInstanceId: string \| null`, `processKey: string \| null` в `Task` |
| `api/tasksApi.ts` | + `associateTaskProcess(taskId, processKey, processInstanceId)` → `POST /api/v1/tasks/{id}/process` | **расширить** |
| `api/processesApi.ts` | без изменений | — |
| `components/TaskListView.tsx` | таблица | **новая** колонка «процесс»: `task.processKey`+`task.processInstanceId`, при `null` — `-` |
| `components/LaunchProcessModal.tsx` | запуск | после `startProcess` → `onLaunched(taskId, processKey, processInstanceId)` (или возврат данных) для обратной связи |
| `App.tsx` | оркестрация | после успешного запуска вызвать `associateTaskProcess(...)` (обратная связь) затем `refreshCurrent()` |
| `components/LaunchControl.tsx` | иконка | без изменений (по `task.launchable`); значение `launchable` теперь учитывает и `processInstanceId` |

> **Замечание о зонах:** `associateTaskProcess` (обратная связь) инициируется **UI** через
> `POST /api/v1/tasks/{id}/process` (маршрут gateway `/api/v1/tasks/**` → model). Это
> синхронная запись на задаче, гарантирующая мгновенную блокировку повторного запуска
> (AC-08) и мгновенное «НЕ ОПРЕДЕЛЕНО» (AC-09) — до прихода первого события движка.

## 4. API-контракт

### 4.1 process-engine — расширение запуска (ADR-001) — без изменений

`POST /api/v1/processes/{processKey}/start`, опц. тело `StartProcessRequest { taskId }` →
`202` `StartProcessResponse(processInstanceId)`. Ревизия 1.

### 4.2 process-model — DTO задачи (ревизия 2)

`dto/Task` (record) — добавляются поля процесса. Другие поля без изменений (NFR-05).

```json
{
  "id": "0f8fad5b-...",
  "name": "...",
  "urgency": "HIGH",
  "assignee": null,
  "createdAt": "2026-12-05T12:00:00Z",
  "launchable": true,
  "processKey": null,
  "processInstanceId": null
}
```

| Поле | Тип | Nullable | Семантика |
|---|---|---|---|
| `id` | UUID | нет | идентификатор задачи |
| `name`,`urgency`,`assignee`,`createdAt` | — | — | как в ревизии 1 |
| `launchable` | `Boolean` (boxed, DEC-009) | в ответе нет (true/false) | **ревизия 2:** `== (state==initial && processInstanceId==null)` |
| `processKey` | `String` | **да** | ключ определения запущенного процесса (`-`/`null` до запуска) — AC-10 |
| `processInstanceId` | `String` | **да** | идентификатор запущенного инстанса Camunda (`null` до запуска) — AC-08/AC-10 |

`processKey`/`processInstanceId` — **системные/внешние**: на входе `POST /api/v1/tasks` не
участвуют (игнорируются, как `id`/`createdAt`/`launchable`), задаются только обратной связью
`POST /api/v1/tasks/{id}/process`.

### 4.3 process-model — эндпоинт обратной связи (ревизия 2, ADR-007)

| Метод | Путь | Описание | Успех | Ошибки |
|---|---|---|---|---|
| POST | `/api/v1/tasks/{id}/process` | Привязка задачи к запущенному процессу: пишет `processKey`+`processInstanceId` на задаче и добавляет запись состояния «НЕ ОПРЕДЕЛЕНО». Вызывается UI сразу после `202` от `start`. Повторный вызов при уже установленном `processInstanceId` → блокировка | **200** `dto.Task` | 404 (нет задачи), 400 (невалидное тело), **409** (задача уже в процессе — повторный запуск запрещён), 500 |

`dto/TaskProcessLink` (record, вход):

```json
{ "processKey": "sampleProcess", "processInstanceId": "9f8fad5b-..." }
```

| Поле | Тип | Валидация |
|---|---|---|
| `processKey` | `String` | `@NotBlank`, `@Size(max=255)` |
| `processInstanceId` | `String` | `@NotBlank`, `@Size(max=255)` |

Семантика `TaskService.associateProcess(UUID id, TaskProcessLink link)`:

- задача не найдена → `TaskNotFoundException` (404);
- `task.processInstanceId != null` → `TaskAlreadyInProcessException` (409, `CONFLICT`) —
  **защита от повторного запуска (AC-08)**;
- иначе: установить `task.processInstanceId`, `task.processKey`; append запись состояния
  `undefinedState` («НЕ ОПРЕДЕЛЕНО», AC-09); `@Transactional`.

> **Почему это эндпоинт в process-model, а не потребитель:** гарантия мгновенной блокировки
> повторного запуска и мгновенного «НЕ ОПРЕДЕЛЕНО» **синхронно** с запуском (до прихода события
> движка, которое может запоздать — §5.6). Потребитель — резервная ветка (§5.3) как защита от
> потери синхронного вызова.

### 4.4 process-model — контракт состояний (без изменений пути)

`GET /tasks/{id}/state`, `GET /tasks/{id}/history`, `PUT /tasks/{id}/state` — без изменений.
`dto.TaskState` — без новых полей.

## 5. Событийная модель (тема, формат, корреляция, дедупликация, идемпотентность)

### 5.1 Тема и формат — без изменений

Topic `task-events`, CloudEvents v1.0.1 structured (`application/cloudevents+json`).

### 5.2 Типы событий — без изменений (ревизия 1)

`STARTED`, `COMPLETED`, `TASK_CREATED`, `TASK_COMPLETED`, `PROCESS_COMPLETED`.
`data.businessKey` == id доменной задачи (processVariable `taskId`).

### 5.3 Корреляция с задачей (ADR-002 + резервная ветка ревизии 2)

- **Основная ветка (ревизия 1):** корреляция по `data.businessKey` == id задачи (DEC-003).
- **Резервная ветка (ревизия 2, ADR-007):** если `businessKey` не разрешился (нет задачи /
  `businessKey == null` / неточный UUID), потребитель находит задачу **по `data.processInstanceId`**,
  сопоставленному с сохранённым на задаче `task.processInstanceId` (из обратной связи §4.3).
  Это закрывает сценарий, когда `businessKey` в событии по какой-то причине не заполнен или
  не совпал (см. причину §5.6), но `processInstanceId` у задачи уже записан.

  > Порядок резервной ветки: сперва `businessKey` → затем `processInstanceId` (если
  > `task.processInstanceId != null`). Каталог: `TaskRepository.findByProcessInstanceId(...)`.
  > Резервная ветка применяется **только** если задача найдена и `processInstanceId` совпал —
  > иначе `WARN`+ack (не ретраить вечно, как ревизия 1).

### 5.4 Дедупликация / идемпотентность — без изменений

`CloudEvent.id` → `TaskState.sourceEventId`, `UNIQUE (task_id, seq)`, `@Transactional`,
`DataIntegrityViolationException` → ERROR-лог (один потребитель на партицию).

### 5.5 Маппинг «событие → состояние» + переходное «НЕ ОПРЕДЕЛЕНО» (ревизия 2, AC-09)

| `data.eventType` | Состояние (запись) | Обоснование |
|---|---|---|
| `STARTED` | `eventStateMapping["STARTED"] ?? "STARTED"` | узел стартовал — реальное состояние |
| `TASK_CREATED` | `eventStateMapping["TASK_CREATED"] ?? "TASK_CREATED"` | ресурс задачи создан — реальное состояние |
| `COMPLETED` | **`undefinedState` («НЕ ОПРЕДЕЛЕНО»)** | шаг завершён, следующий шаг ещё не начался — переходное (AC-09) |
| `TASK_COMPLETED` | **`undefinedState` («НЕ ОПРЕДЕЛЕНО»)** | user-task завершён — переходное (AC-09) |
| `PROCESS_COMPLETED` | `eventStateMapping["PROCESS_COMPLETED"] ?? "PROCESS_COMPLETED"` | процесс завершён — финальное состояние |

Логика: переходное состояние устраняет «визуальное застревание» статуса между завершением
текущего шага и началом следующего — в этот интервал задача показывает **«НЕ ОПРЕДЕЛЕНО»**,
а не прежнее/устаревшее состояние.

`undefinedState` — конфигурируемая строка `process-model.task.undefined-state` (default
`НЕ ОПРЕДЕЛЕНО`) в `TaskProperties`. Приложение хранит состояния как **открытые строки**
(DEC-005) — переходное состояние не является отдельным enum, это значение `state`.

**Дополнительно (ADR-007):** при применении **первого** события для задачи, у которой
`task.processInstanceId == null`, потребитель дополнительно записывает `task.processInstanceId`
(из `data.processInstanceId`) — резервная синхронизация идентификатора, если эндпоинт
§4.3 не был вызван (защита AC-08 от «висящего» незапущенного процесса). `processKey` из
события недоступен (в `data` его нет) → остаётся `null` в этом сценарии (UI покажет `-`).

### 5.6 Причина «статус не меняется» и способ устранения (ревизия 2)

Замечание пользователя «после запуска процесса состояние задачи не меняется» объясняется
**совокупностью** трёх факторов механизма ревизии 1 (подтверждаются кодом):

1. **Латентность/порядок (основная причина визуального «застревания»).** Запуск — асинхронный
   (`202`), UI перезапрашивает список сразу (`refreshCurrent()`), а события применяются
   Kafka-потребителем **позже**. Между событием «завершение шага» (`COMPLETED`/`TASK_COMPLETED`)
   и «начало следующего» (`STARTED`/`TASK_CREATED`) задача **не имеет стабильного состояния** —
   маппинг писал «голый» `eventType` (`COMPLETED` → `COMPLETED`), и на интервале до следующего
   события пользователь видел либо устаревший статус, либо непонятный технический. Для процесса
   с одним user-task события идут практически пачкой, промежуточные состояния мгновенны и
   «не заметны», поэтому визуально статус «стоит на месте».
   **Исправление:** (а) **синхронный** переход в «НЕ ОПРЕДЕЛЕНО» в момент запуска (§4.3) —
   задача сразу показывает переход, а не прежнее «СОЗДАНА»; (б) `COMPLETED`/`TASK_COMPLETED` →
   «НЕ ОПРЕДЕЛЕНО» (§5.5), что заполняет интервал до следующего события.

2. **Хрупкая корреляция по `businessKey`.** Корреляция в ревизии 1 опиралась **только** на
   `data.businessKey`, который берётся из processVariable `taskId` (`getVariable("taskId")`)
   в node-/task-слушателях (ADR-002). Дизайн ревизии 1 (§14, Q-DEV-риск) уже фиксировал
   неопределённость доступности переменной в task-слушателе на Camunda 7.24. Если в реальном
   потоке `getVariable("taskId")` в каком-то слушателе не возвращает значение (scope
   переменной/тайминг), событие уходит с `businessKey=null`, и потребитель с
   `WARN`+**ack** **молча пропускал** его — **статус задачи не менялся вовсе** (все события
   с `null` отброшены). **Исправление:** резервная ветка корреляции **по `processInstanceId`**
   (§5.3), сопоставленного с сохранённым на задаче (§4.3/§5.5); плюс синхронный
   `undefined-state` не зависит от прихода событий.

3. **Нечитаемый статус.** Default-маппинг `state = eventType` давал технические строки
   (`STARTED`/`COMPLETED`/`TASK_*`), не воспринимаемые как смена «состояния задачи».
   **Исправление:** переходное «НЕ ОПРЕДЕЛЕНО» (§5.5) + сохранение конфигурируемого
   человекочитаемого маппинга (ADR-005) для старта/создания/завершения.

> **Оговорка о подтверждении:** пункт 2 (корреляция по businessKey) — **наиболее вероятная**
> техническая причина полного отсутствия смены статуса, но не подтверждена сквозным live-e2e
> (ограничение, см. известные ограничения). Ревизия 2 проектирует **устойчивое** решение,
> не зависящее от конкретной из этих причин (синхронное «НЕ ОПРЕДЕЛЕНО» + резервная корреляция +
> хранение `processInstanceId`). На шаге разработки/тестирования подтвердить причину фактически
> и зафиксировать в `changes.md`/`test-report.md`.

### 5.7 Порядок событий — без изменений

`STARTED → TASK_CREATED → TASK_COMPLETED → COMPLETED → PROCESS_COMPLETED` (5 событий).

## 6. Модель данных, миграции, транзакционные границы

### 6.1 process-model — ревизия 2

- `domain/Task` — **два nullable-поля**:
  - `processInstanceId` (String, `@Column(name="process_instance_id", length=64)`, nullable);
  - `processKey` (String, `@Column(name="process_key", length=255)`, nullable).
- `domain/TaskState` — без изменений (переходное «НЕ ОПРЕДЕЛЕНО» — обычная строка `state`).
- Схема — Hibernate `ddl-auto=update` (ADR-007 TASK-002): добавление **nullable-колонок**
  поддерживается, существующие строки не затрагиваются (NULL у задач без процесса).
- **Транзакционные границы:**
  - `associateProcess` — `@Transactional` (write): проверка задачи + guard
    `processInstanceId==null` (иначе 409) + установка полей + append `undefinedState`
    (все атомарно; конфликт параллельной привязки одной задачи — через guard в транзакции).
  - `applyProcessEvent` — `@Transactional` (write): дедупликация + проверка задачи +
    append состояния + (опц.) запись `processInstanceId` при `null`.

### 6.2 process-engine — без изменений

Схемы приложения нет — собственная персистентность Camunda (`ACT_*`). Миграций не требуется.

## 7. Безопасность и разграничение доступа — без изменений

Аутентификация/авторизация — вне scope; доступ через `process-gateway` same-origin без CORS
(NFR-03); секретов нет (NFR-04); логи без PII.

## 8. Конфигурация и секреты

### 8.1 process-engine — без изменений

### 8.2 process-model — `application.yml` (ревизия 2)

```yaml
process-model:
  kafka:
    topic: task-events
  task:
    event-state-mapping: {}          # ADR-005: пустая мапа — state = eventType
    undefined-state: "НЕ ОПРЕДЕЛЕНО"  # ADR-007: переходное состояние (AC-09)

# ADR-008: debug-логирование приёма/обработки событий. По умолчанию DEBUG выключен
# (наследуется INFO) — включается только для диагностики опозданий/пропусков смены статуса.
logging:
  level:
    net.tyt.process.model.kafka: INFO      # DEBUG для детального лога приёма/корреляции
    net.tyt.process.model.service: INFO    # DEBUG для лога итоговой смены состояния
```

`spring.kafka.*` (consumer) — без изменений от ревизии 1. Секретов нет; переопределение
переменными окружения (`PROCESS_MODEL_TASK_UNDEFINED_STATE`,
`LOGGING_LEVEL_NET_TYT_PROCESS_MODEL_KAFKA` / `..._SERVICE` и др.).

### 8.3 process-ui — без изменений (NFR-02).

## 9. Наблюдаемость

`process-model`: `/actuator/health`, `/actuator/info`; метрики Micrometer; логи — потребитель
(INFO применение события с taskId/eventType/seq; WARN пропуски с причиной: businessKey null /
не-UUID / задача не найдена / не совпал processInstanceId), сервис — INFO при `associateProcess`
(без PII). `process-engine` — без изменений. UI — ошибки в модале.

### 9.1 Debug-логирование получения и обработки событий (ревизия 2, ADR-008)

Вводится **debug-уровневое логирование** в process-model для диагностики «опоздания»/отсутствия
смены статуса (DEC-010). Уровень `DEBUG` **по умолчанию выключен** (наследует INFO) и включается
по требованию через `logging.level.<package>` (§8.2) — работает как «микроскоп» для разбора
конкретного инцидента, не создавая шума в штатной работе.

**`kafka/TaskEventConsumer` (приём события, package `net.tyt.process.model.kafka`):**

- **DEBUG при приёме сырого сообщения** (до парсинга): topic, partition, offset,
  `data.eventType`, `data.businessKey`, `data.processInstanceId`, `cloudEvent.id`,
  `cloudEvent.type`. Позволяет увидеть, что событие **дошло** до потребителя, и сразу связать
  его с задачей по `businessKey`/`processInstanceId` (без парсинга/корреляции).
- **DEBUG по итогу корреляции** (какая ветка сработала): результат `по businessKey` / `по
  processInstanceId` (`resolvedTaskId`), либо причина пропуска (`businessKey null` / `не UUID` /
  `задача не найдена` / `processInstanceId не совпал`). Дублирует WARN, но детальнее —
  показывает, **какая** ветка корреляции дала задачу, что критично для диагностики первопричины
  §5.6 (п.2).

**`service/TaskEventService.applyProcessEvent` (обработка, package `net.tyt.process.model.service`):**

- **DEBUG при применении события**: `taskId`, `eventType`, `sourceEventId`, `seq`,
  `businessKey`, `processInstanceId`, `state` → **итоговая смена состояния** (прошлое → новое
  значение) или **причина пропуска/дедупликации** (повтор `sourceEventId` → skip, idempotent).
- **DEBUG при дедупликации** (уже обработанное событие с тем же `sourceEventId`) — фиксирует
  «повтор пришёл, пропущен» (идемпотентность, §5.4), чтобы не путать с ошибкой.

Поля лога — без PII и секретов (NFR-04): только идентификаторы/состояния. Данные берутся из
уже десериализованного `CloudEvent`/`TaskEventPayload` (без сырого payload-дumps в виде PII).

Критерии: DEBUG-лог пишется при приёме и при обработке каждого события (в т.ч. при пропуске);
выключение `logging.level.*=INFO` убирает логи без изменения поведения.

## 10. Нефункциональные требования — как достигаются

Как в ревизии 1 (NFR-01..NFR-06). Дополнительно: ревизия 2 **не добавляет** новых зависимостей
(NFR-02) — только поля/эндпоинт/доработка потребителя; контракт задач расширяется **добавочными
nullable-полями** `processKey`/`processInstanceId` (обратная совместимость, NFR-05); `launchable`
по-прежнему boxed `Boolean` (DEC-009); пути относительные (NFR-03). **Debug-логирование (§9.1,
ADR-008)** не создаёт новых зависимостей (только вызовы `log.debug`), не содержит PII и секретов
(NFR-04), по умолчанию выключено (INFO) — штатный уровень логов не растёт (наблюдаемость и
диагностика DEC-010 сохраняются без шума).

## 11. Критерии приёмки — способ проверки

| AC | Способ проверки (ревизия 2) |
|---|---|
| AC-01 | Разбор `LaunchControl`/`TaskListView`: иконка по `task.launchable`; `npm run build` |
| AC-02 | Ручной + разбор модала; `listProcesses()`; `npm run build` |
| AC-03 | IT движка (без изменений от ревизии 1): `start` с `taskId` → 202 + businessKey/переменная; UI передаёт id задачи |
| AC-04 | IT потребителя (`@EmbeddedKafka`, end-to-end): статус из события, финал из `PROCESS_COMPLETED`; **ревизия 2:** переходное «НЕ ОПРЕДЕЛЕНО» при `COMPLETED`/`TASK_COMPLETED` (§5.5) |
| AC-05 | Ручной + разбор: нет `StateChangeControl`; `changeState` не вызывается; список без регресса; `npm run build` |
| AC-06 | `./mvnw -B verify` BUILD SUCCESS; существующие IT не регрессируют; `start` без тела → 202 |
| AC-07 | Ручной: ошибки запуска/обработки → `ApiError.message` в модале, модал не закрывается |
| **AC-08** | **IT/юнит process-model:** `POST /api/v1/tasks/{id}/process` → 200, `processInstanceId`/`processKey` записаны, `launchable` → false; повторный `POST` → **409** (повторный запуск заблокирован); `launchable = state==initial && processInstanceId==null` (нов. задача → true; после привязки → false) |
| **AC-09** | **IT потребителя (ревизия 2):** при `COMPLETED`/`TASK_COMPLETED` создаётся запись «НЕ ОПРЕДЕЛЕНО»; после `STARTED`/`TASK_CREATED` — реальное состояние; после `PROCESS_COMPLETED` — финал; при запуске (`associateProcess`) — переход в «НЕ ОПРЕДЕЛЕНО». Проверка `history`/`state` |
| **AC-10** | **Ручной + контракт:** `types/task.ts` содержит `processInstanceId`/`processKey` (nullable); колонка «процесс» `TaskListView` показывает `processKey`+`processInstanceId`, при `null` — `-`; `npm run build`; данные из контракта process-model (IT DTO) |

## 12. Трассировка требований

| Требование | Где | ADR | Задачи |
|---|---|---|---|
| FR-01/FR-02 | §3.3, §11 | ADR-006 | T-11 (rev1) |
| FR-03 | §4.1, §3.3 | ADR-001, ADR-006 | T-01..T-03 (rev1), T-10 (rev1) |
| FR-04 | §5, §6.1 | ADR-002..005 | T-01..T-10 (rev1) |
| FR-05 | §3.3 | ADR-006 | T-10 (rev1) |
| FR-06/FR-07 | §3.3, §9 | ADR-006 | T-10 (rev1) |
| **AC-08** | §4.3, §5.5, §6.1 | **ADR-007** | **T-13..T-16 (rev2)** |
| **AC-09** | §5.5, §4.3 | **ADR-007** | **T-13..T-16 (rev2)** |
| **AC-10** | §4.2, §3.3 | **ADR-007** | **T-17..T-19 (rev2)** |
| NFR-01..06 | §10 | — | все |
| AC-01..AC-07 | §11 | — | T-01..T-12 (rev1) |

## 13. ADR

| ADR | Тема | Статус |
|---|---|---|
| ADR-001 | Расширение запуска: `businessKey = id` + processVariable `taskId`; опц. тело | Accepted (rev1) |
| ADR-002 | Корреляция события↔задача через `businessKey` | Accepted (rev1), расширен ADR-007 |
| ADR-003 | Детекция завершения процесса → `PROCESS_COMPLETED` | Accepted (rev1) |
| ADR-004 | Kafka-потребитель в process-model | Accepted (rev1) |
| ADR-005 | Маппинг «событие→состояние»: конфигурируемый, default = eventType | Accepted (rev1), расширен ADR-007 |
| ADR-006 | UI: иконка «Запуск» + модал вместо инлайн-редактора | Accepted (rev1) |
| **ADR-007** | **Хранение `processInstanceId`/`processKey` на задаче; переходное «НЕ ОПРЕДЕЛЕНО»; `launchable = state==initial && processInstanceId==null`; резервная корреляция по `processInstanceId`; эндпоинт обратной связи** | **Proposed (rev2)** |
| **ADR-008** | **Debug-логирование приёма/обработки событий в process-model (потребитель + сервис) для диагностики причин отсутствия смены статуса** | **Proposed (rev2)** |

## 14. Риски и снижение

| Риск | Влияние | Снижение |
|---|---|---|
| Точная причина «статус не меняется» (п. 2 §5.6: корреляция по businessKey) не подтверждена сквозным e2e | Устранение может не закрыть исходную первопричину | Ревизия 2 проектирует **избыточное** решение (синхронное «НЕ ОПРЕДЕЛЕНО» + резервная корреляция по `processInstanceId` + хранение `processInstanceId`); на тестировании подтвердить причину фактически (новый IT) |
| Резервная ветка корреляции по `processInstanceId` требует, чтобы у задачи уже был записан `processInstanceId` (иначе не найдёт) | Для задач, запущенных до ревизии 2 (или при потере синхронной привязки), резервная ветка не сработает | Основная ветка (businessKey) остаётся; `processInstanceId` пишется синхронно (§4.3) и резервно потребителем (§5.5) на первом событии |
| `ddl-auto=update` не гарантирует добавление колонок при существующей схеме | Колонка не появится | `processInstanceId`/`processKey` nullable; Hibernate `ddl-auto=update` добавляет nullable-колонки; для целевой ТОЛЬКО-H2-среды — ок; при необходимости devops задаёт миграцию (вне scope) |
| Контракт задач расширяется новыми nullable-полями | Потенциальный регресс клиентов | Поля **nullable**, добавляются в конец record; старые клиенты (без полей) корректно получают `null`; `POST /tasks` без полей — не затронуто (игнорируются); NFR-05 |
| Новый эндпоинт `POST /tasks/{id}/process` — зона ответственности (UI вызывает; при сбое — потеря привязки) | Повторный запуск возможен до прихода события | Резервная запись `processInstanceId` потребителем на первом событии (§5.5); 409-guard в `associateProcess`; UI вызывает привязку сразу после `202` и `refresh` |
| Переходное «НЕ ОПРЕДЕЛЕНО» может «застрять», если событие начала следующего шага не пришло | Долгий показ «НЕ ОПРЕДЕЛЕНО» | Это ожидаемо (до прихода нового события); финальное состояние задаётся `PROCESS_COMPLETED`; наблюдаемость (логи/WARN) для диагностики |
| Источник `businessKey` в слушателях (Q-DEV-риск ревизии 1) | Часть событий может уйти без businessKey | Резервная ветка по `processInstanceId` (§5.3) — снижает зависимость от `businessKey` |

## 15. Открытые вопросы

См. `questions-to-manager.md`. В ревизии 2 (DEC-010) **новых неоднозначностей не выявлено** —
приоритет управления движком `launchable`/переходное состояние/хранение `processInstanceId`
определены DEC-010; рекомендация по резервной корреляции зафиксирована как проектированное
решение (ADR-007). `Q-ARCH-..` — нет (ревизия 2 однозначна; см. `questions-to-manager.md`).
