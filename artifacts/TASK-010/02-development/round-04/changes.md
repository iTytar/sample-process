# Changes: TASK-010 — round-04 (лог-фикс)

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `process-model/src/main/java/net/tyt/process/model/kafka/TaskEventConsumer.java` (≈строка 125) | В INFO-строку «Применено событие движка» добавлены поля `taskName`, `taskStatus`, `taskDefinitionKey`. Текст: `taskId={}, eventType={}, eventId={}, taskName={}, taskStatus={}, taskDefinitionKey={}, seq={}` | Чтобы при получении/применении события в читаемом INFO-логе было видно имя шага (`taskName`, напр. «шаг 3»), а не только идентификаторы (DEC-014, пункт 1). `taskStatus`/`taskDefinitionKey` добавлены для полноты контекста шага | TASK-010 (DEC-014) |

Извлечение `taskName` из `event.data().taskName()` (строка 96) и прокидывание его в
`taskEventService.applyProcessEvent(..., taskName)` уже было реализовано (TASK-010,
ADR-011) — дополнительных правок не потребовалось.

`TaskEventService.applyProcessEvent` / `stateTextFor`: DEBUG-лог перехода состояния уже
содержит `taskName` и `state='old'→'new'` (строки 176-180) — правок не потребовалось.
Логика дедупликации и маппинга состояния (ADR-009/ADR-012, DEC-006 вариант B) не
затронута.
