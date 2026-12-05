# ADR-002: Корреляция события движка с задачей через businessKey в `data` CloudEvent

- Статус: **Proposed** (на подтверждение пользователем на шаге ARCHITECTURE_APPROVAL)
- Дата: 2026-12-05
- Основание: DEC-001/DEC-002/DEC-003, FR-04, AC-04
- Автор: architect (TASK-008)

## Контекст

Сейчас `TaskEventPayload` (process-engine, TASK-003) содержит `processInstanceId`,
`taskId`, `taskDefinitionKey`, `eventType`, `timestamp`. **businessKey в событии
отсутствует**, а корреляция ведётся по `processInstanceId` + `taskDefinitionKey`
(node-уровень) / `taskId` (task-уровень). Это идентификаторы **инстанса процесса и
Camunda-задачи**, а не **доменной задачи** `process-model`. Для того чтобы
`process-model`-потребитель мог записывать статус **нужной** задачи (DEC-001/DEC-003),
нужен сквозной идентификатор доменной задачи в каждом событии — им является
**businessKey (= id задачи, DEC-002)**.

## Варианты

- **A) Добавить поле `businessKey` в `TaskEventPayload`** (сериализуется в `data` CloudEvent),
  заполняемое из processVariable `taskId` (== businessKey) в обоих слушателях. **Выбран.**
- B) Оставить корреляцию по `processInstanceId` и вести в `process-model` таблицу
  «процесс-инстанс → задача». Требует дополнительного хранилища соответствий и
  синхронизации; отклонён (проще и надёжнее нести id задачи в самом событии).

## Решение

- В `TaskEventPayload` (process-engine) добавляется поле `String businessKey`
  (nullable — для процессов, запущенных без `taskId`).
- Источник `businessKey` в обоих слушателях — **processVariable `taskId`** (гарантированно
  присутствует, когда процесс запущен с задачей, ADR-001):
  - node-уровень (`TaskEventPublishingListener`, `DelegateExecution`):
    `businessKey = (String) execution.getVariable("taskId")` (при отсутствии — `null`);
  - task-уровень (`TaskEventPublishingTaskListener`, `DelegateTask`):
    `businessKey = (String) delegateTask.getVariable("taskId")` (при отсутствии — `null`).
- Значение `businessKey` == `taskId` == **id доменной задачи** (совпадает с
  `businessKey` процесса из ADR-001). В обоих слушателях значение одинаковое, т.к.
  переменная `taskId` установлена один раз на старте процесса.
- `CloudEvent.of(...)` — без изменений по каркасу (businessKey уже внутри `data`).

### Замечание по источнику (факт платформы — подтвердить при реализации)

`DelegateTask` (Camunda 7.24) **не даёт** напрямую `getBusinessKey()`. Поэтому источник
`businessKey` в task-уровневом слушателе — processVariable `taskId`
(`delegateTask.getVariable("taskId")`), что существует на `VariableScope`. Для
node-уровня альтернативно доступен `execution.getBusinessKey()`; но для **единообразия**
в обоих уровнях берём переменную `taskId`. Если при реализации окажется, что
`getVariable("taskId")` на `DelegateTask` недоступен или переменная не видна — разработчик
фиксирует факт в `changes.md` и при сомнении задаёт вопрос менеджеру (паттерн
«не чинить молча», как Q-DEV-02 в TASK-003). Замысел: `data.businessKey` == id задачи.

## Последствия

- `process-model` коррелирует события по `data.businessKey` (= id задачи, DEC-003).
- Контракт событий расширяется новым полем данных (обратная совместимость: добавление
  поля в `data` не ломает существующие читатели, которые его игнорируют).
- Процессы, запущенные без `taskId`, публикуют события с `data.businessKey = null` —
  потребитель такие события **пропускает** (см. ADR-004).
- Требует изменения существующих unit/IT-тестов движка (добавляется поле в `data`,
  проверка его заполнения) — отражено в tasks.md.
