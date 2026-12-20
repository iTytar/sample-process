# Test-report: TASK-011, TESTING, rework round-02

- Роль: tester
- Дата: 2026-12-20
- Объект: rework TASK-011 — (1) фикс DEF-001 (DEC-007) в тестовой инфраструктуре
  `process-engine` IT, (2) подтверждение AC-01..06 без исключений, (3) подтверждение
  DEC-008 (frontend TTL-дефолт) на уровне движка.
- Входы: `test-plan.md` (round-02), `00-intake/decisions.md` (DEC-007, DEC-008),
  `03-testing/round-01/{defects.md, test-report.md, questions-to-manager.md}`
  (диагностика DEF-001), IT TASK-008/010/011 в `process-engine`,
  `KafkaTaskEventPublisher`/`EngineProperties`/`application(-test).yml` (чтение —
  как определяется имя топика: `process-engine.kafka.topic`).

## Вердикт

# **PASS**

- **AC-01..06 закрыты без исключений.**
- **DEF-001 — CLOSED**: изоляция embedded-Kafka-топиков выполнена только в зоне
  тестировщика (`*IT.java`); `src/main/**`, `pom.xml`, `process-ui/**` не тронуты.
- **`./mvnw -B verify` — полностью зелёный: BUILD SUCCESS, 3/3 последовательных
  прогона** (все 5 модулей: process-parent, process-ui (`npm ci` + `npm run build`),
  process-gateway, process-model, process-engine).
- **ProcessTaskAttributesIT — 7/7** (6 тестов round-01 + 1 новый DEC-008-тест).
- **DEC-008**: (а) деплой XML с `camunda:historyTimeToLive="30"` (формат/значение
  frontend-дефолта) успешно регистрируется — подтверждено всеми деплоями IT;
  (б) XML **без** TTL отклоняется движком (400 «Некорректный BPMN-файл»,
  ENGINE-12018) — зафиксировано новым IT-тестом.
- Открытых blocker/major — **нет**.

## Окружение и метод

- Linux, JDK 21, Maven Wrapper `./mvnw`, корень репозитория `sample-process`.
- Docker-стенд (process-gateway :8080, process-engine :8082, process-model :8081,
  process-kafka :9092) — **уже работал до начала проверки, не останавливался, не
  использовался** (IT — свои контексты, in-memory H2, in-JVM embedded Kafka).
- Рабочее дерево содержит незакоммиченные изменения TASK-009/010/011 (файлы
  `*IT.java` и часть `src/main` не в git) — база тестирования та же, что в round-01;
  коммиты — зона менеджера (в round-02 коммиты не делались).
- `pom.xml`: surefire (excludes `**/*IT`) + failsafe (includes `**/*IT`) — без
  изменений, вопросов нет.
- spring-kafka/spring-kafka-test **4.0.4** (пinned в `process-engine/pom.xml`):
  поведение `EmbeddedKafkaKraftBroker` подтверждено декомпиляцией
  (`start()` → `System.setProperty("spring.kafka.bootstrap-servers", <порт>)` +
  `System.setProperty("spring.embedded.kafka.brokers", <порт>)`; `destroy()` свойство
  **не** очищает/не восстанавливает) — механизм JVM-глобального «наследия»
  bootstrap-servers между контекстами один и тот же, что зафиксирован в round-01.

## Фикс DEF-001 — что именно изменено (только `*IT.java`, зона тестировщика)

**Механизм дефекта (round-01, повторно в сжатом виде):** все 5 embedded-IT-классов
делят **один** Spring-контекст (идентичные аннотации → один ключ кэша контекстов)
с одним embedded-брокером и одним H2; 4 не-embedded IT-класса делят **второй**
контекст со своим H2. Из-за JVM-`System.setProperty("spring.kafka.bootstrap-servers")`
в `@EmbeddedKafka` producer второго контекста публикует в тот же embedded-брокер,
топик `task-events`; независимые H2-счётчики порождают равные `processInstanceId`
(в round-01: 38 == 38); event-count-тесты читают общий топик и фильтруют только по pi
→ события чужого контекста попадают в выборку («Expected size: 3 but was: 6»).

**Выбранный фикс — изоляция топика по контексту (минимальный чистый фикс):**

| Файл (`process-engine/src/test/java/net/tyt/process/engine/it/`) | Изменение |
|---|---|
| `GlobalNodeEventPublishingIT.java` | `@EmbeddedKafka(partitions = 1, topics = {"task-events", "task-events-non-assert"})` (+javadoc) |
| `TaskNameInCloudEventIT.java` | то же; + фикс гонки чтения в `readAllTaskEvents` (DEF-002) |
| `ManualNodeListenerNoDuplicateIT.java` | то же (+javadoc) |
| `ProcessStartWithTaskIdIT.java` | то же (+javadoc) |
| `ProcessLifecycleEventsIT.java` | то же (+javadoc) |
| `ProcessTaskAttributesIT.java` | `@TestPropertySource(properties = "process-engine.kafka.topic=task-events-non-assert")` (+javadoc, +новый DEC-008-тест, +overload `bpmn(...)` c nullable-TTL) |
| `ProcessBpmnAndDeleteApiIT.java` | то же `@TestPropertySource` (+javadoc) |
| `ProcessesApiIT.java` | то же `@TestPropertySource` (+javadoc) |
| `ProcessStartApiIT.java` | то же `@TestPropertySource` (+javadoc) |

**Почему это устраняет DEF-001:**

1. Свойства `@TestPropertySource` имеют наивысший приоритет в тестовом окружении
   (выше system-properties) → publisher не-embedded-контекста читает
   `process-engine.kafka.topic=task-events-non-assert` независимо от порядка
   инициализации бин'ов и от состояния JVM-системных свойств.
2. События не-embedded-контекста (независимый H2-счётчик, «чужие» pi) уходят в
   `task-events-non-assert` — топик, который **не читает ни один тест**; в
   `task-events` они не попадают → столкновение равных pi между контекстами
   перестало иметь значение.
3. Топик `task-events-non-assert` **предсоздаётся** на embedded-брокере через
   `@EmbeddedKafka(topics=...)` (одинаково во всех 5 embedded-классах → они
   продолжают делить один контекст/брокер, как до фикса — без лишнего
   поднимания контекстов).
4. В embedded-контексте теперь один H2 на все event-count-тесты →
   `processInstanceId` внутри контекста уникальны (монотонный счётчик) →
   фильтрация по pi точна.
5. `src/main/**` не менялся (NFR-03 подтверждён): `KafkaTaskEventPublisher` уже
   публикует в `props.getKafka().getTopic()` (`process-engine.kafka.topic`,
   `EngineProperties`) — override свойством не требует production-кода.

**Дополнительно (DEF-002, выявлен при валидации фикса):** гонка чтения в
`TaskNameInCloudEventIT.readAllTaskEvents` — старое условие выхода
(`matching.size() < 2`) могло удовлетвориться node-level событиями
(`STARTED`+`TASK_CREATED`) того же инстанса раньше, чем асинхронно доставлялась
`TASK_COMPLETED` (доказательство — первый прогон r1: все 4 события опубликованы
в `task-events` в течение 11 мс, тест упал за 0,076 с). Условие выведено на
«увидены и `TASK_CREATED`, и `TASK_COMPLETED` данного pi». Гонка пре-екзистинг
(1 срыв в round-01 с тем же assertion) — не дефект продукта.

## Прогнанные команды (все из корня репозитория)

| # | Команда | Результат |
|---|---|---|
| 1 | `./mvnw -B -pl process-engine verify` (после фикса DEF-001, до фикса гонки) | 38 IT, **1 FAILURE**: `TaskNameInCloudEventIT.taskLevelEventsHaveNullTaskName` («Expected size: 1 but was: 0» — гонка чтения, см. DEF-002; `GlobalNodeEventPublishingIT` — уже зелёный: детерминированное столкновение pi устранено) |
| 2 | фикс `readAllTaskEvents` (DEF-002), `./mvnw -B -pl process-engine verify` | **38 IT, 0 Failures** — BUILD SUCCESS (unit 93 + IT 38) |
| 3 | `./mvnw -B verify` (полная, прогон 1) | **BUILD SUCCESS** — все 5 модулей (подробнее ниже) |
| 4 | `./mvnw -B verify` (прогон 2) | **BUILD SUCCESS** — идентично |
| 5 | `./mvnw -B verify` (прогон 3, финальный) | **BUILD SUCCESS** — идентично |

Итог по модулям (финальный прогон, `full-verify-r3`): process-parent ✅; process-ui ✅
(`npm ci` по lock + `npm run build` — vite, SUCCESS); process-gateway ✅ (1 unit +
2 IT); process-model ✅ (80 unit + 60 IT); process-engine ✅ (93 unit + 38 IT,
включая `ProcessTaskAttributesIT` 7/7).

## Результаты по AC (round-02)

| AC | Результат |
|---|---|
| AC-01 | **PASS** — `deployBpmnWithCamundaTaskAttributesAttributesPresentInLatestVersion`: 201; `GET .../bpmn` — все camunda-атрибуты в XML последней версии (XML несёт `camunda:historyTimeToLive="30"` — как генерирует frontend round-02) |
| AC-02 | **PASS** ×2 — delegateExpression: 201 + регистрация + применение движком (инстанс завершается, активных нет, история есть); camunda:class: 201 + регистрация в реестре |
| AC-03 | **PASS** — атрибуты в XML; задача: `assignee="jane"`, candidate user-links {joe, jack}, group-links {management, devops} |
| AC-04 | **PASS** — v1→v2: версия +1, новый deploymentId, `GET .../bpmn` — v2 (без v1), в реестре 2 версии, ресурс v1 содержит v1-атрибут |
| AC-05 | **PASS** — serviceTask без реализации → 400 «Некорректный BPMN-файл», определение не регистрируется (защита DEC-014 не регрессирует) |
| AC-06 | **PASS без исключений** — `./mvnw -B verify`: BUILD SUCCESS 3/3 прогона, все модули; `process-ui` (frontend round-02 c TTL-дефолтом) — `npm ci` + `npm run build` зелёные; все существующие IT (включая event-count-тесты TASK-010/TASK-008, падавшие по DEF-001) — зелёные; новые IT 7/7 |
| DEC-008 (а) | **PASS** — деплой XML с `camunda:historyTimeToLive="30"` (значением/форматом frontend-дефолта `DEFAULT_HISTORY_TIME_TO_LIVE`) успешно регистрируется (все 7 тестов IT) |
| DEC-008 (б) | **PASS** — `deployBpmnWithoutHistoryTimeToLiveRejectedWith400`: модель без TTL → 400 «Некорректный BPMN-файл» (в логе — ENGINE-12018: «...Deactivate the enforceTTL config to disable this check»), определение не регистрируется. Поведение enforceTTL, на которое опирается frontend-фикс, зафиксировано IT |
| DEF-001 | **CLOSED** — см. выше; воспроизведимость: до фикса — детерминированное падение (3/3, round-01), после — 3/3 полностью зелёных полных прогона |

## Запущено/остановлено

- **Запущено тестировщиком:** только Maven-сборки (`./mvnw ...`, 5 прогонов, все
  завершены). IT используют in-memory H2 и in-JVM embedded Kafka — остановлены
  по завершении test-прогона, осадков нет (embedded-брокеры пишут в
  `/tmp/kafka-*` — временные каталоги JVM, не ресурсы стенда).
- **Не запускалось:** Docker-контейнеры/сети/тома, dev-серверы, MCP-стенды,
  фоновые сервисы.
- **Временные файлы:** `/tmp/opencode/kt-check/` (декомпиляция spring-kafka-test)
  и логи прогонов (`engine-verify-r1/r2.log`, `full-verify-r1/r2/r3.log`) —
  **удалены** по завершении раунда (каталог проверен).
- **Предыдущее (НЕ моё, не останавливалось):** Docker-стенд process-gateway :8080,
  process-engine :8082, process-model :8081, process-kafka :9092 (работал до начала
  проверки) и MCP-контейнеры (ews-mcp, jira-mcp, confluence-mcp, mcp-atlassian,
  qdrant) — не мои ресурсы, оставлены в исходном состоянии. Итоговую очистку
  стенда подтверждает менеджер в DELIVERY.

## Риски / замечания для менеджера

- **Порядок исполнения IT** (failsafe, runOrder=filesystem): в фактических прогонах
  embedded-классы (G, M, P-L, P-StW) стартуют до не-embedded-классов (P-B, P-SA,
  P-TA, Pro) → producer не-embedded-контекста попадает на живой embedded-брокер
  (как и в round-01), топик `task-events-non-assert` там предсоздан. Если бы
  порядок был обратным, не-embedded-контекст публиковал бы в `task-events-non-assert`
  на Docker-Kafka (`localhost:9092`, yml-дефолт) — ни один тест этот топик не
  читает, на результат IT не влияет (изолированность обеспечена названием топика,
  а не выбором брокера).
- **DEF-002** (гонка чтения, minor, CLOSED в этом же раунде) — зафиксирован и
  устранён в `defects.md`; при будущих изменениях event-контракта (новые типы
  TASK_*-событий) условие выхода `readAllTaskEvents` стоит пересмотреть.
- Браузерная часть AC-01..05 — чек-лист DELIVERY (test-plan.md, пункты 1–7),
  без изменений от round-01 + новый пункт 7 (TTL-дефолт create/edit).
