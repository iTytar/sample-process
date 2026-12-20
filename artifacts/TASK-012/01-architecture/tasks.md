# Tasks: TASK-012 (round-01)

Декомпозиция для реализации. Основание — `design.md` (ревисия 1) и
ADR-001..005. Роли: **dev** — разработчик (process-engine backend),
**fe** — frontend-разработчик (process-ui/frontend), **test** — тестировщик
(`*IT.java`, `src/test/resources/it/**`). Зоны записи — по AGENTS.md.

## Зависимости

```text
T-01 ──► T-02          (нормализатор → хук в деплой)
T-03 ──► T-04          (сервис завершения → REST)
T-03 ──► T-05          (сервис завершения → Kafka-консьюмер)
T-02, T-04, T-05 ──► T-07   (IT по AC)
T-06 — независимо (frontend)
T-07 ──► T-08          (регрессия/вердикт после IT)
```

---

## Backend (developer)

### T-01. `StepNormalizationService` — нормализация BPMN-модели (ADR-001/002)

- Новый `service/StepNormalizationService` (конструктор-DI, без `@Value`):
  `byte[] normalize(byte[] bpmnXml)` / эквивалент на строках:
  - `Bpmn.readModelFromStream` → для каждого `ServiceTask` (по всему
    документу, в т.ч. в subprocess): новый `UserTask` с тем же `id`;
    копирование `name`/`documentation`; переключение входящих/исходящих
    `SequenceFlow` (`setSourceRef`/`setTargetRef`); boundary-события —
    `attachedToRef` → новый узел; camunda-атрибуты реализации
    (`class`/`delegateExpression`/`expression`/`type`) и extension-элементы
    узла **не переносятся**; удаление старого `ServiceTask`.
  - Модель без `ServiceTask` → вернуть исходные байты **без**
    пересериализации (идемпотентность, поведение версий §7 design).
  - Parse-ошибка → `InvalidBpmnException` (→ 400 при деплое).
- **Unit-тесты** (`StepNormalizationServiceTest`): замена id/name/flows
  (in+out); boundary-событие переключено; camunda-атрибуты удалены;
  idempotency (userTask-only модель → идентичные байты); serviceTask в
  subprocess; несколько процессов; узел без `name`; невалидный XML →
  `InvalidBpmnException`; детерминизм сериализации (два вызова → равные
  байты).
- **DoD**: unit-тесты зелёные; `mvn -pl process-engine -B test` BUILD SUCCESS.

### T-02. Хук нормализации в `ProcessService.deployProcess` (ADR-002)

- `deployProcess`: после `validateFile` — `StepNormalizationService.normalize`
  над байтами файла; `createDeployment().addInputStream(resourceName,
  normalizedStream).enableDuplicateFiltering()`; имя ресурса/имени деплоя —
  без изменений. `nodeNames(...)` (DEBUG-лог) — как есть (работает по
  модели после деплоя).
- Остальные методы `ProcessService` — без изменений.
- **Unit-тесты**: расширение `ProcessServiceTest` — при наличии serviceTask
  в исходнике в `DeploymentBuilder` уходят нормализованные байты
  (mock/spy или перехват `InputStream`); без serviceTask — исходные байты;
  `InvalidBpmnException` от нормализатора пробрасывается (400).
- **DoD**: unit-тесты зелёные; существующие unit-тесты модуля не регрессируют.

### T-03. `StepCompletionService` + DTO + exceptions + `GlobalExceptionHandler` (ADR-003..005)

- Новый `service/StepCompletionService` (конструктор-DI: `RuntimeService`,
  `TaskService`, логгер): `completeStep(String processInstanceId, String step,
  String comment)` по алгоритму ADR-005 (валидация → активный инстанс →
  первый активный task по имени → `complete`; INFO/WARN-логи; `comment` —
  DEBUG). «Первый» — детерминированная сортировка (по id задачи).
- Новый `dto/CompleteStepRequest` (record): `step` — `@NotBlank
  @Size(max=512)`; `comment` — опц., `@Size(max=1000)`;
  `@JsonIgnoreProperties(ignoreUnknown = true)`.
- Новые `exception/ProcessInstanceNotFoundException`,
  `exception/ActiveStepNotFoundException` (стиль — как
  `ProcessNotFoundException`).
- `GlobalExceptionHandler`: + `@ExceptionHandler` на оба новых → **404**
  (рус. сообщения: «Активный инстанс процесса не найден: {id}», «Активный
  шаг с именем «{step}» не найден в инстансе {id}»); +
  `@ExceptionHandler(MethodArgumentNotValidException)` → **400**
  (`ApiError.fields` по полям валидации). Существующие обработчики — без
  изменений.
- **Unit-тесты** (`StepCompletionServiceTest`): найден → `complete` вызван
  с правильным id (1 раз); инстанса нет → `ProcessInstanceNotFoundException`;
  шаг не найден → `ActiveStepNotFoundException`; несколько одноимённых →
  первый по id; blank-входы → `IllegalArgumentException`; task с assignee/
  candidates завершается так же. Контроллер-тесты ошибок — в T-04.
- **DoD**: unit-тесты зелёные; контракт ошибок §5 design выполнен.

### T-04. REST-эндпоинт «закончить шаг» (ADR-004)

- `ProcessController`: `@PostMapping("/{processInstanceId}/steps/complete")`
  → `@Valid @RequestBody CompleteStepRequest` → `StepCompletionService` →
  `204 No Content`. Тонкий контроллер; path-параметр blank — сервис → 400.
- **Unit/контроллер-тесты** (расширение `ProcessControllerTest`): 204 при
  успехе (mock-сервис); 400 — blank `step` (MethodArgumentNotValid);
  400 — невалидное тело; 404 — оба новых exception'а ( ApiError, рус.
  сообщения); тело ответа при 204 пусто.
- **DoD**: контракт §5.1 design: 204/400/404/500 — по таблице.

### T-05. Kafka-консьюмер входного топика + конфигурация (ADR-003)

- Новый `kafka/StepCompletionConsumer` (`@KafkaListener(topics =
  "${process-engine.kafka.input-topic}", groupId =
  "${spring.kafka.consumer.group-id}")`, `Acknowledgment`): DEBUG-приём
  (topic/partition/offset/pi/step); парсинг JSON → DTO (неизвестные поля
  игнорируются) → `StepCompletionService.completeStep`; ack-семантика
  ADR-003/ADR-005 (успех → ack; not-found → WARN + ack; parse-ошибка →
  не ack).
- `EngineProperties.Kafka`: +`inputTopic` (default `step-completions`).
- `application.yml`: +`spring.kafka.consumer.*` (group-id
  `${PROCESS_ENGINE_KAFKA_GROUP_ID:process-engine}`, `auto-offset-reset:
  earliest`, String-десериалайзеры, `enable-auto-commit: false`) +
  `spring.kafka.listener.ack-mode: manual_immediate` +
  `process-engine.kafka.input-topic: step-completions`. Producer-блок и
  остальной конфиг — без изменений. `application-test.yml` — только если
  потребуется (defaults достаточны; зафиксировать в self-check).
- `pom.xml` — **без изменений** (NFR-02).
- **Unit-тесты** (`StepCompletionConsumerTest`): валидное сообщение →
  сервис вызван (1 раз) + ack; «не найден» (обоих видов) → ack, без
  ретраев; невалидный JSON → исключение/без ack; неизвестные JSON-поля →
  игнор; пустые поля сообщения → 400-семантика сервиса (WARN + ack).
- **DoD**: unit-тесты зелёные; контекст стартует без брокера
  (listener-контейнер не роняет контекст — проверить в `EngineApplicationTests`
  / существующем контекст-тесте).

---

## Frontend (frontend-разработчик)

### T-06. Отмена клиентской блокировки `findUnimplementedServiceTasks` (FR-01, DEC-001)

- `ProcessEditorModal.tsx`: `handleDeploy` — **удалить** вызов
  `findUnimplementedServiceTasks` (блок ~L180-194) и импорт; конвейер
  `saveXML` → `ensureExecutable` → `ensureHistoryTtl` → `File` →
  `uploadProcess`. Обновить комментарий функции (стандартная реализация —
  на стороне движка, TASK-012).
- `utils/bpmnDiagram.ts`: **удалить** `findUnimplementedServiceTasks`
  (мёртвый код); `ensureDiagram`/`ensureExecutable`/`ensureHistoryTtl`/
  `DEFAULT_HISTORY_TIME_TO_LIVE` — без изменений.
- **Проверка**: `npm run build`, `npx tsc --noEmit` — без ошибок;
  ручной сценарий: serviceTask из палитры без реализации → «Загрузить в
  систему» → 201 (с backend из T-02) без клиентской ошибки.
- **DoD**: деплой любой схемы с serviceTask не блокируется на клиенте;
  сборка/типизация зелёные.

---

## Testing (тестировщик)

### T-07. IT по AC-01..AC-05, AC-07 (новые `*IT.java`, `src/test/resources/it/**`)

Базовый стек — конвенции существующих IT: `@SpringBootTest(RANDOM_PORT)` +
`@EmbeddedKafka(partitions=1, topics={...})` + `@ActiveProfiles("test")` +
JDK `HttpClient` (multipart-хелпер как в `ProcessTaskAttributesIT`).
**Новые IT-классы деплоят схемы только через REST** `POST /api/v1/processes`
— только так применяется нормализация (ADR-002).

- `StandardStepDeploymentIT` (AC-01):
  - деплой схемы со serviceTask **без** реализации → 201;
  - деплой схемы со serviceTask с «чужой» реализацией
    (`camunda:class` реального класса + `camunda:delegateExpression`) → 201;
  - `GET .../bpmn`: узлы — `userTask` (id/name сохранены, camunda-реализации
    отсутствуют); повторный деплой той же схемы — без инкремента версии
    (детерминизм, §7 design);
  - `POST .../start` → 202; инстанс остановился на шаге.
- `StandardStepEventsIT` (AC-02, AC-03):
  - схема: start → serviceTask «А» → userTask «Б» → end (оба типа);
  - старт → на `task-events`: node-level `STARTED` для «А» и «Б»
    (`data.processInstanceId`, `data.taskName` == имя, `data.taskDefinitionKey`
    == id узла) — чтение по паттерну `GlobalNodeEventPublishingIT`;
  - publish `{"processInstanceId","step":"Б"}` в **новый топик
    `step-completions`** (добавить в `@EmbeddedKafka topics`) →
    `COMPLETED` для «Б», процесс продолжается; завершение «А» аналогично →
    `PROCESS_COMPLETED`;
  - дубль сообщения «Б» → без двойного эффекта (COMPLETED один).
- `WaitingStepVisibilityIT` (AC-04): в ожидании —
  `taskService.createTaskQuery().processInstanceId(pi)`: задача существует,
  `getName()` == имя шага (нормализованный serviceTask **и** родной userTask).
- `StepCompletionApiIT` (AC-07): `POST /api/v1/processes/{pi}/steps/complete`
  (тело `{"step"}`) → 204, шаг завершён (так же, как топик);
  404 — неизвестный pi; 404 — инстанс активен, но шага с именем нет;
  400 — пустой `step`; 400 — невалидное JSON-тело. (`ApiError` — рус.
  сообщения, без стектрейсов.)
- `RestartStepCompletionIT` (AC-05): «рестарт движка» — две последовательные
  жизни Spring-контекста в одном JVM на **одной** БД:
  `@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:engine-restart-it;DB_CLOSE_DELAY=-1")`
  (фиксированное имя mem-БД переживает close/reopen в JVM) + bootstrap-servers
  embedded-брокера (классовый `@EmbeddedKafka` с топиками
  `task-events`, `step-completions`):
  - контекст 1: деплой (REST) + старт + ожидание на шаге → контекст закрыт;
  - контекст 2: шаг всё ещё активен (task-запрос) → завершение через **REST**
    → `PROCESS_COMPLETED` (кейс 1); повторный сценарий с завершением через
    **`step-completions`** (кейс 2).
  - Механика двух контекстов на усмотрение тестировщика (SpringApplication/
    `ApplicationContextRunner` внутри одного тест-метода) — семантика
    фиксирована выше.
- **Обновление существующих IT (итог DEC-001, Q-ARCH-02)**:
  `ProcessTaskAttributesIT`: (а) тест AC-01 — утверждение
  `camunda:class` в `GET .../bpmn` для serviceTask заменяется на проверку
  нормализации (userTask, id/name сохранены); (б) тест AC-02
  (`deployServiceTaskWithDelegateExpressionSucceedsAndEngineExecutesIt`) —
  новая семантика: после старта инстанс **ожидает** на userTask
  (task-запрос не пуст), завершается стандартным механизмом (REST/топик),
  `PROCESS_COMPLETED` приходит. Остальные тесты класса (userTask-атрибуты,
  деплой 201, версии, TTL) — без изменений.
- Новые IT-ресурсы BPMN — в `src/test/resources/it/**` (с
  `camunda:historyTimeToLive="30"` — конвенция).
- **DoD**: все сценарии AC-01..05, 07 — `mvn -pl process-engine -B verify`
  (failsafe) зелёные; `changes.md`-отчёт с покрытием AC.

### T-08. Регрессия и вердикт (AC-06)

- `./mvnw -B verify` (все модули: unit + IT, включая `process-ui` —
  `npm ci`/`npm run build`); `npx tsc --noEmit` (process-ui/frontend).
- Проверка нерегрессий (FR-06): `sampleProcess`-тесты
  (`GlobalNodeEventPublishingIT` и др. — прямые деплои) — **без изменений,
  зелёные**; `task-events`-контракт — без изменений; деплой/запуск/удаление
  (ProcessesApiIT, ProcessBpmnAndDeleteApiIT, ProcessStartApiIT,
  ProcessLifecycleEventsIT, TaskNameInCloudEventIT, ProcessStartWithTaskIdIT,
  ManualNodeListenerNoDuplicateIT) — зелёные; process-model — 0 изменений
  (git diff), его IT зелёные.
- **DoD/вердикт**: BUILD SUCCESS; тест-репорт с покрытием AC-01..07;
  дефекты (если есть) — `DEF-...` в `03-testing`.

---

## Критерии готовности задачи (сводно)

- `./mvnw -B verify` — BUILD SUCCESS (NFR-01/AC-06);
- `npm run build` / `npx tsc --noEmit` — без ошибок (AC-06);
- git diff: `process-model/**` — 0 изменений; `process-gateway/**` — 0
  изменений; `pom.xml` (process-engine) — 0 изменений зависимостей (NFR-02/03);
- артефакты раундов development/frontend/testing заполнены.
