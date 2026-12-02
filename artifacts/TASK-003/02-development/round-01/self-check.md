# Self-check — TASK-003, round-01 (разработчик, доработка — ревизия 5, DEC-017)

## Команды и результаты

| Команда | Результат | Комментарий |
|---|---|---|
| `./mvnw -B -pl process-engine test` | **BUILD SUCCESS** — 20 тестов, 0 ошибок | Все unit-тесты (19) + smoke `EngineApplicationTests.contextLoads` — зелёные. Движок standalone поднимается: `Process Engine taskEngine created`, схема `ACT_*` создана, `sampleProcess` задеплоен, `KafkaTemplate` без брокера. |
| `./mvnw -B verify` (корень) | **BUILD SUCCESS** — все 4 модуля SUCCESS | `process-parent`/`process-ui`/`process-gateway`/`process-model`/`process-engine` — SUCCESS. Failsafe — `No tests to run` (нет `*IT.java`, зона тестировщика). `repackage` через `spring-boot-maven-plugin:4.2.0` отработал корректно для Boot 4.0.4-приложения. |
| `./mvnw -B -pl process-engine dependency:tree` | См. ниже | **Подтверждает** цельный стек Boot 4.0.x + standalone-ядра Camunda 7.24.0; **закрывает Q-ARCH-06**. |

## Итоговый фактический резолв версий (dependency:tree, compile)

- **Camunda (standalone-ядро):** `camunda-engine:7.24.0`, `camunda-engine-spring-6:7.24.0`
  (явно из `camunda.version`, НЕ из BOM) — без Boot-стартера `camunda-bpm-spring-boot-starter`.
- **spring-framework → 7.0.6** (Spring 7.0.x): spring-context/spring-aop/spring-expression/
  spring-beans/spring-tx/spring-core/spring-jdbc — все 7.0.6.
- **spring-boot → 4.0.4** (все `spring-boot-*` = 4.0.4 — зафиксировано явно), `spring-boot-starter-*` = 4.0.4.
- **Jackson → tools.jackson 3.1.0** (`jackson-databind`, `jackson-core`) — целевая линия **3.1.x** (DEC-015). ✔
- **Micrometer → 1.16.4** (согласовано с spring-boot-micrometer-metrics:4.0.4). ✔
- **spring-kafka → 4.0.4**; `spring-boot-starter-kafka` = 4.0.4 (модуль `spring-boot-kafka` с `KafkaAutoConfiguration`).
- **h2 → 2.5.252** (runtime).

### Закрытие Q-ARCH-06 (совместимость standalone-ядра ↔ Spring-линия Boot 4.0.x)

`camunda-engine-spring-6:7.24.0` тянет `spring-context`/`spring-beans`/`spring-tx` = **7.0.6** —
то есть standalone-интеграция ядра работает на **Spring Framework 7.0.x**, хотя сам
артефакт собран под линию Spring 6. **Бинарная совместимость подтверждена эмпирически:**
smoke-тест (`EngineApplicationTests.contextLoads`) стартует контекст, создаёт движок
`taskEngine` (ENGINE-00001), создаёт схему `ACT_*`, парсит и деплоит `sample-process.bpmn`,
инициализирует `KafkaTemplate`. **Q-ARCH-06 закрыт положительно** — конфликта Spring 6 ↔ 7 нет.

## Что делал в доработке (после Q-DEV-03 → DEC-017)

1. **pom:** `camunda-bpm-spring-boot-starter` → `camunda-engine` + `camunda-engine-spring-6` (7.24.0).
2. **pom:** добавил `spring-boot-starter-kafka` (в Boot 4.x Kafka-автоконфигурация вынесена
   из `spring-boot-autoconfigure` в `spring-boot-kafka`; без него нет бина `KafkaTemplate`).
3. **pom:** зафиксировал версии всех `spring-boot-*` на 4.0.4 в `dependencyManagement` —
   иначе импорт BOM 4.0.4 не переопределяет их (оставались 4.2.0), что давало смешанный
   класс-путь и падение `NoSuchMethodError DefaultMeterObservationHandler.builder(...)`.
4. **config/ProcessEngineConfig.java** — ручная конфигурация `SpringProcessEngineConfiguration`
   (бины ProcessEngine/RepositoryService/RuntimeService/TaskService/HistoryService).
5. **config/EngineDeployer.java** — явный деплой `bpmn/sample-process.bpmn` (ApplicationRunner).
6. **application.yml / application-test.yml** — удалён блок `camunda.bpm.*` (конфиг — Java).
7. **sample-process.bpmn** — добавлен `camunda:historyTimeToLive="30"` (Camunda 7.24 HISTORY_AUDIT требует не-null TTL).
8. **Javadoc:** EngineApplication/ProcessService/ProcessEngineConfig/EngineDeployer — standalone-ядро.
9. **Импорт** `SpringProcessEngineConfiguration` — фактический пакет `org.camunda.bpm.engine.spring`.

## Покрытие (все зелёные)

- `CloudEventTest` — контракт CloudEvents v1.0.1 (`specversion=1.0`, `id` UUID, `source=process-engine`,
  `type=net.tyt.process.task.started|completed`, `subject`, `datacontenttype=application/json`,
  зеркальный `data`). (AC-05, FR-03)
- `TaskEventPublishingListenerTest` — `start`→STARTED, `end`→COMPLETED, прочее→без публикации;
  `taskId` в STARTED не-null, в COMPLETED может быть null (DEC-012). (AC-03/04 — trigger)
- `KafkaTaskEventPublisherTest` — `send(topic, processInstanceId, json)`, разбор json обратно
  в CloudEvents, исключение сериализации → `IllegalStateException`. (FR-03, AC-05)
- `ProcessServiceTest` — возврат processInstanceId, blank→IllegalArgumentException(400),
  не задеплоен→ProcessNotFoundException(404). (AC-06)
- `ProcessControllerTest` — `POST /api/v1/processes/{key}/start` → 202 + processInstanceId; 400; 404. (AC-06)
- `EngineApplicationTests.contextLoads` — **ПРОХОДИТ**: движок задачи поднимается (standalone),
  `processEngine.getName()=="taskEngine"`, `KafkaTemplate` создан без брокера. (AC-02, NFR-03)

## Известные ограничения / отклонения от дизайна (зафиксированы)

1. **Q-DEV-04 (не блокирует):** import-BOM 4.0.4 недостаточен — `spring-boot-*` не
   переопределяются (остались бы 4.2.0 → смешанный класс-путь → падение контекста).
   Версии `spring-boot-*` зафиксированы явно на 4.0.4 в `dependencyManagement`.
   Рекомендация: отразить в ADR-001/§16 (artifacts/01-architecture — не моя зона).
2. **Q-DEV-05 (не блокирует):** `camunda:historyTimeToLive="30"` в BPMN — требуется Camunda 7.24
   при `history=HISTORY_AUDIT` (иначе `ENGINE-12018`); в design §5 атрибута нет.
3. **Q-DEV-06 (не блокирует):** `spring-boot-starter-kafka` вместо «только `spring-kafka`» —
   в Boot 4.x Kafka-автоконфигурация вынесена в `spring-boot-kafka`; без starter-а нет `KafkaTemplate`.
4. **Пакет `SpringProcessEngineConfiguration`:** фактический — `org.camunda.bpm.engine.spring`
   (в design §4.1 указан `org.camunda.bpm.spring`) — уточнение FQCN из реального артефакта.
5. **Jackson 3.1.0** подтверждён (jackson-core/databind 3.1.0); сериализация `Instant` в ISO-8601 с `Z` ✔.
6. **`data.taskId` в COMPLETED** — допускается `null` (DEC-012) ✔.
7. **`spring-boot-maven-plugin`** — 4.2.0 (из `pluginManagement` родителя); `repackage`
   Boot 4.0.4-приложения отработал корректно на `./mvnw -B verify` (риск §16 не проявился;
   явная версия плагина не потребовалась). Отмечено как наблюдаемое.

## Незакрытое / на других шагах

- AC-01 (корневой `verify` → BUILD SUCCESS) — **подтверждён** (см. выше); финальное
  подтверждение в TESTING за тестировщиком.
- AC-03/AC-04/AC-05/AC-06 полноценно (события в Kafka через embedded-брокер, сценарий
  start+complete, CloudEvents-контракт, 202/400/404) — **зона тестировщика** (`*IT.java`),
  контракт по design.md §12.2.
- Никаких `*IT.java` и `src/test/resources/it/**` не создавалось (зона тестировщика).
- `data/**`, `target/**` не коммитились.
