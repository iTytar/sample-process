# Tasks: TASK-012 (round-01, **рев. 2** по DEC-008)

Декомпозиция для реализации. Основание — `design.md` (ревисия 2) и
ADR-001..005 (ADR-002..005 — рев. 2). Изменения рев. 2 (DEC-008):
**T-02** — нормализация обоих путей деплоя + удаление
`SampleAutoCompleteDelegate` + чистка демо-ресурса + `NoOpTestDelegate`;
**T-03..T-05** — корреляция по `id` + DTO `ProcessStep`; **T-07** — полный
список затронутых демо-IT.

Роли: **dev** — разработчик (process-engine), **fe** — frontend-разработчик
(process-ui/frontend), **test** — тестировщик (`*IT.java`,
`src/test/resources/it/**`). Зоны записи — по AGENTS.md.

## Зависимости

```text
T-01 ──► T-02          (нормализатор → хуки в оба пути деплоя)
T-03 ──► T-04          (сервис завершения → REST)
T-03 ──► T-05          (сервис завершения → Kafka-консьюмер)
T-02, T-04, T-05 ──► T-07   (IT по AC)
T-06 — независимо (frontend)
T-07 ──► T-08          (регрессия/вердикт после IT)
```

---

## Backend (developer)

### T-01. `StepNormalizationService` — нормализация BPMN-модели (ADR-001/002)

Без изменений относительно рев. 1.

- Новый `service/StepNormalizationService` (конструктор-DI, без `@Value`):
  `byte[] normalize(byte[] bpmnXml)`: `Bpmn.readModelFromStream` → для
  каждого `ServiceTask` (по всему документу, в т.ч. в subprocess): новый
  `UserTask` с тем же `id`; копирование `name`/`documentation`;
  переключение входящих/исходящих `SequenceFlow`; boundary-события —
  `attachedToRef`; camunda-атрибуты реализации и extension-элементы узла
  **не переносятся**; удаление старого `ServiceTask`.
- Модель без `ServiceTask` → исходные байты **без** пересериализации.
- Parse-ошибка → `InvalidBpmnException` (→ 400 при деплое).
- **Unit-тесты**: замена id/name/flows (in+out); boundary; camunda-
  атрибуты удалены; idempotency (userTask-only → идентичные байты);
  serviceTask в subprocess; несколько процессов; узел без `name`;
  невалидный XML → `InvalidBpmnException`; детерминизм сериализации.
- **DoD**: unit-тесты зелёные.

### T-02. Нормализация ОБОИХ путей деплоя + демо (ADR-002 рев. 2, DEC-008 п.1)

- `service/ProcessService.deployProcess`: после `validateFile`, до
  `createDeployment()` — `normalize(bytes)`; `enableDuplicateFiltering`
  сохранён. Остальные методы — без изменений.
- **`config/EngineDeployer`**: classpath-ресурс `bpmn/sample-process.bpmn`
  читается байтами → `StepNormalizationService.normalize` →
  `addInputStream("sample-process.bpmn", stream)` (имя ресурса/деплоя
  без изменений; `enableDuplicateFiltering` — детерминизм → без дублей
  версий при рестартах). Инжект `StepNormalizationService` в конструктор.
- **Удалить `delegate/SampleAutoCompleteDelegate`** (main; §7.3 design:
  цель — авто-завершение демо — отменена DEC-008; мёртвый код).
- **`resources/bpmn/sample-process.bpmn`**: удалить
  `camunda:delegateExpression="${sampleAutoCompleteDelegate}"` у
  `sampleTask` (+обновить комментарии); узел остаётся `serviceTask`
  (нормализуется автодеплоем); process-level
  `${processCompletionListener}` — без изменений.
- **Новый `src/test/java/.../delegate/NoOpTestDelegate`** (test scope,
  `@Component("noOpTestDelegate")`, no-op `JavaDelegate`) — для IT-
  ресурсов с serviceTask, деплояемых напрямую через `RepositoryService`
  (обход нормализации) после удаления main-делегата (R11).
- **Unit-тесты**: `ProcessServiceTest` — обновить конструктор + assert,
  что в `DeploymentBuilder` уходят нормализованные байты (serviceTask) /
  исходные (без serviceTask) / `InvalidBpmnException` пробрасывается;
  **новый `EngineDeployerTest`** — normalize вызывается на classpath-
  ресурсе, `addInputStream` с именем `sample-process.bpmn`,
  `enableDuplicateFiltering` (mock RepositoryService).
- **DoD**: unit-тесты зелёные; в main нет ссылок на удалённый делегат
  (сборка + grep).

### T-03. `StepCompletionService` + DTO + exceptions + `GlobalExceptionHandler` (ADR-003..005, рев. 2)

- Новый `service/StepCompletionService` (конструктор-DI: `RuntimeService`,
  `TaskService`): `completeStep(String processInstanceId, ProcessStep step,
  String comment)` по алгоритму ADR-005 рев. 2:
  1. валидация (blank `pi`/`step==null`/blank `step.id` →
     `IllegalArgumentException`);
  2. активный инстанс (`RuntimeService`) → нет → `ProcessInstanceNotFoundException`;
  3. **`TaskService.createTaskQuery().processInstanceId(pi)
     .taskDefinitionKey(step.id)`** → пусто → `ActiveStepNotFoundException`
     («Активный шаг с id «{id}» не найден в инстансе {pi}»); иначе первый
     (детерминированная сортировка по id задачи);
  4. **мягкая сверка `step.name`**: передан + `task.getName() != null` +
     mismatch → **WARN** (не блокирует);
  5. `taskService.complete(taskId)`; INFO «Шаг завершён:
     processInstanceId=..., stepId=..., stepName=...»; `comment` — DEBUG.
- Новый `dto/ProcessStep` (record, DEC-008 п.3): `id` — `@NotBlank
  @Size(max=255)`; `name` — опц., `@Size(max=512)`;
  `@JsonIgnoreProperties(ignoreUnknown = true)`.
- Новый `dto/CompleteStepRequest` (record): `step` — `@NotNull @Valid`
  `ProcessStep`; `comment` — опц., `@Size(max=1000)`; неизвестные поля
  игнорируются.
- Новые `exception/ProcessInstanceNotFoundException`,
  `exception/ActiveStepNotFoundException` (стиль — как
  `ProcessNotFoundException`).
- `GlobalExceptionHandler`: +2 обработчика 404 (рус. сообщения) +
  `@ExceptionHandler(MethodArgumentNotValidException)` → 400
  (`ApiError.fields`). Существующие обработчики — без изменений.
- **Unit-тесты** (`StepCompletionServiceTest`): найдено по
  `taskDefinitionKey` → `complete` (1 раз, правильный id); инстанса нет →
  `ProcessInstanceNotFoundException`; шага с id нет →
  `ActiveStepNotFoundException`; несколько активных с одним id → первый
  по id; blank `pi`/`step`/`step.id` → `IllegalArgumentException`;
  **mismatch `name` → WARN, завершение выполняется**; `name` не передан →
  завершается; task с assignee/candidates завершается.
- **DoD**: unit-тесты зелёные; контракт ошибок §5 design выполнен.

### T-04. REST-эндпоинт «закончить шаг» (ADR-004, рев. 2)

- `ProcessController`: `@PostMapping("/{processInstanceId}/steps/complete")`
  → `@Valid @RequestBody CompleteStepRequest` → `StepCompletionService`
  → `204 No Content`. Тело — `{"step":{"id","name"},"comment"?}`
  (DEC-008 п.3).
- **Unit/контроллер-тесты** (расширение `ProcessControllerTest`): 204
  (mock-сервис, тело с `step.id`); 400 — `step` отсутствует; 400 —
  `step.id` blank; 400 — невалидное тело; 404 — оба новых exception'а
  (`ApiError`, рус. сообщения, в т.ч. «…id …»); тело 204 пусто.
- **DoD**: контракт §5.1 design (рев. 2) по таблице.

### T-05. Kafka-консьюмер входного топика + конфигурация (ADR-003, рев. 2)

- Новый `dto/CompleteStepCommand` (record): `processInstanceId` —
  `@NotBlank`; `step` — `@NotNull @Valid` `ProcessStep`; `comment` — опц.;
  неизвестные поля игнорируются.
- Новый `kafka/StepCompletionConsumer` (`@KafkaListener(topics =
  "${process-engine.kafka.input-topic}", groupId =
  "${spring.kafka.consumer.group-id}")`, `Acknowledgment`): DEBUG-приём
  (topic/partition/offset/pi/step.id); парсинг JSON →
  `CompleteStepCommand` → `StepCompletionService.completeStep`;
  ack-семантика ADR-003 рев. 2: успех → ack; not-found (инстанс/шаг с id)
  → WARN + ack; **невалидное сообщение** (parse-ошибка ИЛИ blank
  `processInstanceId`/`step`/`step.id`) → WARN + **не ack**.
- `EngineProperties.Kafka`: +`inputTopic` (default `step-completions`).
- `application.yml`: +`spring.kafka.consumer.*` + `listener.ack-mode:
  manual_immediate` + `process-engine.kafka.input-topic: step-completions`.
  `pom.xml` — **без изменений** (NFR-02).
- **Unit-тесты** (`StepCompletionConsumerTest`): валидное сообщение
  (`step.id`) → сервис (1 раз) + ack; not-found (обоих видов) → ack;
  невалидный JSON → не ack; blank `step.id` → не ack; неизвестные JSON-
  поля → игнор; `name` отсутствует → сервис получает `step.name=null`.
- **DoD**: unit-тесты зелёные; контекст стартует без брокера.

---

## Frontend (frontend-разработчик)

### T-06. Отмена клиентской блокировки `findUnimplementedServiceTasks` (FR-01, DEC-001)

Без изменений относительно рев. 1.

- `ProcessEditorModal.tsx`: `handleDeploy` — удалить вызов
  `findUnimplementedServiceTasks` и импорт; конвейер `saveXML` →
  `ensureExecutable` → `ensureHistoryTtl` → `File` → `uploadProcess`.
- `utils/bpmnDiagram.ts`: удалить `findUnimplementedServiceTasks` (мёртвый
  код); остальное — без изменений.
- **Проверка**: `npm run build`, `npx tsc --noEmit`; ручной сценарий:
  serviceTask без реализации → «Загрузить в систему» → 201.
- **DoD**: деплой любой схемы с serviceTask не блокируется на клиенте.

---

## Testing (тестировщик)

### T-07. IT по AC-01..05, AC-07 (новые `*IT.java`) + **обновление затронутых IT (DEC-008/DEC-007/DEC-001)**

Базовый стек — конвенции существующих IT (`@SpringBootTest(RANDOM_PORT)` +
`@EmbeddedKafka(partitions=1, topics={...})` + `@ActiveProfiles("test")` +
JDK `HttpClient`). Новые IT-классы деплоят схемы **только через REST**
(нормализация применяется). Завершение шагов в IT — через новый механизм
(REST `POST .../steps/complete` / топик `step-completions` / bean
`StepCompletionService` — на усмотрение; REST/топик предпочтительны).

**Новые IT:**

- `StandardStepDeploymentIT` (AC-01): REST-деплой serviceTask без/с
  «чужой» реализацией → 201; `GET .../bpmn` → userTask (id/name, без
  camunda-реализаций); повторный деплой — без инкремента версии; старт →
  202, инстанс на шаге. **+ демо (DEC-008 п.1)**: `GET
  /api/v1/processes/sampleProcess/bpmn` → `sampleTask` — userTask без
  `delegateExpression`; старт → 202; инстанс **ожидает** (task с
  `taskDefinitionKey=sampleTask`), само-завершения нет.
- `StandardStepEventsIT` (AC-02, AC-03): схема start → serviceTask «А»
  (id `stepA`) → userTask «Б» (id `stepB`) → end; старт → `STARTED` для
  обоих (`data.taskDefinitionKey` == id, `data.taskName` == имя);
  publish `{"processInstanceId","step":{"id":"stepB","name":"Б"}}` в
  `step-completions` → `COMPLETED`, процесс продолжается; завершение
  `stepA` → `PROCESS_COMPLETED`; **негатив**: сообщение с чужим `id` →
  шаг не завершён; дубль → без двойного эффекта.
- `WaitingStepVisibilityIT` (AC-04): в ожидании —
  `taskService.createTaskQuery().processInstanceId(pi)`: задача,
  `getTaskDefinitionKey()` == id, `getName()` == имя (нормализованный
  serviceTask и родной userTask).
- `StepCompletionApiIT` (AC-07): тело `{"step":{"id","name"}}` → 204 +
  завершение; 404 — неизвестный pi; 404 — шага с `id` нет; 400 —
  `step` отсутствует; 400 — `step.id` blank; 400 — невалидное JSON.
- `RestartStepCompletionIT` (AC-05): «рестарт» — две последовательные
  жизни контекста на одной БД (`@TestPropertySource
  spring.datasource.url=jdbc:h2:mem:engine-restart-it;DB_CLOSE_DELAY=-1`,
  bootstrap = embedded-брокер): контекст 1 — деплой (REST) + старт +
  ожидание → close; контекст 2 — шаг активен → завершение REST (кейс 1) /
  `step-completions` (кейс 2) → `PROCESS_COMPLETED`.

**Обновление существующих IT — ожидаемое следствие DEC-008/DEC-007/DEC-001
(НЕ регрессия AC-06):**

Демо-цепочки (DEC-008 п.1; дизайн §14 R3) — демо-шаг завершать внутри IT
через новый механизм (контракт: `step.id = "sampleTask"`,
`step.name = "Sample auto task (demo)"`):

| # | IT | Что менять |
|---|---|---|
| ① | `GlobalNodeEventPublishingIT.sampleTaskPublishesNodeEventsExactlyOnce` | после старта демо — завершить `sampleTask` (REST/топик/bean) → затем те же 3 события (STARTED/COMPLETED/PROCESS_COMPLETED); `@EmbeddedKafka` topics — при завершении через топик добавить `step-completions` |
| ② | `ProcessLifecycleEventsIT` (демо-тест: 3 события sampleProcess) | то же: завершение `sampleTask` до `PROCESS_COMPLETED`; остальной смысл теста (порядок/содержание событий) не меняется |
| ③ | `ProcessStartWithTaskIdIT` (старт с `taskId`, STARTED→COMPLETED→PROCESS_COMPLETED) | завершение `sampleTask` через новый механизм; ассерты `businessKey`/`taskId` — без изменений |
| ④ | `TaskNameInCloudEventIT.nodeLevelEventsCarryTaskNameAndProcessCompletedIsNull` (демо-часть) | завершение `sampleTask`; ассерты `taskDefinitionKey`/`taskName` — без изменений (заодно фиксирует симметрию контрактов, §5.4 design) |

**НЕ затрагиваются** (проверено по коду): `ProcessStartApiIT`
(только 202+pi), `ProcessBpmnAndDeleteApiIT.startProcessNotRegressed`
(только 202), `ProcessesApiIT` (test-process.bpmn), task-level тест
`TaskNameInCloudEventIT` (task-user-process.bpmn, userTask завершается
вручную как и раньше).

IT-ресурсы после удаления `SampleAutoCompleteDelegate` (R11;
test-scope `NoOpTestDelegate` — T-02):

| # | Ресурс/IT | Что менять |
|---|---|---|
| ⑤ | `it/global-node-events-process.bpmn` (использует `GlobalNodeEventPublishingIT.publishesNodeEventsForAllModelerAddedTaskNodes`) | `autoStepA`/`autoStepB`: `${sampleAutoCompleteDelegate}` → `${noOpTestDelegate}`; поведение авто-завершения сохраняется (обход нормализации) — тело теста не меняется |
| ⑥ | `it/manual-node-listener-process.bpmn` (использует `ManualNodeListenerNoDuplicateIT`) | `manualStepA`/`globalStepB`: та же замена бина; тело теста не меняется |
| ⑦ | `ProcessTaskAttributesIT` (DEC-007 + DEC-008) | (а) AC-01-тест: утверждение `camunda:class` в `GET .../bpmn` для serviceTask → проверка нормализации (userTask, id/name); (б) AC-02-тест (`deployServiceTaskWithDelegateExpressionSucceedsAndEngineExecutesIt`): новая семантика — инстанс **ожидает** на userTask, завершается стандартным механизмом → `PROCESS_COMPLETED`; (в) константы `DELEGATE_BEAN`/`DELEGATE_CLASS` → `noOpTestDelegate`/FQCN `NoOpTestDelegate` (для «чужих» реализаций в XML — нормализация их сбрасывает, бин в рантайме не нужен). Остальные тесты (userTask-атрибуты, 201-деплой, версии, TTL) — без изменений |

Новые IT-ресурсы BPMN — в `src/test/resources/it/**` (с
`camunda:historyTimeToLive="30"` — конвенция).

- **DoD**: `mvn -pl process-engine -B verify` (failsafe) зелёные по всем
  перечисленным; отчёт с покрытием AC-01..07.

### T-08. Регрессия и вердикт (AC-06)

Без изменений относительно рев. 1, с учётом REV-2 списков:

- `./mvnw -B verify` (все модули, unit + IT, включая `process-ui` —
  `npm ci`/`npm run build`); `npx tsc --noEmit`.
- Нерегрессии: `task-events`-контракт без изменений; деплой/запуск/
  удаление (`ProcessesApiIT`, `ProcessBpmnAndDeleteApiIT`,
  `ProcessStartApiIT`); process-model — 0 изменений (git diff), его IT
  зелёные; `sampleProcess`-тесты зелёные **в обновлённом** виде (①..④) —
  само-завершение больше НЕ ожидается (DEC-008).
- **DoD/вердикт**: BUILD SUCCESS; тест-репорт с покрытием AC-01..07;
  дефекты — `DEF-...` в `03-testing`.

---

## Критерии готовности задачи (сводно)

- `./mvnw -B verify` — BUILD SUCCESS (NFR-01/AC-06);
- `npm run build` / `npx tsc --noEmit` — без ошибок (AC-06);
- git diff: `process-model/**` — 0; `process-gateway/**` — 0;
  `process-engine/pom.xml` — 0 новых зависимостей (NFR-02/03);
- в main нет `SampleAutoCompleteDelegate` и ссылок на него;
- артефакты раундов development/frontend/testing заполнены.
