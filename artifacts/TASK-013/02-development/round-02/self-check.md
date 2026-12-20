# Self-check: TASK-013, DEVELOPMENT round-02 (DELIVERY_REWORK, DEC-009)

## 1. Сборка и unit-тесты

| Команда | Результат |
|---|---|
| `./mvnw -B -pl process-engine -am test` | **BUILD SUCCESS**, process-engine: `Tests run: 141, Failures: 0, Errors: 0, Skipped: 0` |
| из них `StepNormalizationServiceTest` | 14 кейсов (9 прежних TASK-012 — без изменений, 1 идемпотентный переделан под DEC-010: `...WhenNoServiceTaskAndListenerPresent` + 5 новых DEC-010) |
| из них `ProcessServiceTest` | 29 кейсов — 1 кейс дополнен вшитым listener'ом (`deployProcessDeploysOriginalBytesWhenNoServiceTaskAndListenerPresent`), прочее без изменений |
| `./mvnw -B -pl process-model -am test` | **BUILD SUCCESS**, process-model: `Tests run: 147, Failures: 0, Errors: 0, Skipped: 0` |
| из них `TaskEventServiceTest` | 23 кейса (19 прежних — без изменений + 4 новых по robustness-правилу) |
| полный `./mvnw -B verify` (IT) | **не запускался** — по заданию раунда IT за тестировщиком (TESTING round-02); `*IT.java`/`src/test/resources/it/**` не тронуты |
| `./mvnw -pl process-model jib:dockerBuild` | BUILD SUCCESS (образ с DEC-009-фиксом, для демо) |
| `./mvnw -pl process-engine jib:dockerBuild` | BUILD SUCCESS (образ с DEC-010) |

Известные ограничения:

- Остаточный случай двойного reorder (см. changes.md, «Ограничение правила») —
  не закрывается guard'ом; док. как риск (DEC-010 устранил основную причину —
  отсутствие `PROCESS_COMPLETED`).
- Guard покрывает `COMPLETED`/`PROCESS_COMPLETED`; поздний `STARTED` после
  завершения по-прежнему append'ит шаг-состояние (поведение round-01 сохранено —
  DEC-009 требует защиты только от затирания «ЗАВЕРШЕНО» событием `COMPLETED`).

## 2. Репродукция дефекта (стенд, ДО фикса)

Стенд: `docker compose` — kafka/engine/model/gateway healthy; образ
process-engine **актуальный** (классы образа == working tree: есть
`StepNormalizationService` (TASK-012) и
`GlobalActivityNodeEventPublishingBpmnParseListener` (TASK-010)) — пересборка
не требовалась. В БД движка: `Process_1` v3 (пользовательский, plain task-узлы,
**без listener'ов в XML**) и `sampleProcess` v10 (пользовательская модификация
classpath-образца: extra-узел plain `test_id`).

**Шаг 1. Создание задачи + запуск СТАРОГО определения** (через gateway :8080):

- `POST /api/v1/tasks` → `4687bc85-be80-4226-b6e3-9f54e80d98b7`
- `POST /api/v1/processes/Process_1/start` `{"taskId": …}` → pi **2725**

**Шаг 2. Логи движка** (`.data/logs/process-engine.log`, instance 2725):

```text
09:37:36.777Z INFO …TaskEventPublishingListener : Шаг процесса [STARTED]:   key=test_id,   name=test, processInstanceId=2725, businessKey=4687bc85-…
09:37:36.780Z INFO …TaskEventPublishingListener : Шаг процесса [COMPLETED]: key=test_id,   name=test, processInstanceId=2725, businessKey=4687bc85-…
09:37:36.781Z INFO …TaskEventPublishingListener : Шаг процесса [STARTED]:   key=test2-id,  name=test2, processInstanceId=2725, businessKey=4687bc85-…
09:37:36.782Z INFO …TaskEventPublishingListener : Шаг процесса [COMPLETED]: key=test2-id,  name=test2, processInstanceId=2725, businessKey=4687bc85-…
09:37:36.786Z INFO …service.ProcessService       : Запуск процесса: processKey=Process_1, processInstanceId=2725, …
```

Все 4 node-события за **5 мс** (plain `task`-узлы автозавершаются — «шаги
проскакивают started - completed»). **Строки `PROCESS_COMPLETED` для pi=2725
нет** — слушатель в старом BPMN не вшит → событие не публикуется никогда.

**Шаг 3. Логи process-model** (`.data/logs/process-model.log`, task 4687bc85-…):
корреляция по `businessKey` (основная ветка) для всех 4 событий; порядок строгий
(одна партиция, offset 79→82, reorder отсутствует); WARN/drop — **нет**:

```text
…eventType=STARTED,  … taskDefinitionKey=test_id,   taskName=test,  … → Применено: seq=2, state='СОЗДАНА'→'test'
…eventType=COMPLETED, … taskDefinitionKey=test_id,   …               → Применено: seq=3, state='test'→'НЕ ОПРЕДЕЛЕНО' (id 'test_id'→'undefined')
…eventType=STARTED,  … taskDefinitionKey=test2-id,  taskName=test2,  → Применено: seq=4, state='НЕ ОПРЕДЕЛЕНО'→'test2'
…eventType=COMPLETED, … taskDefinitionKey=test2-id,  …               → Применено: seq=5, state='test2'→'НЕ ОПРЕДЕЛЕНО' (id 'test2-id'→'undefined')
```

**Шаг 4. Финальное состояние** (`GET /api/v1/tasks/{id}/state` + `/history`):
`{"state":{"id":"undefined","name":"НЕ ОПРЕДЕЛЕНО"},"seq":5}` — **дефект
срепродуцирован** (ожидается «ЗАВЕРШЕНО»). В истории ровно 5 записей:
СОЗДАНА → test → НЕ ОПРЕДЕЛЕНО → test2 → НЕ ОПРЕДЕЛЕНО. События
`PROCESS_COMPLETED` в топике для pi=2725 нет (выдержки из топика — 4 node-
события; процесс-уровневого нет).

**Вывод диагностики**: корневая причина — вариант (B) в форме B′:
`PROCESS_COMPLETED` не применяется, т.к. **не публикуется** старым определением
(нет вшитого process-level end-listener'а в XML; глобального process-level
механизма в движке нет). state-машина process-model отработала штатно по
полученным событиям. Reorder (A) и ретрансляции (C) в репрод-сценарии не
наблюдались; robustness-фикс их закрывает независимо (ниже, §3.3).

## 3. Проверка фикса на стенде (образ process-model пересобран Jib'ом, `--force-recreate`, healthy)

### 3.1 Контроль: нормализованное определение (sampleProcess v10)

Задача `97c063a9-…` + `POST /api/v1/processes/sampleProcess/start` → pi 2731:

- после старта: `state = {"id":"sampleTask","name":"Sample auto task (demo)"}` (шаг **ждёт**, seq 2);
- `POST /api/v1/tasks/{id}/complete-step` → **200**;
- движок: `COMPLETED(sampleTask)` → `STARTED(test_id)`/`COMPLETED(test_id)` (extra plain-узел пользовательской модификации) → `PROCESS_COMPLETED` (логи движка 09:41:19.653–.656, pi=2731);
- финал: `state = {"id":"completed","name":"ЗАВЕРШЕНО"}, seq=6`. ✅ (нерегрессия полного цикла: старт → ждёт → клик 200 → «ЗАВЕРШЕНО»)

### 3.2 Операционный демо-редеплой: Process_1 v3 → v4

1. `GET /api/v1/processes/Process_1/bpmn` (v3) → правка XML: plain
   `<bpmn:task>` → `<bpmn:serviceTask>` (2 узла) + вшит process-level
   `<bpmn:extensionElements><camunda:executionListener event="end"
   delegateExpression="${processCompletionListener}"/></bpmn:extensionElements>`
   на `<bpmn:process>` (конвенция `sample-process.bpmn`).
   *(Первая попытка с непrefixed `<extensionElements>` → 400
   «Не удалось разобрать BPMN-модель для нормализации» — namespace; исправлено.)*
2. `POST /api/v1/processes` (multipart, через gateway) → **201**,
   `Process_1` **v4** (deploymentId 2738). Движок нормализовал:
   `GET …/Process_1/bpmn` (v4) — `userTask: 2`, `serviceTask: 0`, listener — есть.
3. Задача `4e1650f2-…` + `POST /api/v1/processes/Process_1/start` → pi **2741**:
   - после старта: `state = {"id":"test_id","name":"test"}` (seq 2) — **шаг ждёт**
     (автозавершения нет);
   - `POST /api/v1/tasks/{id}/complete-step` → **200** → `state =
     {"id":"test2-id","name":"test2"}` (seq 4; seq 3 — транзитное
     «НЕ ОПРЕДЕЛЕНО» между COMPLETED(test_id) и STARTED(test2), штатное окно
     design §8);
   - `POST /api/v1/tasks/{id}/complete-step` → **200** → финал `state =
     {"id":"completed","name":"ЗАВЕРШЕНО"}` (seq 6). ✅
   - история: СОЗДАНА → test → НЕ ОПРЕДЕЛЕНО → test2 → НЕ ОПРЕДЕЛЕНО → ЗАВЕРШЕНО.

**Заключение**: старому определению достаточно редеплоя (GET/POST bpmn) с
wait-state шагами и вшитым process-level listener'ом — шаги ждут «закончить
шаг», цикл «старт → клик → 200 → ЗАВЕРШЕНО» работает.

### 3.3 Live-проверка robustness-правила (ретрансляция COMPLETED после PROCESS_COMPLETED)

Опубликован в `task-events` (kafka-console-producer, partition 0, offset 93)
`COMPLETED` для pi=2741/task 4e1650f2-…/`test2-id` с **новым** CloudEvent.id
`11c63776-6cc7-4d82-b473-b6f2dab6aab5` (дедупликация по eventId не
применима) — т.е. имитация reorder/ретрансляции после завершения:

```text
09:43:08.585Z DEBUG …kafka.TaskEventConsumer   : Событие распарсено: topic=task-events, partition=0, offset=93, eventType=COMPLETED, … cloudEventId=11c63776-…
09:43:08.586Z DEBUG …kafka.TaskEventConsumer   : Корреляция по businessKey: resolvedTaskId=4e1650f2-…
09:43:08.591Z DEBUG …service.TaskEventService  : Событие пропущено — процесс уже завершён (терминальное состояние не затирается): taskId=4e1650f2-…, eventType=COMPLETED, sourceEventId=11c63776-…
```

`GET /api/v1/tasks/{id}/state` **до и после**: `{"id":"completed","name":"ЗАВЕРШЕНО"}, seq=6`
— без изменений; append в историю отсутствует (seq не вырос), трекер не
тронут. ✅ (без фикса это событие append'ило бы `{undefined, «НЕ ОПРЕДЕЛЕНО»}`
поверх «ЗАВЕРШЕНО» — поведение round-01).

## 4. Демо DEC-010 на стенде (образ process-engine пересобран Jib'ом, `--force-recreate`, healthy)

**Сценарий**: задеплой **нового** определения **без каких-либо listener'ов в XML**
(проверено: `grep -c executionListener dec010-demo.bpmn` = 0) → старт → шаг
ждёт → `complete-step` → «ЗАВЕРШЕНО» (process-level listener движок должен
добавить при нормализации).

1. Деплой через gateway `POST /api/v1/processes` (multipart, `demoProcess`,
   2 × `serviceTask` «Шаг 1»/«Шаг 2»): **201**, v1, deploymentId **2801**.
2. Нормализация движком (DEBUG-лог, 09:52:47):
   ```text
   2026-12-20T09:52:47.824Z DEBUG 1 --- [process-engine] n.t.p.e.s.StepNormalizationService : Нормализация BPMN: заменено serviceTask-узла(ов) = 2, добавлено process-level listener'ов (DEC-010) = 1
   ```
   `GET /api/v1/processes/demoProcess/bpmn` (v1) — `userTask: 2`, `serviceTask: 0`,
   в `<process>`:
   ```xml
   <extensionElements xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL">
     <camunda:executionListener delegateExpression="${processCompletionListener}" event="end"/>
   </extensionElements>
   ```
   (порядок атрибутов/вложенность — формат moddle, семантически идентичен
   конвенции `sample-process.bpmn`).
3. **Идемпотентность на classpath-пути** (автодеплой `sample-process.bpmn` при
   старте engine, 09:51:56, поток `[main]`):
   ```text
   Нормализация BPMN: заменено serviceTask-узла(ов) = 1, добавлено process-level listener'ов (DEC-010) = 0
   ```
   — вшитый listener демо-схемы **не продублирован**.
4. Задача `931d2d11-9eda-4a40-ae62-0cdd998796ad` +
   `POST /api/v1/processes/demoProcess/start` → pi **2804**:
   - после старта: `state = {"id":"step1","name":"Шаг 1"}` (seq 2) — **шаг ждёт**;
   - `POST /api/v1/tasks/{id}/complete-step` → **200** → `state =
     {"id":"step2","name":"Шаг 2"}` (seq 4; seq 3 — транзитное «НЕ ОПРЕДЕЛЕНО»,
     штатное окно design §8);
   - `POST /api/v1/tasks/{id}/complete-step` → **200** → финал `state =
     {"id":"completed","name":"ЗАВЕРШЕНО"}` (seq 6). ✅
5. Логи — движок (pi=2804) публикует `PROCESS_COMPLETED` **благодаря
   вшитому нормализацией listener'у**:
   ```text
   09:53:06.244Z INFO …TaskEventPublishingListener : Шаг процесса [COMPLETED]: key=step2, name=Шаг 2, processInstanceId=2804, businessKey=931d2d11-…
   09:53:06.248Z INFO …ProcessCompletionListener   : Шаг процесса [PROCESS_COMPLETED]: processInstanceId=2804, businessKey=931d2d11-…
   ```
   model (task 931d2d11-…): `PROCESS_COMPLETED` (offset 98, cloudEventId
   5bb26ea3-…) → `Применено событие: … eventType=PROCESS_COMPLETED, seq=6, …
   state='НЕ ОПРЕДЕЛЕНО'→'ЗАВЕРШЕНО' (id 'undefined'→'completed')`. ✅

**Заключение DEC-010**: любой деплой (UI/API, класс-путь, редеплой старых
определений) теперь публикует `PROCESS_COMPLETED` → «ЗАВЕРШЕНО» гарантировано;
ручное вшивание listener'а в XML больше не требуется (операционная заметка
обновлена в changes.md).

## 5. Запущено/остановлено

| Ресурс | Статус |
|---|---|
| Docker-стенд `process-stack` (kafka/engine/model/gateway) | **к началу раунда уже был поднят** (Up 14 минут, все healthy — поднят до начала шага, не мной); использован для репрод/демо (в т.ч. `--force-recreate process-engine` после Jib-сборки DEC-010); **по окончании остановлен `docker compose down`** (контейнеры + сеть `process-stack_process-net`), данные сохранены в `.data/` (конвенция DEC-001). Подтверждение остановки — в отчёте менеджеру |
| Образ `net.tyt.process/process-model:0.0.1-SNAPSHOT` (Jib, с DEC-009-фиксом) | пересобран и остался в docker daemon (артефакт сборки — для TESTING round-02/ручных проверок) |
| Образ `net.tyt.process/process-engine:0.0.1-SNAPSHOT` (Jib, с DEC-010) | пересобран и остался в docker daemon (нужен для TESTING round-02); process-gateway — без изменений |
| Maven/Jib/JVM-процессы | завершены (одноразовые команды) |
| Kafka-сообщения репрод/демо (pi 2725/2731/2741/2804 + no-op-симуляция) и задачи в H2 (4687bc85-…, 97c063a9-…, 4e1650f2-…, 931d2d11-…); Process_1 v4 и `demoProcess` v1 в H2 движка | остались в `.data/` (данные стенда сохраняются по конвенции; `demoProcess` — демонстрационное определение DEC-010; старые версии Process_1 v1..v3 не удалены) |
| `/tmp/opencode/task013/*` (BPMN-выгрузки, JSON репродов, dec010-demo.bpmn) | **удалено** `rm -rf` (выдержки перенесены в этот отчёт/changes.md) |

## 6. Зоны и чужие изменения

- Изменено **только**:
  - process-model: `service/TaskEventService.java` (main), `service/TaskEventServiceTest.java` (test);
  - process-engine: `service/StepNormalizationService.java` (main), `service/StepNormalizationServiceTest.java` + `service/ProcessServiceTest.java` (test) — **исключительно по DEC-010/DEC-009**, diff каждого файла проверен вручную (только мои hunk'и);
  - `artifacts/TASK-013/02-development/round-02/**`.
- process-gateway/**, process-ui/**, pom.xml (root, process-model, process-engine) —
  **0 изменений**; `*IT.java` и `src/test/resources/it/**` — не тронуты
  (в т.ч. чужие правки TASK-010 в `TaskEventConsumerIT` — нет).
- Остальные незакоммиченные чужие изменения working tree (TASK-009/010,
  .gitignore, opencode.jsonc, .opencode/**, process-engine/** кроме трёх файлов
  выше: listener'ы/payload/ProcessEngineConfig и untracked-файлы) — в коммит
  **не включены** (добавлены явным списком путей).
