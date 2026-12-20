# Review: TASK-013 — ARCHITECTURE_REVIEW, round-03

- Роль: architect
- Шаг: ARCHITECTURE_REVIEW (round-03, причина **DELIVERY_REWORK** —
  DEC-011, итерация 2/3; следующая DELIVERY-итерация round-03 —
  финальная)
- Дата: 2026-12-20
- Основание: `00-intake/decisions.md` (DEC-011), `04-delivery/round-02/
  delivery-report.md` (вердикт REWORK: «каждый шаг должен останавливаться
  и ожидать продолжения по клику на состояние»), `01-architecture/
  design.md` (**рев. 5**), **ADR-008** (перечень типов, граничные
  случаи), `tasks.md` (блок Round-03: T-09/T-10/T-11),
  `02-development/round-03/{plan,changes,self-check,questions-to-
  manager,step}.md|json`, код (working tree на коммите **fde48b5**):
  `process-engine/src/main/.../service/StepNormalizationService.java`,
  `process-engine/src/test/.../service/StepNormalizationServiceTest.java`

## Вердикт

**APPROVED** — реализация соответствует design рев. 5 и ADR-008.
Нарушений, выходящих за рамки ADR-008, нет. T-09: единый проход по
семейству `bpmn:Task` с отбором кроме `UserTask`, общий
`replaceWithUserTask(Task)`, расширенная байтовая идемпотентность —
всё по решению ADR-008. T-10: unit-покрытие всего перечня (6 новых
типов + граничные случаи), нерегрессия 14 кейсов round-01/02 (все
serviceTask-кейсы) — без изменений, зелёные. IT не прогонялись —
T-11/TESTING round-03 (матрица типов + нерегрессия TASK-012 —
обязательна, design §14 AC-06).

---

## 1. Покрытие (T-09 — `StepNormalizationService`)

| Требование ADR-008/design рев. 5 | Реализация (строки `StepNormalizationService.java`) | Статус |
|---|---|---|
| Единый проход по семейству `bpmn:Task` (moddle — с подтипами) | L107: `new ArrayList<>(model.getModelElementsByType(Task.class))` — один вызов, snapshot до модификаций; семантика «все подтипы» зафиксирована unit-кейсом ⑫ (§2) | ✅ |
| Отбор — **кроме `UserTask`** | L108: `.filter(task -> !(task instanceof UserTask))` | ✅ |
| `replaceWithUserTask` обобщён на `Task` (общий код, не копипаст) | L240: `private void replaceWithUserTask(BpmnModelInstance model, Task task)` — тело использует только общие для семейства атрибуты/дочерние элементы (`getId`/`getName`/`getChildElementsByType(Documentation)`/`getParentElement`); прежнее `ServiceTask`-параметрирование убрано (import `ServiceTask` в main удалён); `ServiceTask`-путь — тот же код | ✅ |
| id/name/documentation; in/out flows; boundary `attachedToRef` | L244–251 (id/name/Documentation), L255 `replaceChildElement` (тот же родитель/позиция), L259–266 переключение `SequenceFlow` по id, L268–272 boundary `setAttachedTo` — механика round-01/02 без изменений | ✅ |
| camunda-атрибуты / `script` / `implementation` / `messageRef` / extension-элементы — **не переносятся** | Новый экземпляр `UserTask` — «чистый» (создаётся заново, L243–251); специфичные атрибуты на нём отсутствуют; подтверждено unit-кейсами ②③⑥ (`doesNotContain` script/javascript, `implementation="DMN"`, `messageRef`) | ✅ |
| `UserTask` — не трогается | Отбор L108; unit-кейс ⑦ (id/name/documentation/потоки intact) | ✅ |
| `CallActivity`/`SubProcess`/`AdHocSubProcess`/`ImplicitSubProcess`/`Transaction`, события/шлюзы/потоки — **не трогать** | Не входят в `getModelElementsByType(Task.class)` (не подтипы `bpmn:task`); unit-кейс ⑧: `CallActivity` и `SubProcess` в результате — как есть | ✅ |
| Plain `task` **внутри `SubProcess`** — конвертируется (проход по всей модели) | `getModelElementsByType` идёт по всему дереву; unit-кейс ⑧: `innerStep` → `UserTask`, остаётся в `sub` | ✅ |
| `ReceiveTask` — **конвертируется** (решение ADR-008) | Попадает в `tasksToConvert` (не `UserTask`); unit-кейс ⑥: → `userTask`, `messageRef` не переносится | ✅ |
| **Байтовая идемпотентность расширена**: без task-узлов, требующих конверсии, **и** со всеми listener'ами → исходные байты | L111: `tasksToConvert.isEmpty() && listenersAdded == 0` → `return bpmnXml` (было `serviceTasks.isEmpty()`); unit-кейс ⑨ (`isSameAs`: userTask + callActivity + listener'ы) | ✅ |
| Точки деплоя без изменений | `ProcessService.deployProcess` / `EngineDeployer` — не тронуты (общий `normalize`, ADR-007); self-check §3: `EngineDeployerTest` 2/2 | ✅ |
| `pom.xml` — 0 изменений | Только moddle-API (`Task`/`UserTask` — `org.camunda.bpm.model.bpmn.instance`, уже в зависимостях); self-check §5 | ✅ |
| DEBUG-лог (без PII) | L121–123: `конвертировано task-узлов (кроме userTask) = N [task=1, receiveTask=1], добавлено process-level listener'ов (DEC-010) = M` — счётчик по типам, `TreeMap` (детерминированный порядок), имена — moddle-типы | ✅ |
| Нерегрессия TASK-012 (serviceTask) | 14 кейсов round-01/02 — 0 изменений в коде (self-check §3, git-заявление); `ProcessServiceTest` 29/29 без изменений (кейс `...AndListenerPresent` по-прежнему валиден: его модель — userTask + listener'ы → исходные байты) | ✅ |

---

## 2. Покрытие (T-10 — `StepNormalizationServiceTest`, 26 кейсов)

Посчитано по файлу: **26 `@Test`** (14 round-01/02 + 12 round-03),
helpers `modelWithTaskNode`/`flowBySource`/`flowByTarget`/
`assertConvertedToUserTask` (L107–154).

| # | Кейс | Что фиксирует | ADR-008 |
|---|---|---|---|
| ① | `convertsPlainTaskToUserTaskKeepingIdNameDocumentationAndFlows` | plain `Task`: id/name/Documentation, in/out flows, boundary `attachedToRef` → `userTask` | п.2 |
| ② | `convertsScriptTaskToUserTaskWithoutScriptAttributes` | `scriptFormat`/`<script>` — **не переносятся** | п.2 |
| ③ | `convertsBusinessRuleTaskToUserTaskWithoutImplementationAttribute` | `implementation="DMN"` — **не переносится** | п.2 |
| ④ | `convertsSendTaskToUserTask` | `SendTask` → `userTask` | п.1 |
| ⑤ | `convertsManualTaskToUserTask` | `ManualTask` → `userTask` | п.1 |
| ⑥ | `convertsReceiveTaskToUserTaskWithoutMessageRef` | `ReceiveTask` → `userTask`; `messageRef` — **не переносится** | «Граничные случаи» |
| ⑦ | `userTaskIsNotChangedByNormalization` | `UserTask` — id/name/Documentation/потоки intact | п.3 |
| ⑧ | `callActivityAndSubProcessAreNotTouchedButInnerTaskIsConverted` | `CallActivity`/`SubProcess` — как есть; plain `task` **внутри** subprocess → `userTask` (остаётся в `sub`), flows переключены | п.3 |
| ⑨ | `modelWithOnlyUserTaskAndCallActivityAndListenerKeepsOriginalBytes` | расширенная байтовая идемпотентность → `isSameAs` | п.4 |
| ⑩ | `modelWithPlainTaskAndScriptTaskIsReserializedAndBothConverted` | есть конвертируемые → пересериализация; оба → `userTask`, цепочка plain→script→end сохранена | п.4 |
| ⑪ | `serializationIsDeterministicAcrossTaskTypes` | 4 типа (service/plain/script/receive): 2× normalize + повторная → те же байты (основа `enableDuplicateFiltering`) | «Граничные случаи» |
| ⑫ | `getModelElementsByTypeTaskSeesAllSubtypesAndEachIsConverted` | **фиксация семантики moddle**: 7 конвертируемых подтипов + `userTask` в одной модели — все видны; после нормализации: 0 non-userTask, ровно 8 `UserTask` (без дублей нативного) | п.1 (путь реализации) |
| — | 14 прежних кейсов round-01/02 | нерегрессия: serviceTask (replace/removes/switches/subprocess/multi-process/without-name/deterministic/idempotent) + DEC-010 (listener'ы) — **без изменений** | AC-06 |

---

## 3. Сборка и unit-тесты

| Команда (self-check.md §1) | Результат | Сверка |
|---|---|---|
| `./mvnw -B -pl process-engine -am test` | BUILD SUCCESS, **153/153** (round-02: 141 → +12) | `StepNormalizationServiceTest` — 26 `@Test` (посчитано), `ProcessServiceTest` — 29 (без изменений) |
| `./mvnw -B -pl process-model -am test` (sanity) | BUILD SUCCESS, **147/147** | модуль в зоне round-03 не изменялся — соседний модуль не регрессит |
| полный `./mvnw -B verify` (IT) | **не запускался** | По заданию: IT — T-11 (тестировщик); `*IT.java`/`src/test/resources/it/**` не тронуты (self-check §5) — ожидаемо |

Повторный прогон unit + IT-матрица — TESTING round-03 (итоговое).

---

## 4. Зоны и git

- **Зон round-03 (по заявлению self-check §5 / changes.md «Git-статус»)**:
  только 2 файла process-engine (`StepNormalizationService.java` +
  `StepNormalizationServiceTest.java`) + артефакты
  `02-development/round-03/**`; коммит **fde48b5** — явный список путей.
  Общих файлов с чужими hunk'ами **нет** (оба файла — чистые: round-02
  коммит — того же разработчика).
- **Сверка architect'ом (working tree)**: в `StepNormalizationService.java`
  только заявленные изменения (проход `Task`-семейства, `replaceWithUserTask(
  Task)`, условие идемпотентности, DEBUG-хелперы, javadoc под ADR-008);
  в тест-файле — только новый блок DEC-011 + helpers; 14 прежних кейсов
  визуально без изменений; `ProcessService`/`EngineDeployer` (main) —
  без изменений (общая точка `normalize`).
- **process-model/**, **process-gateway/**, **process-ui/**, `pom.xml`
  (root и process-engine) — **0 изменений** (заявление + 147/147 sanity).
- `*IT.java` — не тронуты (T-11 — зона тестировщика).
- `manifest.json`/`history.md` — за менеджером (зона менеджера).

---

## 5. Отклонения от design/ADR-008

Нарушений, требующих REWORK, **нет**. Реализация не вышла за рамки
ADR-008: перечень типов — ровно как в ADR-008 п.1; механика — п.2–5;
граничные случаи — «Граничные случаи» (receiveTask — конвертируется,
callActivity/subProcess — не трогаются, идемпотентность, детерминизм).
Дизайн-документы (рев. 5, ADR-008) — **без изменений** (расхождений,
требующих ревизии, не выявлено).

---

## 6. Наблюдения (не блокирующие)

1. **`sample-process.bpmn` (демо) — НЕ «исходные байты»**: демо содержит
   `serviceTask` (`sampleTask`) → узел конвертируется (как и в
   round-01/02) → **пересериализация**; расширенная байтовая
   идемпотентность (ADR-008 п.4) применима к моделям **без
   конвертируемых task-узлов** (unit-кейс ⑨). Поведение демо
   относительно round-01/02 **без изменений** (changes.md, self-check §3:
   `EngineDeployerTest` 2/2) — расхождений с ADR-008 нет (ADR-008 не
   обещал исходные байты для моделей с `serviceTask`).
2. **moddle-специфика** (self-check §2): `FlowNode.getIncoming()/
   getOutgoing()` — child-based view (`<incoming>`/`<outgoing>`), для
   моделей, собранных `newInstance`+`setSource/setTarget` вручную, пуст;
   контракт нормализации — атрибуты `sourceRef`/`targetRef` (их читает
   Camunda при деплое) — в новых кейсах asserted явно
   (`flowBySource`/`flowByTarget`). Существующие fluent-кейсы (round-
   01/02) — без изменений. Разработчик зафиксировал в changes.md и
   self-check; тестировщику (T-11) — ориентироваться на REST/tasklist и
   XML-атрибуты.
3. **Ограничение инструмента роли**: shell у architect запрещён
   permissions — `git show fde48b5` не выполнялся; зоны по declared-
   списку + сверке working tree (как в round-02). **Рекомендация
   менеджеру**: зафиксировать `git show --stat fde48b5` в
   `manifest.json` при переходе шага.
4. **Стенд не поднимался** (round-03 — unit-уровень; к началу раунда
   остановлен) — сквозная проверка «каждый шаг ждёт клик» — T-11
   (IT-матрица типов: plain `task`/`scriptTask`/`businessRuleTask`/
   `sendTask`/`manualTask`/`receiveTask` → wait-state + клик +
   `PROCESS_COMPLETED` → «ЗАВЕРШЕНО») и ручной сценарий DELIVERY
   round-03.
5. **Операционно (R18)**: после round-03 **все** определения с
   non-userTask task-узлами (включая отредеплоенные в round-02:
   `Process_1` с plain-шагами, `sampleProcess` v10 с extra-plain-
   узлом `test_id`) нужно перезагрузить через UI ещё раз — отразить в
   delivery-report round-03 (ручной чек-лист + «известные изменения»
   по `receiveTask`, R17).

---

## 7. Следующий шаг

**TESTING (round-03)** — tester:
- **T-11**: IT-матрица типов — модели с plain `task`/`scriptTask`/
  `businessRuleTask`/`sendTask`/`manualTask`/`receiveTask` →
  нормализованы в `userTask`, **каждый шаг ждёт клик** (автозавершения
  нет), `complete-step` по каждому → 200 → `PROCESS_COMPLETED` →
  `{completed, «ЗАВЕРШЕНО»}`; `userTask` — без изменений;
- **нерегрессия TASK-012 — ОБЯЗАТЕЛЬНА** (serviceTask-кейсы, 15 IT-
  классов round-02 — без изменений, зелёные; AC-06);
- `./mvnw -B verify` — BUILD SUCCESS (все модули); AC-01/AC-02 — в
  формулировке рев. 5 (design §14); ручной сценарий DELIVERY round-03 —
  по **отредеплоенным** процессам (R18), модель «как из UI» с plain
  `task` (кейс пользователя).
