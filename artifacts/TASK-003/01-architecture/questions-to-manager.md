# Вопросы менеджеру — TASK-003, 01-architecture (round-01, ревизия 3)

Все вопросы Q-ARCH-01..04 **закрыты** решениями пользователя на
ARCHITECTURE_APPROVAL (итерация 1/3) и правкой пользователя (DEC-013).
Новых открытых вопросов нет.

## Ответ менеджера (заполнил менеджер по ответам пользователя 2026-12-02)

- **Q-ARCH-01 → DEC-010**: подтверждена интеграция Camunda 7 через
  `camunda-bpm-spring-boot-starter` (7.24.0) с **понижением `process-engine`
  до Spring Boot 4.0.x / Jackson 3.1.x** (вариант B) — отклонение от NFR-02
  применительно к модулю process-engine; остальные модули остаются на 4.2.0.
  Рекомендация архитектора (вариант A, standalone-ядро) отклонена
  пользователем. ADR-001 переведён в **Accepted** (вариант B).
- **Q-ARCH-02 → DEC-011**: `POST /api/v1/processes/{processKey}/start` →
  **202 Accepted** (тело `StartProcessResponse`); 400/404.
- **Q-ARCH-03 → DEC-012**: `data.taskId` для события **COMPLETED допустим null**
  (задача может быть снята); для STARTED — гарантирован.
- **Q-ARCH-04 → DEC-013** (правка пользователя на согласовании ревизии 2):
  события переименованы — **ENTERED → STARTED**, **EXITED → COMPLETED**;
  `type` = `com.tyt.process.task.started` / `.completed`; `data.eventType` =
  `STARTED` | `COMPLETED`. Внесено в ревизию 3 (design.md, ADR-002/003,
  tasks.md, step.json). Остальная семантика — без изменений.

## Открытых вопросов к менеджеру

Нет. Архитектура (ревизия 3) готова к согласованию с пользователем.
