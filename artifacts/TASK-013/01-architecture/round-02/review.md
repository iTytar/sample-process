# Review: TASK-013 — ARCHITECTURE_REVIEW, round-02

- Роль: architect
- Шаг: ARCHITECTURE_REVIEW (round-02, причина **DELIVERY_REWORK** — DEC-009;
  в раунд добавлено **DEC-010** — решение менеджера по Q-DEV-01, вариант B)
- Дата: 2026-12-20
- Основание: `00-intake/decisions.md` (DEC-009 — замечания DELIVERY
  round-01; DEC-010 — вариант B по Q-DEV-01), `04-delivery/round-01/
  delivery-report.md` (вердикт REWORK, формулировка дефекта),
  `01-architecture/design.md` (рев. 3 → **рев. 4** в рамках данного шага),
  ADR-001..006 + **ADR-007 (новый, DEC-010)**, `02-development/round-02/
  {plan,changes,self-check,questions-to-manager,step}.md|json`, код
  (working tree на коммите **7722f2f**): process-model
  `service/TaskEventService.java` + `TaskEventServiceTest.java`,
  process-engine `service/StepNormalizationService.java` +
  `StepNormalizationServiceTest.java` + `ProcessServiceTest.java`

## Вердикт

**APPROVED** — реализация соответствует design (рев. 3, дополненному
round-02) и DEC-009/DEC-010. Нарушений (violations), требующих REWORK,
нет. Диагностика разработчика (корневая причина B′: `PROCESS_COMPLETED`
не публикуется старыми определениями — process-level end-listener'а нет
в XML, глобального механизма нет) подтверждена сверкой кода движка
(единственный способ регистрации `ProcessCompletionListener` — вшитый
`camunda:executionListener` на `<process>`; глобальный parse-listener
TASK-010 — только node-level). Синхронизация design/ADR (рев. 4 +
ADR-007) выполнена в рамках данного шага (§7). IT не прогонялись —
TESTING round-02; **нерегрессия IT process-engine (TASK-012) —
ОБЯЗАТЕЛЬНА** (DEC-010, design §14 AC-06).

---

## 1. Покрытие требований

| Требование | Покрытие | Статус |
|---|---|---|
| **DEC-009 п.1** (robustness: `COMPLETED` без остаточного шага после `PROCESS_COMPLETED` не затирает «ЗАВЕРШЕНО») | `TaskEventService.applyProcessEvent` — **терминальный guard**: условие `previous.isPresent() && TaskProperties.STATE_ID_COMPLETED.equals(previous.get().getStateId()) && (COMPLETED \|\| PROCESS_COMPLETED)` (строки ~188–190); позиция — **после** дедуп-блока (~166–173), **до** `transitionFor`/`save`/резервной записи `pi`; no-op — без трекера, без append в историю, без `pi`, возврат `previous.get().toDto()` (в духе дедуп-early-return); DEBUG-лог пропуска. Unit: +4 кейса (§2.1) | ✅ |
| **DEC-009 п.2** (диагностика/репрод на стенде, фиксация порядка/контента событий) | self-check.md §2: репрод pi=2725 (4 node-события за 5 мс, `PROCESS_COMPLETED` в топике **отсутствует**), порядок строгий (1 партиция, offset'ы), WARN/drops нет; live-проверка no-op (§3.3, ретрансляция с новым eventId → DEBUG-пропуск, seq не вырос) | ✅ |
| **DEC-009 п.3** (операционно: редеплой старых определений, документация) | changes.md «Операционная фиксация»: редеплой через UI/API (GET/POST bpmn) — wait-state + (после DEC-010) гарантированный listener; демо Process_1 v3→v4 (self-check §3.2). Риск R15 зафиксирован | ✅ |
| **DEC-010** (вариант B: нормализатор гарантирует process-level `camunda:executionListener event="end"` `${processCompletionListener}` на каждом `<process>`) | `StepNormalizationService.normalize` → `ensureProcessCompletionListeners` (строки 120–141) + `hasProcessCompletionListener` (147–160); конвенция **сверена с `resources/bpmn/sample-process.bpmn`** (строки 8–11: тот же элемент, `event="end"`, `delegateExpression="${processCompletionListener}"`, process-level `extensionElements`, camunda-namespace через moddle); константы `PROCESS_COMPLETION_LISTENER`/`PROCESS_END_EVENT`; бин `@Component("processCompletionListener")` существует (`listener/ProcessCompletionListener.java`, публикует `PROCESS_COMPLETED` на "end") | ✅ |
| **DEC-010: идемпотентность** (нет дубля, чужие listener'ы не мешают) | `hasProcessCompletionListener` — поиск идентичного listener'а (`event` + `delegateExpression`) → `continue`; чужие (иное событие/выражение) не влияют; unit `doesNotDuplicateExistingProcessCompletionListener` (демо-схема: 1 listener + serviceTask → 1, нормализация intact) | ✅ |
| **DEC-010: обе точки деплоя** | `ProcessService.deployProcess` (L297) и `EngineDeployer.run` (L57) вызывают **общий** `normalize`; других `createDeployment` в main нет (grep по модулю) — в обоих файлах изменения не требуются | ✅ |
| **DEC-010: расширение семантики «исходные байты»** | `normalize`: early return `bpmnXml` при `serviceTasks.isEmpty() && listenersAdded == 0` (было: только «без serviceTask») — т.е. без serviceTask **и** со всеми listener'ами → исходные байты; unit `returnsOriginalBytesWithoutReserializationWhenNoServiceTaskAndListenerPresent` + `ProcessServiceTest.deployProcessDeploysOriginalBytesWhenNoServiceTaskAndListenerPresent` | ✅ |
| **DEC-010: процесс без id** | Цикл по `model.getModelElementsByType(Process.class)` — независим от id; moddle автогенерирует id при сериализации; unit `addsListenerToProcessWithoutId` (listener на обоих) | ✅ |
| **DEC-010: мультипроцессная модель** | Тот же цикл по всем `<process>`; unit `addsListenerToEachProcessInMultiProcessModel` (2 `<process>` → по 1) | ✅ |
| **DEC-010: NFR** (0 новых зависимостей) | Только moddle-API (`org.camunda.bpm.model.bpmn.*`, `instance.camunda.CamundaExecutionListener`) — существующая зависимость (TASK-012 уже использует `Bpmn`/`BpmnModelInstance`); `process-engine/pom.xml` — 0 изменений (по self-check §6/changes.md; в main-коде модуля других новых импортов нет) | ✅ |
| **DEC-009/DEC-010: не ломает существующее** | process-model: 19 прежних unit-кейсов `TaskEventServiceTest` без изменений (файл сверен: негативная граница `completedWithoutRemainingStillAppendsUndefinedWhenProcessNotDone` подтверждает — незавершённый процесс → `COMPLETED` без остаточного → по-прежнему append `{undefined, «НЕ ОПРЕДЕЛЕНО»}`); повторный `STARTED` после `{completed,…}` не блокируется (guard по типу события); process-engine: 9 прежних кейсов `StepNormalizationServiceTest` без изменений (т.ч. `serializationIsDeterministic` — повторная нормализация стабильна) | ✅ |
| **Остаточный двойной reorder** (поздний STARTED → поздний COMPLETED) | Guard не срабатывает (последнее состояние уже не «completed») → финал «НЕ ОПРЕДЕЛЕНО» — **принято как документированное ограничение** (changes.md «Ограничение», self-check §1, design §5.3/R14); вероятность низка (два последовательных нарушения порядка одной партиции); основная причина дефекта устранена DEC-010 | ✅ (принято) |
| NFR-02 (0 новых зависимостей) | git-заявление разработчика (self-check §6: `pom.xml` — 0 изменений) + сверка импортов (п. DEC-010 NFR выше) | ✅ (итоговое — TESTING round-02) |
| NFR-03 (gateway 0 изменений) | Зон: process-gateway — 0 изменений (self-check §6); DEC-010/DEC-009-маркеров в `process-gateway` нет (grep — только старые упоминания TASK-001) | ✅ |
| NFR-04 (контракт TASK-012) | REST/`task-events` наружу — без изменений; процесс-engine — **аддитивные** изменения механизма нормализации (изменение scope по DEC-010, ADR-007); **нерегрессия IT process-engine (TASK-012) — ОБЯЗАТЕЛЬНА** (TESTING round-02) | ✅ (IT — TESTING round-02) |
| NFR-05 (зоны) | round-02: только process-model (main+test, без `*IT.java`) + process-engine (main+test, без `*IT.java`) + артефакты (по заявлению self-check §6; working tree 5 файлов сверен с описанием hunk'ов — чужих правок в них нет); process-ui/process-gateway/pom — 0 (§5) | ✅ (см. наблюдение §5.1) |
| AC-06 (нерегрессия, уточнён рев. 4) | diff `process-gateway/**` — пуст; diff `process-engine/**` — только 3 файла DEC-010; IT process-engine (TASK-012) — без изменений, **зелёные — обязательно** (TESTING round-02); IT process-model — по TESTING round-02 | ✅ (IT — TESTING round-02) |

---

## 2. Проверка по компонентам (детали)

### 2.1 DEC-009 — `TaskEventService` (process-model) — ✅

- **Условие guard'а** — корректно: маркер «последняя запись append-only
  истории `stateId == "completed"`» (`findFirstByTaskIdOrderBySeqDesc`,
  строки 160–161; константа `TaskProperties.STATE_ID_COMPLETED =
  "completed"`); типы — ровно `COMPLETED` и `PROCESS_COMPLETED`.
  Обоснование маркера (без новой сущности; `clearProcess(pi)` уже
  выполнен при `PROCESS_COMPLETED` → остаточного активного шага быть не
  может, задача ↔ процесс 1:1; чтение в той же транзакции) — принято
  (changes.md «Правило state-машины», design §5.3).
- **Позиция** — после дедуп-блока (дедуп по `sourceEventId` остаётся
  первой линией), до `transitionFor`, `stateRepository.save`, резервной
  записи `pi` — no-op без **каких-либо** записей; возврат — DTO последней
  записи (согласованно с дедуп-early-return).
- **Не ломает state-машину**: негативная граница покрыта unit'ом
  (`completedWithoutRemainingStillAppendsUndefinedWhenProcessNotDone`);
  `STARTED`/`TASK_*` после `{completed,…}` не блокируются (новый запуск
  проходит); повторный `PUT /state` — без изменений.
- **Unit**: `TaskEventServiceTest` — 23 кейса (19 прежних без изменений +
  4 новых): ① `completedAfterProcessCompletedIsNoOpAndKeepsDone`
  (`verifyNoInteractions(processStepService)`, `never save`, DTO
  `{completed, «ЗАВЕРШЕНО»}`, seq прежний); ②
  `completedWithoutKeyAfterProcessCompletedIsNoOp`; ③
  `processCompletedRedeliveryWithNewEventIdIsNoOp` (новый eventId —
  дедуп не срабатывает, guard ловит); ④ негативная граница.
- **Ограничение** (принято, R14): двойной reorder — поздний `STARTED`
  (записал шаг поверх «ЗАВЕРШЕНО»), затем поздний `COMPLETED` того шага
  — guard не сработает → «НЕ ОПРЕДЕЛЕНО». Документировано в changes.md,
  self-check §1, design §5.3/R14.

### 2.2 DEC-010 — `StepNormalizationService` (process-engine) — ✅

- **Конвенция**: элемент/атрибуты/namespace — идентичны
  `sample-process.bpmn` (сверено, строки 8–11); порядок атрибутов в
  сериализованном XML moddle-формат — семантически идентичен (подтверждено
  на стенде, self-check §4: `camunda:executionListener
  delegateExpression="${processCompletionListener}" event="end"`).
- **Идемпотентность**: без дубля при идентичном listener'е (unit ②);
  чужие listener'ы не мешают (javadoc + логика `hasProcessCompletionListener`
  — поиск именно идентичного).
- **Обе точки деплоя**: общая `normalize` (ProcessService L297,
  EngineDeployer L57); других `createDeployment` в main нет.
- **Байтовая идемпотентность расширена**: `serviceTasks.isEmpty() &&
  listenersAdded == 0` → исходные байты (unit в
  `StepNormalizationServiceTest` + `ProcessServiceTest`); при наличии
  serviceTask **или** отсутствии listener'а — пересериализация
  (`ensuresListenerEvenWithoutServiceTask` — `isNotSameAs`).
- **Процесс без id** / **мультипроцессная модель** — unit ⑤/④
  (`addsListenerToProcessWithoutId`, `addsListenerToEachProcessInMultiProcessModel`).
- **DEBUG-лог** со счётчиком добавленных listener'ов (без PII) —
  наблюдаемость ADR-007.
- **Unit**: `StepNormalizationServiceTest` — 14 кейсов (9 прежних + 5
  DEC-010; 1 идемпотентный расширен: `...WhenNoServiceTaskAndListenerPresent`);
  `ProcessServiceTest` — 29 кейсов (1 дополнен вшитым listener'ом —
  идемпотентный путь `deployProcess` при DEC-010).

### 2.3 Демо на стенде (developer, self-check.md) — принято

Репрод дефекта (pi=2725, ДО фикса): «НЕ ОПРЕДЕЛЕНО» seq=5,
`PROCESS_COMPLETED` отсутствует. Контроль (pi=2731): «ЗАВЕРШЕНО».
Операционный редеплой Process_1 v3→v4 (pi=2741): старт → шаг ждёт →
2×200 → «ЗАВЕРШЕНО» seq=6. **Демо DEC-010** (`demoProcess` v1,
deploymentId 2801, **без listener'ов в XML**, `grep -c executionListener
= 0`): движок при деплое добавил listener (DEBUG «добавлено … = 1») →
pi=2804: старт → шаг ждёт → 2×200 → движок опубликовал
`PROCESS_COMPLETED` → «ЗАВЕРШЕНО» seq=6. Идемпотентность classpath-
пути: автодеплой `sample-process.bpmn` — «добавлено … = 0» (демо-схема
не продублирована). Live-проверка no-op (ретрансляция COMPLETED с новым
eventId → DEBUG-пропуск, seq не вырос).

---

## 3. Сборка и unit-тесты

| Команда (self-check.md §1) | Результат | Сверка |
|---|---|---|
| `./mvnw -B -pl process-engine -am test` | BUILD SUCCESS, **141/141** | Число методов: `StepNormalizationServiceTest` — 14 `@Test`, `ProcessServiceTest` — 29 `@Test` — совпадает с заявлением |
| `./mvnw -B -pl process-model -am test` | BUILD SUCCESS, **147/147** | `TaskEventServiceTest` — 23 `@Test` (19+4) — совпадает |
| полный `./mvnw -B verify` (IT) | **не запускался** | По заданию раунда IT — за тестировщиком (TESTING round-02); `*IT.java`/`src/test/resources/it/**` не тронуты (self-check §6) — ожидаемо |

Повторный прогон unit + IT — TESTING round-02 (итоговое).

---

## 4. Синхронизация design/ADR (выполнена в рамках данного шага)

- `design.md` — **рев. 4** (2026-12-20, основание DEC-009 + DEC-010;
  статус SYNCED): история ревизий +4; §2 — process-engine **в scope**
  (из «0 изменений», ADR-007); §3 — новый пункт «Гарантия
  `PROCESS_COMPLETED` для любого деплоя»; §4.3 — таблица
  `StepNormalizationService`; §5.3 — строка «терминальный guard» +
  правило (позиция, маркер, обоснование, не ломает штатные переходы,
  ограничение R14); §8 — пункт терминального guard'а; §13 — NFR-04
  (engine — аддитивные изменения, **IT-нерегрессия ОБЯЗАТЕЛЬНА**); §14 —
  AC-06 уточнён (diff engine — только 3 файла DEC-010; gateway — пуст;
  IT process-engine TASK-012 — без изменений, зелёные — обязательно);
  §15 — +R14 (двойной reorder, принят), +R15 (редеплой старых
  определений), +R16 (новые версии при редеплое); §16 — строки DEC-009/
  DEC-010.
- **ADR-007 (новый)**: «гарантия process-level завершающего listener'а в
  нормализации деплоя (DEC-010)» — контекст (системный пробел, B′),
  варианты (A — глобальный parse-listener — отклонён; B — принят; C —
  обходной — отклонён), решение (6 пунктов), последствия (scope,
  IT-нерегрессия, расширение TASK-012 ADR-002, R14–R16,
  наблюдаемость). Выбор «новый ADR-007» вместо правки ADR-002
  обоснован: ADR-002 (TASK-013) — о JPA-трекере активного шага
  process-model, тема не совпадает; процессный механизм движка —
  самостоятельное решение.
- ADR-001..006 — без изменений (суперседирующих правок нет).

---

## 5. Зоны и git

- **Зон round-02 (по заявлению self-check §6 + changes.md «Git-статус»)**:
  только 5 кодовых файлов (process-model main+test, process-engine
  main+2 test) + артефакты `02-development/round-02/**`; коммит
  **7722f2f** — явный список путей; чужие незакоммиченные изменения
  working tree (TASK-009/010, `.gitignore`, `opencode.jsonc`,
  `.opencode/**`, process-engine/** кроме трёх файлов DEC-010) — не
  включены.
- **Сверка architect'ом (working tree)**: 5 кодовых файлов — только
  заявленные hunk'и (guard + javadoc; ensureProcessCompletionListeners/
  hasProcessCompletionListener + константы + javadoc; +4/+5 unit-кейсов,
  2 адаптированных кейса); `*IT.java` не тронуты; DEC-009/010-маркеров в
  `process-ui`/`process-gateway` нет (grep — упоминания других задач).
- `process-ui/**`, `process-gateway/**`, `pom.xml` (root/model/engine) —
  **0 изменений** (заявление + отсутствие маркеров).
- `manifest.json`/`history.md` — за менеджером (зона менеджера) —
  обновить при переходе шага.

---

## 6. Наблюдения (не блокирующие)

1. **Ограничение инструмента роли**: shell у architect запрещён
   permissions — `git show 7722f2f` и `mvn test` не выполнялись; зоны и
   сборка верифицированы по (а) declared-явному списку путей разработчика
   и (б) сверке кода working tree с описанием hunk'ов. **Рекомендация
   менеджеру**: при переходе шага зафиксировать `git show --stat
   7722f2f` в `manifest.json`.
2. **Guard не проверяет `pi` в событии**: при последнем состоянии
   `completed` блокирует `COMPLETED` с любым `pi` — корректно для модели
   «задача ↔ процесс 1:1» (свежий запуск сначала шлёт `STARTED`, меняя
   последнее состояние; stray-событие старого инстанса блокируется
   правильно). Фиксируется как принятое поведение.
3. **Ручной `PUT /state` с `id="completed"`** тоже активирует guard
   (последнее состояние — «completed») — семантически допустимо
   (ручная терминальная метка); фиксируется как наблюдение.
4. **Данные стенда** (`.data/`: Process_1 v4, `demoProcess` v1,
   задачи/pi 2725/2731/2741/2804, Kafka-сообщения) — сохранены по
   конвенции (DEC-001 стенда); Jib-образы process-model (DEC-009) и
   process-engine (DEC-010) оставлены в daemon — **артефакты для
   TESTING round-02** (нужны для IT/ручных проверок); стенд остановлен
   `docker compose down`, `/tmp/opencode/task013/` удалено.
5. **`sampleProcess` v10 в H2 движка — пользовательская модификация**
   (extra plain-узел `test_id`), а не classpath-демо — учесть при ручных
   проверках TESTING/DELIVERY (риск self-check round-02).

---

## 7. Отклонения от design

Нарушений, требующих REWORK, **нет**. Осознанные отклонения/расширения —
только зафиксированные решениями: расширение scope на process-engine
(DEC-010, ADR-007) и принятый остаточный двойной reorder (R14).

---

## 8. Следующий шаг

**TESTING (round-02)** — tester: полный `./mvnw -B verify`:
- IT process-model: существующие (64/64 round-01) + **новый кейс
  no-op после `PROCESS_COMPLETED`** (терминальный guard, DEC-009);
  ручной сценарий — по **отредеплоенным** процессам (R15);
- **IT process-engine (TASK-012) — нерегрессия ОБЯЗАТЕЛЬНА** (DEC-010:
  кейсы нормализации/деплоя зелёные без изменений);
- AC-01..AC-06 по design §14 (AC-06 — в обновлённой формулировке рев. 4).
