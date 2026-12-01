# Approval: TASK-002 — согласование архитектуры (ARCHITECTURE_APPROVAL)

- Итерация: 1/3
- Шаг: ARCHITECTURE_APPROVAL
- Вердикт: **DESIGN_REVISION**
- Дата: 2026-12-01
- Основание правок: DEC-014
- Примечание: запись итерации 1 (сводка + ответ пользователя). Файл
  сформирован по поручению менеджера; следующие итерации добавляются
  менеджером.

## Сводка, показанная пользователю (итерация 1)

- **Цель:** модуль `process-model` — самостоятельное Spring Boot-приложение
  (REST API, порт 8081): сущность `Task` (name, urgency, assignee,
  createdAt) с историей состояний (append-only, начальная запись
  «СОЗДАНА»), текущее состояние = последняя запись истории; хранение —
  файловый H2 `./data/h2/tasks`.
- **Ключевые ADR (ревизия 1):**
  - ADR-001 — миграции схемы: Flyway (`V1__init.sql`), `ddl-auto=validate`;
  - ADR-002 — история — отдельная таблица 1:N; `task.id` — UUID
    (приложение), записи истории — `BIGINT identity`;
  - ADR-003 — даты: `Instant`/UTC, `TIMESTAMP(6)`, ISO-8601 в JSON;
  - ADR-004 — единый формат ошибок `ApiError` (`@RestControllerAdvice`);
  - ADR-005 — превращение jar в Boot-приложение; веб-стек — Spring MVC.
- **Модель данных:** таблицы `task` (UUID PK) и `task_state_history`
  (BIGINT identity PK, FK CASCADE, `(task_id, id)`); текущее состояние —
  `(started_at DESC, id DESC)`.
- **API (5 эндпоинтов):** POST/GET `/api/v1/tasks[/{id}]`,
  GET `/history`, GET/PUT `/state`; DTO: `TaskCreateRequest`,
  `TaskResponse`, `TaskStateChangeRequest`, `TaskStateResponse`,
  `TaskStateEntryResponse`, `TaskHistoryResponse`, `ApiError`; маппинг —
  `TaskMapper`.
- **Риски:** Boot 4.x (Jackson 3), `validate` и маппинг `Instant`,
  параллельные `changeState`, CWD-зависимость файловой БД.
- **Состояние реализации на момент показа:** development round-01
  завершён (T-01..T-06, `mvn -B verify` зелёный, smoke пройден);
  DEC-011/DEC-012 (факты Flyway в Boot 4) — подтверждены разработкой.

## Ответ пользователя

Запрошены изменения (итерация 1 из 3), зафиксированы как **DEC-014**:

1. Переименовать `TaskStateHistory` → `TaskState` (сущность, таблица
   `task_state`, репозиторий, все упоминания).
2. Все id — UUID (включая id записи состояния); при этом сохранится
   однозначное определение «текущего состояния» = последней записи —
   механизм порядка без identity выбирает и обосновывает архитектор (ADR).
3. Создание и обновление схемы БД — через Hibernate
   (`spring.jpa.hibernate.ddl-auto`, режим «создание+обновление»);
   Flyway и SQL-миграции (`V1__init.sql`, `flyway-*`,
   `spring-boot-starter-flyway`) — убрать; ADR-001 переработать, старый —
   superseded.
4. DTO — ровно 2, по одному на сущность: `Task` и `TaskState` (record в
   `dto/`, поля как у сущности); у сущностей — `toDto()`/`fromDto()` по
   паттерну референса
   `activity-analizer/aa-domain/.../jira/entity` + `.../jira/dto`;
   `TaskMapper` — упраздняется. `ApiError` остаётся служебным DTO ошибок.
   REST-контракт 5 эндпоинтов выразить через эти 2 DTO.

## Вердикт

**DESIGN_REVISION** — архитектору: ревизия 2 `design.md`/ADR по DEC-014,
затем повторное согласование (итерация 2/3).

## Ход ревизии (заполняется по факту)

- 2026-12-01: ревизия 2 выполнена архитектором — `design.md` (ревизия 2),
  новые ADR-006 (UUID + `seq` на задачу), ADR-007 (`ddl-auto=update`
  вместо Flyway), ADR-008 (2 DTO, `toDto()/fromDto()`, `TaskMapper`
  упразднён); ADR-001 — superseded, ADR-002/003/005 — с пометками;
  задачи round-02 — `tasks-round-02.md`. Открытых вопросов — нет.
  Дальше: повторное согласование с пользователем (итерация 2/3).

## Итерация 2/3 (закрытие)

- Пользователь **предварительно согласовал** дизайн с правками DEC-014
  (ответ «согласованно», 2026-12-01) до повторного показа ревизии 2;
  повторный показ в явном виде не требуется.
- Замечания по ревизии 2: нет.
- Замечания менеджера (не блокирующие): опечатка в `design.md` §6.3
  («Тип транзаации») исправлена менеджером 2026-12-01.
- Решение: **DEC-016**.

## Итоговый вердикт

**APPROVED_BY_USER** (итерация 2/3; основание DEC-016) → DEVELOPMENT
round-02 по `tasks-round-02.md` (T-07..T-12).
