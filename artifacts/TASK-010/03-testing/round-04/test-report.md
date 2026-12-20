# Test report: TASK-010 — TESTING, round-04

- Задача: **TASK-010**
- Шаг: 03-testing, **round-04** (проверка лог-фикса + подтверждение фактической цепочки —
  developer round-04, DEC-014)
- Роль: tester
- Дата: 2026-12-06
- Вердикт: **PASS**

## Окружение

- Java 21+ (сборка на Java 25.0.3, проектный `java.version` — 21), Maven Wrapper
  (`./mvnw`), Spring Boot 4.x / Spring 7.x, Camunda 7 (standalone-ядро).
- ОС: Linux.
- Тестовые фреймворки: JUnit 5, AssertJ, Spring Boot Test, `@EmbeddedKafka`
  (Kafka 4.1.2), H2 (in-memory / file).
- Инфраструктура: встроенный Kafka-брокер (`@EmbeddedKafka`), H2 в памяти.
  Testcontainers не требуется (дизайн использует `@EmbeddedKafka`).

## Прогнанные команды

```bash
./mvnw -B verify
```

- Результат: **BUILD SUCCESS** (Reactor: `process-parent`, `process-ui`,
  `process-gateway`, `process-model`, `process-engine` — все SUCCESS).

Дополнительно (целевая проверка лог-фикса/цепочки в процессе отладки):

```bash
./mvnw -B -pl process-model verify -Dit.test='TaskEventConsumerIT' -Dfailsafe.failIfNoSpecifiedTests=false
```

- Результат: **BUILD SUCCESS**.

## Сводка тестов (unit + IT по модулям, из surefire/failsafe-отчётов)

| Модуль | Unit (surefire) | IT (failsafe) | Fail | Err | Skip |
|---|---|---|---|---|---|
| process-engine | 90 | 30 | 0 | 0 | 0 |
| process-model | 81 | 60 | 0 | 0 | 0 |
| process-gateway | 1 | 2 | 0 | 0 | 0 |

> `process-model` IT: **58 → 60** (+2 новых теста `TaskEventConsumerIT`, 0 Fail/Err).
> `process-engine` IT: 30 — без регресса (глобальная публикация не сломана).
> `process-ui` — фронтенд-модуль (npm-сборка); JUnit-тестов не имеет, Reactor SUCCESS.

Полная сборка `./mvnw -B verify` — `BUILD SUCCESS`, закрывает **AC-01..AC-05** и
**NFR-01**, подтверждает, что лог-фикс + глобальная публикация не сломали сборку.

## 1. Подтверждение лог-фикса (DEC-014.1) — `taskName` в INFO-логе

Правка разработчика: INFO-строка `TaskEventConsumer` «Применено событие движка» теперь
содержит `taskName` (+`taskStatus`/`taskDefinitionKey`).

Интеграционный контроль добавлен в `TaskEventConsumerIT` (перехват INFO-лога через
`ch.qos.logback ListAppender`); **фактический фрагмент** из консоли сборки:

```text
INFO n.t.p.model.kafka.TaskEventConsumer : Применено событие движка: taskId=79a799ed-..., eventType=STARTED, eventId=step3-started-1, taskName=Шаг 3, taskStatus=На согласовании, taskDefinitionKey=userStep3, seq=2
INFO n.t.p.model.kafka.TaskEventConsumer : Применено событие движка: taskId=c3e4c8d0-..., eventType=COMPLETED, eventId=step3-completed-1, taskName=Шаг 3, taskStatus=На согласовании, taskDefinitionKey=userStep3, seq=2
```

- При node-level `STARTED` INFO-лог содержит `taskName=Шаг 3` (имя узла). ✅
- При node-level `COMPLETED` INFO-лог также содержит `taskName=Шаг 3`. ✅
- **Вывод:** лог-фикс DEC-014.1 подтверждён — в читаемом INFO-логе применения события
  теперь видно имя шага, а не только идентификаторы.

## 2. Подтверждение фактической цепочки (DEC-014.2) — «дошёл ли процесс до шаг 3»

Сквозной сценарий подтверждён двумя расщеплёнными IT (движок и модель — отдельные
Spring Boot-приложения, общаются через Kafka; единый модуль не существует, поэтому
подтверждение как для AC-04):

1. **Движок — процесс дошёл до «Шаг 3»** (не-регресс, перезапуск):
   `GlobalNodeEventPublishingIT#publishesNodeEventsForAllModelerAddedTaskNodes`
   (`itGlobalNodeEventsProcess`: `start → serviceTask autoStepA → userTask userStep3
   «Шаг 3» → serviceTask autoStepB → end`). Для `userStep3` публикуется node
   `STARTED`/`COMPLETED` с `data.taskName == "Шаг 3"` и `taskDefinitionKey == "userStep3"`.
   Приход node-`STARTED` с именем «Шаг 3» означает, что процесс **достиг** userTask
   «Шаг 3» (иначе событие с этим именем не появилось бы). ✅
2. **Модель — имя шага попадает в `state`**: новый тест
   `TaskEventConsumerIT#consumerInfologCarriesTaskNameAndReachesStep3`: node `STARTED` с
   `taskName "Шаг 3"` → `TaskState.state == "Шаг 3"` (и `history[1].state == "Шаг 3"`),
   а «НЕ ОПРЕДЕЛЕНО» остаётся **только** после node-`COMPLETED`
   (`consumerInfoLogCarriesTaskNameForNodeCompleted` + `consumerIgnoresTaskNameForNodeLevelCompleted`,
   вариант B, DEC-006). ✅

**Вывод:** процесс доходит до userTask «Шаг 3», имя шага попадает и в INFO-лог, и в
`TaskState.state`. Итог «статус = НЕ ОПРЕДЕЛЕНО» ранее объяснялся последним применённым
событием `COMPLETED` (вариант B), а не тем, что процесс не дошёл до «Шаг 3» — теперь
это подтверждено фактически.

## Матрица покрытия критериев приёмки

| Критерий | Подтверждён | Как |
|---|---|---|
| AC-01 | ✅ | unit (dev, не-регресс): поле `taskName`, заполнение/fallback |
| AC-02 | ✅ | `TaskNameInCloudEventIT` + `GlobalNodeEventPublishingIT` (перезапуск): node → `taskName == имя узла`, `TASK_*`/`PROCESS_COMPLETED` → null |
| AC-03 | ✅ | `TaskEventConsumerIT#consumerUsesTaskNameAsStateForNodeLevelStarted`, `...#consumerInfologCarriesTaskNameAndReachesStep3`: `state == taskName` |
| AC-04 | ✅ | `./mvnw -B verify` → BUILD SUCCESS, без регресса |
| AC-05 | ✅ | `TaskEventConsumerIT` (COMPLETED → «НЕ ОПРЕДЕЛЕНО», blank/старое → fallback); обратная совместимость Kafka |
| **DEC-014.1** (лог-фикс) | ✅ | `consumerInfologCarriesTaskNameAndReachesStep3`, `consumerInfoLogCarriesTaskNameForNodeCompleted`: INFO-лог «Применено событие движка» содержит `taskName` (фрагмент лога выше) |
| **DEC-014.2** (дошёл до шаг 3) | ✅ | движок `GlobalNodeEventPublishingIT` (`STARTED userStep3 taskName="Шаг 3"`) + модель `consumerInfologCarriesTaskNameAndReachesStep3` (`state == "Шаг 3"`) |
| NFR-01 | ✅ | `./mvnw -B verify` — BUILD SUCCESS |

## Зоны NFR-05

Изменения **в раунде round-04** (developer + tester):

- `process-model/src/main/java/net/tyt/process/model/kafka/TaskEventConsumer.java` — лог-фикс
  (INFO-строка + `taskName`) — зона разработчика (main).
- `process-model/src/test/java/net/tyt/process/model/TaskEventConsumerIT.java` — +2 IT
  (лог-фикс + цепочка) — зона тестировщика (`*IT.java`).
- `artifacts/TASK-010/03-testing/round-04/**` — настоящий отчёт.

Проверка `git diff --name-only` / `git status`:

- `process-gateway`, `pom.xml` — **не изменены** (нет записей в `git status`).
- `process-ui/**` — изменения присутствуют в рабочем дереве, но **не из TASK-010
  round-04**: это внешние правки TASK-009 (frontend), зафиксированы ещё в round-03.
- `docker-compose.yml` — изменён в рамках devops **лог-настройки** (файловый лог
  `process-model.log`/`process-engine.log`, `LOGGING_LEVEL_...`, `LOGGING_FILE_NAME`,
  том `./.data/logs`) — допускается NFR-05 «docker-compose.yml (лог-настройка devops)».

**Вывод: NFR-05 соблюдён** — в round-04 изменены только `process-model` (main + test),
`artifacts/TASK-010/**` и `docker-compose.yml` (лог devops); `process-gateway`,
`process-ui`, `pom.xml` — без изменений от TASK-010.

## Риски / ограничения

1. **Сквозная цепочка «движок → Kafka → модель» подтверждена расщеплённо.** Поскольку
   `process-engine` и `process-model` — отдельные Spring Boot-приложения (разные
   модули), единый end-to-end тест невозможен; подтверждение получено парой
   complementary IT (движок публикует `STARTED` с `taskName="Шаг 3"`; модель из того же
   контракта строит `state="Шаг 3"`). Методология консистентна с подтверждением AC-04
   в предыдущих раундах.
2. **«НЕ ОПРЕДЕЛЕНО» после `COMPLETED`** — не дефект, а согласованное поведение
   (вариант B, DEC-006): имя шага логируется в INFO, но в `state` для `COMPLETED` не
   подставляется. Это и вызывало прежний симптом «статус — не определено» (последнее
   событие — `COMPLETED`). Подтверждено контрактными IT.
3. **Длина `state` (100 симв.)** — имя узла под обрезку (unit dev); риск задокументирован
   в design.md §11.4.
4. **Лог-фикс информационный**: поведение публикации/потребления и маппинга состояния
   не изменены (не-регресс подтверждён сборкой).

## Дефекты

Открытых дефектов (`blocker`/`major`/`minor`) — **нет** (см. `defects.md`). Лог-фикс
корректен; цепочка «дошёл до шаг 3» подтверждена; прежний симптом объяснён вариантом B,
а не дефектом.

## Вердикт

Все критерии `AC-01..05` подтверждены; `DEC-014.1` (лог-фикс: `taskName` в INFO-логе) и
`DEC-014.2` (процесс дошёл до шага 3, `state = имя шага`) подтверждены интеграционными
тестами; полная сборка `./mvnw -B verify` — **BUILD SUCCESS**; открытых `blocker`/`major`
нет; NFR-05 соблюдён. **Вердикт: PASS.**
