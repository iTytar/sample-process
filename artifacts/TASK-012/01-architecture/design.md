# Design: TASK-012 — единая стандартная реализация шагов (входной/выходной топики, «закончить шаг»)

- Роль: architect
- Раунд: 01
- Ревизия: 2 (2026-12-20)
- Входы: `00-intake/requirements.md` (FR-01..07, NFR-01..05, AC-01..07),
  `00-intake/decisions.md` (DEC-001..DEC-008), `01-architecture/approval.md`
  (правки пользователя, итерация 1/3 → DEC-008), код `process-engine`
  (`config/EngineDeployer`, `config/ProcessEngineConfig`,
  `config/GlobalActivityNodeEventPublishingBpmnParseListener`,
  `delegate/SampleAutoCompleteDelegate`, `kafka/KafkaTaskEventPublisher`,
  `service/TaskEventPublisher`, `service/ProcessService`,
  `controller/ProcessController`, `exception/GlobalExceptionHandler`,
  `EngineProperties`, `application.yml`, `bpmn/sample-process.bpmn`,
  `src/test/**` — IT и IT-ресурсы), `artifacts/TASK-011/01-architecture/design.md`,
  `process-ui/frontend/src/components/ProcessEditorModal.tsx` +
  `src/utils/bpmnDiagram.ts`, `gateway-routes.yml`, `process-model`
  (`kafka/TaskEventConsumer`, `application.yml`), `docker-compose.yml`;
  `references/stacks/java-spring.md`, `project-rules`
- Статус: READY_FOR_APPROVAL (ревизия по DEC-008; повторное согласование —
  итерация 2/3, см. `step.json`)

## История ревизий

- **Ревизия 1** (2026-12-20): исходный дизайн. Реализует DEC-001..DEC-005.
  ADR-001..005. Механизм ожидания — нормализация `serviceTask` → `userTask`
  при REST-деплое + единое завершение `taskService.complete`; корреляция
  «закончить шаг» — **по имени** шага (DEC-004); демо `sampleProcess` —
  **без** нормализации (Q-ARCH-01 → DEC-006). Согласование (итерация 1):
  **запрошены изменения** (DEC-008).
- **Ревизия 2** (2026-12-20, основание DEC-008): (1) **`sampleProcess` тоже
  нормализуется** — нормализация применяется к **обоим** путям деплоя
  (`ProcessService.deployProcess` + `EngineDeployer`) одним общим
  механизмом (ADR-002, рев. 2); `camunda:delegateExpression` удалён из
  `sample-process.bpmn`, `SampleAutoCompleteDelegate` **удаляется** (мёртвый
  после DEC-008); демо-шаг ждёт «закончить шаг» как любой другой
  (intended); все демо-IT обновляются (полный список — §14 R3, tasks.md T-07);
  (2) **корреляция «закончить шаг» — по `id` шага** (activity id /
  `taskDefinitionKey`), а не по имени (ADR-005, рев. 2);
  (3) **имя шага передаётся** отдельным DTO **`ProcessStep{id, name}`** —
  контракт REST и Kafka: `{"processInstanceId","step":{"id","name"}}`
  (+опц. `comment`) (ADR-003/004, рев. 2); `name` — опционален,
  информационный (мягкая сверка, §5.3);
  (4) зафиксирована **симметрия контрактов**: «шаг начат» (`task-events`
  `STARTED`) несёт `taskDefinitionKey`/`taskName` — «закончить шаг» несёт
  `step.id`/`step.name` (§5.4, DEC-008 п.4).
  Изменены: design §1/§2/§4/§5/§6/§7/§12/§14/§15, ADR-002/003/004/005
  (рев. 2), tasks.md (T-02 расширен; T-07 — полный список затронутых IT),
  risks. ADR-001 (механизм ожидания) — без изменений.

---

## 1. Контекст и цели

Текущее состояние `process-engine` (Camunda 7.24 standalone, H2, Boot 4.0.x):

- **Один** Kafka-топик `task-events` (выход): CloudEvents node-level
  `STARTED`/`COMPLETED` + `TASK_CREATED`/`TASK_COMPLETED` +
  `PROCESS_COMPLETED` (глобальный parse-listener, TASK-010).
  Ключевое поле: node-события несут `data.taskDefinitionKey` (activity id)
  и `data.taskName` (имя узла). Потребитель — `process-model`.
- **Входного** топика и механизма ожидания внешнего завершения **нет**.
  `serviceTask` без реализации не деплоится движком (ENGINE-09005); UI
  блокировал такие схемы (`findUnimplementedServiceTasks`), реализация
  задавалась в свойств-панели (TASK-011), но её применение не нужно.
- `SampleAutoCompleteDelegate` — no-op демо-делегат: `sampleProcess`
  само-доходит до `PROCESS_COMPLETED` (DEC-016 TASK-008). **После DEC-008**
  это поведение отменяется: демо-шаг ждёт «закончить шаг» как любой другой.

Цели (FR-01..07, DEC-001..005, **DEC-008**):

1. **Все шаги** (serviceTask и userTask), деплоенные **любым путём**
   (REST `POST /api/v1/processes` **и** classpath-автодеплой демо —
   DEC-008 п.1), получают единую стандартную реализацию на стороне движка;
   вручную заданная реализация **не используется**; клиентская блокировка
   `findUnimplementedServiceTasks` отменяется (FR-01).
2. «Шаг начат» — существующий node-level `STARTED` в `task-events`
   (DEC-003) с `taskDefinitionKey`/`taskName` — без новых событий/топиков.
3. **Входной** Kafka-топик: `{"processInstanceId","step":{"id","name"}}`
   (+опц. комментарий) завершает **первый активный** ожидающий шаг с этим
   **`id`** (activity id / `taskDefinitionKey`) любого типа; процесс
   продолжается (FR-03, DEC-002/004 + **DEC-008 п.2/3**).
4. REST-эндпоинт «закончить шаг» — **та же обработка**, что топик
   (FR-07, DEC-005), через gateway (same-origin); тело — `ProcessStep`
   (DEC-008 п.3).
5. Безопасность перезапуска (FR-05): ожидание переживает рестарт движка.
6. Нет регрессий (FR-06, NFR-03): `process-model` не меняется; контракт
   `task-events` не меняется. **Ожидаемое следствие DEC-008** (не
   регрессия): демо-IT, запускавшие `sampleProcess` и ожидавшие
   само-завершения, обновляются — полный список §14 R3 / tasks.md T-07.

### Архитектурные соображения

- **Ожидание — нативный wait-state Camunda, а не блокировка нити**
  (ADR-001, без изменений): персистентная user-задача; рестарт безопасен по
  построению; job-executor не участвует.
- **Одна нормализация на всех путях деплоя** (ADR-002 рев. 2):
  `StepNormalizationService` — единственный механизм; вызывают его и
  `ProcessService.deployProcess` (REST), и `EngineDeployer` (classpath-
  автодеплой демо). Хранимая модель = исполняемая модель.
- **Одна единая точка завершения** (ADR-005): топик и REST — тонкие
  адаптеры над `StepCompletionService`; корреляция — по **`id` шага**
  (DEC-008 п.2), имя — информационное.
- **Минимум новых элементов**: переиспользуются конвенции Kafka-
  продюсера/потребителя (process-model — образец), `GlobalExceptionHandler`,
  тонкие контроллеры/явные сервисы (TASK-003/009), `@ConfigurationProperties`
  без `@Value`.

---

## 2. Границы решения и что вне scope

Входит:

- `process-engine/src/main/**`:
  - `service/StepNormalizationService` (новый) — нормализация BPMN-модели;
  - `service/ProcessService` — хук нормализации в `deployProcess`;
  - `config/EngineDeployer` — **хук нормализации classpath-автодеплоя**
    (DEC-008 п.1: ресурс читается → нормализуется → деплоится);
  - `delegate/SampleAutoCompleteDelegate` — **УДАЛЯЕТСЯ** (§7.3, ADR-002);
  - `resources/bpmn/sample-process.bpmn` — **чистка**: removal
    `camunda:delegateExpression` у `sampleTask` (узел остаётся
    `serviceTask` — нормализуется при автодеплое);
  - `service/StepCompletionService` (новый) — «закончить шаг» (единая
    точка; корреляция по `id`);
  - `controller/ProcessController` — новый POST-эндпоинт;
  - `dto/ProcessStep` (новый, DEC-008 п.3), `dto/CompleteStepRequest`
    (новый), `dto/CompleteStepCommand` (новый — DTO входного Kafka-
    сообщения);
  - `exception/ProcessInstanceNotFoundException`,
    `exception/ActiveStepNotFoundException` (новые) +
    `exception/GlobalExceptionHandler` (+2 обработчика 404, +1 обработчик
    400 `MethodArgumentNotValidException`);
  - `kafka/StepCompletionConsumer` (новый);
  - `EngineProperties` (+`kafka.input-topic`), `application.yml`
    (consumer-блок + input-topic).
- `process-engine/src/test/**` (кроме `*IT.java`) — зона разработчика:
  - `delegate/NoOpTestDelegate` (новый, **test scope**) — no-op
    `JavaDelegate` для IT-ресурсов, деплоящих serviceTask напрямую через
    `RepositoryService` (обход нормализации) после удаления
    `SampleAutoCompleteDelegate` (R11);
  - обновление unit-тестов под изменённые конструкторы (`ProcessServiceTest`,
    `ProcessControllerTest`).
- `process-ui/frontend`: `ProcessEditorModal.tsx` (отмена клиентской
  блокировки), `utils/bpmnDiagram.ts` (удаление мёртвой функции).
- `process-gateway`: **без изменений** — маршрут `Path=/api/v1/processes/**`
  → `http://process-engine:8082` (order −1) уже покрывает новый путь.
- `process-model`: **без изменений** (NFR-03; §10.3).
- Зона тестировщика (`*IT.java`, `src/test/resources/it/**`): обновление
  демо-IT и IT-ресурсов (полный список — tasks.md T-07, §14 R3/R11).

Вне scope:

- аутентификация/авторизация, мультитенантность;
- более тонкая корреляция (несколько активных шагов с **одинаковым id** —
  завершается «первый», детерминированный выбор; остальные стратегии —
  вне scope);
- нормализация task-типов, кроме `serviceTask` (FR-01: serviceTask и
  userTask; `scriptTask` автозавершается как раньше, `sendTask` и прочие —
  как до TASK-012, R4);
- UI-функциональность сверх отмены блокировки (кнопка «закончить шаг» в
  UI — вне scope; завершение — REST/топик);
- метрики/alertering по новому консьюмеру (логи, §13);
- изменения `task-events`-контракта, `process-model`, gateway.

---

## 3. Механизм ожидания: кандидаты и выбор (ADR-001 — без изменений)

Требование: шаг входит, остаётся активным, «ждёт» внешнего сигнала,
перезапускаемо, без блокировки нитей, без «зависших» инстансов, без новых
внешних зависимостей (NFR-02).

| # | Кандидат | Как ждёт | Перезапуск | Зависимости | Вывод |
|---|---|---|---|---|---|
| (a) | Нормализация в `receiveTask` | waiting execution, `runtimeService.signal` | да | нет | Отклонён (рев. 1): две семантики завершения (`signal`/`complete`); receiveTask невидим как задача → FR-04/AC-04 слабее |
| (b) | External-task-паттерн | external task, fetch/complete | да | **новая** зависимость + fetch-цикл | Нарушает NFR-02; избыточно |
| (c) | **Нормализация в `userTask` + `taskService.complete`** | персистентная user-задача | да | Camunda API + имеющийся Kafka-клиент | **Выбран** |
| (d) | Ожидание внутри JavaDelegate (latch) | блокированная нить | **нет** | нет | Нарушает FR-05 по построению |

**Выбран (c)** — обоснование без изменений с рев. 1 (ADR-001):

1. Одна семантика завершения для всех типов шагов (DEC-001/002): обработчик
   не различает тип узла.
2. FR-04/AC-04 максимально сильно: ожидающий шаг = user-задача
   (`TaskService` + `STARTED` → «Задачи» UI).
3. FR-05 по построению: wait-state в H2; Kafka at-least-once + ручной ack.
4. NFR-02: новых зависимостей нет (`pom.xml` без изменений).
5. FR-02 бесплатно: глобальный parse-listener покрывает `parseUserTask`.

Изменение рев. 2 — не в механизме, а в **ключе корреляции**: «первый
активный ожидающий шаг» ищется по **`taskDefinitionKey` (= id узла)**,
а не по имени (ADR-005, рев. 2, DEC-008 п.2).

---

## 4. Компоненты и их ответственность

### 4.1 process-engine (main)

| Компонент | Ответственность | Изменения |
|---|---|---|
| `service/StepNormalizationService` (новый) | Нормализация BPMN-модели: каждый `serviceTask` → `userTask` (id, name, documentation; переключение flows и boundary-событий; camunda-реализации и extension-элементы узла не переносятся). Идемпотентна (модель без serviceTask → исходные байты без пересериализации). Parse-ошибка → `InvalidBpmnException` (400) | **новый** (T-01) |
| `service/ProcessService` | `deployProcess`: после `validateFile`, **до** `createDeployment()` — `normalize(bytes)`; деплоятся нормализованные байты под тем же именем ресурса. Остальные методы — без изменений | правка `deployProcess` (T-02) |
| `config/EngineDeployer` | classpath-автодеплой демо: **`bpmn/sample-process.bpmn` читается (bytes) → `StepNormalizationService.normalize` → `addInputStream("sample-process.bpmn", ...)`** (DEC-008 п.1, ADR-002 рев. 2); `enableDuplicateFiltering` сохранён (нормализованные байты детерминированы → повторный автодеплой при рестартах не создаёт дубли версий) | **правка** (T-02) |
| `delegate/SampleAutoCompleteDelegate` | no-op демо-делегат (DEC-016) | **УДАЛЯЕТСЯ** (T-02; §7.3) |
| `resources/bpmn/sample-process.bpmn` | демо-схема | **чистка**: removal `camunda:delegateExpression="${sampleAutoCompleteDelegate}"` у `sampleTask` + обновление комментариев (T-02); узел остаётся `serviceTask` (нормализуется при автодеплое) |
| `service/StepCompletionService` (новый) | Единая точка «закончить шаг» (ADR-005 рев. 2): валидация (blank `pi`/`step`/`step.id` → `IllegalArgumentException`); активный инстанс (`RuntimeService`); **первый активный ожидающий шаг по `taskDefinitionKey = step.id`** (`TaskService.createTaskQuery().processInstanceId(pi).taskDefinitionKey(step.id)`); мягкая сверка `step.name` с `task.getName()` (мismatch → WARN, не блокирует, §5.3); `taskService.complete(id)`; INFO/WARN-логи | **новый** (T-03) |
| `controller/ProcessController` | Тонкий: `POST /{processInstanceId}/steps/complete` → `StepCompletionService` → `204`. Остальные эндпоинты — без изменений | +1 метод (T-04) |
| `dto/ProcessStep` (новый) | `record(String id, String name)`: `id` — `@NotBlank @Size(max=255)` (activity id — ключ корреляции, DEC-008 п.2); `name` — опц., `@Size(max=512)` (информационный, §5.3); `@JsonIgnoreProperties(ignoreUnknown=true)` | **новый** (T-03) |
| `dto/CompleteStepRequest` (новый) | REST-тело: `record(ProcessStep step, String comment)`: `step` — `@NotNull @Valid`; `comment` — опц., `@Size(max=1000)`; неизвестные поля игнорируются | **новый** (T-03) |
| `dto/CompleteStepCommand` (новый) | Kafka-сообщение: `record(String processInstanceId, ProcessStep step, String comment)`; `processInstanceId` — `@NotBlank`; `step` — `@NotNull @Valid`; неизвестные поля игнорируются | **новый** (T-05) |
| `exception/**` | +`ProcessInstanceNotFoundException`, `+ActiveStepNotFoundException` (404); `GlobalExceptionHandler`: +2 обработчика 404 (рус. сообщения) + `MethodArgumentNotValidException` → 400 (`ApiError.fields`) | расширение (T-03) |
| `kafka/StepCompletionConsumer` (новый) | `@KafkaListener(topics = "${process-engine.kafka.input-topic}", groupId = "${spring.kafka.consumer.group-id}")`, ручной ack. Парсинг JSON → `CompleteStepCommand` → `StepCompletionService`. Semантика ack (ADR-003 рев. 2): успех → INFO + ack; «инстанса/шага нет» → WARN + ack; **невалидное сообщение** (parse-ошибка ИЛИ blank `processInstanceId`/`step`/`step.id`) → WARN + **не ack** (fail-fast, конвенция process-model) | **новый** (T-05) |
| `EngineProperties` | `Kafka`: +`inputTopic` (default `step-completions`) | +поле (T-05) |
| `config/ProcessEngineConfig`, parse-listener, `listener/**`, `kafka/KafkaTaskEventPublisher`, `event/**` | движок, события, продюсер | **без изменений** |

### 4.2 process-engine (test, зона разработчика)

| Компонент | Ответственность |
|---|---|
| `delegate/NoOpTestDelegate` (новый, **test scope**, `@Component("noOpTestDelegate")`) | no-op `JavaDelegate` для IT-ресурсов с serviceTask, деплояемыми **напрямую** через `RepositoryService` (обход нормализации) после удаления main-делегата (R11): сохраняет покрытие node-событий на «настоящих» serviceTask и валидность `camunda:class`/`delegateExpression` в обновлённых IT (T-02) |

### 4.3 process-ui/frontend

| Компонент | Изменения |
|---|---|
| `components/ProcessEditorModal.tsx` | `handleDeploy`: удалить шаг `findUnimplementedServiceTasks` и импорт; конвейер `saveXML` → `ensureExecutable` → `ensureHistoryTtl` → `File` → `uploadProcess` (T-06) |
| `utils/bpmnDiagram.ts` | удалить `findUnimplementedServiceTasks` (мёртвый код); остальное — без изменений (T-06) |

### 4.4 process-gateway / process-model — без изменений

- gateway: путь нового эндпоинта под префиксом `/api/v1/processes/` →
  существующий маршрут (order −1) — правки `gateway-routes.yml` не нужны.
- process-model: читает только `task-events` (CloudEvents); контракт
  событий, топик и группа не меняются; `step-completions`/группа
  `process-engine` с ним **не пересекаются** — нерегрессия по построению.

---

## 5. API-контракт

### 5.1 Новый эндпоинт «закончить шаг» (ADR-004, рев. 2)

`POST /api/v1/processes/{processInstanceId}/steps/complete`

- Тело (`CompleteStepRequest`):
  ```json
  {
    "step": { "id": "sampleTask", "name": "Sample auto task (demo)" },
    "comment": "опциональный комментарий"
  }
  ```
  `step` — DTO `ProcessStep` (DEC-008 п.3): `id` — **обязателен**
  (activity id из моделлера / `taskDefinitionKey`); `name` — **опционален**
  (§5.3).
- Успех: **204 No Content**.
- Ошибки (единый `ApiError`, рус. сообщения, без стектрейсов):

| Ситуация | Код |
|---|---|
| blank `{processInstanceId}` (path) | 400 |
| `step` отсутствует/null; `step.id` отсутствует/blank (Bean Validation `@Valid` → `MethodArgumentNotValidException`) | 400 (`ApiError.fields`) |
| тело не JSON / некорректная схема | 400 («Некорректное тело запроса») |
| активного инстанса с id нет | 404 (`ProcessInstanceNotFoundException`: «Активный инстанс процесса не найден: {id}») |
| инстанс активен, но активного ожидающего шага с `id` нет | 404 (`ActiveStepNotFoundException`: «Активный шаг с id «{id}» не найден в инстансе {pi}») |
| прочие ошибки движка | 500 (generic) |

### 5.2 Без изменений

`POST /api/v1/processes` (теперь 201 для любой схемы с serviceTask, AC-01),
`GET /api/v1/processes`, `GET /api/v1/processes/{key}/bpmn`,
`POST /api/v1/processes/{key}/start`, `DELETE /api/v1/processes/{key}`.

### 5.3 Роль `name` в DTO `ProcessStep` (выбор: опционален)

- **Корреляция — строго по `id`** (DEC-008 п.2): `id` обязателен
  (`@NotBlank`), это ключ поиска (`taskDefinitionKey`).
- **`name` — опционален** (`@Size(max=512)`, без `@NotBlank`). Обоснование:
  (1) внешняя система получает `name` из `STARTED` (`taskName`) и передаёт
  его «как есть» — но `name` не влияет на правильность завершения
  (ключ — `id`); обязательность добавила бы режим отказа (опечатка/изменение
  label → 400) без выигрыша в корректности; (2) мягкая сверка: если
  `name` передан и имя найденной задачи отличается → **WARN-лог**
  (диагностика рассинхрона версий), завершение **не блокируется**;
  (3) минимальная внешняя система может передать только `id`.
- `name` не персистится (логи: INFO — `processInstanceId`/`step.id`/
  `step.name`; `comment` — DEBUG).

### 5.4 Симметрия контрактов (DEC-008 п.4)

| «Шаг начат» — `task-events`, node-level `STARTED` (существующее, TASK-010/ADR-011) | «Закончить шаг» — `step-completions` / REST (новое) |
|---|---|
| `data.processInstanceId` | `processInstanceId` |
| `data.taskDefinitionKey` (= activity id) | `step.id` (= activity id / `taskDefinitionKey`) |
| `data.taskName` (= имя узла) | `step.name` (= имя узла / `taskName`) |

Внешняя система **эхо** извлекает `processInstanceId`/`taskDefinitionKey`/
`taskName` из `STARTED` и передаёт их обратно — без сопоставления имён/
реестров. Контракт `task-events` при этом **не меняется** (NFR-03).

---

## 6. Входной Kafka-топик (ADR-003, рев. 2)

- **Имя**: `step-completions` (default), `process-engine.kafka.input-topic`
  (+`EngineProperties.Kafka.inputTopic`). Выходной `task-events` — не
  трогается (DEC-003).
- **Формат** (plain JSON — команда, не CloudEvent; DEC-008 п.3):
  ```json
  {
    "processInstanceId": "12345",
    "step": { "id": "sampleTask", "name": "Sample auto task (demo)" },
    "comment": "..."
  }
  ```
  `comment` опционален; неизвестные поля игнорируются.
- **Конфигурация** (зеркало process-model):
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
- **Идемпотентность/дубли** (at-least-once, manual ack): дубль/устаревшее
  сообщение → «не найдено» → WARN + **ack**; crash между `complete` и ack →
  редоставка → идемпотентно; параллельные дубли на один шаг → один успевает,
  второй «не найдено» → WARN + ack; **невалидное сообщение** (parse-ошибка
  JSON / blank `processInstanceId` / blank `step` / blank `step.id`) → WARN
  + **не ack** (fail-fast; конвенция `TaskEventConsumer`).
- **Старт**: контейнер listener'а — фоновые retry-циклы, контекст не роняет
  (паттерн process-model); docker-compose — engine после health брокера.

---

## 7. Точка нормализации и `GET .../{key}/bpmn` (ADR-002, рев. 2)

### 7.1 Оба пути деплоя — один механизм

`StepNormalizationService` — единственный нормализатор; вызывают его
**обе** точки входа (DEC-008 п.1):

1. `ProcessService.deployProcess` (REST): после `validateFile`, до
   `createDeployment()` — `normalize(fileBytes)`;
2. `EngineDeployer` (classpath-автодеплой демо): байты
   `bpmn/sample-process.bpmn` → `normalize` → `addInputStream(
   "sample-process.bpmn", stream)` (имя ресурса сохранено;
   `enableDuplicateFiltering` — нормализованные байты детерминированы,
   повторный автодеплой при рестартах не плодит версии).

Прямые `RepositoryService.createDeployment` в IT — **не нормализуются**
(«внутренние» деплои; ресурсы IT контролирует тестировщик — R11).

**Преобразование узла** (без изменений с рев. 1): `serviceTask` → `userTask`
с тем же `id`; копируются `name`/`documentation`; переключаются
incoming/outgoing `sequenceFlow` и boundary-события (`attachedToRef`);
camunda-атрибуты реализации (`class`/`delegateExpression`/`expression`/
`type`) и extension-элементы узла **не переносятся**. Любой уровень
вложенности (процесс, subprocess).

### 7.2 `GET .../{key}/bpmn` — нормализованное XML (как в рев. 1)

Хранится ровно то, что исполняет движок (инвариант). Обоснование —
без изменений (ADR-002): штатный parse-listener не может переопределить
behavior; round-trip UI безопасен; пользователь видит реальное поведение.
**Рев. 2**: теперь это касается и `sampleProcess` — «Редактировать» демо
покажет `userTask` (id `sampleTask`, name сохранён) — intended (R10).
Повторный деплой демо-схемы (через UI edit) — idempotent (userTask'ов не
содержит serviceTask'ов).

### 7.3 `SampleAutoCompleteDelegate` и `sample-process.bpmn` (выбор: удалить)

**Выбор: удалить делегат из main и вычистить ресурс.** Обоснование:

1. Единственная производственная цель делегата — авто-завершение демо
   (DEC-016 TASK-008) — **отменена DEC-008** (демо ждёт «закончить шаг»).
   Класс без производственных вызовов = мёртвый код (критерии качества:
   нет мёртвого кода); `camunda:delegateExpression` в ресурсе, ссылающаяся
   на удалённый/неиспользуемый бин, вводит в заблуждение.
2. DEC-001: «вручную заданная реализация serviceTask не используется» —
   полное согласование: в системе нет ни одной «ручной» реализации шагов.
3. IT, ссылавшиеся на делегат, **всё равно** обновляются (демо-цепочки —
   R3; ресурсы с `delegateExpression` — R11): стоимость удаления не выше
   стоимости сохранения.
4. Для IT-ресурсов, деплоящих serviceTask напрямую (обход нормализации),
   вводится test-scope `NoOpTestDelegate` (§4.2) — покрытие node-событий
   на настоящих serviceTask и валидность `camunda:class`/
   `delegateExpression` в обновлённых IT сохраняются.

Последствия: `sampleTask` в демо — `userTask` после автодеплоя; демо
**больше не само-завершается** — «Запуск» `sampleProcess` в UI оставляет
процесс на шаге, ожидая «закончить шаг» (intended, DEC-008; зафиксировать
в delivery-report).

---

## 8. Модель данных, миграции, транзакционные границы

- **Миграций нет** (схема Camunda не меняется). Ожидающий шаг —
  `ACT_RU_TASK` + execution'ы в H2 → переживает рестарт (FR-05).
- **Транзакции**: `taskService.complete()` — своя транзакция движка;
  app-уровневый `@Transactional` не вводится (граница явная).
- `comment`/`step.name` не персистятся (логи).

---

## 9. Безопасность и разграничение доступа

- Аутентификация — вне scope. Секретов нет; `group-id` — env с default.
- Валидация: Bean Validation (`ProcessStep.id` `@NotBlank` — 400),
  path-параметры — в сервисе; JSON-консьюмер терпим к неизвестным полям,
  строг к обязательным (`processInstanceId`/`step.id` — blank → WARN +
  не ack; REST — 400).
- Ошибки наружу — без стектрейсов (существующий `GlobalExceptionHandler`).

---

## 10. Конфигурация и зависимости

### 10.1 `application.yml` (process-engine)

```yaml
spring:
  kafka:
    # producer — без изменений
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

- `process-engine/pom.xml`: **без изменений** (starter-kafka уже даёт
  consumer-автоконфигурацию).
- `process-ui/frontend/package.json`: **без изменений**.
- Новые внешние зависимости: **нет**.

### 10.3 process-model — нерегрессия (подтверждено)

Контракт `task-events`/`TaskEventPayload` не меняется (ни новых типов
событий, ни полей); `step-completions` потребляется только группой
`process-engine`. Изменения `process-model` не требуются.

---

## 11. Нефункциональные требования — как достигаются

| NFR | Механизм | Проверка |
|---|---|---|
| NFR-01 (`./mvnw -B verify` BUILD SUCCESS) | unit — dev (T-01..T-05), IT — tester (T-07/T-08) | TESTING: `./mvnw -B verify` |
| NFR-02 (зависимости — только имеющиеся) | §10.2: 0 новых | git diff `pom.xml`/`package.json` |
| NFR-03 (process-model не трогать) | §4.4/§10.3: 0 изменений | git diff `process-model/**`, `process-gateway/**` |
| NFR-04 (без секретов/PII; логи без PII) | §6/§13: идентификаторы (pi, step.id, step.name, topic/partition/offset); `comment` — DEBUG | review кода |
| NFR-05 (зоны записи; git) | зоны: dev — `src/main/**`, `src/test/**` (кроме `*IT.java`), `pom.xml`; fe — `process-ui/frontend/**`; tester — `*IT.java`, `src/test/resources/it/**` | git diff по зонам |

---

## 12. Критерии приёмки — способ проверки (рев. 2 по DEC-008)

| AC | Способ проверки |
|---|---|
| AC-01 (serviceTask без/с «чужой» реализацией деплоится, 201, стандартная реализация; **демо нормализуется**) | IT (T-07): (а) REST-деплой схем с serviceTask без/с реализацией → 201; `GET .../bpmn` → `userTask` (id/name сохранены, реализаций нет); старт → 202, инстанс на шаге. (б) **Демо**: после старта движка `GET /api/v1/processes/sampleProcess/bpmn` → `sampleTask` — `userTask`, без `delegateExpression`; `POST .../sampleProcess/start` → 202; инстанс **ожидает** (task с `taskDefinitionKey=sampleTask` активен) — само-завершения нет. Ручной (UI): serviceTask без реализации → 201 без клиентской ошибки |
| AC-02 (при входе в шаг — `STARTED` в `task-events` с идентификацией инстанса и шага) | IT: для нормализованного serviceTask и родного userTask — node-level `STARTED`: `data.processInstanceId`, `data.taskDefinitionKey` == id узла, `data.taskName` == имя (паттерн `GlobalNodeEventPublishingIT`) |
| AC-03 (сообщение **по id** во входном топике → завершение первого активного шага с этим `id`; процесс продолжается) | IT: publish `{"processInstanceId","step":{"id":"<nodeId>","name":"<name>"}}` в `step-completions` → `COMPLETED` узла, процесс доходит до `PROCESS_COMPLETED`; сообщение с **чужим** `id` → шаг не завершён (404-семантика: WARN + ack); дубль → без двойного эффекта |
| AC-04 (шаг активен во время ожидания — serviceTask- и userTask-шаги) | IT: в ожидании `taskService.createTaskQuery().processInstanceId(pi)`: задача существует, `getTaskDefinitionKey()` == id шага, `getName()` == имя (нормализованный serviceTask **и** родной userTask); UI «Задачи» — ручной (состояние == имя шага через `STARTED`) |
| AC-05 (перезапуск движка: ожидающий шаг переживает рестарт, завершается по топiku/REST) | IT (рестарт): две последовательные жизни контекста на одной БД (фикс. mem-URL, `DB_CLOSE_DELAY=-1`): контекст 1 — деплой (REST) + старт + ожидание → close; контекст 2 — шаг активен → завершение REST **и** (кейс 2) `step-completions` → `PROCESS_COMPLETED` |
| AC-06 (`./mvnw -B verify` BUILD SUCCESS; IT не регрессируют; build/tsc UI) | TESTING: `./mvnw -B verify`; `npm run build`, `npx tsc --noEmit`. **Ожидаемое следствие DEC-008/DEC-001 (не регрессия)** — обновляются: демо-IT (4 шт., R3) + IT-ресурсы с удалённым делегатом (R11) + 2 теста `ProcessTaskAttributesIT` (DEC-007). Прочие IT (`ProcessStartApiIT`, `ProcessBpmnAndDeleteApiIT`, `ProcessesApiIT`, не-демо-тесты `TaskNameInCloudEventIT`, `ManualNodeListenerNoDuplicateIT`-тест, process-model IT) — без изменений, зелёные |
| AC-07 (REST «закончить шаг» с `ProcessStep` = обработка топика; через gateway; 404/400) | IT: `POST /api/v1/processes/{pi}/steps/complete` (тело `{"step":{"id","name"}}`) → 204 + завершение (как топик); 404 — неизвестный pi; 404 — шага с `id` нет; 400 — `step` отсутствует / `step.id` blank / невалидное тело. Через gateway — ручной (Docker-стенд; маршрут без изменений) |

---

## 13. Наблюдаемость

- Логи (без PII/секретов): `StepCompletionService` — INFO «Шаг завершён:
  processInstanceId=..., stepId=..., stepName=...»; WARN «не найден
  инстанс/шаг»; WARN «mismatch name: передано X, у задачи Y» (§5.3);
  `comment` — DEBUG. `StepCompletionConsumer` — DEBUG приёма, WARN
  пропусков/невалидных сообщений. `ProcessService.deployProcess`/
  `EngineDeployer` — существующие INFO-логи + DEBUG «нормализовано N
  serviceTask-узла(ов)».
- Метрики: новые не вводятся; actuator `health`/`info` — без изменений.

---

## 14. Риски и снижение (рев. 2)

| # | Риск | Влияние | Снижение |
|---|---|---|---|
| R1 | Механика замены `serviceTask` → `userTask` модельным API (граничные случаи: subprocess, collaboration, boundary, multi-instance) | Неправильная схема → парсинг/искажённая топология | T-01: unit-тесты на каждый случай; fallback — ревизия дизайна |
| R2 | «Первый активный» при нескольких активных шагах с одинаковым `id` (параллельные ветки/цикл) | Неопределённость выбора | Вне scope; детерминированная сортировка по id задачи (T-03); AC-03 — одиночный случай |
| R3 | **Обновление демо-IT** (DEC-008): 4 IT запускали `sampleProcess` и ожидали само-завершения (`PROCESS_COMPLETED` без сигнала) — теперь демо-шаг ждёт «закончить шаг». **Полный список** (по коду): ① `GlobalNodeEventPublishingIT.sampleTaskPublishesNodeEventsExactlyOnce` (3 события без сигнала); ② `ProcessLifecycleEventsIT` (3 события: sampleTask STARTED/COMPLETED + PROCESS_COMPLETED); ③ `ProcessStartWithTaskIdIT` (старт с `taskId`, STARTED→COMPLETED→PROCESS_COMPLETED); ④ `TaskNameInCloudEventIT.nodeLevelEventsCarryTaskNameAndProcessCompletedIsNull` (демо: node-события + PROCESS_COMPLETED). **НЕ затрагиваются**: `ProcessStartApiIT` (только 202+pi), `ProcessBpmnAndDeleteApiIT.startProcessNotRegressed` (только 202) | `./mvnw -B verify` упадёт без обновлений | **Ожидаемое следствие DEC-008, не регрессия** (Q-ARCH-01 закрыт DEC-008): тестировщик в T-07 завершает демо-шаг внутри IT через новый механизм (REST `steps/complete` / топик `step-completions` / bean `StepCompletionService` — на усмотрение; REST/топик предпочтительны); ожидаемые наборы событий сохраняются (3 события после завершения) |
| R4 | Нормализация только `serviceTask`; `sendTask` без реализации не деплоится (400); extension-элементы/multi-instance serviceTask сбрасываются | Как до TASK-012 для sendTask | Ограничение зафиксировано (§2); при запросе — новая задача |
| R5 | Poison-сообщение во входном топике (невалидный JSON / blank id) → не ack → редоставки | Занятость partition (1 consumer) | Конвенция process-model (fail-fast + WARN); единственный потребитель — engine; per-сообщение диагностику по WARN-логам |
| R6 | Consumer-контейнер при недоступном брокере | Задержка/шум логов | Фоновые retry; контекст не роняется; docker-compose health-зависимость |
| R7 | userTask с `camunda:assignee`/candidate (UI, TASK-011) | — | Завершение по `taskDefinitionKey` + `complete` не зависят от assignee (unit T-03) |
| R8 | Узел без `name` — `step.name` просто не сверяется; корреляция по `id` не страдает (DEC-008 п.2 устранила проблему адресации без label из рев. 1) | — | Принято; `name` опционален (§5.3) |
| R9 | Поведение демо в UI: «Запуск» `sampleProcess` → процесс стоит на шаге (intended, DEC-008); пользователь, ожидающий авто-проход, может посчитать это поломкой | UX-ожидание | Фиксация в delivery-report + (опц.) заметка в UI-описании демо; при жалобе — вопрос через менеджера |
| R10 | `GET .../bpmn` для **демо** и пользовательских процессов — нормализованное XML (userTask вместо serviceTask) | Косметическое в «Редактировать» (label/id сохранены) | Обосновано ADR-002 (инвариант репозитория); round-trip — T-06/IT |
| R11 | **Удаление `SampleAutoCompleteDelegate`** ломает парсинг IT-ресурсов, ссылающихся на бин (обход нормализации, прямой деплой): `it/global-node-events-process.bpmn` (autoStepA/autoStepB — `${sampleAutoCompleteDelegate}`), `it/manual-node-listener-process.bpmn` (manualStepA/globalStepB), константы `DELEGATE_BEAN`/`DELEGATE_CLASS` в `ProcessTaskAttributesIT` | IT не стартуют (ENGINE-16004: бин не резолвится) | T-02 (dev): test-scope `NoOpTestDelegate` (`@Component("noOpTestDelegate")`); T-07 (tester): замена ссылки в ресурсах на `${noOpTestDelegate}`/FQCN — поведение авто-завершения этих процессов **сохраняется** (обход нормализации), тела тестов (⑤/⑥) не меняются; демо-часть обновляется отдельно (R3) |
| R12 | Корреляция по `id`: пользователь может изменить activity id в моделлере (id редактируется в свойств-панели) → старые сообщения «закончить шаг» с прежним id | Неактуальные сообщения → 404/WARN (инстанс старого id уже не найдётся либо не завершится) | Принято: id — стабильный ключ версии (BPMN-конвенция); бегущие инстансы коррелируются по id своей версии; документировано в delivery-report |

---

## 15. Трассировка требований

| Требование | Где | Задачи |
|---|---|---|
| FR-01 (единая реализация при деплое **любым путём**; ручная не используется; клиентская блокировка отменена) | §3/§7, ADR-001/002 (рев. 2) | T-01, T-02, T-06 |
| FR-02 (`STARTED` в `task-events` со `taskDefinitionKey`/`taskName`) | §3 п.5, §5.4, §12 AC-02 | T-07 |
| FR-03 (входной топик; завершение **по id**; процесс продолжается) | §6, ADR-003/005 (рев. 2) | T-03, T-05, T-07 |
| FR-04 (шаг активен во время ожидания) | §3 п.2, §12 AC-04 | T-07 |
| FR-05 (безопасность перезапуска) | §3 п.3, §6, §8 | T-03, T-05, T-07 |
| FR-06 (нет регрессий; демо-IT — ожидаемое следствие DEC-008) | §2/§4/§7.3, §14 R3/R9/R11 | T-07, T-08 |
| FR-07 (REST с `ProcessStep`; та же обработка; gateway) | §5, ADR-004/005 (рев. 2) | T-03, T-04, T-07 |
| DEC-008 п.1 (демо нормализуется; оба пути деплоя) | §7.1/§7.3, ADR-002 (рев. 2) | T-02, T-07 |
| DEC-008 п.2 (корреляция по id) | §5/§5.3, ADR-005 (рев. 2) | T-03, T-07 |
| DEC-008 п.3 (DTO `ProcessStep{id,name}`; контракт REST+Kafka) | §5.1/§6, ADR-003/004 (рев. 2) | T-03, T-04, T-05, T-07 |
| DEC-008 п.4 (симметрия контрактов) | §5.4 | T-07 (IT-фиксация в событиях) |
| NFR-01..05 | §10, §11 | T-01..T-08 |
| AC-01..07 | §12 | T-01..T-08 |

---

## 16. Открытые вопросы

- Вопросов нет. Q-ARCH-01 (демо) — **закрыт DEC-008** (п.1: демо
  нормализуется — пересмотр DEC-006); Q-ARCH-02 (обновление 2 тестов
  `ProcessTaskAttributesIT`) — **закрыт DEC-007** (подтверждено).
  Новые вопросы ревизией не порождены: выбор «`name` — опционален» и выбор
  «удалить `SampleAutoCompleteDelegate`» оформлены решениями с
  обоснованием (§5.3, §7.3) — при ином мнении пользователя — следующая
  итерация согласования.
