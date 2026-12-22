# TASK-014 — Отчёт о сдаче (DELIVERY, round 1)

## Что реализовано

Внутренний рефакторинг Java-кода **без изменения внешнего REST/Kafka API, схемы БД, UI и gateway** (DEC-001..003):

1. **Новый модуль `process-common`** (пакет `net.tyt.process.common`, ровно 4 контракта):
   - `api.ApiError` (+`FieldError`, `@JsonInclude(NON_NULL)`);
   - `event.CloudEvent` (+общая фабрика `of(source, type, payload)`);
   - `event.TaskEventPayload` (`eventType = String`, обратно-совместимый 6-арг. конструктор);
   - `engine.EngineOutcome` (+`Kind`, 5 фабрик).
   Зависимости: только `jackson-annotations` (версия из BOM) + `spring-boot-starter-test`; без Spring/JPA/Jib.
2. **`process-model`**:
   - JPA-сущности → `net.tyt.process.model.jpa`: `TaskEntity`, `TaskStateEntity`, `ProcessStepEntity` (маппинг без изменений, NFR-02);
   - каждая сущность — `toDomain()` + статический `fromDomain(...)` (ADR-003, DEC-006);
   - `dto` → `domain`: `Task`, `TaskState`, `ProcessStep`, `TaskPage`, `TaskEntry`, `TaskProcessLink` (+`Urgency`, новый `ProcessStepTracker`); пакеты `dto` и `event` удалены;
   - сервисы работают на domain-типах на границе (FR-06); `firstActiveStep` → `Optional<ProcessStepTracker>`.
3. **`process-engine`**: дубли `dto/ApiError`, `event/CloudEvent`, `event/TaskEventPayload` удалены (заменены common-контрактами); `engine.event` — только `TaskEvent`; `event.name()` в 3 слушателях → JSON `task-events` байт-совместим (NFR-01).
4. **3 model-IT** (`TaskCompleteStepApiIT`, `TaskEventConsumerIT`, `ProcessStepStateIT`) — по DEC-005 изменены **только импорты** (по 2 строки в каждом), JSON-ассерты не тронуты.

## Как запустить / использовать

Изменений для пользователя нет: запуск, конфигурация и поведение — как прежде (root `mvn -B verify`; сервисы — по существующим runbook'ам предыдущих задач). REST/Kafka-контракты, порты, переменные окружения, схема БД — без изменений.

## Подтверждение критериев приёмки (тестирование, round 1)

| AC | Статус | Подтверждение |
|---|---|---|
| AC-01 | ✅ | `jpa/` — ровно 3 `*Entity` с `@Entity`; в `domain` (8 классов) `@Entity` нет |
| AC-02 | ✅ | `toDomain()`/`fromDomain(...)` по design §7; 21 round-trip unit-тест (зелёные) |
| AC-03 | ✅ | пакета `model.dto` нет; 0 ссылок |
| AC-04 | ✅ | `process-common` — ровно 4 контракта; 0 дублей в model/engine; `engine.event` — только `TaskEvent` |
| AC-05 | ✅ | `./mvnw -B verify` — **BUILD SUCCESS** (306 unit + 159 IT, 0 failures); в 3 model-IT по git diff — только импорты; JSON-ассерты остальных IT — 0 изменений |

Гейты: intake ✅, architecture (рев. 2) ✅, approval (APPROVED_BY_USER, DEC-004) ✅, development round 1 ✅, architecture review **APPROVED** ✅, testing **PASS** ✅. Дефектов blocker/major нет (дефектов в целом нет; OBS-01 — расхождение цифр unit в self-check разработчика 146 vs 144, на AC не влияет).

## Известные ограничения

- `jackson-annotations` в common разрешается BOM root на 2.21, в engine — 3.x: ожидаемо по ADR-002 п. 5 (аннотационный API стабилен), подтверждено зелёными IT (NFR-01).
- `TaskEntity.fromDomain` не переносит `processKey`/`processInstanceId` — поведение прежней `fromDto`, утверждено DEC-006.
- Внешнее (чужое) изменение `TODO.md` в репозитории намеренно не включалось в коммиты задачи.

## Очистка окружения

Подтверждение по отчётам суб-агентов (developer, architect, tester):
- Внешние процессы, Docker-контейнеры/сети/тома, MCP-стенды, фоновые сервисы **не запускались** — только форграунд/background-сборки Maven (всё завершилось, exit 0).
- Embedded Kafka / Tomcat / H2 в IT — подпроцессы сборок, остановлены самими тестами (graceful shutdown).
- Временные файлы/каталоги (логи в `/tmp/opencode/task014-*`) — удалены тестировщиком (подтверждено).
- Замечание менеджера: контрольный `docker ps`/`docker network ls`/`docker volume ls` менеджером не выполнялся (нет прав на docker-команды в окружении сессии); риск оценивается как нулевой — ни один суб-агент Docker-ресурсы не поднимал (docker-compose в задаче не использовался).

## Решение пользователя

**Принять** (2026-12-22) — замечаний нет.

## Вердикт

**ACCEPTED_BY_USER** (основание DEC-007). Переход: ACCEPTANCE.
