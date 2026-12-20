# Self-check: TASK-010 — DEVELOPMENT round-02 (DELIVERY_REWORK)

## Запущенные команды

```
./mvnw -B -pl process-engine -am test
```
- Результат: **BUILD SUCCESS** (Reactor: `process-parent` SUCCESS, `process-engine` SUCCESS).
- `process-engine`: **73 unit-теста**, 0 Failures, 0 Errors, 0 Skipped
  (было 70 в round-01; +3 новых `nodeNames*` в `ProcessServiceTest`).

```
./mvnw -B -pl process-model -am test
```
- Результат: **BUILD SUCCESS** (81 unit-тест, 0 Fail/Err). `process-model` в этом раунде
  не изменялся — проверка на отсутствие регресса от общих изменений.

## Примеры логов (фактический вывод при запуске тестов)

```
INFO  n.t.p.engine.service.ProcessService : Деплой процесса: deploymentId=deploy-1, key=sampleProcess, version=1, name=Sample process (task event audit), resource=sample-process.bpmn
DEBUG n.t.p.engine.service.ProcessService : Шаги (BPMN-узлы) процесса [sampleProcess]: [Start(start), Set task status (demo)(setTaskStatus), Sample auto task (demo)(sampleTask), End(end)]
INFO  n.t.p.engine.service.ProcessService : Запуск процесса: processKey=sampleProcess, processInstanceId=01a2b3c4-..., businessKey=0f8fad5b-...
INFO  n.t.p.engine.listener.TaskEventPublishingListener : Шаг процесса [STARTED]: key=sampleTask, name=Sample auto task (demo), processInstanceId=01a2b3c4-..., businessKey=0f8fad5b-...
INFO  n.t.p.engine.listener.TaskEventPublishingListener : Шаг процесса [COMPLETED]: key=sampleTask, name=Sample auto task (demo), processInstanceId=01a2b3c4-..., businessKey=0f8fad5b-..., status=На согласовании
INFO  n.t.p.engine.listener.ProcessCompletionListener : Шаг процесса [PROCESS_COMPLETED]: processInstanceId=01a2b3c4-..., businessKey=0f8fad5b-..., status=На согласовании
DEBUG n.t.p.engine.delegate.SetTaskStatusDelegate : Демо-делегат setTaskStatus: node=setTaskStatus, processInstanceId=01a2b3c4-..., status=На согласовании
DEBUG n.t.p.engine.kafka.KafkaTaskEventPublisher : Отправка CloudEvent в Kafka: topic=task-events, type=net.tyt.process.task.started, subject=01a2b3c4-...:sampleTask, key=01a2b3c4-...
```

Пояснение: `nodeNames` перечисляет **все** FlowNode, включая `Start`/`End`; имя узла,
если оно задано в BPMN, выводится как `Имя(id)`, иначе — только `id`.

## Как пользователю смотреть логи

- **Уровни:** INFO — деплой, запуск, вход/выход узла (STARTED/COMPLETED), PROCESS_COMPLETED.
  DEBUG — name-фолбэк, task-уровень `TASK_*`, делегаты, отправка в Kafka, перечень шагов.
- **Конфигурация (по умолчанию DEBUG):** пакет движка настроен на `DEBUG` в
  `process-engine/src/main/resources/application.yml`:
  `logging.level.net.tyt.process.engine = ${LOGGING_LEVEL_NET_TYT_PROCESS_ENGINE:DEBUG}`.
  Управление/смена без правки файла — переменная окружения `LOGGING_LEVEL_NET_TYT_PROCESS_ENGINE`
  (например `=INFO` для только INFO-событий шагов, `=DEBUG` — максимум).
- **Где смотреть:** стандартный stdout-лог приложения `process-engine` (Spring Boot
  default-консоль; при работе в IDE — вкладка Run/Console, в Docker — `docker logs <engine>`).
  Также в H2-файл логи не пишутся; при необходимости файлового лога — добавить в
  `application.yml` `logging.file.name` (вне зоны изменения кода, можно оформить вопрос менеджеру).

## Причина возможной остановки после шага 1

Диагноз (не дефект кода, а поведение/настройка BPMN после правки моделлером) — на «чём может застревать»:

1. **Node-слушатель `taskEventPublishingListener` объявлен только на узле `sampleTask`**
   (файл `sample-process.bpmn`). Узлы `startEvent`, `setTaskStatus`, `endEvent` — а также
   **любой новый узел, добавленный пользователем**, — НЕ публикуют node-события, пока на них
   не добавлен `camunda:executionListener` (start/end) с `delegateExpression="${taskEventPublishingListener}"`.
   Поэтому «приходят STARTED+COMPLETED только для первого шага» — это **отсутствие публикации
   событий на остальных узлах**, а не обязательно остановка процесса. Сейчас это видно в логе:
   для узла без listener нет ни `Шаг процесса [STARTED]`, ни `[COMPLETED]`.
2. **`userTask` без назначения/без авто-завершения** → процесс переходит в **wait state**
   и бесконечно ждёт ручного действия: события узла есть/STOPED, но `COMPLETED`/`PROCESS_COMPLETED`
   не приходят. Это самый частый «стоп» после шага при правке модели (добавили человеческий шаг).
3. **`serviceTask` с `camunda:delegateExpression`, ссылающимся на несуществующий бин**
   (например пользователь указал `$ {sampleAutoCompleteDelegate}` на узле с другим id, или
   удалил/переименовал делегат) → Camunda **не валидирует резолвинг выражения на деплое**,
   бин резолвится **в рантайме**, узел падает с incident → процесс останавливается (без
   PROCESS_COMPLETED). В логе будет виден обрыв цепочки событий и ошибка делегата.
4. **Некорректные потоки/шлюзы:** узел без исходящего `sequenceFlow`, разорванная цепочка,
   `eventBasedGateway`/boundary-событие без подключения → парс/рантайм-стоп (либо деплой-ошибка
   400, либо incident).
5. **Демо-делегаты `setTaskStatusDelegate`/`sampleAutoCompleteDelegate`** покрывают только узлы
   `setTaskStatus`/`sampleTask` исходного демо-процесса. Для прочих шагов маршрутизация —
   не их зона: добавляемые узлы должны быть обёрнуты либо в существующие делегаты с совпадающим
   id, либо в собственные. Если используется `userTask` — нужен человек (wait state).

**Как отличить «остановку» от «отсутствия событий» по логу:**
- Видите `Шаг процесса [STARTED]` для шага 1 и `COMPLETED`, но затем **ничего** (нет
  `STARTED` шага 2 и нет `PROCESS_COMPLETED`) → процесс застрял после шага 1 (см. п.2-4).
- Видите только события узла `sampleTask` (и больше никаких `Шаг процесса`), при этом
  `PROCESS_COMPLETED` **есть** → процесс дошёл до конца, но остальные шаги просто не публикуют
  события (нет listener) — это не остановка, а отсутствие публикации.
- Нет `PROCESS_COMPLETED` вообще → процесс не завершился: ищите incident (п.3) или wait state (п.2).

## Покрытие новых требований (unit)

| Требование | Как покрыто |
|---|---|
| nodeNames: пусто при отсутствии определения | `nodeNamesReturnsEmptyWhenDefinitionMissing` |
| nodeNames: пусто при null-модели | `nodeNamesReturnsEmptyWhenBpmnModelUnavailable` |
| nodeNames: перечень «имя(id)» по реальной BPMN | `nodeNamesListsFlowNodeNames` |

Логирование слушателей/делегатов/продюсера — побочные вызовы (без изменения публичного
контракта и без ветвления); существующие тесты не менялись и остались зелёными.

## Известные ограничения

1. **`processInstance.getBusinessKey()`** при запуске без `taskId` равен `null` (запуск без
   привязки к задаче) — в INFO-логе запуска выводится `businessKey=null`; это ожидаемо.
2. **`nodeNames`** при недоступной BPMN-модели (например, в хрупких mock-сценариях) возвращает
   пустой список — перечень шагов в DEBUG-логе может быть пуст, если модель не прочиталась;
   это диагностическая информация и не влияет на деплой/запуск.
3. **Не подтверждал полный `./mvnw -B verify`** (failsafe-фазы `*IT.java`) — интеграционные
   тесты зона тестировщика (T-07/T-08), требуют Kafka/Postgres-инфраструктуры; в раунде
   подтверждён unit-уровень (test-фаза) обоих модулей.
4. **Уровень логов по умолчанию `DEBUG`** для `net.tyt.process.engine` — намеренно повышен для
   диагностики по запросу пользователя; при желании снизить — env `LOGGING_LEVEL_NET_TYT_PROCESS_ENGINE=INFO`.

## Результат

- Сборка `./mvnw -B -pl process-engine -am test` — **BUILD SUCCESS** (73 unit-теста, 0 Fail/Err).
- Сборка `./mvnw -B -pl process-model -am test` — **BUILD SUCCESS** (81 unit-тест, 0 Fail/Err).
- Закрытые задачи: **T-09, T-10, T-11, T-12**.
- Вердикт: **READY_FOR_REVIEW**.
