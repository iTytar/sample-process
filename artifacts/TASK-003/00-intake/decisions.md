# Decisions: TASK-003

| ID | Решение | Основание | Дата |
|---|---|---|---|
| DEC-001 | Реализация в модуле `process-engine`, пакет `net.tyt.process.engine`, groupId `net.tyt.process`, Java 21, Spring Boot 4.2.0 | TASK-001/002 (manifest, стек java-spring.md) | 2026-12-01 |
| DEC-002 | Модуль `process-engine` становится Spring Boot-приложением (по аналогии с process-model, DEC-006 TASK-002) | Задание пользователя | 2026-12-01 |

| DEC-003 | Платформа Camunda — **Camunda 7 (встроенный)** в Spring Boot (`camunda-bpm-spring-boot-starter`), BPMN-processEngine в том же приложении | Q-MGR-01 (Camunda 7) | 2026-12-01 |
| DEC-004 | «Вход/выход из задачи» = **task-узлы процесса Camunda** (user/service task): вход = старт узла (событие ENTERED), выход = завершение узла (событие EXITED). Задача — это task-узел BPMN, а не доменная Task process-model | Q-MGR-02 (узлы процесса) | 2026-12-01 |
| DEC-005 | Kafka: **один топик** `task-events`, формат — **CloudEvents v1.0.1** (JSON, медиа-тип `application/cloudevents+json`). Тесты — на embedded-брокере (`spring-kafka-test`), реальный брокер — вне scope/опционально | Q-MGR-03 (один топик + CloudEvents) | 2026-12-01 |
| DEC-006 | Модуль `process-engine` **независим** от `process-model` (сохраняем DEC-005 TASK-001): события публикует сам движок по своим task-узлам; межмодульной зависимости нет | Q-MGR-04 (независимый) | 2026-12-01 |
| DEC-007 | Объём BPMN — **минимальный** `.bpmn` с одним user-заданием (проверить вход/выход) + **REST-эндпоинт** для запуска процесса (например, `POST /api/v1/processes/{processKey}/start`) | Q-MGR-05 (минимальный + REST) | 2026-12-01 |
| DEC-008 | Контракт CloudEvents v1.0.1 (спека, изучена): обязательные атрибуты `specversion`(=«1.0»), `id`(UUID), `source`, `type`; опциональные `subject`, `time`, `datacontenttype`; данные — член `data`; `specversion=1.0`; типы `type`: `com.tyt.process.task.entered` / `com.tyt.process.task.exited`; `datacontenttype=application/json` | Спека CloudEvents v1.0.1 (json-format.md) | 2026-12-01 |
| DEC-009 | Источник события `source` = `process-engine` (URI-reference); `subject` = processInstanceId+taskDefinitionKey (идентификация задачи); `data` — объект {processInstanceId, taskId, taskDefinitionKey, eventType, timestamp} | Спека + дизайн-контекст | 2026-12-01 |
| DEC-010 | **TASK-003 — ARCHITECTURE_APPROVAL (итерация 1/3)**: подключение Camunda 7 — **вариант B: `camunda-bpm-spring-boot-starter` (Camunda 7.24) НЕ с standalone-ядром (ADR-001 вариант A/Proposed)**, с понижением `process-engine` до **Boot 4.0.x / Jackson 3.1.x** (module-level downgrade BOM — только для этого модуля; остальные — на 4.2.0). Это **отклонение от NFR-02 (унаследованный Boot 4.2.0) для модуля process-engine** и от рекомендации архитектора (A). Ответ пользователя на Q-ARCH-01 | Ответ пользователя (ARCHITECTURE_APPROVAL) | 2026-12-02 |
| DEC-011 | `POST /api/v1/processes/{processKey}/start` — **202 Accepted** (тело `StartProcessResponse`); ошибки — 400 (валидация/неизвестный ключ) / 404 (определение не задеплоено) | Ответ пользователя на Q-ARCH-02 | 2026-12-02 |
| DEC-012 | В CloudEvents `data.taskId` для события **EXITED допускается `null`** (задача может быть снята к моменту завершения узла); в ENTERED — гарантирован | Ответ пользователя на Q-ARCH-03 | 2026-12-02 |
