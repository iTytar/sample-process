# TASK-014, 01-architecture — ARCHITECTURE_REVIEW (round 1, рев. 1 дизайна)

Роль: архитектор. Дата: 2026-12-22.
Вход: `02-development/round-01/{plan.md,changes.md,self-check.md,step.json}` + фактический код
(commit `1fd7ab0`, база `d8c5096`). Реализация сверялась по `git diff --name-status`
раунда и построчному прочтению изменённых/новых классов.

## 1. Структура модулей и пакетов (design.md §3, ADR-001/002)

| Пункт | Дизайн | Реализация | Статус |
|---|---|---|---|
| Root `pom.xml`: `process-common` — первый в `<modules>` | §3.1, T-01 | `<module>process-common</module>` первым (diff подтверждён) | ✅ |
| `process-common/pom.xml`: parent `process-parent`, `packaging=jar`, только `jackson-annotations` (без версии — BOM) + `spring-boot-starter-test` (test); без spring-boot-maven-plugin, без Jib | §3.2, ADR-001 | точно так (файл прочитан) | ✅ |
| common = **ровно 4 контракта**: `api.ApiError`(+`FieldError`), `event.CloudEvent`(+`of(source,type,payload)`), `event.TaskEventPayload`(+6-арг. конструктор), `engine.EngineOutcome`(+`Kind`, 5 фабрик) | §3.2/§4, ADR-002 | glob: 4 main-класса; контент сверен построчно (поля, фабрики, `@JsonInclude(NON_NULL)`) | ✅ |
| `process-model → process-common`, `process-engine → process-common` (depend `${project.version}`) | §3.1, ADR-001 | diff обоих poms: зависимость добавлена | ✅ |
| `process-model.domain` = **8 классов**: Task, TaskState, ProcessStep, TaskPage, TaskEntry, TaskProcessLink, **Urgency**, **ProcessStepTracker** | §3.3, FR-03/FR-07 | glob: ровно 8 файлов; `ProcessStepTracker` — record (UUID id, String processInstanceId, String stepId, String stepName, int activeCount, Instant startedAt, Instant updatedAt) + javadoc на `jpa.ProcessStepEntity` | ✅ |
| `process-model.jpa` = **ровно 3 сущности**: TaskEntity, TaskStateEntity, ProcessStepEntity | §3.3, FR-01 | glob: ровно 3; `@Entity` в main — только в них (grep) | ✅ (AC-01) |
| Удалены: `model/dto/` (пакет), `model/event/` (пакет), `model/client/EngineOutcome.java` | §3.3 | diff: D `dto/*` (7), D `event/*` (2), R096 `client/EngineOutcome` → `common/engine/EngineOutcome`; glob: пакеты отсутствуют, в `client` только `ProcessEngineClient` | ✅ (AC-03) |
| `process-engine.event` = **только `TaskEvent`**; удалены `dto/ApiError`, `event/CloudEvent`, `event/TaskEventPayload` | §3.4, ADR-004 | diff: 3 файла D; glob: `engine/event/` = только `TaskEvent.java` | ✅ (AC-04) |
| `ProcessStep` НЕ объединён (model `domain.ProcessStep` 1..100 / engine `dto.ProcessStep` ≤512) | §4, ADR-002 | оба типа на месте, в common их нет | ✅ |

## 2. Конверсии toDomain()/fromDomain() (design.md §7, ADR-003)

| Пункт | Дизайн/ADR | Реализация | Статус |
|---|---|---|---|
| `TaskEntity.toDomain()` — `acknoledged = null` (derived) | §7, ADR-003 п.1 | `new Task(id, name, urgency, assignee, createdAt, null, processKey, processInstanceId)` | ✅ |
| Сервис выставляет флаг через `Task.withAcknoledged(boolean)` — 5 мест (createTask, getTask, associateProcess, listTasks, completeStep) | ADR-003 п.1 | 4 места в `TaskService` + `CompleteStepService.completeStep` (`toDomain().withAcknoledged(false)`) — ровно 5; `withAcknoledged` — копия record, исходный не мутируется (тест) | ✅ |
| `TaskStateEntity.toDomain()` — `taskId = task.getId()` без lazy-инициализации; `state = new ProcessStep(stateId, state)`; `sourceEventId` не переносится (persistence-only) | §7, ADR-003 п.2/6 | код соответствует; lazy-дисциплина и «sourceEventId не переносится» — явные unit-ассерты | ✅ |
| `ProcessStepEntity.toDomain()/fromDomain` — 7 полей 1:1 | §7, ADR-003 п.3 | код + round-trip тесты (7 полей, null-`stepName`) | ✅ |
| Все `fromDomain(null) → null` | ADR-003 п.4 | 3 сущности; тесты `fromDomainReturnsNullForNullDomain` | ✅ |
| `ProcessStepService.firstActiveStep` → `Optional<ProcessStepTracker>`; потребители читают `stepId()/stepName()` | §7.1 п.4 | `ProcessStepService.firstActiveStep` — `Optional<ProcessStepTracker>` (`.map(ProcessStepEntity::toDomain)`); `TaskEventService.transitionFor` и `CompleteStepService` — `step.stepId()/stepName()` | ✅ |
| Мутации `TaskEntity.setProcessInstanceId/setProcessKey` — public, сохраняются | ADR-003 п.5 | на месте, используются в `associateProcess` и резервной записи `TaskEventService` | ✅ |
| Round-trip unit-тесты (AC-02): 3 новых тест-класса, 21 тест | §7.1 п.3, T-04 | `jpa/TaskEntityTest` (7), `jpa/TaskStateEntityTest` (9, вкл. sourceEventId/отсоединённую ссылку/lazy), `jpa/ProcessStepEntityTest` (5); `TaskDtoTest`/`TaskStateDtoTest` удалены (diff D) | ✅ |

## 3. Границы сервисов на domain-типах (FR-06, §7.2)

| Метод | Стало (дизайн) | Реализация | Статус |
|---|---|---|---|
| `TaskService.createTask/getTask/associateProcess` | `domain.Task` | `Task` (simple-name, импорт `domain.Task`) | ✅ |
| `TaskService.getHistory/getCurrentState/changeState` | `domain.TaskState` | `TaskState` (domain) | ✅ |
| `TaskService.listTasks` | `domain.TaskPage/TaskEntry` | `TaskPage`, `TaskEntry` (domain) | ✅ |
| `TaskEventService.applyProcessEvent` | `domain.TaskState` | возвращает `net.tyt.process.model.domain.TaskState` | ✅ |
| `ProcessStepService.firstActiveStep` | `Optional<domain.ProcessStepTracker>` | `Optional<ProcessStepTracker>` | ✅ |
| `CompleteStepService.completeStep` | `domain.Task` | `Task` (domain) | ✅ |

Entity-типы в сервисах — только полностью-квалифицированные имена и private-помощники
(`currentStateOf` → `TaskStateEntity`) — конвенция §7.2 соблюдена. `@Transactional` — на
тех же методах, границы без изменений. ✅

## 4. NFR-01 — JSON/API без изменений

- **3 model-IT (DEC-005):** diff — ровно **по 2 строки импортов** на файл
  (`model.event.{CloudEvent,TaskEventPayload}` → `common.event.*`) в `TaskCompleteStepApiIT`,
  `TaskEventConsumerIT`, `ProcessStepStateIT`; ассерты/JSON/логика — без изменений. Прочие
  4 model-IT и все engine-IT — 0 изменений (diff). ✅
- **Kafka `task-events`:** common-`TaskEventPayload` — `String eventType` + 6-арг.
  конструктор; order/имена полей record сохранены (подряд: processInstanceId, taskId,
  taskDefinitionKey, eventType, timestamp, businessKey, taskName). Engine-слушатели
  передают `event.name()` — сериализуемые значения те же, что у enum-имён
  (`"STARTED"`…`"PROCESS_COMPLETED"`) (ADR-004). ✅
- **`CloudEvent.of`:** общие правила (`specversion="1.0"`, `id=UUID`, `subject=pi:key`
  (вкл. `":null"` при null-key), `time=payload.timestamp()`, `datacontenttype=
  "application/json"`) — в одной фабрике; вызов в `KafkaTaskEventPublisher`:
  `CloudEvent.of(props.getKafka().getSource(), props.getKafka().getTypePrefix() + "." +
  event.typeSuffix(), payload)` — type строится как раньше. ✅
- **REST:** контроллеры — только смена импортов (`dto` → `domain`, simple-имена те же);
  `ApiError` — построчно идентичен (см. п. 8); `ProcessEngineClient.CompleteStepRequest`
  остался в model с `domain.ProcessStep`, поля `comment` нет (ADR-002 п.3) — JSON тела
  клиента без изменений. ✅
- **ApiError (R087, diff `dto/ApiError` → `common/api/ApiError`):** содержательно
  построчно идентичен (record 5 полей, `@JsonInclude(NON_NULL)` на `fields`, вложенный
  `FieldError`); различия — package + 1 строка javadoc (основание TASK-014/ADR-002).
  JSON-контракт ошибок не изменился. ✅
- **engine `CloudEventTest` (переписан под common-фабрику, 7 тестов):** ассерты
  `specversion="1.0"`, `source="process-engine"`, `type = typePrefix + "." + typeSuffix()`
  для всех 4 типов (`started`/`completed`/`task-created`/`task-completed`),
  `subject = pi:key`, `time`, `datacontenttype`, зеркальность `data`, уникальность
  UUID `id` между вызовами — сохранены (NFR-01); вызовы фабрики — новые аргументы
  (как в T-06). ✅

## 5. NFR-02 — схема БД без изменений

- JPA-маппинг 3 сущностей перенесён без изменений: `@Table(name=…)` (`task`,
  `task_state`, `process_step`), все `@Column(name=…)` (вкл. `task.urgency`
  `@Enumerated(STRING)`, unique-констрейнты, индексы `process_step`) сверены с кодом
  до раунда через diff — только переименование класса и пакет. ✅
- `Urgency` — без изменений, в `model.domain` (FR-07, ADR-004 U1); сущность импортирует
  его из domain (направление jpa→domain допустимо, домен не зависит от jpa). ✅
- JPQL FQN обновлены в нужных местах и только там: `TaskStateRepository.findLatestByTaskIdIn`
  (`net.tyt.process.model.jpa.TaskStateEntity` ts/ts2), `ProcessStepRepository.
  incrementActiveCount/decrementActiveCount` (`net.tyt.process.model.jpa.ProcessStepEntity`)
  — по списку T-02. ✅
- Миграции отсутствуют (Hibernate `ddl-auto=update`), DDL при переименовании не
  генерируется (явные `@Table`). ✅

## 6. self-check.md: подтверждение заявленных grep-критериев

Grep-критерии воспроизведены архитектором независимо:

| Критерий (self-check §4) | Итог архитектора |
|---|---|
| `model.dto` в `process-model/src` — 0 ссылок | ✅ подтверждено |
| `@Entity` в `process-model/src/main` — ровно 3 `jpa/*Entity` | ✅ подтверждено |
| Дублей `ApiError/CloudEvent/TaskEventPayload/EngineOutcome` в model/engine — 0 | ✅ подтверждено (glob) |
| Ссылок на `net.tyt.process.model.event` в коде — 0 | ✅ подтверждено (встречаются только в artifacts/документации) |
| `engine.event` — только `TaskEvent.java` | ✅ подтверждено |
| `new TaskEventPayload(` в engine main — ровно 3 (по 1 в слушателе) | ✅ подтверждено |
| 3 model-IT — только импорты (по 2 строки, `git diff`) | ✅ подтверждено |
| `process-ui/**`, `process-gateway/**` — 0 изменений | ✅ подтверждено (в diff раунда нет файлов этих модулей) |

**Результат verify:** `./mvnw -B verify` (весь reactor, unit + IT) — BUILD SUCCESS
(308 unit + 159 IT, 0 failures/errors/skipped) — по self-check.md и step.json
разработчика. Архитектором повторно не прогонялся (зона TESTING); итоговое подтверждение
AC-05 — на Testing round. Расхождений с заявленным не обнаружено.

## 7. Зоны записи

- Разработчик: `src/main/**`, `src/test/**` (unit), `pom.xml` + **единственное
  исключение DEC-005** — 3 model-IT (только импорты). Diff раунда в границах;
  `*IT.java` изменены ровно 3 файла, по 2 строки. ✅
- `process-ui/**`, `process-gateway/**` — 0 изменений. ✅
- Артефакты 02-development round-01 — только в своей зоне. ✅

## 8. Итоговая сверка по FR/NFR/AC

| Критерий | Итог |
|---|---|
| FR-01..FR-07 | ✅ (пп. 1–3) |
| NFR-01..NFR-05 | ✅ (пп. 4–5, 6; `process-ui/gateway` — п. 7) |
| AC-01..AC-05 | ✅ на уровне кода/артефактов; AC-05 (verify) — подтверждение на Testing round |

## 9. Расхождения

| # | Класс | Описание |
|---|---|---|
| D-01 | **minor** | Неоднозначность формулировки design §7 (`fromDomain(Task)` — «все хранимые поля
зеркально») и §7.1 п.3 (round-trip «Task — 7 полей») при точной семантике ADR-003
(«как текущий fromDto»): `TaskEntity.fromDomain` переносит 5 полей
(id, name, urgency, assignee, createdAt) и **не переносит** `processKey`/
`processInstanceId` из домена — ровно как старый `fromDto`; round-trip-тест для
process-полей не выполняется (в тесте они null, равенство `toDomain()` тривиально).
Реализация следует ADR-003 и **не изменяет поведение** (NFR-01), семантика зафиксирована
javadoc'ом и тестом `fromDomainIgnoresAcknoledgedAndProcessFields`. Это проблема
**формулровки дизайна, а не дефект кода**: код менять не нужно; уточнить формулировку
в design.md рев. 2 — вопрос **Q-ARCH-02** (см. `questions-to-manager.md`). На вердикт
не влияет. |

Расхождений класса major/blocker — **нет**.

## 10. Вердикт

**APPROVED** — реализация round 1 соответствует design.md (рев. 1), ADR-001..004,
tasks.md T-01..T-06 и решениям DEC-001..005. Единственное расхождение (D-01, minor)
— уточнение формулировки дизайна, оформлено как Q-ARCH-02 и не требует правок кода
(не блокирует переход в TESTING).

Переход: `03-testing/round-01` (тестировщик: `mvn -B verify`, AC-01..05, JSON-ассерты
IT не менять — AC-05/NFR-01).
