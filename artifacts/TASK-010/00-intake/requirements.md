# Requirements: TASK-010 — имя шага в событии движка (node-level)

- Шаг: INTAKE, round-01
- Цель: **добавить в событие движка (node-level STARTED/COMPLETED) имя шага** (BPMN-узла) и использовать его в process-model как **текст состояния** (вместо текущего `state`).

## Контекст

Сейчас `process-engine` публикует CloudEvents-события узла, но `TaskEventPayload` несёт только `taskDefinitionKey` (id узла), `taskStatus`, `businessKey` и т.д. — имени узла (`name` из `<bpmn:* name="...">`) в событии нет. `process-model` (`TaskEventService.stateTextFor`) формирует текст состояния из `taskStatus`, а при пустом — фолбэк `"! " + taskDefinitionKey`. Требуется, чтобы **имена узлов** (например «Шаг 1») попадали в событие движка и **использовались вместо `state`** в process-model.

## Решения пользователя (intake)

1. **Источник имени в событии:** класть в событие **и `name`, и `id`**; если `name` у узла **не определён** — в поле имени **подставлять `id`** (taskDefinitionKey).
2. **Носитель имени:** только **node-level** события — `STARTED` (`@start`) и `COMPLETED` (`@end`) узла. `TASK_*`/`PROCESS_COMPLETED` имя шага не несут.
3. **Использование в process-model:** имя шага используется **вместо `state`** (текст состояния задачи в истории/`TaskState`).
4. **Оформление:** **новая задача** — изолированный TASK-ID (TASK-010), не связана со scope TASK-009.

## Функциональные требования

- **FR-01**: Контракт события движка `TaskEventPayload` (node-level) дополняется полем имени узла (далее — `taskName`/`stepName`), которое заполняется из BPMN: `name` узла; если `name` пуст/null — подставляется `taskDefinitionKey`.
- **FR-02**: `TaskEventPublishingListener` при публикации `STARTED`/`COMPLETED` заполняет новое поле имени узла (для node-level). Для task-level (`TASK_*`) и process-level (`PROCESS_COMPLETED`) поле имени — не заполняется / null.
- **FR-03**: CloudEvent `data` (Kafka) переносит новое поле имени узла; контракт события обратно-совместим (дополнительное поле).
- **FR-04**: `process-model` (`TaskEventConsumer`/`TaskEventService`) принимает имя шага из события и **использует его как текст состояния** (`TaskState.state`) вместо текущей логики `stateTextFor` (или наряду с ней — согласовать в дизайне).
- **FR-05**: События node-level несут имя шага; при этом существующие поля (`taskStatus`, `taskDefinitionKey`, `businessKey` и др.) сохраняются.

## Нефункциональные требования

- **NFR-01**: `./mvnw -B verify` — BUILD SUCCESS (все модули, unit+IT).
- **NFR-02**: Без новых внешних зависимостей; изменения — в `process-engine` и `process-model` (Java/Kafka/Camunda). Без изменений UI-стек-зависимостей (если UI не затрагивается).
- **NFR-03**: Обратная совместимость Kafka-контракта: добавление поля не ломает существующих потребителей.
- **NFR-04**: Секреты/PII не выводятся; логирование без PII.
- **NFR-05**: Зоны записи: `process-engine` — событие/слушатель/DTO; `process-model` — потребитель/сервис состояния; `pom.xml` при необходимости (не ожидается). UI НЕ затрагивается.

## Критерии приёмки

- **AC-01**: `TaskEventPayload` содержит новое поле имени узла; заполняется `name` узла, при пустом — `taskDefinitionKey`.
- **AC-02**: Для node-level (`STARTED`/`COMPLETED`) в CloudEvent `data` присутствует имя шага; для `TASK_*`/`PROCESS_COMPLETED` — отсутствует/`null`.
- **AC-03**: `process-model` использует имя шага как текст состояния (`TaskState.state`) — в истории задач отображается имя узла.
- **AC-04**: `./mvnw -B verify` — BUILD SUCCESS (unit + IT, без регресса).
- **AC-05**: Существующие события/потребители не ломаются (обратная совместимость контракта Kafka).

## Ограничения / вне scope

- Не менять поведение `GET/POST /processes`, `POST .../start`, `GET .../{key}/bpmn`, `DELETE .../{key}` (TASK-009).
- Не добавлять новых внешних зависимостей; свойства-панель моделлера не используется (вне scope).
- Не трогать UI (TASK-009 уже закрыт по UI-части).
- Не менять логику запуска процесса/деплоя.

## Вопросы к пользователю

Закрыты в intake (см. ответы выше). Все релевантные решения согласованы и зафиксированы в `decisions.md`.
