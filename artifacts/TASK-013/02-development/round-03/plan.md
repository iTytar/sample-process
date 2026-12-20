# Plan: TASK-013, DEVELOPMENT round-03 (причина DELIVERY_REWORK, DEC-011 — финальная итерация)

- Роль: developer
- Дата: 2026-12-20
- Входы: `00-intake/decisions.md` (DEC-011), `01-architecture/design.md` (рев. 5,
  §3/§4.3/§7/§14/§15), `adr/ADR-008` (перечень типов + граничные случаи),
  `tasks.md` (блок «Round-03»: **T-09, T-10** — делаю именно их; T-11 — тестировщик),
  код process-engine (round-02: `StepNormalizationService` с DEC-010).

## Замечание пользователя (DELIVERY round-02 → DEC-011)

«Каждый шаг должен останавливаться и ожидать продолжения по клику на состояние».

Диагноз (round-02, корень B′, ADR-008): нормализация (TASK-012/DEC-010)
конвертирует в `userTask` только `serviceTask`; прочие task-узлы (plain
`bpmn:task` из палитры bpmn.io, `scriptTask`, `businessRuleTask`, `sendTask`,
`manualTask`, `receiveTask`) Camunda автозавершает/зависает — шаг «проскакивает»
started→completed без ожидания клика. Клик работает только через tasklist
(`StepCompletionService` → `taskService.complete`), задачу tasklist создаёт только
`userTask` → решение: **все** task-узлы, кроме `userTask`, → `userTask`.

## Задачи раунда (T-09, T-10 — строго по tasks.md)

| # | Что | Где |
|---|---|---|
| T-09 | `StepNormalizationService`: единый проход по семейству `bpmn:Task` (`getModelElementsByType(Task.class)` — moddle с подтипами); отбор **кроме `UserTask`**; `replaceWithUserTask` обобщён с `ServiceTask` на `Task` (общий код, не копипаст); camunda-атрибуты/BPMN-атрибуты (`script`, `messageRef`, …)/extension-элементы не переносятся; условие байтовой идемпотентности расширено (`serviceTasks.isEmpty()` → `tasksToConvert.isEmpty()`); DEBUG-лог со счётчиком по типам; javadoc под ADR-008. Не трогать: `UserTask`, `CallActivity`, SubProcess-семейство, события/шлюзы/потоки (шаги внутри контейнеров — тем же проходом). Точки деплоя (`ProcessService`/`EngineDeployer`) — без изменений (общий `normalize`) | `process-engine/.../service/StepNormalizationService.java` |
| T-10 | Unit `StepNormalizationServiceTest`: все типы перечня (plain Task, ScriptTask, BusinessRuleTask, SendTask, ManualTask, ReceiveTask → userTask: id/name/flows/boundary); camunda-атрибуты/script не переносятся; messageRef не переносится; UserTask не меняется; CallActivity/SubProcess не трогаются, task внутри subprocess конвертируется; байтовая идемпотентность (только userTask + не-task + listener'ы → исходные байты; с plain task/scriptTask → пересериализация); детерминизм на нескольких типах; фиксация семантики `getModelElementsByType(Task.class)` (все подтипы видны, 7 типов + userTask в одной модели). **Нерегрессия serviceTask-кейсов round-01/02 — все прежние кейсы без изменений** | `process-engine/.../service/StepNormalizationServiceTest.java` |

## Порядок работ и затрагиваемые файлы

1. T-09: `process-engine/src/main/java/net/tyt/process/engine/service/StepNormalizationService.java`
   (imports: +`Task`, +`Map`/`TreeMap`, −`ServiceTask`; класс/методы javadoc;
   `normalize()` — проход по `Task`-семейству + фильтр `!(t instanceof UserTask)`;
   `replaceWithUserTask(Task)`; `convertedByType()`/`typeNameWithoutPrefix()` для DEBUG).
2. `./mvnw -B -pl process-engine -am compile` — без ошибок.
3. T-10: `process-engine/src/test/java/net/tyt/process/engine/service/StepNormalizationServiceTest.java`
   (+12 кейсов; +helpers `modelWithTaskNode`/`assertConvertedToUserTask`/
   `flowBySource`/`flowByTarget`; существующие 14 кейсов — без изменений).
4. `./mvnw -B -pl process-engine -am test` — зелёные.
5. Артефакты round-03, коммит (только 2 файла process-engine + артефакты).

`ProcessServiceTest`/`EngineDeployerTest` — без изменений (проверено: не требуют
адаптации — см. self-check.md). `process-engine/pom.xml` — 0 изменений.
process-model, process-gateway, process-ui — **не трогать** (и не тронуто).
Стенд не поднимался (unit-уровень; IT — T-11 за тестировщиком).
