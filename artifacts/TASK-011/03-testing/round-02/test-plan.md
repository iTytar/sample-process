# Test-plan: TASK-011, TESTING, rework round-02

- Роль: tester
- Дата: 2026-12-20
- Основание: DEC-007 (фикс DEF-001 — изоляция embedded-Kafka-топиков в IT, зона `*IT.java`),
  DEC-008 (frontend TTL-дефолт — подтверждение на уровне движка), rework-ТЗ менеджера.
- Предыдущий раунд: `03-testing/round-01` (PASS с исключением DEF-001).

## Раунд 02 — цели

1. **DEF-001 (DEC-007)**: устранить латентное перекрёстное смешивание Kafka-событий
   разных Spring-контекстов в failsafe-JVM `process-engine` — так, чтобы
   `./mvnw -B verify` был **полностью зелёным без исключений** (AC-06).
2. **ProcessTaskAttributesIT** — перевыполнить (теперь 7 тестов), подтвердить AC-01..05
   без регрессии после фикса DEF-001 и frontend round-02 (TTL-дефолт).
3. **DEC-008**: подтвердить на уровне движка (a) что XML с `camunda:historyTimeToLive`
   (что теперь гарантированно генерирует frontend) деплоится и регистрируется;
   (b) что XML **без** TTL отклоняется движком (enforceTTL) — новое IT-фиксирование
   поведения, на которое опирается frontend-фикс.
4. **Полный `./mvnw -B verify`** — BUILD SUCCESS во всех модулях, повторяемость
   (≥2-3 последовательных прогона — стандарт доказательности round-01).

## Матрица AC → тест → тип → что проверяем (round-02)

| AC | Тест | Тип | Что проверяем |
|---|---|---|---|
| AC-01 | `ProcessTaskAttributesIT.deployBpmnWithCamundaTaskAttributesAttributesPresentInLatestVersion` | integration (API+движок) | как в round-01; XML деплоя несёт `camunda:historyTimeToLive="30"` (конвенция = дефолт frontend `ensureHistoryTtl`) — деплой 201, атрибуты в XML последней версии |
| AC-02 | `deployServiceTaskWithDelegateExpressionSucceedsAndEngineExecutesIt`, `deployServiceTaskWithCamundaClassSucceedsAndDefinitionRegistered` | integration (API+движок) | как в round-01: 201 + регистрация; движок применяет реализацию |
| AC-03 | `startProcessWithUserTaskAttributesTaskCarriesAssigneeAndCandidates` | integration (API+движок) | как в round-01: assignee + candidate user/group-ссылки у созданной задачи |
| AC-04 | `redeploySameKeyWithChangedAttributeIncrementsVersionAndKeepsOldVersion` | integration (API+движок) | как в round-01: версия +1, последняя/старая версии |
| AC-05 | `deployServiceTaskWithoutImplementationRejectedWith400` | integration (API+движок) | как в round-01: 400 «Некорректный BPMN-файл», определение не регистрируется |
| AC-06 | полный `./mvnw -B verify` | build + все IT/e2e | **BUILD SUCCESS во всех 5 модулях без исключений**: unit (model 80, gateway, engine 93) + IT (model 60, gateway 3, engine 38) + `process-ui` (`npm ci` по lock + `npm run build` — frontend round-02 собирается); существующие IT TASK-008/009/010 не регрессируют (в т.ч. event-count-тесты, падавшие по DEF-001) |
| DEC-008 (а) | все 7 тестов `ProcessTaskAttributesIT` (XML с TTL=30) | integration (API+движок) | деплой XML с `camunda:historyTimeToLive` (формат/значение — как генерирует frontend round-02) успешно регистрируется |
| DEC-008 (б) | `ProcessTaskAttributesIT.deployBpmnWithoutHistoryTimeToLiveRejectedWith400` (**новый**) | integration (API+движок) | корректная модель **без** `camunda:historyTimeToLive` → движок отклоняет (ENGINE-12018 → ParseException → 400 «Некорректный BPMN-файл»), определение не регистрируется — поведение enforceTTL, на которое опирается frontend-дефолт |
| DEF-001 (фикс) | все 9 IT-классов `process-engine` (38 IT), полный `verify` | integration | после изоляции: event-count-тесты TASK-010 (`GlobalNodeEventPublishingIT` — «ровно 3/9/5 событий», `TaskNameInCloudEventIT` — ровно одно `TASK_COMPLETED`), TASK-008 (`ProcessStartWithTaskIdIT`, `ProcessLifecycleEventsIT`), `ManualNodeListenerNoDuplicateIT` — зелёные **независимо от H2-ID-счётчиков** других контекстов; полная сборка 3/3 прогона |

## Фикс DEF-001 — подход (детали в test-report.md)

Минимальный чистый фикс **только в зоне тестировщика** (`*IT.java`), без правок
`src/main`, `pom.xml`, `process-ui`:

- **5 embedded-IT-классов** (`GlobalNodeEventPublishingIT`, `TaskNameInCloudEventIT`,
  `ManualNodeListenerNoDuplicateIT`, `ProcessStartWithTaskIdIT`,
  `ProcessLifecycleEventsIT`): `@EmbeddedKafka(topics = {"task-events", "task-events-non-assert"})`
  — второй топик предсоздаётся на embedded-брокере.
- **4 не-embedded IT-класса** (`ProcessTaskAttributesIT`, `ProcessBpmnAndDeleteApiIT`,
  `ProcessesApiIT`, `ProcessStartApiIT`): `@TestPropertySource(properties =
  "process-engine.kafka.topic=task-events-non-assert")` — события их общего
  Spring-контекста (независимый H2-счётчик) уходят в отдельный топик, в общий
  embedded-топик `task-events` не попадают → равные `processInstanceId` двух
  контекстов не смешиваются в выборке event-count-тестов.
- **Гонка чтения** в `TaskNameInCloudEventIT.readAllTaskEvents` (латентная, проявилась
  при первом прогоне фикса; механизм — в defects.md DEF-002): условие выхода цикла
  чтения — «увидены и `TASK_CREATED`, и `TASK_COMPLETED` данного pi», а не «набрано
  2 события» (node-level события того же инстанса могли удовлетворить старое условие
  раньше, чем асинхронная доставка `TASK_COMPLETED` из буфера продюсера доберётся
  до брокера).

## Чек-лист DELIVERY (браузерная часть) — без изменений от round-01

Тот же чек-лист (test-plan round-01, пункты 1–6) + новый пункт:
7. **create (round-02, DEC-008):** новый процесс из пустой палитры без явного TTL →
   «Загрузить в систему» → 201 (frontend ставит `camunda:historyTimeToLive="30"`);
   edit существующего процесса с TTL=45 → после деплоя TTL=45 сохранён (не затёрт).
