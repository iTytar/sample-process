# Requirements: TASK-003

## Цель

Подключить движок **Camunda** в модуль `process-engine` и обеспечить
**публикацию событий в Kafka при входе и при выходе из задачи**.

## Контекст

- Проект `sample-process` после TASK-001/002: 4 модуля, Java 21,
  Spring Boot 4.2.0 (`process-parent`), groupId `net.tyt.process`.
- `process-engine` — теперь jar-скелет (пакет `net.tyt.process.model` для
  model, `net.tyt.process.engine` для engine; `ModuleInfo`, `package-info`).
- `process-model` — сервис задач (Task + история состояний, REST 8081,
  файловый H2) из TASK-002.
- Схема зависимостей модулей (DEC-005 TASK-001): все независимы, `ui → gateway`.
- Стек: Spring Cloud BOM 2026.0.0 в `dependencyManagement` (gateway — WebFlux),
  Camunda/Kafka в проекте не присутствуют.
- Сборка: `./mvnw -B verify` из корня; surefire/failsafe в parent.

## Функциональные требования

- FR-01: Модуль `process-engine` включает движок Camunda (встраивается
  в Spring Boot-приложение).
- FR-02: При **входе в задачу** и при **выходе из задачи** в Kafka
  публикуется событие.
- FR-03: События публикуются в один топик `task-events` в формате
  **CloudEvents v1.0.1** (JSON, медиа-тип `application/cloudevents+json`).
- FR-04: «Задача» — **task-узел процесса Camunda** (user/service task);
  вход = старт узла, выход = завершение узла.
- FR-05: Модуль `process-engine` независим от `process-model`.
- FR-06: Минимальный `.bpmn` с одним user-заданием + REST-эндпоинт запуска
  процесса.

## Нефункциональные требования

- NFR-01: `./mvnw -B verify` из корня — `BUILD SUCCESS`.
- NFR-02: Java 21; Spring Boot — по умолчанию 4.2.0 (унаследовано от parent).
  **Исключение для `process-engine` (DEC-010):** модуль использует
  `camunda-bpm-spring-boot-starter` (Camunda 7.24), несовместимый с Boot 4.2.0,
  поэтому `process-engine` **пиннится на Boot 4.0.x / Jackson 3.1.x** (схема
  «module-level downgrade»: переопределение BOM только для этого модуля,
  остальные модули остаются на 4.2.0). Ограничение/риск — в § риски/DEC-010.
- NFR-02a: AC-01/корневой `./mvnw -B verify` — целостность реактора при
  разнице Boot-версий модулей (общий `process-parent` на 4.2.0).
- NFR-05: Совместимость Camunda с выбранной версией Boot (`process-engine` —
  Boot 4.0.x, Camunda 7.24) подтверждена (ADR-001, вариант B).
- NFR-03: Тесты изолированы от внешнего Kafka-брокера (без зависимости от
  сети/реального кластера; при необходимости — embedded/in-memory брокер,
  не требующий внешнего окружения).
- NFR-04: Нет секретов и реальных данных в коде и конфигурации.
- NFR-06: Правила стека java-spring.md (DI через конструктор, транзакции,
  конфигурация через @ConfigurationProperties).

## Критерии приёмки

- AC-01: `./mvnw -B verify` из корня — `BUILD SUCCESS`.
- AC-02: Движок Camunda поднимается в `process-engine` (Spring-контекст
  стартует; движок инициализируется).
- AC-03: При входе в задачу публикуется событие в Kafka (проверка — тест с
  embedded-брокером: ожидаемый топик/сообщение).
- AC-04: При выходе из задачи публикуется событие в Kafka.
- AC-05: Формат события — **CloudEvents v1.0.1** (`application/cloudevents+json`),
  топик `task-events`; обязательные атрибуты `specversion`="1.0", `id`,
  `source`, `type`; `type` ∈ {`net.tyt.process.task.started`,
  `net.tyt.process.task.completed`, `net.tyt.process.task.task-created`,
  `net.tyt.process.task.task-completed`}; `datacontenttype=application/json`;
  `data` — объект {processInstanceId, taskId, taskDefinitionKey, eventType
  (STARTED|COMPLETED|TASK_CREATED|TASK_COMPLETED), timestamp}. **`taskId`: `null`
  в STARTED/COMPLETED (node-уровень), не-null в TASK_CREATED/TASK_COMPLETED
  (task-уровень)** (DEC-018). FR-02/FR-04 сохраняются: события при входе/выходе
  task-узла (user и service) и по задаче.
- AC-06: REST-эндпоинт запуска процесса (`POST /api/v1/processes/{processKey}/start`)
  возвращает `202`/`200` и (например) processInstanceId; ошибки валидации — 400.

## Ограничения

- Зоны записи ролей согласно AGENTS.md.
- `git push` запрещён.
- Ответственность за несовместимость Camunda ↔ Boot 4.2.0 — зафиксировать
  решение в ADR.

## Вне scope

- Реализация бизнес-процессов / UI-экранов.
- Реальный Kafka-брокер (для сборки/тестов достаточно embedded-брокера).
- Маршрутизация через gateway (если не требуется).

## Открытые вопросы

Q-MGR-01..Q-MGR-05 — **все отвечены** (Camunda 7, task-узлы Camunda, один
топик + CloudEvents, независимый engine, минимальный BPMN + REST). Детали и
следствия — DESIGN (шаг архитектуры), ADR.
