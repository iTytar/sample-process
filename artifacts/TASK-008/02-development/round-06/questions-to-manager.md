# Questions to manager: TASK-008 — 02-development, round-06 (ревизия 3)

> **Q-DEV-01 — РЕШЁН (DEC-017).** Ответ менеджера: заменить `scriptTask setTaskStatus`
> (Groovy) на serviceTask-делегат `SetTaskStatusDelegate` (Java, @Component), задающий
> processVariable `taskStatus='На согласовании'`; без новой зависимости (NFR). Реализовано
> в этом раунде: BPMN переведён на `serviceTask camunda:delegateExpression="${setTaskStatusDelegate}"`,
> создан `delegate/SetTaskStatusDelegate.java`. Groovy больше не используется, `pom.xml`
> не менялся. Открытых вопросов нет.

### Q-DEV-01 (исторический — решён DEC-017)

- **Контекст:** Ревизия 3 (DEC-013 + DEC-016, ADR-010) требует задать processVariable
  `taskStatus` в демо-процессе. По дизайну §3.1.1/ADR-010 это реализовано как
  `scriptTask setTaskStatus` с `scriptFormat="groovy"` и скриптом
  `execution.setVariable('taskStatus', 'На согласовании')`. Я реализовал BPMN по дизайну
  (translated to `sample-process.bpmn`), но при выполнении демо-процесса в IT/движке
  процесс падает: `Can't find scripting engine for 'groovy': scriptEngine is null`
  (проверено на `./mvnw -B -pl process-engine verify`). В `process-engine/pom.xml`
  **нет зависимости Groovy / JSR-223**, а права сервиса на запись в `pom.xml` в этом
  раунде мне **запрещены** («НЕ трогай … pom.xml»).
- **Почему блокирует:** без Groovy-движка демо-процесс не выполняется — не публикуются
  `STARTED/COMPLETED/PROCESS_COMPLETED`, цепочка DEC-016 и live-статус (AC-04/AC-09) не
  работают. Это ядро ревизии 3; unit-тесты зелёные, но сквозной контур (IT/live) не
  проходит по причине отсутствующей зависимости, которую я не вправе добавить.
- **Варианты:**
  - **A)** Добавить в `process-engine/pom.xml` зависимость Groovy JSR-223
    (напр. `org.codehaus.groovy:groovy-jsr223` + `groovy`, версия под JVM 21) — сохраняет
    утверждённый дизайн ADR-010 (scriptTask groovy). Требует правки `pom.xml`
    (зона менеджера/devops).
  - **B)** Заменить `scriptTask setTaskStatus` на `serviceTask` с новым no-op-делегатом
    `SetTaskStatusDelegate` (выполняет
    `execution.setVariable("taskStatus", "На согласовании")`) — **без** новой зависимости,
    но это отклонение от ADR-010 (там явно `scriptTask` groovy) → потребует новой
    ревизии/ADR + пересогласования дизайна.
  - **C)** Иной способ задания переменной (напр. `camunda:inputOutput`/`inputParameters`
    на `sampleTask`) — без скрипта и без зависимости; также отклонение от ADR-010.
- **Рекомендация:** вариант **A** (минимальная правка `pom.xml`, полностью соответствует
  ADR-010/DEC-013/DEC-016). Если правка `pom.xml` принципиально запрещена в рамках
  разработки — вариант **B** с обязательным обновлением дизайна/ADR архитектором.
- **Что уже сделано:** BPMN реализован по ADR-010 как есть; unit-сборка зелёная.
  Требуется решение менеджера по источнику переменной `taskStatus` (Groovy-зависимость
  или замена на делегат) до того, как сквозной контур (IT движка, live) заработает.

### Замечание (не вопрос, в рамках договорённости)

- `*IT.java` (зона тестировщика) требуют обновления по ревизии 3 (5→3 события демо;
  источник состояния `taskStatus`/«ЗАВЕРШЕНО»; «НЕ ОПРЕДЕЛЕНО» снято в `associateProcess`) —
  перечень падений в `self-check.md`. Я их не трогал (зона тестировщика).
