# Self-check: TASK-010 — DEVELOPMENT round-03

## Команды

| Команда | Результат |
|---|---|
| `./mvnw -B -pl process-engine -am test` | **BUILD SUCCESS** (process-parent SUCCESS, process-engine SUCCESS). |

Детали сборки (process-engine, unit-фаза `test`):

- Tests run: **90**, Failures: **0**, Errors: **0**, Skipped: **0**.
- Новые тесты:
  - `net.tyt.process.engine.config.GlobalActivityNodeEventPublishingBpmnParseListenerTest` — **15** passed.
  - `net.tyt.process.engine.config.ProcessEngineConfigTest` — **2** passed.
- `EngineApplicationTests` (@SpringBootTest) — контекст стартовал (1 passed), движок `taskEngine` построен,
  процесс `sampleProcess` задеплоен из очищенного BPMN (без ручных node-listener'ов).

## Покрытие требований (в зоне разработчика — unit)

- AC-01..05 в части глобальной публикации — обеспечиваются unit-тестами T-13/T-14 и регистрацией T-15.
  Сквозная проверка (IT, T-16) — зона тестировщика.
- T-13: на все 11 task-семантических типов — `addExecutionListener(START/END)`; структурные —
  не вызываются (DEC-011); при ручном node-listener — не дублируется; `null`-activity — без ошибки.
- T-14: `customPreBPMNParseListeners` содержит parse-listener; `SpringExpressionManager` сохранён (DEF-002).
- T-15: BPMN не содержит ручных node-listener'ов на activity-узлах; process-уровневый
  `processCompletionListener` сохранён на `<process>`.

## Известные ограничения

- Глобальная публикация охватывает task-семантические узлы (DEC-011): userTask, serviceTask,
  scriptTask, manualTask, businessRuleTask, receiveTask, sendTask, task, callActivity,
  subProcess, transaction. Структурные элементы — вне scope.
- Защита от дублирования основана на проверке `getExecutionListeners(eventName)` в pre-parse.
  Сквозное отсутствие двойной публикации на `sampleTask` (после вычистки ручных слушателей)
  подтверждается IT-testing-раундом (T-15/T-16), а не unit-тестом — это зона тестировщика.
- Интеграционные `*IT.java` и `src/test/resources/it/**` не запускались в этом раунде (зона тестировщика).
