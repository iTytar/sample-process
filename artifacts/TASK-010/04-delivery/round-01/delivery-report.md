# Delivery report: TASK-010 — имя шага в событии движка (node-level) + глобальная публикация

- Шаг: DELIVERY, round-04 (финальная сдача после полного удаления `taskStatus` — DEC-015/016, ADR-014)
- Вердикт: **ACCEPTED_BY_USER** (после подтверждения пользователем; см. решение/ответ)

## Что реализовано

### 1. Имя шага в событии (taskName) — node-level
- **`TaskEventPayload`** (движок + model) — поле **`taskName`** (String, имя BPMN-узла).
- **`TaskEventPublishingListener`** — `taskName = getCurrentActivityName()`, fallback на `taskDefinitionKey`. Попадает в CloudEvent `data`.
- **`TaskEventService`** — `TaskState.state` определятся **именем шага** (ADR-014).

### 2. Удалён `taskStatus` (ADR-014, DEC-015/016) — новое
- Поле **`taskStatus` полностью удалено** из контракта события (`TaskEventPayload` = 7 полей: processInstanceId, taskId, taskDefinitionKey, eventType, timestamp, businessKey, taskName). Обратно-совместимый 6-арг конструктор (`taskName = null`) сохранён.
- Удалены чтение `taskStatus` из слушателей движка (`TaskEventPublishingListener`, `TaskEventPublishingTaskListener`, `ProcessCompletionListener`), из `TaskEventConsumer`, из `TaskEventService.stateTextFor`/`applyProcessEvent`, из логов.
- **Удалён demo-делегат `SetTaskStatusDelegate`** («На согласовании») и соответствующий узел `serviceTask setTaskStatus` из `sample-process.bpmn`; поток пересвязан `startEvent → sampleTask → endEvent`; `sampleTask` и `processCompletionListener` сохранены.
- **Read-compat сохранён**: старое событие с лишним полем `data.taskStatus` десериализуется (Jackson игнорирует неизвестный ключ), состояние определяется `taskName`/fallback. Подтверждено IT.

### 3. Глобальная публикация node-level событий (DEC-009/010/011)
- **`GlobalActivityNodeEventPublishingBpmnParseListener`** — публикует `STARTED`/`COMPLETED` для **всех task-узлов** любого загружаемого BPMN-процесса без ручной простановки слушателя; структурные элементы исключены (DEC-011). Регистрация в `ProcessEngineConfig`.
- **Защита от дублирования** (round-05): распознаёт ручного публикующего слушателя по delegate-выражению и не дублирует; узел без ручного — ровно один.
- **`sample-process.bpmn`** — ручные node-listener вычищены (глобальный механизм); `processCompletionListener` сохранён.

### 4. Логи (движок + model)
- **`process-engine`:** INFO «Шаг процесса [STARTED]/[COMPLETED]/[PROCESS_COMPLETED]» с key/name/pi/businessKey; DEBUG — шаги BPMN, CloudEvent, делегаты.
- **`process-model`:** INFO «Применено событие движка» несёт **`taskName`** (+ key); DEBUG — приём/корреляция/переход состояния. Уровни env-переключаемы (`LOGGING_LEVEL_NET_TYT_PROCESS_MODEL_*`), файловый лог `process-model.log` в `./.data/logs/` (общий том с движком).

## Формула состояния TaskState.state (ADR-014)

| Событие | state |
|---|---|
| `STARTED` (node-level) + непустой `taskName` | `taskName` (имя шага) |
| `PROCESS_COMPLETED` | «ЗАВЕРШЕНО» |
| `COMPLETED` (node-level) | «НЕ ОПРЕДЕЛЕНО» |
| прочие (`STARTED` без имени / `TASK_*`) | `"! " + taskDefinitionKey` |

## Как запустить/использовать

`./mvnw -B verify` (BUILD SUCCESS); стенд `docker compose up -d`. Логи — в `./.data/logs/` (both) и `docker compose logs -f <service>`.

**Поведение:** при запуске процесса на входе в каждый task-узел приходит `STARTED` с `taskName` → состояние задачи = имя шага. Процесс корректно доходит до userTask «Шаг 3» (`state="шаг 3"`); `COMPLETED` → «НЕ ОПРЕДЕЛЕНО»; `PROCESS_COMPLETED` (после ручного завершения userTask) → «ЗАВЕРШЕНО».

## Подтверждение критериев приёмки

| AC | Статус | Подтверждение |
|---|---|---|
| AC-01 (TaskEventPayload с именем; name, при пустом — id) | ✅ | unit + IT |
| AC-02 (node-level в CloudEvent data имя; TASK_*/PROCESS_COMPLETED — null) | ✅ | IT |
| AC-03 (process-model имя шага как TaskState.state) | ✅ | IT сквозное |
| AC-04 (`./mvnw -B verify` — BUILD SUCCESS) | ✅ | движок 95/31, model 80/60, gateway 1/2; 0 Fail/Err |
| AC-05 (обратная совместимость Kafka) | ✅ | 6-арг конструктор + `consumerReadCompatibleWithLegacyTaskStatusField` (read-compat подтверждён) |
| Доп. удаление `taskStatus` (DEC-015/016) | ✅ | поле удалено из контракта/логики/логов; делегат и узел `setTaskStatus` удалены; `data.has("taskStatus")==false` |
| Доп. глобальная публикация + отсутствие дублей (DEC-009/010/011) | ✅ | `GlobalNodeEventPublishingIT` + `ManualNodeListenerNoDuplicateIT` (ровно 1 на узел) |

## Известные ограничения / замечания

- **Процесс «останавливается» на userTask — рабочий wait-state:** `PROCESS_COMPLETED` придёт после ручного завершения задачи человеком. События о дальнейших шагах **приходят** (доходят до «Шаг 3»).
- **Имя шага в `state` — только для `STARTED`**; для `COMPLETED` — «НЕ ОПРЕДЕЛЕНО» (ADR-014, вариант B).
- **Breaking-change Kafka на запись**: поле `taskStatus` исчезает из новых событий (согласовано DEC-016, внешних потребителей нет; read-compat сохранён).
- **Ранее задеплоенная `user-v5-process.bpmn`** содержит остаток ручного node-listener — для фактического устранения дублей на живом стенде нужен **передеплой** процесса.
- **Длина `state` ≤ 100 симв.** — `taskName` обрезается.
- **DEF-002 (minor, инфраструктурный)**: шум остановки embedded-Kafka в тестах — тесты зелёные, не блокирует.
- **Git-коммиты не выполнены** менеджером (shell заблокирован в окружении); изменения в рабочей директории.

## Очистка окружения

- Стенд (docker) снят; порты 8080/8081/8082/9092 свободны; фоновые процессы/запущенные сборки остановлены (в т.ч. embedded Kafka тестов).
- Временные файлы/логи диагностики удалены; `./.data/` (H2 + файловые логи) сохранён как межзадачное состояние для анализа.
- `target/`, `node_modules/`, `.data/` — игнорируются (`.gitignore`); секреты не выводились.
