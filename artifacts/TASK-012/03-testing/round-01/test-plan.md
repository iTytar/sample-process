# Test Plan: TASK-012, 03-testing, round-01

- Роль: tester
- База: `00-intake/requirements.md` (AC-01..07), `01-architecture/design.md` (рев. 2, §12),
  `01-architecture/tasks.md` (T-07/T-08), `adr/ADR-001..005` (рев. 2), `01-architecture/review.md`
- Окружение: Linux, JDK 25 (runtime; target 21), Maven 3.9.16 (wrapper), `process-engine` —
  Boot 4.0.4 / Spring Kafka 4.0.4 / kafka-clients 4.1.2 / Camunda 7.24 / H2 in-memory.
  Kafka-брокер для IT — `@EmbeddedKafka` (встроенный; `@EmbeddedKafka` перевязывает
  `spring.kafka.bootstrap-servers` на него — проверено: `bootstrap.servers=[localhost:400xx]`
  в логах приложения, `TaskNameInCloudEventIT` 2/2 зелёный на бейслайне).
  Docker-стенд (Kafka/сервисы) в прогоне `verify` НЕ участвует и НЕ запускался.

## Матрица AC → тест → тип → что проверяем

| AC | Тест(ы) | Тип | Что проверяем |
|---|---|---|---|
| **AC-01** (serviceTask без/с «чужой» реализацией деплоится 201; стандартная реализация; демо нормализуется) | `StandardStepDeploymentIT.deployServiceTaskWithoutImplementationReturns201AndNormalizedBpmn` | integration | REST-деплой serviceTask без реализации → 201; `GET .../bpmn` → `userTask` (id/name), без camunda-реализаций |
| | `StandardStepDeploymentIT.deployServiceTaskWithForeignImplementationReturns201AndDropsImplementation` | integration | «чужая» `camunda:class` → 201; в хранимой модели реализация сброшена (userTask) |
| | `StandardStepDeploymentIT.redeploySameResourceDoesNotIncrementVersion` | integration | повторный деплой идентичной схемы → без инкремента версии (duplicateFiltering + детерминизм нормализации) |
| | `StandardStepDeploymentIT.startProcessWaitsAtNormalizedStep` | integration | старт → 202; инстанс на шаге (task: taskDefinitionKey == id, name == имя) |
| | `StandardStepDeploymentIT.demoBpmnIsNormalizedSampleTaskIsUserTaskWithoutDelegateExpression` | integration | **демо (DEC-008)**: `GET /api/v1/processes/sampleProcess/bpmn` → `sampleTask` — userTask без `delegateExpression` |
| | `StandardStepDeploymentIT.demoStartWaitsAtSampleTaskWithoutSelfCompletion` | integration | **демо (DEC-008)**: старт → 202; инстанс ОЖИДАЕТ (task `sampleTask`), само-завершения нет (intended) |
| **AC-02** (вход в шаг → `STARTED` в `task-events` с идентификацией инстанса и шага) | `StandardStepEventsIT.startedEventsForBothStepsAndTopicCompletionContinuesProcess` | integration | `STARTED(stepA)` для нормализованного serviceTask и `STARTED(stepB)` для родного userTask: `data.processInstanceId`, `taskDefinitionKey == id`, `taskName == имя`; ровно по одному (без дублей) |
| | (обновлённые) `GlobalNodeEventPublishingIT` (оба теста), `TaskNameInCloudEventIT.nodeLevelEvents...`, `ProcessLifecycleEventsIT`, `ProcessStartWithTaskIdIT` | integration | node-level `STARTED`/`COMPLETED` для всех типов узлов (в т.ч. демо, теперь — после «закончить шаг») |
| **AC-03** (сообщение по `id` во входном топике → завершение первого активного шага; процесс продолжается) | `StandardStepEventsIT.startedEventsForBothStepsAndTopicCompletionContinuesProcess` | integration | publish `{"processInstanceId","step":{"id":"stepB","name":"Шаг Б"}}` в `step-completions` → `COMPLETED(stepB)` + `PROCESS_COMPLETED`; переход stepA → stepB — REST |
| | `StandardStepEventsIT.completionWithForeignStepIdDoesNotCompleteStep` | integration | **негатив**: чужой `step.id` → шаг не завершён (WARN + ack), `COMPLETED`/`PROCESS_COMPLETED` не публикуются |
| | `StandardStepEventsIT.duplicateCompletionMessageHasNoDoubleEffect` | integration | **дубль**: повторное сообщение → без двойного эффекта (ровно 1 `COMPLETED`, 1 `PROCESS_COMPLETED`) |
| **AC-04** (в ожидании шаг активен — serviceTask- и userTask-шаги) | `WaitingStepVisibilityIT.waitingStepsAreVisibleAsActiveTasks` | integration | `taskService.createTaskQuery().processInstanceId(pi)`: задача есть, `getTaskDefinitionKey() == id`, `getName() == имя` — и для нормализованного serviceTask (`normStep`), и для родного userTask (`nativeStep`) |
| **AC-05** (перезапуск: ожидающий шаг переживает рестарт, завершается по REST/топику) | `RestartStepCompletionIT.waitingStepSurvivesRestartAndCompletesViaRest` | integration | две последовательные жизни контекста на `jdbc:h2:mem:engine-restart-it;DB_CLOSE_DELAY=-1`: контекст 1 — деплой REST + старт + ожидание → close; контекст 2 — шаг активен → REST `steps/complete` → 204, процесс до `PROCESS_COMPLETED` (event подтверждён) |
| | `RestartStepCompletionIT.waitingStepSurvivesRestartAndCompletesViaTopic` | integration | то же, завершение — сообщение в `step-completions` (консьюмер контекста 2) → `PROCESS_COMPLETED` |
| **AC-06** (`./mvnw -B verify` BUILD SUCCESS; IT не регрессируют; UI build/tsc) | T-08: `./mvnw -B verify` (все модули), `npx tsc --noEmit` | regression | BUILD SUCCESS; зелёные: `ProcessesApiIT`, `ProcessBpmnAndDeleteApiIT`, `ProcessStartApiIT`, `ManualNodeListenerNoDuplicateIT`, `GlobalNodeEventPublishingIT` (⑤-ресурс), process-model IT; demo-тесты ①..④ зелёные в обновлённом виде (само-завершение не ожидается — DEC-008) |
| **AC-07** (REST «закончить шаг» = обработка топика; 404/400) | `StepCompletionApiIT.completeStepWithValidBodyReturns204AndCompletesStep` | integration | `{"step":{"id","name"}}` → 204 + шаг завершён (процесс до end) |
| | `StepCompletionApiIT.completeStepUnknownProcessInstanceReturns404` | integration | неизвестный pi → 404 «Активный инстанс процесса не найден: {id}» |
| | `StepCompletionApiIT.completeStepWithAbsentStepIdReturns404` | integration | активного шага с `step.id` нет → 404 «Активный шаг с id «{id}» не найден в инстансе {pi}»; шаг не завершён |
| | `StepCompletionApiIT.completeStepWithoutStepReturns400` | integration | `step` отсутствует → 400 + `fields` (step) |
| | `StepCompletionApiIT.completeStepWithBlankStepIdReturns400` | integration | `step.id` blank → 400 + `fields` (step.id) |
| | `StepCompletionApiIT.completeStepWithInvalidJsonReturns400` | integration | невалидное JSON → 400 «Некорректное тело запроса» |
| (ручной, вне IT) | — | ручной | AC-01 UI-сценарий (serviceTask без реализации → 201 без клиентской ошибки) и AC-07 через gateway — чек-лист DELIVERY (Docker-стенд) |

## Новые IT-классы и ресурсы (T-07)

| Класс | AC | Тестов | Ресурсы |
|---|---|---|---|
| `StandardStepDeploymentIT` | AC-01 | 6 | `it/standard-step-process.bpmn` |
| `StandardStepEventsIT` | AC-02, AC-03 | 3 | `it/standard-step-events-process.bpmn` |
| `WaitingStepVisibilityIT` | AC-04 | 1 | `it/waiting-step-process.bpmn` |
| `StepCompletionApiIT` | AC-07 | 6 | `it/step-completion-api-process.bpmn` |
| `RestartStepCompletionIT` | AC-05 | 2 | (BPMN генерируется в тесте, уникальный processKey; ресурс-конвенция `camunda:historyTimeToLive="30"`) |

Новые BPMN-ресурсы — `src/test/resources/it/**`, все с `camunda:historyTimeToLive="30"`
(конвенция; enforceTTL отклоняет модели без TTL).

## Обновление существующих IT (T-07 ①..⑦) — ожидаемое следствие DEC-008/DEC-007/DEC-001

| # | IT/ресурс | Что изменено |
|---|---|---|
| ① | `GlobalNodeEventPublishingIT.sampleTaskPublishesNodeEventsExactlyOnce` | после старта демо — завершение `sampleTask` через REST `steps/complete` (`step.id="sampleTask"`, `step.name="Sample auto task (demo)"`); набор 3 событий без изменений; +хелпер `completeStep` |
| ② | `ProcessLifecycleEventsIT.startAndCompletePublishesThreeEventsInOrder` | ассерт «нет активного user-task» (DEC-016) → «инстанс ожидает на sampleTask (userTask)» + завершение REST до `PROCESS_COMPLETED`; порядок/содержание 3 событий — без изменений; +`post(path, body)` |
| ③ | `ProcessStartWithTaskIdIT.startWithTaskIdSendsBusinessKeyEqualToTaskIdInAllEvents` | то же: ожидание на sampleTask + завершение REST; ассерты `businessKey`/`taskId` — без изменений |
| ④ | `TaskNameInCloudEventIT.nodeLevelEventsCarryTaskNameAndProcessCompletedIsNull` | завершение `sampleTask` через REST; ассерты `taskDefinitionKey`/`taskName` — без изменений (фиксация симметрии контрактов §5.4); +хелпер `completeStep` |
| ⑤ | `it/global-node-events-process.bpmn` | `autoStepA`/`autoStepB`: `${sampleAutoCompleteDelegate}` → `${noOpTestDelegate}` (R11; auto-завершение сохраняется — обход нормализации, прямой `RepositoryService`); тело `GlobalNodeEventPublishingIT.publishesNodeEventsForAllModelerAddedTaskNodes` — без изменений |
| ⑥ | `it/manual-node-listener-process.bpmn` | `manualStepA`/`globalStepB`: та же замена бина (R11); тело `ManualNodeListenerNoDuplicateIT` — без изменений |
| ⑦ | `ProcessTaskAttributesIT` | (а) AC-01-тест → проверка нормализации (userTask id/name, без camunda-реализаций); (б) AC-02-тест (delegateExpression) → новая семантика: ожидание на userTask + завершение стандартным механизмом (REST) → процесс до end; (в) константы `DELEGATE_BEAN`/`DELEGATE_CLASS` → `noOpTestDelegate`/FQCN `NoOpTestDelegate`; **(г)** `deployServiceTaskWithoutImplementationRejectedWith400` → новая семантика FR-01/DEC-001: bare serviceTask теперь деплоится (201) и нормализуется (engine-защита TASK-011 отменена). Остальные тесты (userTask-атрибуты, 201, версии, TTL) — без изменений |
| ⑧ | `ProcessesApiIT` (2 теста) | `deployNonXmlFileReturns400`, `deployInvalidModelBpmnReturns400`: parse-ошибка теперь всплывает на этапе **нормализации** (до `createDeployment`, ADR-002 рев. 2 — точка нормализации design §7), сообщение 400 изменено на «Не удалось разобрать BPMN-модель для нормализации» (`StepNormalizationService`). Контракт 400/ApiError и «определение не регистрируется» — без изменений. (Открыт при прогоне: в таблице T-07 класс был помечен «не затрагивается» — уточнение зафиксировано в test-report.md) |

НЕ затрагиваются (по проверке кода, tasks.md T-07): `ProcessStartApiIT`,
`ProcessBpmnAndDeleteApiIT.startProcessNotRegressed`, остальные тесты
`ProcessesApiIT` (кроме ⑧), task-level тест
`TaskNameInCloudEventIT.taskLevelEventsHaveNullTaskName`.

## Риски прогона

| Риск | Митигация |
|---|---|
| `RestartStepCompletionIT` — две жизни контекста на одной H2 (медленно, ~2-3 мин/тест) | уникальный processKey на тест; unique consumer-group на жизнь; polling с дедлайном 90 с |
| Гонка «publish в топик → консьюмер не успел» | polling по состоянию инстанса/событий (не sleep-only) |
| События разных Spring-контекстов в одном embedded-топике | выборка фильтруется по `processInstanceId`; конвенция `task-events-non-assert` для не-embedded контекстов сохранена |
| **Pi-коллизия на общем топике** (DEF-001): топик `task-events` общий для всех IT-классов семьи брокера, а свежая H2 на контекст → первый процесс каждого контекста получает одинаковый `processInstanceId`; условие остановки (напр. `PROCESS_COMPLETED` для pi) могло сработать на событии чужого процесса с тем же pi | **якорь чтения**: до старта собственного процесса фиксируется конец топика (`endOffsets`) и консьюмер ставится на него (`seek`); чтение начинается с якоря — события, опубликованные до старта процесса, исключены структурно |
| Client-гонка kafka-clients 4.1.2 (KIP-744/KIP-516, «invalid full fetch response») | warm-up `partitionsFor` до первого fetch, wall-clock дедлайны, одноразовая перемотка на якорь; в IT-среде гонка самоустраняется (R1, Q-TEST-02) |
