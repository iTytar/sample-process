# Design: TASK-012 — единая стандартная реализация шагов (входной/выходной топики, «закончить шаг»)

- Роль: architect
- Раунд: 01
- Ревизия: 1 (2026-12-20)
- Входы: `00-intake/requirements.md` (FR-01..07, NFR-01..05, AC-01..07),
  `00-intake/decisions.md` (DEC-001..DEC-005), код `process-engine`
  (`config/EngineDeployer`, `config/ProcessEngineConfig`,
  `config/GlobalActivityNodeEventPublishingBpmnParseListener`,
  `delegate/SampleAutoCompleteDelegate`, `kafka/KafkaTaskEventPublisher`,
  `service/TaskEventPublisher`, `service/ProcessService`,
  `controller/ProcessController`, `exception/GlobalExceptionHandler`,
  `EngineProperties`, `application.yml`, `bpmn/sample-process.bpmn`,
  IT-ресурсы и IT-конвенции `src/test/**`),
  `artifacts/TASK-011/01-architecture/design.md` (конвейер деплоя UI,
  `findUnimplementedServiceTasks`), `process-ui/frontend/src/components/
  ProcessEditorModal.tsx` + `src/utils/bpmnDiagram.ts`,
  `gateway-routes.yml`, `process-model` (`kafka/TaskEventConsumer`,
  `application.yml` — потребитель `task-events`, нерегрессия),
  `docker-compose.yml`; `references/stacks/java-spring.md`, `project-rules`
- Статус: READY_FOR_DEVELOPMENT (см. `step.json`)

## История ревизий

- **Ревизия 1** (2026-12-20): исходный дизайн. Реализует DEC-001..DEC-005.
  Новые ADR-001..005 (нумерация per-task). Ключевые решения:
  механизм ожидания — **нормализация `serviceTask` → `userTask` при деплое
  через REST + единое завершение через `taskService.complete`** (ADR-001);
  точка нормализации — **`ProcessService.deployProcess`**, хранимое
  BPMN-XML = нормализованное, `GET .../bpmn` отдаёт нормализованное (ADR-002);
  входной топик `step-completions` + `@KafkaListener` (ADR-003);
  REST `POST /api/v1/processes/{processInstanceId}/steps/complete` (ADR-004);
  единый `StepCompletionService` для топика и REST (ADR-005). Демо
  `sampleProcess` **не нормализуется** (автодеплой classpath, ADR-002,
  Q-ARCH-01). Обнаружено: IT `ProcessTaskAttributesIT` (TASK-011) содержит
  утверждения о поведении реализаций serviceTask, отменяемые DEC-001 —
  обновление оформлено как ожидаемое следствие (Q-ARCH-02).

---

## 1. Контекст и цели

Текущее состояние `process-engine` (Camunda 7.24 standalone, H2, Boot 4.0.x):

- **Один** Kafka-топик `task-events` (выход): CloudEvents node-level
  `STARTED`/`COMPLETED` + `TASK_CREATED`/`TASK_COMPLETED` +
  `PROCESS_COMPLETED` (глобальный parse-listener
  `GlobalActivityNodeEventPublishingBpmnParseListener`, TASK-010/DEC-010).
  Потребитель — `process-model` (`TaskEventConsumer`, ручной ack).
- **Входного** топика и механизма ожидания внешнего завершения **нет**.
  `serviceTask` без реализации не деплоится движком (ENGINE-09005 — опыт
  DEC-014 TASK-009), поэтому UI блокировал такие схемы клиентской
  валидацией `findUnimplementedServiceTasks` (TASK-009/011); реализация
  задавалась в свойств-панели (TASK-011), но её **применение** пользователю
  не нужно.
- `SampleAutoCompleteDelegate` — no-op демо-делегат для `sampleProcess`
  (DEC-016 TASK-008): демо-шаг входит и сразу выходит.

Цели (FR-01..07, DEC-001..005):

1. **Все шаги** (serviceTask и userTask), задеплоенные через
   `POST /api/v1/processes`, получают **единую стандартную реализацию на
   стороне движка** (DEC-001): шаг «ждёт» внешнего сигнала; вручную заданная
   реализация serviceTask **не используется**. Клиентская блокировка
   `findUnimplementedServiceTasks` в UI **отменяется** (FR-01).
2. «Шаг начат» — существующий node-level `STARTED` в `task-events`
   (DEC-003) — без новых событий/топиков на выходе.
3. **Входной** Kafka-топик: сообщение «закончить шаг»
   `{"processInstanceId","step"}` (+опц. комментарий) завершает **первый
   активный** ожидающий шаг с этим именем (любого типа), процесс
   продолжается (FR-03, DEC-002/004).
4. REST-эндпоинт «закончить шаг» — **та же обработка**, что топик
   (FR-07, DEC-005), через gateway (same-origin).
5. Безопасность перезапуска (FR-05): ожидание переживает рестарт движка.
6. Нет регрессий (FR-06, NFR-03): `process-model` не меняется;
   `sampleProcess` и существующие события `task-events` — как раньше.

### Архитектурные соображения

- **Ожидание — нативный wait-state Camunda, а не блокировка нити.** Шаг
  «ждёт» как устойчивое состояние процесса в БД (строка задачи), а не как
  нить/джоб. Поэтому рестарт безопасен по построению (FR-05), и job
  executor в процесс не вмешивается (в standalone-конфиге он и не
  активируется — `SpringProcessEngineConfiguration` без
  `jobExecutorActivate`).
- **Одна единая точка завершения.** Топик и REST — тонкие адаптеры над
  одним сервисом (ADR-005): один контракт, одна семантика ошибок, одна
  идемпотентность.
- **Нормализация на границе входа** (деплой через REST), а не в рантайме:
  хранимая модель = исполняемая модель (инвариант репозитория), UI round-trip
  остаётся безопасным (ADR-002).
- **Минимум новых элементов**: переиспользуются `EngineDeployer` (без
  изменений), конвенции Kafka-продюсера/потребителя проекта (process-model —
  образец), `GlobalExceptionHandler`, конвенции тонких контроллеров/явных
  сервисов (TASK-003/009), `@ConfigurationProperties` без `@Value`
  (NFR-06 TASK-003).

---

## 2. Границы решения и что вне scope

Входит:

- `process-engine/src/main/**`:
  - `service/StepNormalizationService` (новый) — нормализация BPMN-модели;
  - `service/ProcessService` — хук нормализации в `deployProcess`;
  - `service/StepCompletionService` (новый) — «закончить шаг» (единая точка);
  - `controller/ProcessController` — новый POST-эндпоинт «закончить шаг»;
  - `dto/CompleteStepRequest` (новый);
  - `exception/ProcessInstanceNotFoundException`,
    `exception/ActiveStepNotFoundException` (новые) +
    `exception/GlobalExceptionHandler` (2 новых 404-обработателя,
    1 новый 400-обработчик `MethodArgumentNotValidException`);
  - `kafka/StepCompletionConsumer` (новый) — `@KafkaListener` входного топика;
  - `EngineProperties` (+`kafka.input-topic`), `application.yml`
    (consumer-блок + input-topic), `application-test.yml` (необязательно).
- `process-ui/frontend`: `ProcessEditorModal.tsx` (отмена клиентской
  блокировки), `utils/bpmnDiagram.ts` (удаление мёртвой функции).
- `process-gateway`: **без изменений** — маршрут `Path=/api/v1/processes/**`
  → `http://process-engine:8082` (order −1) уже покрывает новый путь
  (`gateway-routes.yml`, DEF-002/DEC-003 TASK-005/011).
- `process-model`: **без изменений** (NFR-03; подтверждено — §10).

Вне scope (requirements.md + решения):

- аутентификация/авторизация, мультитенантность;
- более тонкая корреляция завершения (несколько ожидающих шагов **одного
  имени** в параллельных ветках — завершается «первый», определение
  «первого» — детерминированное, см. §6; другие стратегии — вне scope);
- нормализация task-типов, кроме `serviceTask` (FR-01 покрывает serviceTask
  и userTask; `scriptTask` автозавершается как раньше, `sendTask` и прочие —
  поведение как до TASK-012, см. риск R4);
- UI-функциональность сверх отмены блокировки (новых полей/кнопок нет);
- изменение демо `sampleProcess` (ADR-002, Q-ARCH-01);
- изменения контракта `task-events`, событий, `process-model`;
- метрики/alertering по новому консьюмеру (только логи, §13).

---

## 3. Механизм ожидания: кандидаты и выбор (→ ADR-001)

Требование: шаг (serviceTask/userTask) входит, остаётся активным и
«ждёт» внешнего сигнала, перезапускаемо, без блокировки нитей, без
«зависших» инстансов, без новых внешних зависимостей (NFR-02).

| # | Кандидат | Как ждёт | Перезапуск | Зависимости | Вывод |
|---|---|---|---|---|---|
| (a) | Нормализация в `receiveTask` (замена/дополнение узлов на примитив ожидания) | waiting execution, `runtimeService.signal(executionId)` | да (персист в `ACT_RU_EXECUTION`) | нет | Работает, но: (1) completion для receiveTask — `signal()`, а для userTask — `taskService.complete()` → **две** семантики завершения в одном обработчике; (2) receiveTask **не виден** как задача (`ACT_RU_TASK` нет) → FR-04/AC-04 («виден в Задачах/API состояния») для serviceTask-шагов удовлетворяется слабее; (3) поиск «ожидающего» execution по имени узла — через execution-запросы wait-state, менее прямая семантика, чем taskQuery по имени |
| (b) | External-task-паттерн (`camunda:type="external"`) | external task, fetch/complete клиентом | да | **новая** зависимость (external task client) + отдельный fetch-цикл | Нарушает NFR-02 (новые внешние зависимости, кроме имеющегося Kafka-клиента), избыточная инфраструктура для «одного» стандартного шага |
| (c) | **Нормализация в `userTask` + `taskService.complete` из консьюмера/REST** | персистентная user-задача (`ACT_RU_TASK`) | да (строка задачи переживает рестарт) | только Camunda API + имеющийся Kafka-клиент | **Выбран** — см. ниже |
| (d) | «Ждать» внутри JavaDelegate (latch/сигнал в нити) | блокированная нить выполнения | **нет**: нить умирает при рестарте → «зависший» инстанс | нет | Нарушает FR-05 (безопасность перезапуска) по построению; блокирует нить выполнения на неопределённое время |

**Выбран (c)**: при деплое через REST каждый `serviceTask` превращается в
`userTask` (нормализация ADR-002); `userTask` (и родные, и нормализованные)
являются единственной формой ожидающего шага. Завершение — единственный
путь `taskService.complete(taskId)` по первому активному task'у с именем
шага в инстансе. Обоснование:

1. **Одна семантика завершения для всех типов шагов** (DEC-001/002) —
   обработчик не различает типы узлов: `TaskQuery.processInstanceId(pi)
   .taskName(step)` → первый → `complete`. Минимум логики, минимум дефектов.
2. **FR-04/AC-04 максимально сильно**: ожидающий шаг — это user-задача:
   видна в `TaskService`-запросах (API состояния), а через существующий
   `STARTED` (TASK-010) — в разделе «Задачи» UI как текущее состояние
   доменной задачи (механизм process-model не меняется).
3. **Перезапуск по построению** (FR-05): wait-state = строки H2
   (`ACT_RU_TASK`, execution'ы). Движок восстанавливает их из БД при старте;
   Kafka at-least-once + ручной ack гарантируют повторную доставку
   «закончить шаг» при сбое до ack (ADR-003). Джобы не используются —
   job-executor не участвует (в standalone-конфиге не активируется).
4. **NFR-02**: только уже присутствующие компоненты (Kafka-клиент
   `spring-boot-starter-kafka` уже в `process-engine/pom.xml`; Camunda API).
   Новых зависимостей **нет** (в т.ч. в `pom.xml` правки по зависимостям не
   требуются — потребительский автоконфиг уже поставляется starter'ом).
5. **FR-02 бесплатно**: глобальный parse-listener уже покрывает
   `parseUserTask` (TASK-010/DEC-010) — `STARTED`/`COMPLETED` с
   `taskName` для всех шагов (нормализованных и родных userTask) публикуются
   без каких-либо изменений (AC-02).

Почему не (a) — детальнее: hybrid-модель (receiveTask для ex-serviceTask +
userTask для userTask) заставляет обработчик делать два разных поиска
(execution wait-state по activityName + task по name) и два разных
завершения (`signal`/`complete`), усложняя идемпотентность и тесты, не
давая выигрыша (userTask — тоже нативный wait-state, персистентный,
без джоб). При этом `GET .../bpmn` в варианте (a) всё равно показывал бы
преобразованную модель — выигрыша в «видимости исходного XML» нет.

---

## 4. Компоненты и их ответственность

### 4.1 process-engine (backend)

| Компонент | Ответственность | Изменения |
|---|---|---|
| `service/StepNormalizationService` (новый) | Нормализация BPMN-модели: каждый `serviceTask` → `userTask` (id, name, documentation; переключение входящих/исходящих sequence flows; переключение boundary-событий; без camunda-реализаций и extension-элементов узла). Идемпотентна: модель без serviceTask возвращается без пересериализации. Parse-ошибка → `InvalidBpmnException` (400, как при деплое) | **новый** (T-01) |
| `service/ProcessService` | `deployProcess`: после `validateFile`, **до** `createDeployment()` — `StepNormalizationService.normalize(bytes)`; деплоятся **нормализованные** байты под тем же именем ресурса; `enableDuplicateFiltering` сохранён. Остальные методы (`startProcess`, `listProcesses`, `getProcessBpmn`, `deleteProcess`) — **без изменений** | правка `deployProcess` (T-02) |
| `config/EngineDeployer` | автодеплой `bpmn/sample-process.bpmn` при старте | **без изменений** (ADR-002, Q-ARCH-01) |
| `config/ProcessEngineConfig`, `GlobalActivityNodeEventPublishingBpmnParseListener`, `listener/**`, `kafka/KafkaTaskEventPublisher`, `event/**` | движок, node/task-события, продюсер `task-events` | **без изменений** |
| `service/StepCompletionService` (новый) | Единая точка «закончить шаг» (ADR-005): валидация (blank → `IllegalArgumentException`), проверка существования **активного** инстанса (`RuntimeService`), поиск первого активного ожидающего шага по имени (`TaskService.createTaskQuery().processInstanceId(pi).taskName(step)`), `taskService.complete(id)`, логи (INFO завершение; WARN не найдено). Ошибки: `ProcessInstanceNotFoundException` / `ActiveStepNotFoundException` (→ 404) | **новый** (T-03) |
| `controller/ProcessController` | Тонкий контроллер: новый `POST /{processInstanceId}/steps/complete` → `StepCompletionService` → `204`. Остальные эндпоинты — без изменений | +1 метод (T-04) |
| `dto/CompleteStepRequest` (новый) | `record(String step, String comment)`: `step` — `@NotBlank @Size(max=512)` (имя шага = label из моделлера, DEC-004); `comment` — опц., `@Size(max=1000)`. `@JsonIgnoreProperties(ignoreUnknown=true)` (терпимость входного контракта) | **новый** (T-03) |
| `exception/**` | +`ProcessInstanceNotFoundException`, `+ActiveStepNotFoundException` (404); `GlobalExceptionHandler`: +обработчики 404 (рус. сообщения) и `MethodArgumentNotValidException` → 400 (Bean Validation тела, поля → `ApiError.fields`) | расширение (T-03) |
| `kafka/StepCompletionConsumer` (новый) | `@KafkaListener(topics = "${process-engine.kafka.input-topic}", groupId = "${spring.kafka.consumer.group-id}")`, ручной ack (`Acknowledgment`, at-least-once). Парсит JSON → `CompleteStepCommand` (внутренний record или `CompleteStepRequest`-совместимый DTO; неизвестные поля игнорируются) → `StepCompletionService.completeStep(...)`. Семантика ack (ADR-003): успех → INFO + ack; «инстанса/шага нет» (устаревшее/дублирующее сообщение) → WARN + **ack** (без бесконечных ределиверий); ошибка парсинга JSON → **не ack** (fail-fast, передоставка — конвенция `TaskEventConsumer` process-model) | **новый** (T-05) |
| `EngineProperties` | `Kafka`-подгруппа: +`inputTopic` (default `step-completions`) — `@ConfigurationProperties`, без `@Value` (конвенция TASK-003/009) | +поле (T-05) |

### 4.2 process-ui/frontend

| Компонент | Изменения |
|---|---|
| `components/ProcessEditorModal.tsx` | `handleDeploy`: **удалить** шаг `findUnimplementedServiceTasks` (блок ~L180-194) и импорт функции. Конвейер: `saveXML` → `ensureExecutable` → `ensureHistoryTtl` → `File` → `uploadProcess`. Остальное (панель свойств, раскладка, round-trip) — без изменений (T-06) |
| `utils/bpmnDiagram.ts` | **Удалить** `findUnimplementedServiceTasks` (мёртвый код после FR-01; `ensureDiagram`/`ensureExecutable`/`ensureHistoryTtl`/`DEFAULT_HISTORY_TIME_TO_LIVE` — без изменений) (T-06) |

### 4.3 process-gateway / process-model — без изменений

- gateway: путь нового эндпоинта начинается с `/api/v1/processes/` →
  существующий маршрут `process-engine-processes` (order −1,
  `Path=/api/v1/processes/**`) маршрутизирует его на engine — правки
  `gateway-routes.yml` **не требуются** (проверено по файлу).
- process-model: читает только `task-events` (CloudEvents); контракт событий,
  топик и consumer group `process-model` не меняются; новый топик
  `step-completions` и группа `process-engine` **не пересекаются** с ними
  (другие топик/группа) — нерегрессия по построению
  (NFR-03, §10).

---

## 5. API-контракт

### 5.1 Новый эндпоинт «закончить шаг» (ADR-004)

`POST /api/v1/processes/{processInstanceId}/steps/complete`

- Заголовок: `Content-Type: application/json`.
- Тело: `CompleteStepRequest`
  ```json
  { "step": "Имя шага", "comment": "опциональный комментарий" }
  ```
- Успех: **204 No Content** (тело отсутствует; команда идемпотентна,
  состояние инстанса доступно через существующие эндпоинты/события).
- Ошибки (единый формат `ApiError`, рус. сообщения, без стектрейсов):

| Ситуация | Код | Сообщение (семантика) |
|---|---|---|
| пустой/blank `{processInstanceId}` (path) | 400 | «processInstanceId не может быть пустым» |
| `step` отсутствует/blank (Bean Validation) | 400 | поле `step` — ошибка валидации (`ApiError.fields`) |
| тело не JSON / некорректная схема | 400 | «Некорректное тело запроса» (существующий `HttpMessageNotReadableException`) |
| активного инстанса с id нет | 404 | «Активный инстанс процесса не найден: {id}» (`ProcessInstanceNotFoundException`) |
| инстанс активен, но активного ожидающего шага с именем нет | 404 | «Активный шаг с именем «{step}» не найден в инстансе {id}» (`ActiveStepNotFoundException`) |
| прочие ошибки движка | 500 | generic (существующий), детали в лог |

Валидация path-параметра — в сервисе (конвенция TASK-003/009:
path-параметры не аннотируются `@Valid`-полями). Боди — Bean Validation
(`@Valid`), новый 400-обработчик `MethodArgumentNotValidException`
(расширяет `GlobalExceptionHandler`; `ApiError.fields` уже поддерживается).

### 5.2 Без изменений (переиспользуются)

`POST /api/v1/processes` (multipart; теперь принимает и схемы с
serviceTask без реализации — 201, AC-01), `GET /api/v1/processes`,
`GET /api/v1/processes/{key}/bpmn`, `POST /api/v1/processes/{key}/start`,
`DELETE /api/v1/processes/{key}` — контракты TASK-007/009/011 без изменений.

---

## 6. Входной Kafka-топик (ADR-003)

- **Имя**: `step-completions` (default), конфиг
  `process-engine.kafka.input-topic: step-completions` в `application.yml`
  (+`EngineProperties.Kafka.inputTopic`). Терминология — контракт DEC-004
  («шаг»), не `task-*` (исходящий топик `task-events` не трогается).
- **Формат**: plain JSON (это **команда**, а не CloudEvent):
  ```json
  { "processInstanceId": "12345", "step": "Имя шага", "comment": "..." }
  ```
  `comment` опционален; неизвестные поля игнорируются (терпимый парсинг).
- **Конфигурация** (зеркало process-model `application.yml`):
  ```yaml
  spring:
    kafka:
      consumer:
        group-id: ${PROCESS_ENGINE_KAFKA_GROUP_ID:process-engine}
        auto-offset-reset: earliest
        key-deserializer: org.apache.kafka.common.serialization.StringDeserializer
        value-deserializer: org.apache.kafka.common.serialization.StringDeserializer
        enable-auto-commit: false
      listener:
        ack-mode: manual_immediate
  ```
  (bootstrap-servers/producer — как сейчас; новый блок `consumer` +
  `listener` — единственное изменение `spring.kafka`.)
- **Consumer group**: `process-engine` (env-переопределение, как
  `PROCESS_MODEL_KAFKA_GROUP_ID` в process-model).
- **Идемпотентность/дубли** (at-least-once, ручной ack):
  - сообщение для уже завершённого шага/инстанса (дубль после рестарта,
    устаревшее) → «не найдено» → WARN-лог + **ack** (красный цикл
    передоставок исключён);
  - crash между `complete` и ack → редоставка → тот же путь (идемпотентно);
  - два параллельных сообщения на один шаг: один успевает `complete`, второй
    получает «не найдено» → WARN + ack;
  - невалидный JSON → **не ack** (fail-fast; конвенция
    `TaskEventConsumer` process-model). Единственный потребитель топика —
    engine, поэтому poison-сообщение не блокирует других потребителей.
- **Старт**: `@KafkaListener` стартует фоновым (retry-цикл контейнера при
  недоступности брокера не роняет контекст — подтверждённый паттерн
  `TaskEventConsumer`); в docker-compose engine уже зависит от health
  брокера.

---

## 7. Точка нормализации и `GET .../{key}/bpmn` (ADR-002)

**Где**: `ProcessService.deployProcess` — единственная точка входа
пользовательского деплоя. После `validateFile`, до `createDeployment()`:
модель читается Bpmn-модельным API (`org.camunda.bpm.model.bpmn`, уже на
classpath — используется в `ProcessService.nodeNames`), преобразуется
(`StepNormalizationService`), сериализуется и деплоится под тем же именем
ресурса. Автодеплой демо (`EngineDeployer`) и прямой `RepositoryService`
(используемый существующими IT) — **не нормализуются**.

**Преобразование узла** (на уровень модели, не текст):
`serviceTask` → новый `userTask` с тем же `id`; копируются `name`,
`documentation`; переключаются все входящие/исходящие `sequenceFlow`
(`sourceRef`/`targetRef`); boundary-события — `attachedToRef`; camunda-атрибуты
реализации (`class`/`delegateExpression`/`expression`/`type`) и
extension-элементы узла (включая `camunda:connector`) **не переносятся**
(DEC-001 — реализация не используется; node-level публикация STARTED/
COMPLETED на подставленный userTask гарантируется глобальным parse-listener'ом).
Работает для любого вложенного уровня (процесс, subprocess) — поиск
элементов по типу, а не только root-level.

**Что видит `GET /api/v1/processes/{key}/bpmn`**: **нормализованное** XML —
хранится ровно то, что исполняет движок. Обоснование выбора:

1. **Инвариант репозитория**: хранимая модель = исполняемая модель.
   Альтернатива «исходный XML в репозитории + замена на уровне парсинга»
   технически не достижима штатными крючками: callback
   `BpmnParseListener.parseServiceTask` не позволяет надёжно переопределить
   activity behavior, устанавливаемый `BpmnParse` после callback'а (проверено
   по структуре Camunda 7.24: стандартные pre-listeners добавляют
   execution-listener'ы, но поведение узла задаётся движком) — потребовался
   бы сабклассинг парсера («магическая» замена, скрытая от API).
2. **UI round-trip безопасен**: нормализованная модель — валидная BPMN
   (userTask с именем); `importXML`/панель свойств/`saveXML` работают;
   повторный деплой идемпотентен (userTask'ов не содержит serviceTask'ов →
   нормализация no-op).
3. **Пользователь видит реальное поведение**: serviceTask отображается как
   userTask — то, чем он является в рантайме (ждёт «закончить шаг»).
   Альтернатива (исходный XML с serviceTask, а исполняется userTask)
   противоречива для редактора.
4. AC-01 не требует возврата исходного XML; семантика `GET .../bpmn`
   («BPMN последней версии определения» — ADR-002 TASK-009) сохранена:
   возвращается ресурс актуального определения.

Поведение версий: `enableDuplicateFiltering` хэширует байты ресурса —
сериялизация moddle-модели детерминирована, поэтому повторный деплой той же
схемы (в т.ч. с изменёнными camunda-атрибутами serviceTask, которые
сбрасываются) → те же нормализованные байты → **без** инкремента версии;
существенное изменение схемы → новая версия (как раньше, TASK-009 DEC-003).

---

## 8. Модель данных, миграции, транзакционные границы

- **Миграций нет**: схема Camunda (`ACT_*`) не меняется; `databaseSchemaUpdate=true`
  как сейчас. «Ожидающий шаг» — стандартная user-задача Camunda
  (`ACT_RU_TASK` + execution'ы в `ACT_RU_EXECUTION`), состояние в H2
  (`jdbc:h2:file:./data/h2/engine` в проде, mem — в IT) → переживает рестарт
  (FR-05).
- **Транзакции**: `taskService.complete()` управляет своей транзакцией
  движка (`SpringProcessEngineConfiguration` на стандартном
  `PlatformTransactionManager`); `StepCompletionService` не оборачивает вызов
  в @Transactional — граница работы движка (поиск + complete) — в
  `TaskService`/`RuntimeService` (конвенция: границы явные; app-уровневая
  транзакция поверх Camunda-сервисов не нужна и не вводится).
- Кэшей/таблиц приложения новых нет; `comment` **не персистится**
  (логируется, §13).

---

## 9. Безопасность и разграничение доступа

- Аутентификация — вне scope (requirements.md).
- Секретов нет: новых `@Value`/токенов не вводится; `group-id` — через
  env-переменную с безопасным default (конвенция process-model).
- Входные данные: валидация тела Bean Validation; path-параметры — в
  сервисе; JSON-парсинг консьюмера терпим к неизвестным полям, но строг
  к формату (невалидный JSON → не ack, log WARN). Путь нового эндпоинта
  доступен через gateway без изменений маршрутов (same-origin, как все
  `/api/v1/processes/**`).
- Ошибки наружу — без стектрейсов (существующий `GlobalExceptionHandler`).

---

## 10. Конфигурация и зависимости

### 10.1 `application.yml` (process-engine) — изменения

```yaml
spring:
  kafka:
    # producer — без изменений (bootstrap-servers, serializers, acks: all)
    consumer:                       # НОВОЕ (ADR-003)
      group-id: ${PROCESS_ENGINE_KAFKA_GROUP_ID:process-engine}
      auto-offset-reset: earliest
      key-deserializer: org.apache.kafka.common.serialization.StringDeserializer
      value-deserializer: org.apache.kafka.common.serialization.StringDeserializer
      enable-auto-commit: false
    listener:
      ack-mode: manual_immediate
process-engine:
  kafka:
    topic: task-events              # без изменений
    input-topic: step-completions   # НОВОЕ (ADR-003)
    source: process-engine          # без изменений
    type-prefix: net.tyt.process.task # без изменений
```

### 10.2 Зависимости (NFR-02)

- `process-engine/pom.xml`: **без изменений** — `spring-boot-starter-kafka`
  уже присутствует (продюсер); потребительский автоконфиг
  (`KafkaListenerContainerFactory`, consumer factory по
  `spring.kafka.consumer.*`) поставляется тем же starter'ом.
- `process-ui/frontend/package.json`: **без изменений** (новых UI-библиотек
  нет — только удаление кода).
- Новые внешние зависимости: **нет** (NFR-02 соблюдён).

### 10.3 process-model — подтверждение нерегрессии

`TaskEventConsumer` (process-model) читает только `task-events`;
состав CloudEvents/`TaskEventPayload` (`event/CloudEvent`,
`event/TaskEventPayload`) TASK-012 **не меняет** (ни новых типов событий,
ни новых полей). Топик `step-completions` потребляется только группой
`process-engine` → пересечения нет. Изменения `process-model` не требуются
(NFR-03 выполнено без вопроса).

---

## 11. Нефункциональные требования — как достигаются

| NFR | Механизм | Проверка |
|---|---|---|
| NFR-01 (`./mvnw -B verify` BUILD SUCCESS, все модули, unit+IT) | unit — разработчик (T-01..T-05), IT — тестировщик (T-07/T-08); failsafe/surefire конфигурация в проекте есть | TESTING: `./mvnw -B verify` |
| NFR-02 (зависимости — только имеющиеся Kafka-клиент) | §10.2: `pom.xml` без изменений; UI без новых пакетов | git diff `pom.xml`/`package.json` — 0 новых зависимостей |
| NFR-03 (process-model — не трогать; изменения — engine/ui/опц. gateway) | §4.3: process-model — 0 изменений (подтверждено); gateway — 0 изменений (маршрут уже покрывает путь) | git diff: `process-model/**`, `process-gateway/**` — 0 изменений |
| NFR-04 (без секретов/PII; логи сообщений без PII) | §6/§13: логи — идентификаторы (pi, step, topic/partition/offset), `comment` — DEBUG; секретов нет (group-id — env с default) | review кода; тесты без реальных данных |
| NFR-05 (зоны записи; git-коммиты) | зоны: developer — `process-engine/src/main/**`, `src/test/**` (кроме `*IT.java`), `pom.xml`; frontend — `process-ui/frontend/**`; tester — `*IT.java`, `src/test/resources/it/**`; менеджер — `artifacts/**` | git diff по зонам; коммит `TASK-012: <шаг> round-01` |

---

## 12. Критерии приёмки — способ проверки

| AC | Способ проверки |
|---|---|
| AC-01 (serviceTask без/с «чужой» реализацией деплоится, 201; стандартная реализация применяется) | IT (тестировщик, T-07): `POST /api/v1/processes` (multipart) со схемой: serviceTask **без** реализации + serviceTask с `camunda:class`/`camunda:delegateExpression` → 201; `GET .../bpmn` → узлы — `userTask` (id/name сохранены, camunda-реализации отсутствуют); `POST .../start` → 202; инстанс остановился на шаге (активен, §AC-04). Ручной (UI/DELIVERY): serviceTask из палитры без реализации → «Загрузить в систему» → 201 без ошибки |
| AC-02 (при входе в шаг — `STARTED` в `task-events` с идентификацией инстанса и шага; serviceTask-и userTask-шаги) | IT: запуск процесса с нормализованным serviceTask и родным userTask → на `task-events` (`@EmbeddedKafka`) node-level `STARTED` для обоих узлов: `data.processInstanceId`, `data.taskName` == имя шага, `data.taskDefinitionKey` == id узла (паттерн чтения — как `GlobalNodeEventPublishingIT`) |
| AC-03 (сообщение во входном топике → завершение первого активного шага с именем; процесс продолжается) | IT: publish `{"processInstanceId","step"}` в `step-completions` → шаг завершается (COMPLETED в `task-events`), процесс доходит до следующего узла / `PROCESS_COMPLETED`; дубль сообщения → без двойного эффекта (WARN + ack) |
| AC-04 (шаг активен во время ожидания — serviceTask- и userTask-шаги) | IT: в ожидании `taskService.createTaskQuery().processInstanceId(pi)` → задача существует, `task.getName()` == имя шага (для нормализованного serviceTask и для родного userTask); (UI «Задачи» — ручной: состояние доменной задачи == имя шага за счёт `STARTED`, механизм process-model не меняется) |
| AC-05 (перезапуск движка: ожидающий шаг переживает рестарт и завершается по топiku/REST) | IT (T-07, рестарт-сценарий): фиксированная H2-база (mem с фикс. именем / file, `DB_CLOSE_DELAY=-1`), две последовательные жизни Spring-контекста в одном JVM: контекст 1 — деплой (REST) + старт + ожидание на шаге → close; контекст 2 (та же БД) — шаг всё ещё активен → завершение через REST **и** (отдельный кейс) через `step-completions` → `PROCESS_COMPLETED`. Ключ к безопасности: wait-state персистентный (§3), at-least-once + ручной ack (§6) |
| AC-06 (`./mvnw -B verify` BUILD SUCCESS; IT не регрессируют, в т.ч. sampleProcess и task-events; `npm run build`/`npx tsc --noEmit`) | TESTING: `./mvnw -B verify`; `npm run build`, `npx tsc --noEmit`. Существующие IT: зелёные, **кроме** утверждений `ProcessTaskAttributesIT` о поведении реализаций serviceTask, отменяемых DEC-001 — обновляются в этой задаче (Q-ARCH-02, §14 R3); `sampleProcess`-тесты (`GlobalNodeEventPublishingIT.sampleTaskPublishesNodeEventsExactlyOnce` и др.) — **без изменений** (демо не нормализуется, ADR-002) |
| AC-07 (REST «закончить шаг» = обработка топика; через gateway; 404/400 понятные) | IT: `POST /api/v1/processes/{pi}/steps/complete` → 204 + завершение шага (как топик); 404 — неизвестный `pi`; 404 — инстанс активен, но шага с именем нет; 400 — пустой `step` / невалидное тело. Через gateway: ручной сценарий на Docker-стенде (путь под покрывающим маршрутом `/api/v1/processes/**` → engine; маршрут без изменений, §4.3) |

---

## 13. Наблюдаемость

- Логи (структурные, без PII/секретов, NFR-04):
  - `StepCompletionService`: INFO «Шаг завершён: processInstanceId=..., step=...»;
    WARN «не найден инстанс/активный шаг: ...» (с указанием причины);
    `comment` — DEBUG (пользовательский текст, не в INFO).
  - `StepCompletionConsumer`: DEBUG приёма (topic/partition/offset/pi/step,
    как `TaskEventConsumer`), WARN при пропуске/невалидном JSON.
  - `ProcessService.deployProcess`: существующий INFO-лог деплоя + DEBUG
    «нормализовано N serviceTask-узла(ов)» (pi/имена узлов — идентификаторы).
- Метрики: новые не вводятся (вне scope); actuator `health`/`info` — без
  изменений. Health при недоступности брокера — как у process-model
  (listener не роняет контекст, §6).
- Уровень логов: `net.tyt.process.engine` — DEBUG по умолчанию
  (существующее `logging.level` в `application.yml` покрывает новые классы).

---

## 14. Риски и снижение

| # | Риск | Влияние | Снижение |
|---|---|---|---|
| R1 | Механика замены элемента `serviceTask` → `userTask` модельным API (сохранение id, переключение flows/boundary'ев, удаление старого элемента) — граничные случаи (subprocess, collaboration, boundary-события, multi-instance) | Неправильная схема после нормализации → парсинг/деплой или искажённая топология | T-01: unit-тесты на каждый случай (flw in/out, boundary, subprocess, collab, отсутствие name, несколько процессов); fallback при невозможности штатной замены — ревизия дизайна (вариант receiveTask, ADR-001), а не «подкручивание» в обход |
| R2 | «Первый активный» при нескольких ожидающих шагах одного имени (параллельные ветки) | Неопределённость выбора | Вне scope (requirements): выбор **детерминированный** (сортировка результата по id задачи, T-03); AC-03 проверяет одиночный случай |
| R3 | `ProcessTaskAttributesIT` (TASK-011) утверждает (а) `camunda:class` в `GET .../bpmn` для serviceTask, (б) **синхронное** автозавершение serviceTask с делегатом — оба поведения отменены DEC-001 («вручную заданная реализация не используется») | `./mvnw -B verify` упадёт, если IT не обновить | **Ожидаемое следствие DEC-001** (аналог отмены `findUnimplementedServiceTasks` в FR-01): тестировщик обновляет 2 теста `ProcessTaskAttributesIT` под новую семантику (T-07, Q-ARCH-02); утверждения о userTask-атрибутах (AC-03 TASK-011) и о деплое 201 — сохраняются |
| R4 | Ограничение нормализации: только `serviceTask`; `sendTask` без реализации по-прежнему не деплоится движком; multi-instance/extension-элементы serviceTask сбрасываются | Пользователь, перетащивший `sendTask` без реализации, получит 400 (как до TASK-012) | FR-01 покрывает serviceTask+userTask (DEC-001); ограничение зафиксировано (§2); при запросе пользователя — новая задача |
| R5 | Poison-сообщение (невалидный JSON) во входном топике → не ack → повторные доставки | Занятость partition (1 partition, 1 consumer — engine) | Конвенция проекта (process-model: fail-fast + WARN-лог); единственный потребитель топика — engine; диагностика — WARN-логи; при необходимости — пересоздание offset (операционная процедура, вне scope) |
| R6 | Consumer-контейнер при недоступном брокере на старте | Задержка/шум логов | Retry-цикл контейнера не блокирует контекст (паттерн process-model подтверждён IT); docker-compose: `depends_on kafka: service_healthy` (существует) |
| R7 | userTask с `camunda:assignee`/candidate (UI, TASK-011) — завершение «по имени» | — | `TaskQuery.taskName` + `taskService.complete` не зависят от assignee/кандидатов (проверить в unit T-03); атрибуты userTask сохраняются нормализацией (не трогается) |
| R8 | Узел без label (`name` отсутствует) — имя шага не адресуется (DEC-004: идентификатор = label) | Такой шаг нельзя завершить «по имени» | Моделлер присваивает id; label задаётся пользователем (обvious в UI). Ограничение зафиксировано; fallback (завершение по id) — вне scope (DEC-004) |
| R9 | Демо `sampleProcess` не нормализуется (ADR-002) — при другом понимании DEC-001 поведение демо придётся менять + обновлять его IT | Ревизия дизайна | Q-ARCH-01 (не блокирует): рекомендация «оставить no-op демо» обоснована FR-06/AC-06 (буква «IT не регрессируют») и DEC-016 (авто-завершение демо — решение TASK-008); демо деплоится classpath-автодеплоем (не UI/REST) — вне области «шаги, создаваемые в UI» |
| R10 | `GET .../bpmn` отдаёт нормализованное XML — UI «Редактировать» покажет userTask вместо serviceTask | Косметическое (иконка), label сохранён | Обосновано ADR-002 (инвариант репозитория, round-trip); round-trip-поведение покрыто T-06/IT; при жалобах — вопрос пользователю через менеджера |

---

## 15. Трассировка требований

| Требование | Где | Задачи |
|---|---|---|
| FR-01 (единая стандартная реализация при деплое; ручная реализация не используется; клиентская блокировка отменяется) | §3/§7, ADR-001/002 | T-01, T-02, T-06 |
| FR-02 (`STARTED` в `task-events` для всех типов шагов) | §3 п.5 (глобальный parse-listener без изменений), §12 AC-02 | T-07 (IT-проверка) |
| FR-03 (входной топик, завершение первого активного шага по имени, процесс продолжается) | §6, ADR-003/005 | T-03, T-05, T-07 |
| FR-04 (шаг активен во время ожидания) | §3 п.2 (user-задача), §12 AC-04 | T-07 |
| FR-05 (безопасность перезапуска) | §3 п.3, §6, §8 | T-03, T-05, T-07 (рестарт-IT) |
| FR-06 (нет регрессий: sampleProcess, task-events, «Задачи», панель, деплой/запуск/удаление) | §2/§4.1/§4.3/§10.3, §14 R3/R9 | T-07, T-08 |
| FR-07 (REST «закончить шаг», та же обработка, через gateway) | §5, ADR-004/005 | T-03, T-04, T-07 |
| NFR-01..05 | §10, §11 | T-01..T-08 |
| AC-01..07 | §12 | T-01..T-08 |

---

## 16. Открытые вопросы

- **Q-ARCH-01** — демо `sampleProcess`: оставить no-op (рекомендация,
  реализовано в дизайне) vs перевести на стандартный механизм
  (`questions-to-manager.md`; не блокирует).
- **Q-ARCH-02** — подтверждение, что обновление 2 тестов
  `ProcessTaskAttributesIT` (итог DEC-001) выполняется тестировщиком в
  рамках этой задачи и не считается «регрессией» для AC-06
  (`questions-to-manager.md`; не блокирует).
