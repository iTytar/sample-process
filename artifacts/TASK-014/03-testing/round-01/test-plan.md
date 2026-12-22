# TASK-014, 03-testing round 1 — План тестирования (test-plan)

Роль: тестировщик. Дата: 2026-12-22.
Основание: `00-intake/requirements.md` (AC-01..05, FR/NFR), `01-architecture/design.md` (рев. 2),
ADR-001..004, `tasks.md` (блок тестировщика), `02-development/round-01/{changes,self-check}.md`,
`00-intake/decisions.md` (DEC-005: в 3 model-IT изменены только импорты).

## 1. Окружение и команды

| Параметр | Значение |
|---|---|
| Java | 21 (проект) |
| Сборка | `./mvnw` (Maven Wrapper 3.9.x), Linux |
| БД в IT | H2, `ddl-auto=update` (по существующей конфигурации IT, без изменений) |
| Kafka в IT | встроенный брокер IT-стендов (без изменений) |

Обязательные команды:

1. `./mvnw -B verify` — полный reactor (unit surefire + IT failsafe). **Основная.**
2. Структурные проверки (AC-01/03/04) — `grep`/`find`/`ls` по исходникам (таблица §2).
3. Сверка `git diff` 3 model-IT (DEC-005) — только импорты, без изменений ассертов.
4. `./mvnw -B -pl process-common dependency:tree` — зависимости common (NFR-04, под-проверка AC-04).

## 2. Матрица «критерий → проверка → тип»

| Критерий | Проверка | Тип | Инструмент |
|---|---|---|---|
| **AC-01**: `model.jpa` содержит ровно `TaskEntity`, `TaskStateEntity`, `ProcessStepEntity` с JPA-аннотациями; `@Entity` вне `jpa` отсутствует | (a) `grep -rln "@Entity" process-model/src/main` → ровно 3 файла в `jpa/`; (b) `ls jpa/` → ровно 3 файла; (c) содержимое сущностей сверить с JPA-маппингом (таблицы `task`, `task_state`, `process_step`, `@Column`, `@Enumerated(STRING)` для `Urgency`) | структурный + code-review | grep/ls/read |
| **AC-02**: `toDomain()`/`fromDomain(...)` у каждой сущности; round-trip сохраняет все поля доменной модели | unit-тесты разработчика `jpa/TaskEntityTest` (7), `jpa/TaskStateEntityTest` (9), `jpa/ProcessStepEntityTest` (5) — 21 тест, вкл. `acknoledged()==null`, `sourceEventId` не переносится, null→null; прогоняются в рамках `./mvnw -B verify` (surefire) | unit (зона разработчика, прогон в verify) | surefire |
| **AC-03**: пакет `model.dto` отсутствует; классы в `model.domain` | (a) `find process-model/src -type d -name dto` → пусто; (b) `ls model/domain` → 8 классов (Task, TaskState, ProcessStep, TaskPage, TaskEntry, TaskProcessLink, Urgency, ProcessStepTracker); (c) `grep "model.dto"` по всем src → 0 ссылок | структурный | grep/find/ls |
| **AC-04**: модуль `process-common` в root `pom.xml`, ровно 4 контракта (`api.ApiError`, `event.CloudEvent`+`of`, `event.TaskEventPayload(String eventType)`, `engine.EngineOutcome`); дублей в model/engine нет; `engine.event` — только `TaskEvent` | (a) root `pom.xml` `<modules>`; (b) `ls process-common/.../{api,event,engine}` → ровно 4 файла; (c) `find process-model/src process-engine/src -name ApiError/CloudEvent/TaskEventPayload/EngineOutcome.java` → 0; (d) `ls engine/event` → `TaskEvent.java` только; (e) `dependency:tree` common — только `jackson-annotations` + test | структурный + dependency:tree | find/ls/verify |
| **AC-05**: `./mvnw -B verify` зелёный; REST/Kafka API не изменились (существующие IT без изменения JSON-ассертов) | (a) полный `./mvnw -B verify`: reactor SUCCESS, 0 failures/errors; таблица по модулям; (b) `git diff` (base = commit до DEVELOPMENT round-01): в 3 model-IT (`TaskCompleteStepApiIT`, `TaskEventConsumerIT`, `ProcessStepStateIT`) изменены только импорты (по 2 строки, DEC-005); остальные 4 model-IT и все 15 engine-IT — 0 изменений; JSON-ассерты не тронуты | интеграционный (failsafe) + git diff | `./mvnw -B verify`, git |

## 3. Существующие IT, подтверждающие NFR-01/AC-05 (без изменений ассертов)

### process-model (91 тест)

| IT | Тестов | Покрывает (NFR-01) |
|---|---|---|
| `TaskApiIT` | 26 | CRUD `/api/v1/tasks`, 400-валидация, acknoledged-асимметрия, JSON-формы `Task`/`TaskState` |
| `TaskListIT` | 13 | пагинация `TaskPage` (size/page, 400 на некорректные параметры) |
| `TaskProcessLinkIT` | 8 | `POST /{id}/process`, nullable-поля `processKey/processInstanceId`, 400/404/409 |
| `TaskCompleteStepApiIT` | 12 | `POST /{id}/complete-step`: точный JSON запроса движку `{"step":{"id","name"}}`, 400/404/409/502/503, self-healing |
| `TaskEventConsumerIT` | 18 | Kafka-консьюмер: CloudEvent JSON (заголовок+data), все `eventType`, unknown → `{unknown, "!key"}`, дедупликация |
| `ProcessStepStateIT` | 13 | переходы состояний по событиям CloudEvent, трекер `process_step`, `GET /history`, append-only |
| `PersistenceIT` | 1 | схема/персистентность (таблицы без изменений) |

### process-engine (66 тестов, 16 IT)

REST API процессов/шагов, деплой/удаление BPMN, start с/без `taskId`, `PUT steps/complete`,
JSON Kafka `task-events` (CloudEvents envelope: `specversion`, `subject`, `data.eventType`-строка,
`data.taskName` — `ProcessLifecycleEventsIT`, `StandardStepEventsIT`, `TaskNameInCloudEventIT`),
step-completions (`RestartStepCompletionIT`, `StepCompletionApiIT`).

## 4. Необходимы ли новые IT

**Нет.** Обоснование:

- AC-01/AC-03/AC-04 — структурные критерии; покрываются проверками исходников (§2), IT не требуются.
- AC-02 — явным образом покрывается unit-тестами (T-04, 21 тест); в design §7.1 п. 3 это зафиксировано как достаточное покрытие round-trip.
- AC-05 — полностью покрыт существующими 91 model-IT + 66 engine-IT: JSON-ассерты REST и Kafka-контрактов (NFR-01) присутствуют в обоих модулях и не изменялись (git diff).
- Нет ни одного AC, не покрытого ни проверкой, ни тестом. Добавление IT без разрыва покрытия — избыточно.

## 5. Дефекты и вопросы

Дефекты (если обнаружены) — `defects.md`; вопросы менеджеру — `questions-to-manager.md` (формат `Q-TEST-NN`).

## 6. Критерий вердикта

`PASS` — только если: `./mvnw -B verify` → reactor SUCCESS, 0 failures/errors;
все AC-01..05 подтверждены (§2); открытых `blocker`/`major` дефектов нет.
Любое изменение JSON-ассертов существующих IT (отклонение от DEC-005) — дефект `blocker` (NFR-01).
