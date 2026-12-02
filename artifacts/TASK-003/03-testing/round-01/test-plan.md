# План интеграционного тестирования — TASK-003, round-01 (TESTING)

- Роль: tester
- Раунд: 01
- Модуль: `process-engine` (Spring Boot 8082, встроенный standalone Camunda 7.24, Kafka-продюсер CloudEvents)
- Основание: `design.md` §12.2 (ИНТЕГРАЦИОННЫЙ КОНТРАКТ), §7 (REST), §9.2 (CloudEvents),
  ADR-002/003/005, `requirements.md` (AC-01..06), `decisions.md` (DEC-011/012/013/014/017)
- Зона: `process-engine/src/test/**/*IT.java` + `artifacts/TASK-003/03-testing/round-01/**`

## Матрица «AC → тест → тип → что проверяем»

| AC | Тест (класс.метод) | Тип | Что проверяем |
|---|---|---|---|
| AC-02 | `EngineApplicationTests.contextLoads` (unit/surefire, разраб.) | unit | Движок `taskEngine` поднимается, `KafkaTemplate` без брокера. Подтверждён в root verify (зелёный). |
| AC-03 | `ProcessLifecycleEventsIT.startAndCompletePublishesStartedThenCompletedCloudEvents` | integration | При входе в task-узел публикуется событие в Kafka: `type=net.tyt.process.task.started`, `data.eventType=STARTED`. |
| AC-04 | `ProcessLifecycleEventsIT.startAndCompletePublishesStartedThenCompletedCloudEvents` | integration | При выходе из task-узла публикуется событие: `type=...task.completed`, `data.eventType=COMPLETED`. Оба события — сначала STARTED, затем COMPLETED (порядок по ключу `processInstanceId`). |
| AC-05 | `ProcessLifecycleEventsIT.startAndCompletePublishesStartedThenCompletedCloudEvents` | integration | CloudEvents v1.0.1: `specversion="1.0"`, `id` — UUID, `source="process-engine"`, `type=...started|completed`, `datacontenttype=application/json`, `subject=pi:sampleTask`; `data` = {processInstanceId, taskId, taskDefinitionKey=sampleTask, eventType, timestamp (ISO-8601 UTC с Z)}; неизменный `processInstanceId` в обоих; `taskId`: STARTED не-null, COMPLETED — допускается null (DEC-012). |
| AC-06 | `ProcessStartApiIT.startSampleProcessReturns202WithProcessInstanceId` | integration | `POST /api/v1/processes/sampleProcess/start` → 202 + `StartProcessResponse.processInstanceId` (непустой). |
| AC-06 | `ProcessStartApiIT.blankProcessKeyReturns400` | integration | Пустой/blank `processKey` → 400 (+ `ApiError`). |
| AC-06 | `ProcessStartApiIT.nonexistentProcessReturns404` | integration | Несуществующий `processKey` → 404 + `ApiError` («Процесс не найден: nonexistent»). |
| AC-01 | `./mvnw -B verify` (корень) | e2e (сборка) | Корневой `verify` → BUILD SUCCESS. |

## Механизмы интеграционных тестов (design §12.2)

- `@SpringBootTest(webEnvironment = RANDOM_PORT)` — реальный Tomcat-порт, REST-проверки.
- `@EmbeddedKafka(partitions=1, topics="task-events")` + `@EmbeddedKafkaBroker` + `KafkaTestUtils` — консумер для AC-03/04/05.
- `@ActiveProfiles("test")` — in-memory H2 (application-test.yml, §11.2).
- REST-клиент — JDK `java.net.http.HttpClient` + `@LocalServerPort`
  (в Boot 4.x `TestRestTemplate` удалён из тест-класса `spring-boot-test:4.0.4` — проверено по артефакту).
- JSON-разбор — автоконфигурационный `ObjectMapper` (Jackson 3, `tools.jackson`).

## Зависимость тестов / порядок

- `ProcessLifecycleEventsIT` (AC-03/04/05): старт → 202 → захватить `processInstanceId` →
  завершить user-task (`taskService.createTaskQuery().processInstanceId(pi).singleResult()`
  → `taskService.complete(id)`) → прочитать из `task-events` два сообщения, отфильтровав по
  `processInstanceId`, проверить порядок STARTED → COMPLETED и контракт.
- `ProcessStartApiIT` (AC-06): отдельные сценарии 202/400/404. `@EmbeddedKafka` здесь
  НЕ используется — контракт AC-06 не зависит от брокера, а встроенный брокер в текущем
  состоянии модуля не стартует (см. `defects.md` → DEF-001; зона pom).

## Ожидаемый результат

Все IT-сценарии зелёные; `./mvnw -B verify` (корень) — BUILD SUCCESS; покрытие AC-01..06 — полное.
