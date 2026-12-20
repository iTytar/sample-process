# ADR-014: Полное удаление `taskStatus` из контракта события, логики состояния и демо-делегата

- Статус: Accepted (revision round-03, DEC-015)
- Дата: 2026-12-06
- Задача: TASK-010
- Основание: **DEC-015** (ответ пользователя: «убрать везде taskStatus, мы заменили его
  наименованием задачи»); ADR-009 (признаётся суперседированной в части `taskStatus`
  как источника состояния), ADR-011/ADR-012 (контракт `taskName` сохраняется),
  ADR-013 (глобальная публикация node-level не затрагивается)

## Контекст

С `TASK-008` поле `taskStatus` (processVariable «На согласовании» от demo-делегата
`SetTaskStatusDelegate`) было **источником состояния задачи** (ADR-009, DEC-012):
`TaskEventService.stateTextFor` маппил `STARTED`/`TASK_*` → `taskStatus` (fallback
`"! " + taskDefinitionKey`). С `TASK-010` источник текста состояния стал **именем шага**
(`taskName`, DEC-004/DEC-006, ADR-011/012). Пользователь (DEC-015, round-4 приёмки)
требует **полностью убрать `taskStatus`**: из контракта события, логики состояния и
логов; состояние задачи определяется **именем шага (`taskName`)**. Демо-делегат
`SetTaskStatusDelegate` («На согласовании») подлежит **удалению**.

`taskStatus` присутствует в: `TaskEventPayload` (движок + зеркало model),
слушателях (`TaskEventPublishingListener`, `TaskEventPublishingTaskListener`,
`ProcessCompletionListener`), `TaskEventConsumer`, `TaskEventService`
(`stateTextFor`/`applyProcessEvent`), processVariable`taskStatus` в
`sample-process.bpmn` (узел `setTaskStatus`), демо-делегате `SetTaskStatusDelegate`,
логах и тестах.

## Рассмотренные варианты

- **A. Полное удаление поля `taskStatus`** из `TaskEventPayload` обеих зон, из
  слушателей/consumer/service/логов, удаление `SetTaskStatusDelegate` и узла
  `setTaskStatus` из BPMN. — **выбрано (DEC-015).**
- B. Оставить поле `taskStatus` в контракте, но всегда `null` (не удалять) — требует
  не делать, чтобы оставался "на совести" декларация; противоречит DEC-015 («убрать
  везде») и оставляет мёртвое поле в контракте/слушателях/логах.
- C. Оставить поле, но исключить из логики состояния (только не читать) — контракт
  загрязняется, пользователь просил удалить везде; не соответствует DEC-015.
- D. Заменить `taskStatus` другим полем (напр. отдельное «статус») — вне scope, у
  пользователя нет такого требования; состояние — имя шага.

## Решение

1. **Удалить поле `taskStatus` из `TaskEventPayload`** (движок + зеркало
   process-model). Новый канонический рекорд (7 полей):
   `processInstanceId, taskId, taskDefinitionKey, eventType, timestamp, businessKey,
   taskName`. Обратно-совместимый конструктор без `taskName` (`taskName = null`),
   6 аргументов. Существующий конструктор для `taskStatus` **удаляется**.

2. **Удалить чтение processVariable `"taskStatus"`** из слушателей движка
   (`TaskEventPublishingListener`, `TaskEventPublishingTaskListener`,
   `ProcessCompletionListener`): больше не читать `execution/delegateTask.getVariable(
   "taskStatus")`, не передавать в `TaskEventPayload`, не логировать `taskStatus`
   (INFO/DEBUG). DEBUG-logs шага и корреляции — без `taskStatus`.

3. **Удалить `SetTaskStatusDelegate`** (файл + его `SetTaskStatusDelegateTest`) — статус
   «На согласовании» не нужен, источник состояния — `taskName`.

4. **Удалить узел `serviceTask setTaskStatus`** из `sample-process.bpmn` и
   пере-связать потоки: `startEvent → sampleTask → endEvent`
   (вместо `startEvent → setTaskStatus → sampleTask → endEvent`). Узел существовал
   только для установки `taskStatus`; после удаления делегата он ссылался бы на
   отсутствующий бин `${setTaskStatusDelegate}` (деплой упал бы). `sampleTask`
   (авто-завершение) и process-уровневый `processCompletionListener` сохраняются.

5. **`TaskEventService.stateTextFor`/`applyProcessEvent`** — убрать параметр
   `taskStatus` и его ветку. Новая сигнатура `applyProcessEvent(taskId, eventType,
   eventId, processInstanceId, taskDefinitionKey, taskName)` (каноническая) +
   делегирующий overload без `taskName` (5 аргументов, `taskName = null`) для
   обратной совместимости существующих unit/IT-вызовов. `stateTextFor(eventType,
   taskDefinitionKey, taskName)` — без `taskStatus`.

   **Итоговая формула состояния** (DEC-015, вариант B без `taskStatus`):
   ```
   1. STARTED (node-level) И taskName непуст   → taskName
   2. PROCESS_COMPLETED                        → «ЗАВЕРШЕНО»
   3. COMPLETED (node-level)                   → «НЕ ОПРЕДЕЛЕНО»
   4. прочие (STARTED без имени / TASK_CREATED / TASK_COMPLETED)
                                               → "! " + taskDefinitionKey
   ```
   Следствие: для `TASK_CREATED`/`TASK_COMPLETED` текст состояния теперь
   `"! " + taskDefinitionKey` (раньше — `taskStatus`). Это ожидаемое изменение —
   источника `taskStatus` больше нет; DEC-015 предписывает определять состояние именем
   шага (`taskName`), а для task-уровня имён нет (DEC-003) → fallback `! key`.

6. **`TaskEventConsumer`** — не читать `event.data().taskStatus()`; убрать его из
   DEBUG-лога приёма («Событие распарсено») и из INFO-лога применения («Применено
   событие движка»), и из аргументов `applyProcessEvent`.

7. **`TaskProperties`** — обновить javadoc: источник состояния — имя шага (`taskName`),
   а не `taskStatus`.

8. **`SampleAutoCompleteDelegate`** — обновить javadoc (убрать ссылки на
   `SetTaskStatusDelegate` и `taskStatus`); сам делегат остаётся no-op.

## Обратная совместимость Kafka (NFR-03) — решение и обоснование

- **Чтение старых событий (read-compat) сохраняется.** Новый рекорд `TaskEventPayload`
  в process-model не содержит `taskStatus`. Старое событие, пришедшее с полем
  `"taskStatus": "На согласовании"`, десериализуется корректно: Jackson (Tools Jackson 3,
  Spring Boot, `FAIL_ON_UNKNOWN_PROPERTIES=false` по умолчанию) **игнорирует неизвестный
  ключ** `taskStatus`, потребитель получает остальные поля как есть. Обратная совместимость
  чтения **не нарушается**.
- **Запись новых событий (produce) — осознанное изменение контракта.** Новые события
  НЕ содержат `taskStatus`. Это **breaking-change** для внешних потребителей, которые
  полагались на `taskStatus`. NFR-03 в исходной формулировке («добавление поля не ломает»)
  **не распространяется на удаление поля**; удаление — прямое требование DEC-015.
- **Вывод:** удаление поля выполняем; риск ломается только при наличии внешних
  потребителей `task-events`-топика, зависящих от `taskStatus` — таких в рамках проекта
  не зафиксировано (все производители/потребители в репо: process-engine → process-model,
  обновляются в одном раунде). См. риск №1.

## Последствия

- Положительные:
  - Контракт события, логика состояния и логи освобождаются от технического
    `taskStatus`; состояние определяется именем шага (`taskName`) — соответствует
    намерению пользователя (DEC-015).
  - Демо-цепочка упрощается: `STARTED(sampleTask) → COMPLETED(sampleTask) →
    PROCESS_COMPLETED`, состояние — «Sample auto task (demo)» → «НЕ ОПРЕДЕЛЕНО» →
    «ЗАВЕРШЕНО».
  - Нет мёртвого делегата/узла и processVariable.
- Отрицательные/риски:
  - **Breaking-change Kafka** (поле `taskStatus` исчезает из новых событий) — риск №1;
    митигируется отсутствием задокументированных внешних потребителей.
  - `TASK_CREATED`/`TASK_COMPLETED` теперь дают `"! " + taskDefinitionKey` вместо
    `taskStatus` — изменение отображаемого состояния task-уровня (принято DEC-015).
  - Уточнение: ADR-009 (делегированный в части `taskStatus`) помечается как
    суперседированная в этой части; остальная логика (маппинг по типу события) перенесена
    в формулу п.5.
