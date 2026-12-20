# Plan — TASK-010, 02-development, round-05

- Шаг: 02-development, round-05
- Роль: developer
- Причина раунда: **устранение дефекта** — двойная публикация node-событий
  `STARTED`/`COMPLETED` на «шаг 2» (`sampleTask`) из-за остатка ручного
  `camunda:executionListener` во внешне задеплоенной `user-v5-process.bpmn`.
  Это сценарий **риска №6 ADR-013** / DEC-013, подтверждённый devops
  (`00-devops/round-03/diagnostics.md` §«Побочная находка»): на каждый инстанс
  по `sampleTask` приходят `STARTED`/`COMPLETED` дважды (engine-лог строки
  468/470, 633/635, 650/655; модель — дубли на `seq=5`/`seq=7`).

## Закрываемые задачи

- **T-13** (частично, доработка защиты от дублирования в
  `GlobalActivityNodeEventPublishingBpmnParseListener`): текущая защита
  `existing.contains(taskEventPublishingListener)` не отсекает ручной
  `delegateExpression`-слушатель — он парсится Camunda в отдельный объект.
- Устранение риска №6 ADR-013 (двойная публикация node-событий, когда ручной
  node-listener остался в BPMN).
- Не-регресс для репо-модели `sample-process.bpmn` (T-15, ручные node-listener'ы
  вычищены): ровно один `STARTED`/`COMPLETED` от глобального parse-listener.

## Затрагиваемые файлы

1. `process-engine/src/main/java/net/tyt/process/engine/config/GlobalActivityNodeEventPublishingBpmnParseListener.java`
   — доработка helper `addNodeExecutionListenerIfAbsent` + новый предикат
   `hasTaskEventPublishingListener(List<ExecutionListener>)` (детект ручного
   публикующего слушателя по delegate-выражению).
2. `process-engine/src/test/java/net/tyt/process/engine/config/GlobalActivityNodeEventPublishingBpmnParseListenerTest.java`
   — новые unit-тесты на «не дублируем, если ручной слушатель есть» и
   «добавляем, если ручного нет (или он посторонний)», плюс тесты нормализации
   `${...}`/`#{...}`/голого имени бина.

## Порядок

1. Диагностика первопричины: почему `List.contains(taskEventPublishingListener)`
   не сработал (identity vs `DelegateExpressionExecutionListener`).
2. Реализация детекции по delegate-выражению + по тождеству бина.
3. Unit-тесты на оба сценария.
4. `./mvnw -B -pl process-engine -am test` → BUILD SUCCESS.
5. Артефакты round-05.

## Ограничения зоны записи

- Запись — только `process-engine/src/main/**` + `src/test/**` (кроме `*IT.java`)
  + артефакты `02-development/round-05`. **НЕ** трогаются: `process-model`,
  `process-gateway`, `process-ui`, `pom.xml`, `process-engine/src/main/resources/
  bpmn/sample-process.bpmn` (ручные node-listener'ы уже вычищены в T-15),
  `src/test/resources/it/**` (зона тестировщика).
