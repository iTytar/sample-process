# ADR-010: Авто-прогресс демо-процесса — ручной `userTask` `sampleTask` → автоматически завершающийся `serviceTask`; `taskStatus` в процессе

- Статус: **Accepted** (ревизия 3 — финал, DEC-016)
- Дата: 2026-12-06
- Роль: architect (TASK-008)
- Основание: DEC-016, DEC-013, AC-04, FR-04; закрытый вопрос тестировщика **Q-TEST-02**
  (`03-testing/round-05/questions-to-manager.md`)
- Согласуется с: ADR-003 (PROCESS_COMPLETED), ADR-002 (корреляция по `businessKey`),
  ADR-009 (источник состояния — `data.taskStatus`), DEC-018 (node/task-уровни событий)

## Контекст

Демо-процесс `sampleProcess` в `sample-process.bpmn` был построен на **ручном** `userTask`
`sampleTask` (`camunda:assignee="demo"`). В live-стенде его никто не завершает, поэтому
публикуются только события входа узла и создания Camunda-задачи (`STARTED`, `TASK_CREATED`),
а `TASK_COMPLETED`/`COMPLETED`/`PROCESS_COMPLETED` **не приходят**. В результате:
- цепочка событий демо не доходит до финала (`PROCESS_COMPLETED`);
- статус задачи в live «застревает» на промежуточном значении (см. Q-TEST-02).

Пользователь ожидает, что демо само доходит до `PROCESS_COMPLETED` и статус обновляется.

## Варианты (проверено в рамках текущего механизма публикации событий)

Механизм публикации (TASK-003/DEC-018, ADR-001..003) устроен так:
- **node-уровень** `ExecutionListener start/end` — срабатывает на вход/выход **любого**
  узла (`userTask` **и** `serviceTask`/`scriptTask`) → `STARTED`/`COMPLETED`;
- **task-уровень** `TaskListener create/complete` — **только** для `userTask`/external
  (`TaskService` создаёт ресурс Camunda `Task`) → `TASK_CREATED`/`TASK_COMPLETED`;
  для `serviceTask`/`scriptTask` ресурса-задачи нет → `TASK_*` **не публикуются**;
- **process-level** `ExecutionListener end` на `<process>` → `PROCESS_COMPLETED` (ADR-003).

### A) Заменить `userTask` на автоматически завершающийся `serviceTask` (предлагаемое)
- `sampleTask` становится `serviceTask` (no-op-делегат; узел входит и сразу выходит).
- Node-уровень остаётся → `STARTED`/`COMPLETED` публикуются.
- `taskStatus` задаётся **предыдущим** `scriptTask` `setTaskStatus` → непуст на `STARTED`,
  `COMPLETED`, `PROCESS_COMPLETED`.
- Цепочка демо: `STARTED → COMPLETED → PROCESS_COMPLETED` (3 события).
- Плюсы: демо само доходит до `PROCESS_COMPLETED`; `taskStatus` читаем на всех событиях;
  соответствует DEC-013; нет ручного шага.
- Минусы: `TASK_*` в демо не публикуются (для serviceTask — ожидаемо, FR-04 покрывается
  node-уровнем); контракт IT движка, ожидавший 5 событий, требует обновления.

### B) Оставить ручной `userTask`, добавить эндпоинт завершения в process-engine
- Вариант Q-TEST-02 (C): внешний вызов `complete` для userTask.
- Минусы: новый REST-эндпоинт, ручное действие в live, демо всё равно требует вмешательства.
  Не решает «демо само доводит до финала». Отклонён.

### C) `camunda:taskListener complete` без изменения типа узла — неприменим
- `complete`-слушатель срабатывает **только** после фактического завершения userTask;
  сам по себе не завершает задачу (не автопрогресс). Отклонён.

## Решение

**Вариант A.** В `bpmn/sample-process.bpmn` ручной `userTask` `sampleTask` заменяется на
**автоматически завершающийся `serviceTask`** (no-op-делегат `sampleAutoCompleteDelegate`),
а `taskStatus` устанавливается предыдущим **`scriptTask` `setTaskStatus`**
(`execution.setVariable('taskStatus','На согласовании')`). Node-уровневые
`executionListener start/end` (`taskEventPublishingListener`) сохраняются на `sampleTask`;
task-уровневые `taskListener` (`taskEventPublishingTaskListener`) **удаляются** из демо.
Process-level `executionListener end` (`processCompletionListener`) — без изменений (ADR-003).

- **События демо:** `STARTED → COMPLETED → PROCESS_COMPLETED` (3 события).
- **`data.taskStatus`** на всех событиях = «На согласовании» (DEC-013): непуст благодаря
  `setTaskStatus`, выполняемому **до** входа в публикующий `serviceTask`.
- **`data.taskDefinitionKey`** на node-событиях = `sampleTask`; на `PROCESS_COMPLETED` = `null`
  (ADR-003). **`data.taskId`** = `null` на node-/process-уровне (DEC-018). Корреляция — по
  `data.businessKey` (ADR-002).

Полная структура демо-BPMN — `design.md` §3.1.1.

## Последствия

### Положительные
- Демо **само доходит до `PROCESS_COMPLETED`**; цепочка `STARTED → COMPLETED → PROCESS_COMPLETED`
  видна в live (AC-04, Q-TEST-02 закрыт).
- Статус задачи в live обновляется по `taskStatus`/fallback (DEC-012/DEC-013) и доходит до
  финального без ручного шага.
- Контракт событий движка **не меняется** (тип `TaskEvent`, поля `data`, слушатели) —
  меняется только демо-BPMN; `TASK_*` остаются доступны для user/external процессов.

### Отрицательные / ограничения
- Для демо **не публикуются** `TASK_CREATED`/`TASK_COMPLETED` (serviceTask не создаёт ресурс
  Camunda-задачи). Это ожидаемо (FR-04 покрывается node-уровнем); при необходимости
  публикации `TASK_*` использовать user/external-узел.
- **Число событий демо меняется 5 → 3** — требуется обновление контрактных IT
  (процесс-движок/потребитель), зона тестировщика.
- Новый no-op-делегат `SampleAutoCompleteDelegate` — небольшой новый компонент
  process-engine.

## Затрагиваемые компоненты

- `process-engine`:
  - `bpmn/sample-process.bpmn` — `userTask` → `serviceTask` `sampleTask`; добавлен `scriptTask`
    `setTaskStatus`; удалены `taskListener` `create`/`complete` (node- и process-слушатели сохранены);
  - `delegate/SampleAutoCompleteDelegate` — **новый** no-op `JavaDelegate` (только демо).
- `process-model`, `process-gateway`, `process-ui/frontend` — **без изменений** (контракт
  события/DTO не меняется; потребитель по-прежнему читает `data.taskStatus`/fallback).

## Альтернативы, отклонённые явно

- Вариант B (эндпоинт завершения userTask) — требует ручного действия, не автопрогресс.
- Вариант C (`camunda:taskListener complete`) — не завершает задачу сам по себе.
