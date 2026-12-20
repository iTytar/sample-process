# Test report: TASK-010 — TESTING, round-05

- Задача: **TASK-010** (имя шага в событии движка node-level; глобальная публикация — ADR-013)
- Шаг: 03-testing, **round-05** (проверка фикса **двойной публикации** node-событий —
  developer round-05, риск №6 ADR-013 / DEC-013)
- Роль: tester
- Дата: 2026-12-06
- Вердикт: **PASS**

## Окружение

- Java 21+ (сборка на Java 25.0.3, проектный `java.version` — 21), Maven Wrapper
  (`./mvnw`), Spring Boot 4.x / Spring 7.x, Camunda 7.24.0 (standalone-ядро,
  `SpringProcessEngineConfiguration`), Kafka 4.1.2 (`@EmbeddedKafka`), H2 (in-memory).
- ОС: Linux. `@ActiveProfiles("test")`. Testcontainers не требуется (дизайн —
  `@EmbeddedKafka`).
- Тестовые фреймворки: JUnit 5, AssertJ, Spring Boot Test, Mockito.

## Прогнанные команды

```bash
./mvnw -B verify
```

- Результат: **BUILD SUCCESS** (Reactor: `process-parent`, `process-ui`,
  `process-gateway`, `process-model`, `process-engine` — все SUCCESS).
- Полное время: ~2 мин 21 с; Fail 0 / Error 0 / Skip 0.

## Сводка тестов (unit + IT по модулям, из surefire/failsafe-отчётов)

| Модуль | Unit (surefire) | IT (failsafe) | Fail | Err | Skip |
|---|---|---|---|---|---|
| process-engine | 95 | **31** | 0 | 0 | 0 |
| process-model | 81 | 60 | 0 | 0 | 0 |
| process-gateway | 1 | 2 | 0 | 0 | 0 |

> Unit process-engine: **95** (без изменений от round-04; round-05 — только новые
> `*IT.java`, unit не менял).
> IT process-engine: **30 → 31** (+1 новый `ManualNodeListenerNoDuplicateIT`).
> process-model / process-gateway — без изменений (не-регресс). `process-ui` —
> фронтенд-модуль (npm-сборка), JUnit-тестов не имеет, Reactor SUCCESS.

## 1. Сквозное «ровно один» (ключевая проверка фикса round-05) ✅

**Цель задачи:** процесс, где на одном task-узле **вручную** прописан
`camunda:executionListener delegateExpression="${taskEventPublishingListener}"`
(имитация остатка во внешне задеплоенной модели — причина дублей `diagnostics.md` §5,
риск №6 ADR-013), а на другом — **не прописан**. Проверить, что оба узла публикуют
node-события `STARTED`/`COMPLETED` **ровно один раз** (итоговый счётчик одинаковых
событий на узел == 1).

**Тест:** `process-engine/src/test/java/net/tyt/process/engine/it/ManualNodeListenerNoDuplicateIT.java`
(новый, **PASS**), ресурс `process-engine/src/test/resources/it/manual-node-listener-process.bpmn`
(новый). Сценарий `itManualNodeListenerProcess`:
`start → manualStepA (serviceTask, РУЧНОЙ node-listener) → globalStepB (serviceTask,
БЕЗ ручного) → end`.

Результат теста (`mvn`-фрагмент): `Tests run: 1, Failures: 0, Errors: 0` —
`in net.tyt.process.engine.it.ManualNodeListenerNoDuplicateIT`.

Подтверждение:
- **`manualStepA` (с ручным node-listener'ом)** — `STARTED` и `COMPLETED` приходят
  **ровно по одному** (счётчик == 1). Глобальный
  `GlobalActivityNodeEventPublishingBpmnParseListener` **распознал** ручного
  публикующего слушателя (по тождеству / delegate-выражению `${taskEventPublishingListener}`)
  и **не добавил** свой слушатель → дубля нет. **Ровно одно событие на узел — подтверждено.**
- **`globalStepB` (без ручного node-listener'а)** — `STARTED`/`COMPLETED` приходят
  **ровно по одному** (глобальная автопростановка, DEC-010). **Ровно одно событие на
  узел — подтверждено.**
- Для обоих узлов `data.taskName == имя узла` (`Manual step A` / `Global step B`) и
  `data.taskDefinitionKey == key` узла.
- Полный набор событий процесса == **5** (2 узла × (STARTED+COMPLETED) +
  `PROCESS_COMPLETED`), `PROCESS_COMPLETED` — единственный, `data.taskName == null`
  (DEC-003).

> Это **прямое подтверждение** фикса round-05 (риск №6 ADR-013): при наличии ручного
> node-listener'а узел публикует ровно один раз, а не дважды.

## 2. Полная сборка / не-регресс ✅

`./mvnw -B verify` → **BUILD SUCCESS**, все модули; unit + IT без Fail/Err/Skip.
Фикс round-05 (изменение только helper-детекции в `GlobalActivityNodeEventPublishingBpmnParseListener`)
**не сломал сборку и не дал регресса**: существующие IT движка
(`GlobalNodeEventPublishingIT` — `sampleTask` ровно один раз, `TaskNameInCloudEventIT`,
`ProcessLifecycleEventsIT`, `ProcessBpmnAndDeleteApiIT`, API IT) и model
(`TaskEventConsumerIT`, `TaskApiIT`, `TaskListIT`, ...) зелёные.

Отдельно подтверждён регресс-сценарий **T-15/не-регресс**: репо-модель
`sample-process.bpmn` (без ручных node-listener'ов) → `sampleTask`/`setTaskStatus`
публикуют node-события ровно один раз (`GlobalNodeEventPublishingIT`, 2 теста, PASS).

## Матрица покрытия критериев приёмки

| Критерий / требование | Подтверждён | Как |
|---|---|---|
| Риск №6 ADR-013 (round-05 фикс) — «ровно один» с ручным node-listener'ом | ✅ | `ManualNodeListenerNoDuplicateIT#manualAndGlobalNodesPublishExactlyOnce` (PASS): `manualStepA`/`globalStepB` — ровно по одному `STARTED`/`COMPLETED` |
| Сквозное «ровно одно событие на узел» (счётчик == 1) | ✅ | Тест выше: 2 узла × 2 события + 1 PROCESS_COMPLETED == 5; `assertExactlyOneNodeEvent` для каждого узла/типа |
| Не-регресс: `sampleTask` публикует ровно один раз (T-15) | ✅ | `GlobalNodeEventPublishingIT` (2 теста, PASS) + полный `verify` |
| AC-01 | ✅ | не-регресс (unit, подтверждено round-04; контракт не изменён) |
| AC-02 | ✅ | `TaskNameInCloudEventIT` + `GlobalNodeEventPublishingIT` (не-регресс) |
| AC-03 | ✅ | `TaskEventConsumerIT` (model, 14 тестов, PASS) — не-регресс |
| AC-04 | ✅ | `./mvnw -B verify` — BUILD SUCCESS (unit + IT, без регресса) |
| AC-05 | ✅ | не-регресс: `TaskEventConsumerIT`, контракт/обратная совместимость не изменены |
| NFR-01 | ✅ | `./mvnw -B verify` — BUILD SUCCESS |
| NFR-05 | ✅ | см. §Зоны ниже |

## Зоны NFR-05

Изменения **в раунде round-05**:

- `process-engine/src/main/java/net/tyt/process/engine/config/GlobalActivityNodeEventPublishingBpmnParseListener.java`
  — фикс helper-детекции (developer round-05).
- `process-engine/src/test/java/net/tyt/process/engine/config/GlobalActivityNodeEventPublishingBpmnParseListenerTest.java`
  — +5 unit-тестов (developer).
- `process-engine/src/test/java/net/tyt/process/engine/it/ManualNodeListenerNoDuplicateIT.java`
  — **новый** IT (tester, round-05).
- `process-engine/src/test/resources/it/manual-node-listener-process.bpmn`
  — **новый** тест-BPMN (tester, round-05).
- `artifacts/TASK-010/03-testing/round-05/**` — настоящий отчёт.

Проверка `git status` / `git diff --name-only` (раунд round-05):

- `pom.xml` — **без изменений** (пустой `git status`). ✅
- `process-gateway` — **без изменений** (пустой `git status`). ✅
- `process-ui/**` — изменения присутствуют в рабочем дереве, но это **внешние правки
  TASK-009** (frontend), зафиксированы в предыдущих раундах; к round-05 ТASK-010
  отношения не имеют.
- `process-model/**` — изменения от **предыдущих** раундов ТASK-010
  (лог-фикс round-04 и др.), в round-05 не затрагивались.
- `docker-compose.yml` — изменён ранее (лог-настройка devops, round-03/04), не в round-05.

**Вывод: NFR-05 соблюдён** — в round-05 изменены только `process-engine`
(main parse-listener + config unit-тест — developer, `*IT.java` + тест-BPMN — tester)
и `artifacts/TASK-010/**`; `process-gateway`, `process-model`, `process-ui`, `pom.xml` —
не затронуты данным раундом.

## Риски / ограничения

1. **Сквозной контроль «ровно один» выполнен на движке через KV-потребитель Kafka**
   (`@EmbeddedKafka`), без полного «движок → Kafka → модель» E2E (модули — отдельные
   Spring Boot-приложения). Это консистентно с методологией предыдущих раундов
   (AC-04 подтверждался парой complementary IT). Критерий дублей локализован в движке,
   где и происходит публикация — контроль корректен для подтверждения «ровно один».
2. **Benign Kafka-лог при shutdown встроенного брокера** (`NoSuchFileException
   .../__cluster_metadata-0/....snapshot` при корректной остановке `@EmbeddedKafka`).
   Все тесты прошли (Fail/Err 0), `BUILD SUCCESS`; на результат продукта не влияет.
   Зафиксировано в `defects.md` как инфраструктурная запись, не дефект.
3. **Дубликат устраняется только при передеплое модели с остатком ручного
   node-listener'а.** Фикс распознаёт ручного публикующего слушателя и не добавляет
   глобальный; сквозной сценарий восстановлен через тест-BPMN с ручным node-listener'ом.
   Для фактически задеплоенной ранее `user-v5-process.bpmn` потребуется передеплой/вычистка
   (рекомендация developer/devops); это ограничение окружения, а не дефект фикса.
4. **Эвристика по имени бина** (детект ручного слушателя по тексту delegate-выражения
   при совпадении с константой `taskEventPublishingListener`). Устойчиво, пока ручной
   слушатель ссылается на бин напрямую (`delegateExpression="${taskEventPublishingListener}"`);
   экзотический вариант через метод (`expression="${taskEventPublishingListener.notify}"`)
   не распознаётся — задокументировано в `review.md` round-04 (замечание №2, не блокирует).

## Дефекты

Открытых дефектов (`blocker`/`major`/`minor`) — **нет** (см. `defects.md`):
`ManualNodeListenerNoDuplicateIT` подтверждает корректность фикса; дублей на узле
нет; сборка зелёная; регресса нет.

## Вердикт

Фикс round-05 (двойная публикация node-событий, риск №6 ADR-013) **корректен**:
интеграционный тест `ManualNodeListenerNoDuplicateIT` подтверждает сквозное «ровно один» —
и узел с ручным `camunda:executionListener`, и узел без него публикуют node-level
`STARTED`/`COMPLETED` **ровно один раз** (счётчик одинаковых событий на узел == 1).
Полная сборка `./mvnw -B verify` — **BUILD SUCCESS** (unit + IT, без регресса);
все критерии `AC-01..05` и `NFR-01` подтверждены; `NFR-05` соблюдён; открытых
`blocker`/`major` нет. **Вердикт: PASS.**
