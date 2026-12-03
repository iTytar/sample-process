# ADR-003: Переиспользование существующих api/tasksApi.ts и types/task.ts; контракт API и backend-модули не изменяются

- Статус: принято
- Дата: 2026-12-03
- Связь: NFR-05, FR-03/FR-06, AC-02/AC-05/AC-06/AC-07, design.md §5, §10

## Контекст

TASK-006 меняет только поведение UI (модал создания, инлайн-редактор состояния).
Backend-контракт (process-model/gateway/engine) зафиксирован в
`api/tasksApi.ts` и `types/task.ts` (TASK-004): `listTasks`, `createTask`,
`changeState`, `ApiError`, типы `Task`/`TaskState`/`TaskEntry`/`TaskPage`/
`Urgency`/`TaskCreateRequest`/`StateChangeRequest`. Нужно решить: менять/расширять
эти модули или переиспользовать как есть.

## Варианты

- A) **Переиспользовать** `api/tasksApi.ts` и `types/task.ts` **без изменений**;
  вся логика вызова и типы — из уже существующего контракта.
- B) **Расширить/переписать** `api/tasksApi.ts` или типы под новые сценарии.
- C) **Продублировать** вызовы/типы в новых компонентах (свои fetch/типы).

## Решение

A.

## Обоснование

- **NFR-05**: backend-модули и контракт API не изменяются. Переиспользование
  существующих типов/вызовов — прямое следствие; изменение `tasksApi.ts` было бы
  необоснованным (endpoints те же: `POST /api/v1/tasks`, `PUT /api/v1/tasks/{id}/state`).
- **FR-03/FR-06** требуют те же запросы, что уже реализованы (`createTask`,
  `changeState`) — менять их нет необходимости.
- Вариант B навязал бы правки там, где логика (в т.ч. `checkResponse` →
  `ApiError`, транслирующий 400/404/500 в сообщение — AC-07) уже верна и
  протестирована в TASK-004.
- **AC-06** («backend `*IT` не регрессируют», «контракт не менялся») и **NFR-05**
  лучше всего подтверждаются отсутствием диффа в `tasksApi.ts`/`types/task.ts`
  и backend-коде. Вариант C (дублирование) рискован расхождением типов/ошибок.
- Стиль (NFR-04): новый код следует существующим компонентам — функциональные
  компоненты, хуки, импорт типов из `types/task`, использование `ApiError`.

## Последствия

- `api/tasksApi.ts`, `types/task.ts` — **без изменений**.
- Новые компоненты (`Modal`, рефакторинг `StateChangeControl`) используют
  существующие `createTask`/`changeState`/`listTasks` и типы.
- Правки ограничены `process-ui/frontend/src/**` (App.tsx, components, styles.css);
  `src/main`, `src/test`, `pom.xml` backend-модулей не затрагиваются (NFR-05).
- Backend `*IT` (failsafe) не изменяются; AC-06 подтверждается `./mvnw -B verify`
  (тестировщик).
- Зона: `process-ui/frontend/src/**`; `edit` у разработчика на фронт не
  распространяется — правки через `shell` (DEC-009 TASK-004).
