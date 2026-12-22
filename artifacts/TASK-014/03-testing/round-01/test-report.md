# TASK-014, 03-testing round 1 — Отчёт о тестировании

Роль: тестировщик. Дата: 2026-12-22. Время прогона: 2026-12-22 11:20–11:23 (UTC+3).

## Вердикт: **PASS**

Все AC-01..AC-05 подтверждены; `./mvnw -B verify` — BUILD SUCCESS;
открытых дефектов `blocker`/`major` нет (дефектов в целом — не обнаружено).

## 1. Окружение

| Параметр | Значение |
|---|---|
| ОС | Linux |
| Сборка | `./mvnw` (Maven Wrapper 3.9.x) |
| Java | 21 (версия проекта) |
| surefire/failsafe | настроены в root `pom.xml` (`**/*IT.java` → failsafe, `verify`-фаза) — проверено, вопросов нет |
| БД в IT | H2 (`ddl-auto=update`) — существующая конфигурация IT, без изменений |
| Kafka в IT | встроенные брокеры IT-стендов, без изменений |

## 2. Прогнанные команды

| # | Команда (корень репо) | Результат |
|---|---|---|
| 1 | `./mvnw -B verify` | **BUILD SUCCESS**, 02:03 min, завершён 2026-12-22T11:23:03+03:00, exit 0 |
| 2 | `./mvnw -B -pl process-common dependency:tree` | compile-зависимости: только `com.fasterxml.jackson.core:jackson-annotations:2.21` (NFR-04); Spring/Kafka/Hibernate — только в `test`-scope (`spring-boot-starter-test`) |
| 3 | Структурные проверки (§4) | grep/find/ls — все пройдены |
| 4 | `git diff fcbdc3e..HEAD` по 3 model-IT | только импорты (DEC-005) |

## 3. Результаты `./mvnw -B verify` (полный reactor)

**Reactor Summary: все модули SUCCESS, BUILD SUCCESS.**

| Модуль | Время | Unit (surefire) | IT (failsafe) | Fail/Err/Skip |
|---|---|---|---|---|
| process-parent | 0.17 s | — | — | — |
| process-common | 0.96 s | 8 | 0 | 0/0/0 |
| process-ui | 6.65 s | — (npm ci + vite build, frontend-сборка) | — | 0 |
| process-gateway | 8.66 s | 1 | 2 (`GatewayWebIT`) | 0/0/0 |
| process-model | 43.41 s | 144 | **91** | 0/0/0 |
| process-engine | 01:03 min | 153 | **66** | 0/0/0 |
| **Итого** | **02:03 min** | **306** | **159** | **0/0/0** |

Состав IT process-model (91, без изменений ассертов): `TaskApiIT` 26,
`TaskEventConsumerIT` 18, `TaskListIT` 13, `ProcessStepStateIT` 13,
`TaskCompleteStepApiIT` 12, `TaskProcessLinkIT` 8, `PersistenceIT` 1.
Состав IT process-engine (66, 16 классов, без изменений):
`ProcessBpmnAndDeleteApiIT` 11, `ProcessesApiIT` 8, `ProcessTaskAttributesIT` 7,
`StepCompletionApiIT` 6, `StandardStepDeploymentIT` 6, `AllTaskTypesWaitStateIT` 5,
`ProcessCompletionListenerGuaranteeIT` 5, `StandardStepEventsIT` 3,
`ProcessStartWithTaskIdIT` 3, `ProcessStartApiIT` 3, `RestartStepCompletionIT` 2,
`TaskNameInCloudEventIT` 2, `GlobalNodeEventPublishingIT` 2,
`ManualNodeListenerNoDuplicateIT` 1, `ProcessLifecycleEventsIT` 1,
`WaitingStepVisibilityIT` 1 — суммарно 66 (см. лог прогона).

В составе unit: 21 round-trip тест конверсий (`jpa/TaskEntityTest` 7,
`jpa/TaskStateEntityTest` 9, `jpa/ProcessStepEntityTest` 5) и 8 unit-тестов
`process-common` (CloudEventTest 3, TaskEventPayloadTest 2, ApiErrorTest 3).

**Замечание (не дефект):** в self-check разработчика model unit указан как 146;
фактический прогон вернул **144** (состав файлов и зелёность совпадают, 21 round-trip
включён). Расхождение — в цифрах отчёта разработчика, не в коде; на AC не влияет
(все присутствующие тесты пройдены, 0 failures).

## 4. Матрица покрытия критериев приёмки

| AC | Проверка | Результат | Статус |
|---|---|---|---|
| **AC-01** | `grep -rln "@Entity" process-model/src/main` → ровно 3 файла: `jpa/{TaskEntity,TaskStateEntity,ProcessStepEntity}.java`; `ls model/jpa/` → ровно 3 файла; в `model.domain` (8 классов: Task, TaskState, ProcessStep, TaskPage, TaskEntry, TaskProcessLink, Urgency, ProcessStepTracker) `@Entity` нет; JPA-маппинг сохранён (таблицы `task`/`task_state`/`process_step`, `@Enumerated(STRING)` для `Urgency`); `PersistenceIT` 1/1 — персистентность без изменений | пройдена | **PASS** |
| **AC-02** | У всех 3 сущностей есть `toDomain()` и `static fromDomain(...)` (code-review сигнатур по design §7: `Task.toDomain().acknoledged()==null`, `sourceEventId` не переносится, `ProcessStepTracker` 7 полей 1:1, null→null); round-trip `fromDomain(x.toDomain())` — 21 unit-тест (`jpa/*Test`), все зелёные в verify | подтверждено | **PASS** |
| **AC-03** | `find process-model/src -type d -name dto` → пусто; `ls model/domain/` → 6 классов из бывшего `dto` + `Urgency` + `ProcessStepTracker`; `grep "model.dto"` по всем src (model/engine/common/gateway) → 0 ссылок | пройдена | **PASS** |
| **AC-04** | root `pom.xml`: `process-common` — первый модуль; в `process-common` ровно 4 контракта: `api/ApiError.java`, `event/CloudEvent.java` (+фабрика `of(source, type, payload)`), `event/TaskEventPayload.java` (`eventType` — `String`), `engine/EngineOutcome.java`; `find process-model/src process-engine/src` по 4 именам классов → **0 дублей**; `engine/event/` → только `TaskEvent.java`; `process-model/pom.xml` и `process-engine/pom.xml` зависят от `process-common`; `dependency:tree` common: compile — только `jackson-annotations:2.21` (NFR-04) | пройдена | **PASS** |
| **AC-05** | `./mvnw -B verify` — BUILD SUCCESS (таблица §3, 465 тестов, 0 failures/errors/skipped); сверка `git diff fcbdc3e..HEAD` (base — commit до DEVELOPMENT round-01): в 3 model-IT (`TaskCompleteStepApiIT`, `TaskEventConsumerIT`, `ProcessStepStateIT`) изменены **только по 2 строки импортов** (`model.event.*` → `common.event.*`, DEC-005) — JSON-ассерты и логика не тронуты; остальные 4 model-IT (`TaskApiIT`, `TaskListIT`, `PersistenceIT`, `TaskProcessLinkIT`) и все 16 engine-IT — **0 изменений**; `process-ui/**`/`process-gateway/**` — 0 изменений; REST/Kafka JSON-контракты подтверждены прохождением всех существующих JSON-ассертов (NFR-01) | подтверждено | **PASS** |

## 5. Новые/изменённые IT (зона тестировщика)

**Новые IT не добавлены, существующие IT не изменялись.** Обоснование (test-plan §4):

- AC-01/AC-03/AC-04 — структурные критерии: покрыты проверками исходников (§4).
- AC-02 — по design §7.1 п. 3 и T-04 явное покрытие unit-тестами (21 тест, зелёные).
- AC-05 — полностью покрыт существующими 91 model-IT + 66 engine-IT (16 классов) с JSON-ассертами REST/Kafka-контрактов, которые не изменялись (DEC-005 — только импорты в 3 IT).
- Разрывов покрытия AC нет → новые IT избыточны.

## 6. Дефекты

Дефектов не обнаружено (см. `defects.md`).

## 7. Вопросы менеджеру

Нет (см. `questions-to-manager.md`).

## 8. Очистка окружения (запущено/остановлено)

- Запущено: `./mvnw -B verify` (background-shell, завершён сам, exit 0) и
  `./mvnw -B -pl process-common dependency:tree` (foreground, завершён).
- Docker-контейнеры/сети/томы, MCP-стенды, фоновые сервисы не запускались.
- Embedded Kafka/Tomcat/H2 — подпроцессы сборки, остановлены JUnit/Maven
  (по логам: consumer unregistered, pools closed).
- Временные файлы прогона: `/tmp/opencode/task014-verify.log`,
  `/tmp/opencode/task014-common-deptree.log` — ключевые выдержки зафиксированы
  в этом отчёте; файлы удаляются по завершении шага (rm, подтверждено).

## 9. Зоны записи (проверено)

Изменено только `artifacts/TASK-014/03-testing/round-01/**`. `src/main/**`,
`pom.xml*`, `*IT.java`, `02-development/**`, `01-architecture/**` — не тронуты.
Git-коммиты не выполнялись (зона менеджера).
