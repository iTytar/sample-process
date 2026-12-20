# History: TASK-010 — имя шага в событии движка

## INTAKE round-01 (2026-12-06)

- Пользователь запросил: имя шага («Шаг 1») должно попадать в событие движка.
- Проанализирован текущий процесс: имя шага сейчас хранится только как атрибут `name` BPMN-узла внутри `bpmnXml`; в событие движка (`TaskEventPayload`) имя узла **не попадает** — только `taskDefinitionKey`.
- Intake-вопросы закрыты (см. `00-intake/questions.md`): имя = `name`+`id` (при пустом `name` — `id`); носитель — только node-level (`STARTED`/`COMPLETED`); использование — имя шага вместо `state`; оформление — новая задача.
- Созданы: requirements (FR-01..05, NFR-01..05, AC-01..05), decisions (DEC-001..005), questions, step.json.
- Вердикт: READY. Переход к ARCHITECTURE.

## ARCHITECTURE round-01 (2026-12-06)

- Архитектор спроектировал: `taskName` в `TaskEventPayload`, заполнение из `getCurrentActivityName()` с fallback на `getCurrentActivityId()`, использование в `state` для node-level (вариант A в дизайне).
- Q-ARCH-01 (приоритет для COMPLETED) — выбор варианта B: имя шага в `state` только для STARTED; COMPLETED → «НЕ ОПРЕДЕЛЕНО» (DEC-020 сохраняется).
- Дизайн/ADR-011/ADR-012/tasks пересобраны под вариант B (DEC-006).
- Вердикт: READY_FOR_DEVELOPMENT.

## ARCHITECTURE_APPROVAL round-01 (2026-12-06)

- Архитектура согласована пользователем (DEC-007, вариант B, taskName, node-level, имя шага вместо state только для STARTED; UI не меняется).
- Вердикт: APPROVED_BY_USER. Переход к DEVELOPMENT.

## DEVELOPMENT round-01 (2026-12-06)

- Реализованы T-01..T-06: `taskName` в `TaskEventPayload` движка (7-арг), заполнение в node-level listener (fallback на id), `taskName = null` в task-/process-level; зеркальный `taskName` в process-model, извлечение в `TaskEventConsumer`, использование в `stateTextFor` по варианту B (обрезка до 100). Unit-тесты (70 движок).
- Вердикт: READY_FOR_REVIEW.

## ARCHITECTURE_REVIEW round-01 (2026-12-06)

- Вердикт: APPROVED (T-01..T-06, ADR-011/012, вариант B, обратная совместимость; AC-04 отложен на TESTING).

## TESTING round-01 (2026-12-06)

- T-07/T-08: `taskName` в CloudEvent `data` на node-level STARTED/COMPLETED, null на TASK_*/PROCESS_COMPLETED; сквозное применение имени шага в `TaskState.state` по варианту B (STARTED → имя; COMPLETED → «НЕ ОПРЕДЕЛЕНО»; старое событие → fallback).
- `./mvnw -B verify` → BUILD SUCCESS (движок 70+28, model 81+58, gateway 1+2, 0 Fail/Err). 5/5 AC. Дефектов нет.
- Вердикт: PASS. Переход к DELIVERY.

## DELIVERY_REWORK round-02 (дефект: «процесс остановился после шага 1», «в процессе 3 шага»)

- Приёмка не завершена: пользователь сообщил, что после запуска процесса пришло только `STARTED`+`COMPLETED` для первого шага, а процесс остановился (3 шага). Состояние задачи по логам корректное.
- Пользователь запросил **усиленный вывод лога**, чтобы самостоятельно отслеживать прохождение шагов и причину остановки.
- Реализовано (developer round-02): INFO-логи прохождения шагов (STARTED/COMPLETED/PROCESS_COMPLETED: taskDefinitionKey, name, processInstanceId, businessKey, status), DEBUG-логи (шаги BPMN, отправка CloudEvent, демо-делегаты); уровень `logging.level.net.tyt.process.engine` (env-переключаемо). `./mvnw -B -pl process-engine -am test` → BUILD SUCCESS (73 unit).
- Вывод о причине остановки: не дефект кода; вероятно — отсутствие node-listener на добавленных узлах, userTask без назначения, serviceTask с несуществующим бин-делегатом. Требуется лог от пользователя для точного диагноза.
- **Первоисточник подтверждён (лог пользователя + devops):** в отредактированном процессе есть userTask «Шаг 3»; для него `STARTED` с именем «шаг 3» не приходит. Причина — node-level слушатель `taskEventPublishingListener` объявлен в BPMN только на узле `sampleTask`; добавленные узлы (в т.ч. userTask) события не публикуют → имя шага для них не отображается.
- **Решение пользователя (DEC-010):** node-level `STARTED`/`COMPLETED` должны публиковаться **для всех узлов без исключения, глобально**, без ручного проставления слушателя в BPMN. Это архитектурное изменение механизма публикации (глобальная автопростановка node-listener при парсинге BPMN) — проектируется архитектором, затем реализация.

## ARCHITECTURE round-02 (ревизия под глобальную публикацию)

- Архитектор спроектировал глобальную публикацию через `BpmnParseListener` (ADR-013): `GlobalActivityNodeEventPublishingBpmnParseListener`, регистрация через `setCustomPreBPMNParseListeners` в standalone-конфиге; охват — task-семантические activity-узлы (DEC-011, подтверждено пользователем); вычистка ручных node-listener из `sample-process.bpmn` (T-15, устранение дублирования); сохранение taskName/не-регресса.
- Дизайн-ревью: Q-ARCH-02 закрыт (охват task-узлы); архитектура согласована пользователем (DEC-013).

## DEVELOPMENT round-03 (глобальная публикация)

- T-13: `GlobalActivityNodeEventPublishingBpmnParseListener` — автопростановка node-level STARTED/COMPLETED на всех 11 task-узлах (per-тип parse* методы → общий helper), защита от дублирования; T-14: регистрация в `ProcessEngineConfig`; T-15: вычистка ручных node-listener из `sample-process.bpmn`.
- `./mvnw -B -pl process-engine -am test` → BUILD SUCCESS (90 unit). Вердикт: READY_FOR_REVIEW.

## ARCHITECTURE_REVIEW round-03

- Вердикт: APPROVED (T-13/T-14/T-15, ADR-013, охват DEC-011, отсутствие двойной публикации, не-регресс). Сквозная проверка — на TESTING.

## TESTING round-03

- T-16: `GlobalNodeEventPublishingIT` — все task-узлы (serviceTask/userTask, в т.ч. «Шаг 3») публикуют STARTED/COMPLETED; `userTask` → `taskName`; нет двойной публикации на `sampleTask`; сквозное применение имени шага в `state` (вариант B).
- `./mvnw -B verify` → BUILD SUCCESS (движок 90+30, model 81+58, gateway 1+2, 0 Fail/Err). 5/5 AC.
- **Замечание (не дефект):** демо-контракт событий вырос 3→5 (глобальная публикация `setTaskStatus`); обновлены IT под корректный контракт. Вердикт: PASS. Переход к DELIVERY.

## DELIVERY_REWORK round-3 (дефекты: «status = НЕ ОПРЕДЕЛЕНО, процесс не дошёл до шага 3», «в логах не выводится название шага»)

- Пользователь на приёмке: статус задачи «НЕ ОПРЕДЕЛЕНО» (последнее событие COMPLETED, вариант B) и в логах при получении события не выводится имя шага. Также требует логи и с process-model (не только движок).
- **Диагноз:** (1) INFO-лог `TaskEventConsumer` «Применено событие движка» не содержал `taskName`; (2) «НЕ ОПРЕДЕЛЕНО» — следствие последнего событиия COMPLETED (DEC-006, вариант B), требует перезапуска для подтверждения достижения «шаг 3».
- **Фикс (developer round-04, DEC-014.1):** `taskName` (+ `taskStatus`/`taskDefinitionKey`) добавлены в INFO-строку «Применено событие движка». `./mvnw -B -pl process-model -am test` → BUILD SUCCESS (81).
- **Логи model (devops round-02):** `logging.level` модели → env-переключаемо, по умолчанию DEBUG; `docker-compose` → `LOGGING_LEVEL_NET_TYT_PROCESS_MODEL_*`, `LOGGING_FILE_NAME=/app/logs/process-model.log`, общий том `./.data/logs`. `docker compose config` OK.
- **Тестирование** (round-04) — запущено: подтверждение лог-фикса + достижение «шаг 3» + полная сборка.

## TESTING round-04 (лог-фикс + достижение «шаг 3»)

- Вердикт PASS. Лог-фикс: INFO «Применено событие движка» несёт taskName. Подтверждено: процесс доходит до userTask «Шаг 3», node STARTED → state="Шаг 3"; «НЕ ОПРЕДЕЛЕНО» — только после COMPLETED (вариант B). `./mvnw -B verify` → BUILD SUCCESS (движок 90/30, model 81/60, gateway 1/2, 0 Fail/Err).

## DEV_OPS round-03 (фактическая диагностика «нет событий шагов 2/3»)

- Пересборка (Jib) + поднятие стенда (healthy) + фактический запуск PI 2109.
- **Цепочка:** setTaskStatus («шаг 1») STARTED/COMPLETED → sampleTask («шаг 2») STARTED/COMPLETED (**дважды** — аномалия) → Activity_1qy7frd («шаг 3») STARTED (wait-state). Модель применила `taskName=шаг 3`, `state='НЕ ОПРЕДЕЛЕНО'→'шаг 3'`.
- **Диагноз:** процесс **доходит до «Шаг 3»**; остановка — **wait-state на userTask «Шаг 3»** (инцидентов 0, инстанс RUNNING, ждёт ручного complete). Цель TASK-010 достигнута (имя шага в событии и в состоянии). `PROCESS_COMPLETED` нет до завершения userTask.
- **Дефект:** двойная публикация node-событий на «шаг 2» — остаток ручного `camunda:executionListener` во внешне задеплоенной `user-v5-process.bpmn` (риск №6 ADR-013). Требует устранения.
- Вердикт READY. Окружение снято (порты свободны), персистентный том `./.data/` сохранён.

## DEVELOPMENT round-05 (устранение двойной публикации)

- Причина дубликата: ручной `camunda:executionListener delegateExpression="${taskEventPublishingListener}"` парсится в `DelegateExpressionExecutionListener`/`ExpressionExecutionListener` (не переопределяют equals) → `contains(bean)` сравнивает по тождеству → глобальный дублировал.
- Фикс: `hasTaskEventPublishingListener` — детект ручного публикующего слушателя по delegate-выражению (`stripExpressionBody` для `${}`,`#{}`, голое имя) + тождество; при наличии — пропускает глобальное добавление; посторонний бин не блокирует (не-регресс).
- `./mvnw -B -pl process-engine -am test` → 95 unit. Вердикт: READY_FOR_REVIEW.

## ARCHITECTURE_REVIEW round-04

- Вердикт: APPROVED (фикс закрывает риск №6 ADR-013; причина подтверждена; не-регресс; зоны соблюдены). Замечания редакционные (не блокируют).

## TESTING round-05

- `ManualNodeListenerNoDuplicateIT` — узел с ручным слушателем → ровно 1 STARTED/COMPLETED; узел без ручного → ровно 1. Сквозное «ровно одно событие на узел» подтверждено. `./mvnw -B verify` → BUILD SUCCESS (движок 95/31, model 81/60, gateway 1/2, 0 Fail/Err). Вердикт: PASS.
- Переход к DELIVERY.

## DELIVERY_REWORK round-4 (пользователь: убрать taskStatus везде, заменить наименованием задачи)

- Пользователь на приёмке SpRос: «откуда взялся taskStatus=На согласовании» — объяснено (processVariable от demo-делегата SetTaskStatusDelegate). Затем: «убрать везде taskStatus, мы заменили его наименованием задачи».
- Решение (DEC-015, ответы пользователя): (1) формула состояния — как текущий вариант B, **но без taskStatus** (STARTED → taskName; COMPLETED → «НЕ ОПРЕДЕЛЕНО»; PROCESS_COMPLETED → «ЗАВЕРШЕНО»; прочие/без имени → «! taskDefinitionKey»); (2) **удалить demo-делегата SetTaskStatusDelegate** («На согласовании»). Устранить taskStatus из payload/слушателей/consumer/TaskEventService/логов/тестов.
- Проектируется архитектором (пересмотр дизайна/ADR), затем реализация + тестирование + сдача.\n\n## ARCHITECTURE round-03 (удаление taskStatus): ADR-014, T-17..T-26\n\n- ADR-014: полное удаление `taskStatus` (вариант A). Поле удаляется из `TaskEventPayload` (движок+model, 7 полей, 6-арг read-совместимый конструктор); слушатели/consumer/`TaskEventService` без `taskStatus`; удаляются `SetTaskStatusDelegate` и узел `setTaskStatus` из BPMN (пере-связка start→sampleTask→end); формула: STARTED+имя→имя; PROCESS_COMPLETED→«ЗАВЕРШЕНО»; COMPLETED→«НЕ ОПРЕДЕЛЕНО»; прочие/без имени→«! key». Read-compat сохранён (Jackson игнорирует лишнее поле). Q-ARCH-03 (внешние потребители) → открыт.\n- Шаг: READY_FOR_DEVELOPMENT.\n\n## ARCHITECTURE_APPROVAL round-03 (Q-ARCH-03 + согласование)\n\n- Q-ARCH-03: внешних потребителей `data.taskStatus` НЕТ (закрыт). Пользователь СОГЛАСОВАЛ удаление `taskStatus` (breaking-change на запись, read-compat сохранён) и удаление demo-делегата/узла `setTaskStatus`. DEC-016. Переход к DEVELOPMENT.\n\n## DEVELOPMENT round-06 (удаление taskStatus, T-17..T-25)\n\n- Поле `taskStatus` удалено из `TaskEventPayload` (движок+model, 7 полей, 6-арг конструктор); слушатели/consumer/`TaskEventService` без `taskStatus`; `SetTaskStatusDelegate` + тест + узел `setTaskStatus` из BPMN удалены; формула по ADR-014. `./mvnw -B -pl process-engine -am test` → 93 unit.\n- Блокер: `TaskEventConsumerIT.java:509` (зона тестировщика) использовал удалённый 8-арг конструктор → testCompile по process-model падал. Вердикт: BLOCKED (отсутствует T-26, зона tester).\n\n## TESTING round-06 (T-26, удаление taskStatus)\n\n- `*IT.java` обновлены (цепочка 5→3 события, убраны taskStatus/«На согласовании»/узел setTaskStatus, добавлена проверка `data.has(\"taskStatus\")==false`); `TaskEventConsumerIT` переписан (14 тестов) под формулу ADR-014 + добавлен `consumerReadCompatibleWithLegacyTaskStatusField` (read-compat). Блокер снят.\n- `./mvnw -B verify` → BUILD SUCCESS (model 80/60, engine 95/31, gateway 1/2, 0 fail). AC 5/5. DEF-001 (major, testCompile) fixed; DEF-002 (minor, инфраструктурный шум embedded-Kafka) open. Вердикт: PASS.\n\n## ARCHITECTURE_REVIEW round-05\n\n- Вердикт: APPROVED (соответствие ADR-014, формула, read-compat, не-регресс подтверждены; замечания редакционные). next_step=delivery.\n\n## DELIVERY round-04 + ACCEPTANCE (финальная сдача)\n\n- Пользователь ПРИНЯЛ задачу (ответ «Принять», DEC-017): имя шага + глобальная публикация + удаление taskStatus + логи. AC-01..05 закрыты. Вердикт ACCEPTED_BY_USER → ACCEPTANCE → DONE.\n- Итог: задача TASK-010 завершена и принята.
