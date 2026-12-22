# TASK-014 — Дизайн (01-architecture, round 1, рев. 2)

Рефакторинг внутреннего Java-кода **без изменения внешнего поведения**: JPA-слой в
пакет `jpa` с сущностями `*Entity` и конверсией `toDomain()/fromDomain()`,
доменная модель в пакете `domain` (из `dto`), общие межмодульные контракты в новом
Maven-модуле `process-common`.

Основания: `00-intake/requirements.md` (FR-01..07, NFR-01..05, AC-01..05),
`00-intake/decisions.md` (DEC-001..003).

## 1. Контекст и цели

Текущее состояние (проверено по исходникам round 1):

- `net.tyt.process.model.domain` — JPA-сущности `Task`, `TaskState`, `ProcessStep`
  (с `@Entity`) + enum `Urgency`; у `Task`/`TaskState` есть `toDto()/fromDto()`.
- `net.tyt.process.model.dto` — DTO-records `Task`, `TaskState`, `ProcessStep`,
  `TaskPage`, `TaskEntry`, `TaskProcessLink`, `ApiError`.
- `net.tyt.process.model.event` — `CloudEvent`, `TaskEventPayload` (зеркало
  контракта движка; `eventType` — `String`).
- `net.tyt.process.model.client` — `EngineOutcome` + `ProcessEngineClient`.
- `net.tyt.process.engine.dto` — `ApiError` (полный дубликат модельного), `ProcessStep`,
  `CompleteStepRequest`, `CompleteStepCommand`, `StartProcessRequest/Response`,
  `ProcessDefinition`, `ProcessBpmnDto`.
- `net.tyt.process.engine.event` — `TaskEvent` (enum, engine-specific), `CloudEvent`
  (дубликат + фабрика `of(TaskEvent, payload, EngineProperties)`),
  `TaskEventPayload` (дубликат; `eventType` — enum `TaskEvent`).

Цели:

1. Разделить persistence-слой (`jpa/*Entity`) и доменную модель (`domain`),
   конвертация — на границе (FR-01, FR-02, FR-06).
2. Единый модуль `process-common` для общих контрактов (FR-04, FR-05, DEC-002).
3. Внешние REST/Kafka API и схема БД — без изменений (NFR-01, NFR-02, DEC-003).

## 2. Границы решения (scope / вне scope)

В scope:

- новый модуль `process-common` + 4 общих контракта (§4);
- пакеты `net.tyt.process.model.{jpa,domain,event,client,dto}` (перенос/переименование/
  удаление), `net.tyt.process.engine.{dto,event}` (удаление дублей);
- сигнатуры сервисов process-model на границе entity↔domain (FR-06);
- unit-тесты (зона разработчика) — обновление импортов/имён + новые round-trip тесты;
- `pom.xml` (root) и poms `process-model`, `process-engine`.

Вне scope (NFR-05, требования):

- `process-ui/**` (0 изменений); `process-gateway/**` (0 изменений — gateway не
  использует общие контракты, зависит только от `process-ui`);
- поведения сервисов, REST/Kafka-контракты, BPMN-модели, схема БД, миграции,
  Docker/CI-конфигурации;
- интеграционные тесты `*IT.java` — только механические импорты (зона тестировщика;
  см. Q-ARCH-01).

## 3. Целевая структура модулей и пакетов

### 3.1 Зависимости модулей (после рефакторинга)

```text
process-parent (pom, 4.2.0)
├── process-common   (jar; зависимости: jackson-annotations; без Spring Boot app, без Jib)
├── process-gateway  (jar; → process-ui)                       [без изменений]
├── process-ui       (статика)                                  [без изменений]
├── process-model    (jar; → process-common)
└── process-engine   (jar; → process-common; Boot 4.0.4/Camunda — без изменений)
```

Направление: `process-model → process-common ← process-engine`. Зависимость
`process-model → process-engine` и обратно **не вводится** (ADR-001).

### 3.2 process-common (новый модуль)

```text
net.tyt.process.common
├── api/ApiError.java           record (timestamp, status, error, message,
│                               fields) + вложенный record FieldError;
│                               @JsonInclude(NON_NULL) на fields (как сейчас)
├── event/CloudEvent.java       record (specversion, id, source, type, subject,
│                               time, datacontenttype, data) +
│                               static CloudEvent of(String source, String type,
│                                                     TaskEventPayload data)
├── event/TaskEventPayload.java record (processInstanceId, taskId,
│                               taskDefinitionKey, String eventType, timestamp,
│                               businessKey, taskName) + обратно-совместимый
│                               6-арг. конструктор (taskName = null)
└── engine/EngineOutcome.java   record (Kind kind, Integer httpStatus) + enum Kind
                                {OK, INSTANCE_NOT_FOUND, STEP_NOT_FOUND,
                                 ENGINE_ERROR, UNAVAILABLE} + фабрики
                                ok()/instanceNotFound()/stepNotFound()/
                                engineError(int)/unavailable()
```

`CloudEvent.of(source, type, payload)` (общая фабрика, ADR-002):
`specversion = "1.0"`, `id = UUID.randomUUID()`, `subject = data.processInstanceId()
+ ":" + data.taskDefinitionKey()`, `time = data.timestamp()`,
`datacontenttype = "application/json"` — правило конструирования сохраняется в
одном месте (сейчас дублируется в engine-`CloudEvent.of`).

Pom `process-common`: parent `process-parent`; `packaging=jar`; зависимости:
`com.fasterxml.jackson.core:jackson-annotations` (версия из BOM root — для
`@JsonInclude`), `spring-boot-starter-test` (test). **Без**
`spring-boot-maven-plugin` (нет main-класса) и **без** активации Jib (skip по
дефолту из root `pluginManagement`).

### 3.3 process-model (целевая)

```text
net.tyt.process.model
├── ModelApplication, TaskProperties                 [без изменений]
├── domain/   Task, TaskState, ProcessStep, TaskPage, TaskEntry, TaskProcessLink
│             (перенесены из dto, поля/валидация без изменений)
│             Urgency                                [остаётся здесь, FR-07]
│             ProcessStepTracker                     [НОВЫЙ record: id, processInstanceId,
│                                                      stepId, stepName, int activeCount,
│                                                      startedAt, updatedAt]
├── jpa/      TaskEntity, TaskStateEntity, ProcessStepEntity   [перенесены из domain,
│             переименованы; JPA-аннотации/маппинг без изменений]
├── repository/  TaskRepository (→TaskEntity), TaskStateRepository (→TaskStateEntity,
│             JPQL FQN обновить), ProcessStepRepository (→ProcessStepEntity, JPQL FQN)
├── service/   TaskService, TaskEventService, ProcessStepService, CompleteStepService
│             (публичные сигнатуры — domain-типы, FR-06; §7)
├── controller/ TaskController   [domain-типы — те же simple-имена, что были в dto]
├── client/    ProcessEngineClient   (EngineOutcome — из common; вложенный
│             CompleteStepRequest — domain.ProcessStep)
├── kafka/     TaskEventConsumer   (CloudEvent/TaskEventPayload — из common)
└── exception/ GlobalExceptionHandler (ApiError — из common) + остальные [без изменений]
```

Удаляются: `dto/` (пакет), `event/` (пакет), `client/EngineOutcome.java`.

### 3.4 process-engine (целевая)

```text
net.tyt.process.engine
├── dto/    ProcessStep, StartProcessRequest, StartProcessResponse,
│           CompleteStepRequest, CompleteStepCommand, ProcessDefinition,
│           ProcessBpmnDto        [ApiError удалён → common]
├── event/  TaskEvent             [остаётся — engine-specific enum, ADR-004;
│           CloudEvent/TaskEventPayload удалены → common]
├── listener/ (TaskEventPublishingListener, TaskEventPublishingTaskListener,
│           ProcessCompletionListener: TaskEventPayload строится с
│           eventType = event.name())
├── kafka/  KafkaTaskEventPublisher (CloudEvent.of(source, type, payload)),
│           StepCompletionConsumer [без изменений]
├── service/, config/, controller/ [без изменений, кроме импортов]
└── exception/ GlobalExceptionHandler (ApiError — из common) + остальные [без изменений]
```

## 4. Точный состав process-common (DEC-002)

Переносятся (4 класса, ADR-002):

| Класс (common) | Было | Почему общий |
|---|---|---|
| `api.ApiError` | `model.dto.ApiError` + `engine.dto.ApiError` (дубликаты построчно идентичны) | единый формат ошибок обоих REST API |
| `event.CloudEvent` | `model.event.CloudEvent` + `engine.event.CloudEvent` (дубликаты; фабрика `of` — только в engine) | CloudEvents-конверт Kafka-топика `task-events` (продюсер engine, потребитель model) |
| `event.TaskEventPayload` | `model.event.TaskEventPayload` (String eventType) + `engine.event.TaskEventPayload` (enum eventType) | член `data` CloudEvent; контракт topic `task-events` |
| `engine.EngineOutcome` | `model.client.EngineOutcome` | исход REST-вызова модель→движок (контракт ADR-001 TASK-013); требуется минимумом требований (FR-04) |

**Не переносятся** (с обоснованием, ADR-002):

- `ProcessStep` (model `dto`, name ≤ 100 — контракт `PUT /tasks/{id}/state`) vs
  `ProcessStep` (engine `dto`, name ≤ 512 — контракт complete-step): JSON-форма
  `{id, name}` одинаковая, но **ограничения валидации различны** — объединение
  изменило бы поведение 400 (NFR-01) → оба остаются в своих модулях
  (`model.domain.ProcessStep`, `engine.dto.ProcessStep`).
- `TaskEvent` (engine enum): Camunda-специфика (маппинг node/task-уровня,
  `typeSuffix()`); model работает со `String` (ADR-004) → остаётся в engine.
- `CompleteStepRequest` (engine), `CompleteStepCommand` (Kafka-вход engine),
  `StartProcessRequest/Response`, `ProcessDefinition`, `ProcessBpmnDto`:
  контракты только engine (потребители — UI/внешние продюсеры) → остаются в engine.
  Клиентский `ProcessEngineClient.CompleteStepRequest` (model) остаётся в model:
  у него нет поля `comment` — совмещение добавило бы `"comment":null` на проводе
  (нарушение NFR-01).
- `Urgency`, `Task`, `TaskState`, `TaskPage`, `TaskEntry`, `TaskProcessLink`:
  только process-model → `model.domain` (FR-03, FR-07).

## 5. API-контракт (без изменений — NFR-01)

Ни пути, ни статусы, ни JSON-форматы не меняются. Контрольный перечень:

**process-model (порт 8081):** `POST /api/v1/tasks`, `GET /api/v1/tasks` (пагинация
`TaskPage`), `GET /api/v1/tasks/{id}`, `PUT /api/v1/tasks/{id}/state`
(`{state:{id?,name}}`), `GET /api/v1/tasks/{id}/state`, `GET /api/v1/tasks/{id}/history`,
`POST /api/v1/tasks/{id}/process`, `POST /api/v1/tasks/{id}/complete-step`;
ошибки — единый `ApiError` (`fields` только для 400, NON_NULL).
Ограничения валидации без изменений: `Task.name` 1..255, `TaskState.state.name`
1..100, `TaskProcessLink.*` 1..255, `ProcessStep.id` ≤ 255.

**process-engine (порт 8082):** `POST /api/v1/processes` (деплой),
`GET /api/v1/processes`, `GET /api/v1/processes/{processKey}/bpmn`,
`DELETE /api/v1/processes/{processKey}`, `POST /api/v1/processes/{processKey}/start`
(опц. тело `{taskId}` → 202 `{processInstanceId}`),
`POST /api/v1/processes/{processInstanceId}/steps/complete`
(`{step:{id,name?},comment?}`); ошибки — тот же `ApiError`.

**Kafka:** topic `task-events` (CloudEvents v1.0.1 structured; типы
`net.tyt.process.task.{started,completed,task-created,task-completed,process-completed}`;
`data.eventType` ∈ `STARTED|COMPLETED|TASK_CREATED|TASK_COMPLETED|PROCESS_COMPLETED`
— строка), topic `step-completions` (`{processInstanceId, step:{id,name?}, comment?}`).
Сериализуемый JSON байт-в-байт совпадает с текущим (см. ADR-004, п. 2).

## 6. Модель данных, миграции, транзакции

- **Схема БД не меняется (NFR-02):** таблицы `task`, `task_state`, `process_step`
  и все колонки/индексы — без изменений (у сущностей явные `@Table(name=...)`,
  `@Column(name=...)`; переименование Java-классов на DDL не влияет).
  `Urgency` — `@Enumerated(STRING)`, хранимые значения `LOW|MEDIUM|HIGH|CRITICAL`
  без изменений (ADR-004). Миграций нет (Hibernate `ddl-auto=update`).
- **Транзакционные границы — без изменений:** `@Transactional` на тех же методах
  `TaskService`/`TaskEventService`/`ProcessStepService`; HTTP-вызов движку остаётся
  вне БД-транзакции (`CompleteStepService`); self-healing — отдельные
  write-транзакции. Конверсия entity↔domain не создаёт/не закрывает транзакций:
  записи выполняются на тех же managed-сущностях, что и сейчас
  (мутации `TaskEntity.setProcessInstanceId/setProcessKey` сохраняются — ADR-003, п. 5).
  `fromDomain(...)` создаёт отсоединённую сущность (как текущий `fromDto`);
  сервисы сохраняют managed-экземпляр, полученный из репозитория (паттерн без изменений).
- **Lazy-дисциплина:** `TaskStateEntity.toDomain()` берёт `task.getId()` без
  инициализации ленивой ссылки `task` (текущая конвенция `toDto` сохраняется).

## 7. Сигнатуры конверсий entity↔domain (FR-02)

```java
// net.tyt.process.model.jpa.TaskEntity
public Task toDomain();                          // acknoledged = null (сведённое поле, §7.1)
public static TaskEntity fromDomain(Task domain); // null → null; все поля доменной модели зеркально
                                                  // (process-поля — persistence-only, не переносятся; ADR-003)

// net.tyt.process.model.jpa.TaskStateEntity
public TaskState toDomain();                     // taskId = task.getId() (без lazy-инициализации);
                                                 // state = new ProcessStep(stateId, state);
                                                 // sourceEventId не переносится (persistence-only)
public static TaskStateEntity fromDomain(TaskState domain); // null → null;
                                                 // task — отсоединённая сущность с заданным id

// net.tyt.process.model.jpa.ProcessStepEntity
public ProcessStepTracker toDomain();            // все 7 полей зеркально
public static ProcessStepEntity fromDomain(ProcessStepTracker domain); // null → null

// net.tyt.process.model.domain — дополнения (новые методы, структура полей не меняется):
public record ProcessStepTracker(UUID id, String processInstanceId, String stepId,
        String stepName, int activeCount, Instant startedAt, Instant updatedAt) {}

public Task withAcknoledged(boolean acknoledged); // в domain.Task — новый метод-копия record
```

### 7.1 Специальные случаи (ADR-003)

1. **`acknoledged` — вычисляемое поле** (зависит от истории состояний, на сущность
   не хранится): `TaskEntity.toDomain()` возвращает `acknoledged = null`; сервис,
   владеющий логикой (`TaskService.isAcknoledged`), формирует итоговый record
   через `withAcknoledged(...)`. Текущие 4 места (`createTask`, `getTask`,
   `associateProcess`, `listTasks`) + `CompleteStepService.completeStep`
   (заменяет `task.toDto(false)` на `task.toDomain().withAcknoledged(false)`).
2. **`sourceEventId` — persistence-only** (Kafka-дедупликация, в DTO не
   выводится): до `domain.TaskState` не переносится; round-trip сохраняет все
   поля **доменной** модели; в продакшн-пути сущность из репозитория переиспользуется
   как есть, поле не теряется.
3. **Round-trip (AC-02):** `fromDomain(x.toDomain())` сохраняет все поля доменной
   модели — покрывается unit-тестами (`TaskEntityTest`, `TaskStateEntityTest`,
   `ProcessStepEntityTest`): Task — 7 полей; TaskState — id/taskId/stateId/state/
   startedAt/seq (sourceEventId — отдельный тест: не переносится, задокументировано);
   ProcessStepTracker — 7 полей.
4. **`ProcessStepTracker` — новый domain-тип**, т.к. старому dto-`ProcessStep{id,name}`
   (состояние задачи) и сущности-трекеру `process_step` в одном пакете `domain`
   simple-имя `ProcessStep` дать нельзя, а трекер — самостоятельное понятие
   (счётчик multi-instance). Публичная сигнатура `ProcessStepService.firstActiveStep`
   меняется: `Optional<ProcessStep>` (сущность) → `Optional<ProcessStepTracker>`
   (FR-06). Потребители (`TaskEventService.transitionFor`, `CompleteStepService`)
   читают `stepId()/stepName()`.
5. **Мутации сущностей сохраняются:** `TaskEntity.setProcessInstanceId/setProcessKey`
   остаются public (используются `TaskService.associateProcess`,
   `TaskEventService` — резервная запись).

### 7.2 Публичные сигнатуры сервисов process-model (FR-06)

| Метод | Было | Станет |
|---|---|---|
| `TaskService.createTask/getTask/associateProcess` | `dto.Task` | `domain.Task` (то же имя) |
| `TaskService.getHistory/getCurrentState/changeState` | `dto.TaskState` | `domain.TaskState` |
| `TaskService.listTasks` | `dto.TaskPage`/`dto.TaskEntry` | `domain.TaskPage`/`domain.TaskEntry` |
| `TaskEventService.applyProcessEvent` | `dto.TaskState` | `domain.TaskState` |
| `ProcessStepService.firstActiveStep` | `Optional<jpa.сущность ProcessStep>` | `Optional<domain.ProcessStepTracker>` |
| `CompleteStepService.completeStep` | `dto.Task` | `domain.Task` |

Внутренние private-помощники (`currentStateOf` и т.п.) работают с `TaskStateEntity`
на границе (репозиторий → `toDomain()`).

## 8. Безопасность и разграничение доступа

Без изменений: аутентификации/авторизации в проекте нет (внутренние сервисы за
gateway); `ApiError` по-прежнему не отдаёт стек-трейсы (500 — фиксированное
сообщение, детали в лог); `process-common` — библиотека без сетевых зависимостей,
поверхность атаки не расширяется. PII в логах — как сейчас (только идентификаторы).

## 9. Конфигурация и секреты

Без изменений: `process-model.*` (вкл. `engine.base-url`, таймауты),
`process-engine.*` (кafka, source, typePrefix), `spring.*`, `PROCESS_MODEL_ENGINE_BASE_URL`.
`process-common` не вводит конфигурации. Секретов нет и не добавляется.

## 10. Наблюдаемость

Без изменений: те же DEBUG/INFO/WARN-логи в `TaskEventConsumer`, `TaskEventService`,
`ProcessStepService`, `KafkaTaskEventPublisher` (тексты логов не трогаем — только
импорты/типы); actuator-эндпоинты (health/info/metrics) не затрагиваются; метрики
Spring/Kafka — те же.

## 11. Нефункциональные требования — как достигается

- **NFR-01 (API без изменений):** все контракты §5 зафиксированы; JSON-байты
  `task-events` совпадают (ADR-004 п. 2: enum-`eventType` сериализовался по имени →
  строка с тем же значением); подтверждение — прохождение существующих IT без
  изменения JSON-ассертов (AC-05).
- **NFR-02 (схема БД):** §6; явные `@Table/@Column`; `ddl-auto=update` не порождает
  DDL при переименовании классов.
- **NFR-03 (зелёная сборка):** план миграции (§12) строится так, что reactor
  компилируется после каждой задачи (кроме единственного исключения — Q-ARCH-01,
  3 model-IT импортируют удаляемый пакет).
- **NFR-04 (зависимости):** `process-common` использует только `jackson-annotations`
  (уже на classpath обоих модулей, версия из BOM) + `spring-boot-starter-test` (test).
  Новых внешних артефактов нет. Версионный разнобой Jackson (model — 4.2.0, engine —
  4.0.4) не усиливается: версия `jackson-annotations` разрешается BOM-ом
  потребителя (dependencyManagement), аннотационный API стабилен в 3.x.
- **NFR-05 (UI):** `process-ui/**` не затрагивается; gateway-маршрутизация и
  REST-контракты, которые видит UI, — без изменений.

## 12. План миграции (порядок задач → `tasks.md`)

Принцип: **reactor `mvn -B verify` зелёный после каждой задачи** (единственное
исключение — T-05, до решения Q-ARCH-01; при варианте A исключение снимается).

1. **T-01** — создать `process-common` (root `pom.xml` + модуль + 4 класса + unit-тесты
   common). Дубли в model/engine пока существуют — сборка зелёная.
2. **T-02** — process-model: сущности `domain.{Task,TaskState,ProcessStep}` →
   `jpa.{TaskEntity,TaskStateEntity,ProcessStepEntity}` (JPA-маппинг без изменений);
   `Urgency` остаётся в `domain`; репозитории (типы + FQN в JPQL
   `TaskStateRepository.findLatestByTaskIdIn`, `ProcessStepRepository`
   `incrementActiveCount/decrementActiveCount`); сервисы/клиент/unit-тесты —
   импорты. `toDto/fromDto` пока на месте (ссылаются на `dto`).
3. **T-03** — process-model: `dto` → `domain` (6 records, структура полей без
   изменений); новый `domain.ProcessStepTracker`; новый метод
   `domain.Task.withAcknoledged(boolean)`; в `dto` временно остаётся только
   `ApiError` (удаляется в T-05); импорты main+unit.
4. **T-04** — process-model: заменить `toDto/fromDto` на `toDomain/fromDomain`
   (§7); граница в сервисах; `firstActiveStep` → `ProcessStepTracker`; удалить
   `TaskDtoTest`/`TaskStateDtoTest` (замещаются round-trip тестами); новые
   `jpa/TaskEntityTest`, `jpa/TaskStateEntityTest`, `jpa/ProcessStepEntityTest`.
5. **T-05** — process-model ↔ process-common: зависимость; `ApiError`, `CloudEvent`,
   `TaskEventPayload`, `EngineOutcome` → common; удалить `event/` и
   `client/EngineOutcome.java`; удалить `event/TaskEventPayloadTest` (покрыт тестами
   common); обновить main+unit. **Если Q-ARCH-01 решён вариантом A** — здесь же
   механическое обновление импортов в 3 model-IT (без изменения ассертов).
6. **T-06** — process-engine ↔ process-common: зависимость; удалить
   `dto/ApiError`, `event/CloudEvent`, `event/TaskEventPayload`;
   `TaskEventPayload(..., event.name(), ...)` в 3 слушателях;
   `CloudEvent.of(source, type, payload)` в `KafkaTaskEventPublisher`;
   обновить unit-тесты (`CloudEventTest`, `TaskEventPayloadTest`,
   `KafkaTaskEventPublisherTest`, listener-тесты).

Тестировщик (TESTING round): IT обновляются только импортами/именами, JSON-ассерты
не трогать (AC-05): model — `TaskCompleteStepApiIT`, `TaskEventConsumerIT`,
`ProcessStepStateIT` (пакеты `event.*`); engine — IT на Java-импорта
`engine.event/dto` не имеют (проверено), изменения не требуются.

## 13. Риски и снижение

| # | Риск | Вероятность/влияние | Снижение |
|---|---|---|---|
| R1 | 3 model-IT импортируют удаляемый `model.event.*` → `mvn verify` ломается на test-compile, а разработчику *IT.java* писать запрещено (зоны) | В/Блокирующее | **Q-ARCH-01** (рекомендация: явное указание пользователя на механическое обновление импортов в 3 IT) |
| R2 | Ошибка FQN в JPQL → падение контекста/запроса | С/Блокирующее | T-02: точечный список FQN-мест в tasks.md; IT `ProcessStepStateIT`, `TaskListIT` покрывают JPQL-запросы |
| R3 | Разнобой версий Jackson (model 4.2.0 / engine 4.0.4) на common-классах | Н/С | АDR-002 п. 5: common не фиксирует версию `jackson-annotations`; аннотации `com.fasterxml.jackson.annotation` совместимы в 3.x; проверка — зелёный `verify` + IT обоих модулей |
| R4 | Изменение поведения на неизвестный `eventType`, если выбрать enum в common-пейлоаде | С/С | ADR-004 п. 2: common-`eventType` — `String` (текущее поведение model: unknown → состояние `unknown`, без parse-ошибки и без бесконечного ретрая) |
| R5 | Потеря `sourceEventId`/`acknoledged` при «через domain» записях | Н/С | ADR-003: продакшн-пути используют managed-сущность; round-trip-тесты фиксируют семантику |
| R6 | Hibernate `ddl-auto=update` может воспринять переименование классов как новое entity | Н/Н | Явные `@Table(name=...)` — имя таблицы не зависит от имени класса; `PersistenceIT` подтвердит схему |
| R7 | Процессное изменение JSON `task-events` (порядок/имена полей record) | Н/Б | Record-компоненты переносятся без изменения порядка и имён; IT `ProcessLifecycleEventsIT`/`TaskNameInCloudEventIT` проверяют envelope по JSON |
| R8 | `TaskEventPayload` в engine строится в 3 слушателях — упущенный вызов `event.name()` | Н/С | grep-чек по задачам T-06 (`new TaskEventPayload(` — ровно 3 места main); компилятор сам укажет на несовпадение аргументов |

## 14. Соответствие требованиям и критериям приёмки

| Требование | Покрытие |
|---|---|
| FR-01 | §3.3 (jpa/*Entity, маппинг без изменений); T-02; AC-01 |
| FR-02 | §7 (сигнатуры); ADR-003; T-04; AC-02 |
| FR-03 | §3.3 (dto→domain, поля без изменений); T-03; AC-03 |
| FR-04 | §3.1/§4 (модуль, root pom); ADR-001/002; T-01; AC-04 |
| FR-05 | §4 (перенос + удаление дублей); T-01/T-05/T-06; AC-04 |
| FR-06 | §7.2 (публичные сигнатуры — domain); T-04 |
| FR-07 | §3.3 + ADR-004 (Urgency в domain; enum-ы) |
| NFR-01 | §5, §11; AC-05 |
| NFR-02 | §6; AC-05 |
| NFR-03 | §12 (зелёный reactor после задач); AC-05 |
| NFR-04 | §3.2 (pom common), §11 |
| NFR-05 | §2 (UI вне scope); AC-05 |
| AC-01 | T-02 (+ проверка отсутствия `@Entity` в domain — T-04, ревью) |
| AC-02 | §7.1 п. 3, T-04 (round-trip unit-тесты) |
| AC-03 | T-03 (dto→domain) + T-05 (ApiError, пакет dto исчезает) |
| AC-04 | T-01/T-05/T-06 (модуль + 4 контракта + отсутствие дублей — grep-критерий в self-check) |
| AC-05 | все T + TESTING (IT без изменения JSON-ассертов) |

## 15. История ревизий

| Рев. | Дата | Основание | Изменения |
|---|---|---|---|
| 1 | 2026-12-22 | ARCHITECTURE round 1 (DEC-001..003) | Первичная версия |
| 2 | 2026-12-22 | DEC-006 (Q-ARCH-02, ARCHITECTURE_REVIEW round 01, D-01) | §7: формулировка `TaskEntity.fromDomain` — «все поля доменной модели зеркально (process-поля — persistence-only, не переносятся; ADR-003)»; текстовая правка, код и поведение не меняются |
