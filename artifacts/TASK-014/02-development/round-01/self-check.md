# TASK-014, 02-development round 1 — self-check (developer)

Дата: 2026-12-22. Среда: Java 21.0.5, Maven 3.9.16 (`./mvnw`), Linux.

## 1. Команды и результаты

| Команда | Результат |
|---|---|
| `./mvnw -B -pl process-common -am test` (после T-01) | BUILD SUCCESS, 8 тестов |
| `./mvnw -B -pl process-model -am test-compile` (T-02, T-03) | BUILD SUCCESS |
| `./mvnw -B -pl process-model -am test` (T-02/T-03/T-04/T-05) | BUILD SUCCESS, 146 тестов, 0 failures |
| `./mvnw -B -pl process-engine -am compile` (T-06) | BUILD SUCCESS |
| `./mvnw -B -pl process-engine -am test` (T-06) | BUILD SUCCESS, 153 теста, 0 failures |
| **`./mvnw -B verify`** (финальный, весь reactor, unit + IT) | **BUILD SUCCESS**, 03:09 min |
| `./mvnw -B -pl process-common dependency:tree` (T-01) | только `jackson-annotations` (2.21, BOM root) + тестовые |

## 2. Итоговый `./mvnw -B verify` (реактор, 2026-12-22T10:15+03:00)

Reactor Summary: process-parent / process-common / process-ui /
process-gateway / process-model / process-engine — **все SUCCESS**,
BUILD SUCCESS, 03:09 min.

| Модуль | Unit (surefire) | IT (failsafe) | Fail/Err |
|---|---|---|---|
| process-common | 8 | — | 0/0 |
| process-model | 146 | 91 | 0/0 |
| process-engine | 153 | 66 | 0/0 |
| process-gateway | 1 | 2 | 0/0 |
| process-ui | npm-тесты (frontend) | — | 0 |

Всего: **308 unit-тестов (8+146+153+1) + 159 IT (91+66+2)**,
0 failures, 0 errors, 0 skipped.
В составе: 21 новый round-trip unit-тест (`jpa/TaskEntityTest` — 7,
`jpa/TaskStateEntityTest` — 9, `jpa/ProcessStepEntityTest` — 5) и 8 unit-тестов
process-common; удалены 22 теста `*DtoTest`/`model.event.TaskEventPayloadTest`
(замещены).

## 3. Сверка с FR/AC (design.md §15, tasks.md)

| Критерий | Статус | Подтверждение |
|---|---|---|
| FR-01 (JPA-слой в `model.jpa`, маппинг без изменений) | ✅ | `git mv` 3 сущностей; аннотации/таблицы/колонки/конструкторы без изменений; FQN в JPQL обновлены |
| FR-02 (сигнатуры `toDomain()/fromDomain()` по design §7) | ✅ | `TaskEntity.toDomain()` → `acknoledged=null`, сервис — `withAcknoledged(…)` (5 мест); `TaskStateEntity.toDomain()` — `taskId` без lazy, `sourceEventId` не переносится; `ProcessStepEntity` — `ProcessStepTracker` 7 полей 1:1; `fromDomain(null) → null` |
| FR-03 (`dto` → `domain`, поля/валидация без изменений) | ✅ | 6 классов `git mv` + package; в `Task` добавлен только `withAcknoledged`; `ProcessStepTracker` — новый record; `Urgency` остался (FR-07) |
| FR-04 (модуль `process-common`, root pom) | ✅ | модуль первый в `<modules>`; jar; без Spring/JPA/Kafka (dependency:tree) |
| FR-05 (перенос 4 контрактов + удаление дублей) | ✅ | 4 класса в common; в model/engine дублей нет (grep п. 4) |
| FR-06 (публичные сигнатуры сервисов — domain-типы) | ✅ | `TaskService/TaskEventService` возвращают `Task`/`TaskState`/`TaskPage`/`TaskEntry` (domain); `ProcessStepService.firstActiveStep` → `Optional<ProcessStepTracker>`; `CompleteStepService` работает с `ProcessStepTracker` |
| FR-07 (`Urgency` в domain, enum без изменений) | ✅ | `domain/Urgency.java` — 0 изменений; enum `engine.event.TaskEvent` — 0 изменений (сериализация `.name()` — имя enum не меняется) |
| AC-01 (нет `@Entity` вне `jpa`) | ✅ | grep п. 4 |
| AC-02 (round-trip `fromDomain(x.toDomain())` — все поля domain) | ✅ | 21 новый unit-тест, зелёные (вкл. явные ассерты: `acknoledged==null`, `sourceEventId` не переносится, process-поля не переносятся в `TaskEntity`) |
| AC-03 (пакет `model.dto` исчезает) | ✅ | `dto/` удалён (ApiError → common); grep `model.dto` = 0 |
| AC-04 (модуль + 4 контракта, дублей нет) | ✅ | grep п. 4 |
| AC-05 (verify зелёный, IT без изменения JSON-ассертов) | ✅ | verify BUILD SUCCESS; в 3 model-IT по DEC-005 изменены только импорты (git diff: по 2 строки), JSON-ассерты/логика — без изменений; engine-IT — 0 изменений |
| NFR-01 (внешние API/JSON без изменений) | ✅ | JSON-контракты не тронуты; `CloudEvent`/`TaskEventPayload` — те же поля/имена в JSON (`eventType` сериализуется именем enum как и раньше: `TaskEvent.STARTED.name() == "STARTED"`) |
| NFR-02 (схема БД без изменений) | ✅ | JPA-маппинг без изменений; IT (H2, `ddl-auto=update`) — 91 тест зелёные |
| NFR-03 (зелёный reactor) | ✅ | каждый T завершён зелёной сборкой модуля; финальный verify — весь reactor |
| NFR-04 (зависимости common минимальные) | ✅ | `jackson-annotations` + тестовые (см. п. 5) |
| NFR-05 (UI/gateway не затрагиваются) | ✅ | git status: 0 изменений в `process-ui/**`, `process-gateway/**` |

## 4. Grep-критерии (выполнены после финального verify)

| Критерий | Команда | Результат |
|---|---|---|
| В `process-model` нет `model.dto` | `grep -rn "model.dto" process-model/src` | 0 ссылок |
| `@Entity` только в `model.jpa` | `grep -rln "@Entity" process-model/src/main` | ровно 3 файла: `jpa/{TaskEntity,TaskStateEntity,ProcessStepEntity}.java` |
| Дублей common-контрактов в model/engine нет | `find process-model process-engine -name "ApiError.java" -o -name "CloudEvent.java" -o -name "TaskEventPayload.java" -o -name "EngineOutcome.java"` (вне target) | 0 файлов |
| Ссылок на `net.tyt.process.model.event` нет | `grep -rn "net.tyt.process.model.event" process-model/src process-engine/src process-gateway/src` | 0 ссылок |
| `engine.event` содержит только `TaskEvent` | `ls process-engine/src/main/java/net/tyt/process/engine/event/` | `TaskEvent.java` (единственный) |
| `new TaskEventPayload(` в engine main — 3 места | `grep -rc "new TaskEventPayload(" process-engine/src/main` | ровно 3: по 1 в каждом слушателе |
| 3 model-IT импортируют `common.event` (DEC-005) | `grep -l "import net.tyt.process.common.event" …{TaskCompleteStepApiIT,TaskEventConsumerIT,ProcessStepStateIT}.java` | все 3 файла |
| DEC-005: в IT изменены только импорты | `git diff -U0` по 3 IT | по 2 строки импортов на файл, ассерты нетронуты |
| `process-ui`/`process-gateway` не тронуты | `git status --short \| grep -c "process-ui\|process-gateway"` | 0 |

## 5. Известные ограничения и примечания

1. **`jackson-annotations` версии 2.21** разрешается в `process-common` из
   BOM root (spring-boot-dependencies 4.2.0), тогда как `process-engine`
   работает на Jackson 3.x. Это ожидаемое и согласованное поведение
   (ADR-002 п.5): пакет `com.fasterxml.jackson.annotation` стабилен между
   2.x/3.x, версии — за потребителем; аннотации `@JsonInclude(NON_NULL)`,
   `@JsonIgnoreProperties` компилируются и работают в обоих модулях
   (подтверждено: model/engine-тесты и IT зелёные, JSON-ассерты NFR-01
   не изменились).
2. Коммит раунда (`TASK-014: 02-development round-1`) и обновление
   `manifest.json`/`history.md` — зона менеджера (по указанию), не выполнены.
3. `TODO.md` имеет изменение, предшествующее раунду; не трогался.

## 6. Очистка окружения

- Запущено: только форграунд-сборки Maven (`./mvnw`, 6 запусков в раунде).
  Встроенные Kafka-брокеры (Embedded Kafka в IT) и Spring-контексты —
  подпроцессы сборок, остановлены самими тестами (по логам verify:
  graceful shutdown, Kafka/пools closed).
- Вручную запускать процессы, Docker-контейнеры/сети/томы, MCP-стенды,
  фоновые сервисы не требовалось; временных файлов/каталогов в проекте
  не создано (рабочие артефакты проверки компиляции — только в `/tmp`).
- Итог: чистое окружение, готово к переходу в ревью.
