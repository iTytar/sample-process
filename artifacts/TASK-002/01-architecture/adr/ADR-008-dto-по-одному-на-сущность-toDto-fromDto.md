# ADR-008: DTO — ровно два, по одному на сущность; `toDto()`/`fromDto()` в сущностях; `TaskMapper` упраздняется

- Статус: принято
- Дата: 2026-12-01
- Основание: DEC-014 (согласование дизайна, итерация 1 из 3)
- Связь: FR-05, NFR-05, design.md §7, §8, §9, §14.1
- Референс: `activity-analizer/aa-domain/.../domain/jira/entity`
  (`JiraIssueEntity`, `JiraLinkEntity`) + соседний пакет
  `.../domain/jira/dto` (`JiraIssue`, `JiraLink`): одна сущность ↔ один
  DTO-класс (record), у сущности — `toDto()` и статический `fromDto(Dto)`.

## Контекст

DEC-014: DTO — **ровно 2**, по одному на сущность: `Task` и `TaskState`
(простой data-класс/record в пакете `dto`, поля как у сущности),
конвертация — `toDto()`/`fromDto()` в сущностях, по аналогии с референсом.
Набор ревизии 1: 7 DTO (`TaskCreateRequest`, `TaskResponse`,
`TaskStateChangeRequest`, `TaskStateResponse`, `TaskStateEntryResponse`,
`TaskHistoryResponse`, `ApiError`) + `mapper/TaskMapper`. Контракт REST
(5 эндпоинтов) должен быть выражен через эти 2 DTO.

## Варианты

- A) **Пара «сущность ↔ DTO» полный маппинг** (record в `dto/`, поля 1:1
  с полями сущности), конвертация — `toDto()`/`fromDto()` в сущности
  (аналог `JiraIssueEntity.toDto()/fromDto(JiraIssue)`), `TaskMapper`
  упраздняется.
- B) Сохранить per-purpose DTO (отдельные request/response-классы) +
  отдельный маппер (модель ревизии 1).

## Решение

A. Конкретно:

- `dto/Task` (record): `id, name, urgency, assignee, createdAt`
  — поля сущности `domain.Task`. Валидация (Bean Validation) задаётся на
  компонентах record (применяется на входе, `@Valid @RequestBody`):
  `name` — `@NotBlank @Size(max = 255)`; `urgency` — `@NotNull`;
  `assignee` — `@Size(max = 255)` (null допустим, DEC-009); `id`,
  `createdAt` — ограничений нет (системные поля, §7.2).
- `dto/TaskState` (record): `id, taskId, state, startedAt, seq` — поля
  сущности `domain.TaskState` (`taskId` — ключ задачи, плоское поле, а не
  вложенный `Task` — история не тащит тело задачи). Валидация на входе:
  `state` — `@NotBlank @Size(max = 100)`; остальные поля ограничений не
  имеют (системные, §7.2).
- `ApiError` **остаётся** отдельным служебным DTO для ошибок (ADR-004):
  это не «DTO сущности», DEC-014 допускает; формат ошибок не меняется.
- `mapper/TaskMapper.java` и `mapper/` — **удаляются**; маппинг явный
  (построчно, без рефлексии), размещён в сущностях.
- Сопоставление с DTO ревизии 1: `TaskCreateRequest` → роль **входа**
  `dto.Task`; `TaskResponse` → роль **выхода** `dto.Task`;
  `TaskStateChangeRequest` → роль **входа** `dto.TaskState`;
  `TaskStateResponse`/`TaskStateEntryResponse` → роль **выхода**
  `dto.TaskState`; `TaskHistoryResponse` → заменяется JSON-массивом
  `TaskState[]` (эндпоинт истории, design.md §7.1); `ApiError` → остаётся.

## Обоснование

- Прямое требование пользователя (DEC-014) и паттерн референса.
- Совместимость с правилом стека «DTO не смешивать с сущностями; маппинг —
  явный»: DTO — отдельные классы в отдельном пакете `dto/`, не
  встраиваются в сущности; маппинг — явный, построчный, без рефлексии.
  Расположение кода маппинга (в сущности, а не в отдельном маппере) —
  именно то, что предписывает DEC-014.
- Контракт REST на 2 DTO (design.md §7.1): история — JSON-массив
  `TaskState[]` в порядке возрастания `seq`; «текущее состояние» — одна
  запись `TaskState`; тело PUT — `TaskState` (зачётное поле `state`).
- Один DTO на сущность убирает дублирование полей между request/response
  парами и расхождения между ними (классический дефект per-purpose DTO).

## Последствия

- **Одинаковые simple-name у сущностей и DTO** (`Task`, `TaskState` в
  `domain/` и `dto/`) — прямое следствие DEC-014. Конвенция импортов
  зафиксирована (design.md §8, §9): в `service/` и `controller/` импортируются
  simple-name класса `dto.*`; сущности `domain.*` в этих классах
  обозначаются полностью квалифицированными именами. В `repository/`,
  `domain/` — импорты simple-name сущностей.
- `fromDto` — полный зеркальный маппинг (все поля, `fromDto(null) → null`,
  как в референсе). `TaskState.fromDto` строит отсоединённую (detached)
  ссылку `Task` с заданным только `id` (достаточно для FK-ключа); сущности
  из `fromDto` не сохраняются сервисом напрямую.
- Системные поля на **входе** игнорируются (design.md §7.2):
  `createTask` — `id`/`createdAt` из тела запроса; `changeState` —
  `id`/`taskId`/`startedAt`/`seq` из тела запроса. Генерация: id —
  `UUID.randomUUID()` в конструкторе сущности, `createdAt`/`startedAt` —
  `Clock`, `seq` — `max+1` (ADR-006).
- Unit-тесты конвертации — `TaskDtoTest`/`TaskStateDtoTest` (round-trip,
  null, `assignee = null`) заменяют `TaskMapperTest` (design.md §14.1).
