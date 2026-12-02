# План разработки — TASK-003, round-01

- Роль: developer
- Шаг: 02-development, раунд 01 (ДОРАБОТКА — ревизия 5, DEC-017)
- Основа: `01-architecture/design.md` (**ревизия 5**), `01-architecture/tasks.md` (ревизия 5),
  ADR-001..005, `00-intake/decisions.md` (DEC-001..017), `00-intake/requirements.md` (FR/NFR/AC).

> **Причина доработки:** прежний round-01 завершился `BLOCKED` (Q-DEV-03):
> `camunda-bpm-spring-boot-starter:7.24.0` несовместим с Boot 4.0.x (автоконфигурация
> ссылается на удалённый в Boot 4.0 класс `HibernateJpaAutoConfiguration`). Решение
> пользователя — **DEC-017**: переход на **standalone-ядро** Camunda 7
> (`camunda-engine` + `camunda-engine-spring-6`), ручная конфигурация
> (`ProcessEngineConfig` + `EngineDeployer`). Разрабатываем тот же раунд round-01.

## Закрываемые задачи (по tasks.md, ревизия 5)

| Задача | Название |
|---|---|
| T-01 | process-engine → Spring Boot-приложение (pom + BOM-понижение, main, конфигурация) |
| T-02 | Встроенный движок Camunda **standalone-ядром** (ADR-001 Accepted) + деплой BPMN |
| T-03 | Модель событий (TaskEvent, TaskEventPayload, CloudEvent) |
| T-04 | Слушатель ExecutionListener + BPMN |
| T-05 | Kafka-продюсер (KafkaTaskEventPublisher) |
| T-06 | Unit-тесты модели событий и слушателя |
| T-07 | REST API запуска процесса + обработка ошибок |
| T-08 | Удаление скелета, финальная проверка сборки, smoke-контекст |

## Порядок (по tasks.md)

T-01 → T-02 → T-03 → T-04 → T-05 → T-06 → T-07 → T-08 (T-05/T-06 после T-04).

## Затрагиваемые файлы

| Зона | Файл |
|---|---|
| pom | `process-engine/pom.xml` — **standalone-ядро** (`camunda-engine` + `camunda-engine-spring-6`), `spring-boot-starter-kafka`, явные версии `spring-boot-*` = 4.0.4 |
| main | `.../engine/EngineApplication.java`, `EngineProperties.java` |
| main | `.../engine/config/ProcessEngineConfig.java` (**новая**), `.../engine/config/EngineDeployer.java` (**новая**) |
| main | `.../engine/event/{TaskEvent,TaskEventPayload,CloudEvent}.java` |
| main | `.../engine/service/{TaskEventPublisher,ProcessService}.java` |
| main | `.../engine/listener/TaskEventPublishingListener.java` |
| main | `.../engine/kafka/KafkaTaskEventPublisher.java` |
| main | `.../engine/controller/ProcessController.java` |
| main | `.../engine/dto/{StartProcessResponse,ApiError}.java` |
| main | `.../engine/exception/{ProcessNotFoundException,GlobalExceptionHandler}.java` |
| main | `src/main/resources/application.yml` (**без `camunda.bpm.*`**), `src/main/resources/bpmn/sample-process.bpmn` (+ `historyTimeToLive`) |
| test | `.../engine/{CloudEventTest,TaskEventPublishingListenerTest,KafkaTaskEventPublisherTest,ProcessServiceTest,ProcessControllerTest,EngineApplicationTests}.java` |
| test | `src/test/resources/application-test.yml` (**без `camunda.bpm.*`**) |
| удаление | `.../engine/ModuleInfo.java`, `ModuleInfoTest.java`, `.../engine/service/package-info.java` (из прежнего раунда) |

## Отклонения от design.md (зафиксированы; см. questions-to-manager.md)

1. **Q-DEV-01 (закрыт DEC-015):** BOM-понижение — `spring-boot-dependencies:4.0.4`
   (вместо буквального `4.0.0` из текста дизайна) — чтобы фактически получить Jackson 3.1.x.
2. **Q-DEV-02 (закрыт DEC-016):** в `KafkaTaskEventPublisher` ловится
   `tools.jackson.core.JacksonException` (вместо удалённого в Jackson 3 `JsonProcessingException`).
3. **Q-DEV-03 (закрыт DEC-017):** переход на standalone-ядро Camunda (`camunda-engine` +
   `camunda-engine-spring-6`), отмена Boot-стартера.
4. **Q-DEV-04 (не блокирует):** import-BOM 4.0.4 **недостаточен** для coherent downgrade —
   `spring-boot-*` оставались 4.2.0 (смешанный класс-путь). Версии всех `spring-boot-*`
   зафиксированы явно на 4.0.4 в `dependencyManagement`. Цель DEC-010/015/017 достигнута.
5. **Q-DEV-05 (не блокирует):** добавлен `camunda:historyTimeToLive="30"` в BPMN (design §5
   без него; Camunda 7.24 + HISTORY_AUDIT требует не-null TTL).
6. **Q-DEV-06 (не блокирует):** добавлен `spring-boot-starter-kafka` (design §8/ADR-003
   утверждает, что достаточно `spring-kafka`; в Boot 4.x Kafka-автоконфигурация вынесена
   в отдельный модуль `spring-boot-kafka` — без starter-а нет бина `KafkaTemplate`).
7. **Фактическое уточнение:** `SpringProcessEngineConfiguration` в реальном артефакте —
   пакет `org.camunda.bpm.engine.spring` (в design §4.1 указан `org.camunda.bpm.spring`).
