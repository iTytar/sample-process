# Самопроверка: TASK-008, 02-development, round 08

## Команды и результат

### 1. Unit-тесты (surefire)

```bash
./mvnw -B -pl process-model -am test
```

**BUILD SUCCESS** — `Tests run: 71, Failures: 0, Errors: 0, Skipped: 0`.

Затронутые классы тестов:
- `TaskEventServiceTest` — 11 тестов (в т.ч. новые rev5-маппинги), 0 ошибок.
- `TaskEventConsumerTest` — 11 тестов, 0 ошибок (правок не потребовалось).

### 2. Полная проверка (failsafe-фаза)

```bash
./mvnw -B -pl process-model -am verify
```

**BUILD FAILURE** — ожидаемо (см. ниже): unit-фаза зелёная, падают 2 интеграционных
теста тестировщика `*IT.java`, подтверждающие **старый (rev3/rev4)** маппинг.

```
[ERROR] Failures:
[ERROR]   TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState:141->assertHistoryState:464
          expected: "На согласовании"  but was: "НЕ ОПРЕДЕЛЕНО"
[ERROR]   TaskEventConsumerIT.consumerFallsBackToNotDefinitionKeyWhenTaskStatusBlank:186->awaitState:431
          Задача ... не достигла состояния ! sampleTask; фактически: НЕ ОПРЕДЕЛЕНО
[INFO] Tests run: 54, Failures: 2, Errors: 0, Skipped: 0
```

### Разбор падений IT

Оба падения — **зона тестировщика** (`process-model/src/test/java/net/tyt/process/model/TaskEventConsumerIT.java`),
это `*IT.java`, который разработчик **не имеет права править**. Падения — прямое
следствие изменения маппинга `COMPLETED` по rev5 (DEC-020):

1. `consumerAppliesProcessEventsUpToCompletedState` (строка 140–142): ожидалось
   `taskStatus` («На согласовании») для **всех** 3 событий (rev3-логика «источник —
   taskStatus»). По rev5: `STARTED` → «На согласовании», `COMPLETED` → **«НЕ ОПРЕДЕЛЕНО»**,
   `PROCESS_COMPLETED` → **«ЗАВЕРШЕНО»**. Строка 141 (индекс 2, `COMPLETED`) теперь
   даёт «НЕ ОПРЕДЕЛЕНО».
2. `consumerFallsBackToNotDefinitionKeyWhenTaskStatusBlank` (строка 184–187): событие
   типа `COMPLETED` с `taskStatus=null` ожидало `"! sampleTask"` (старый фолбэк на `COMPLETED`).
   По rev5 фолбэк `! <key>` применяется **только к `STARTED`**; для `COMPLETED` → **«НЕ ОПРЕДЕЛЕНО»**.

## Закрытые задачи

- T-23 (process-model, rev5) — закрыто.
- T-25 (process-model, rev5) — закрыто.

## Известные ограничения

- Маппинг `COMPLETED` → «НЕ ОПРЕДЕЛЕНО» меняет ожидание внешних потребителей/IT,
  написанных под rev3/rev4 (DEC-020). Это согласованное изменение маппинга, не дефект.

## Что требуется от тестировщика (зона `*IT.java`)

Обновить `TaskEventConsumerIT` под rev5:
- `consumerAppliesProcessEventsUpToCompletedState`: ожидать цепочку
  «На согласовании» → «НЕ ОПРЕДЕЛЕНО» → «ЗАВЕРШЕНО» (а не трижды «На согласовании»).
- `consumerFallsBackToNotDefinitionKeyWhenTaskStatusBlank`: для проверки фолбэка
  `! <key>` использовать событие **`STARTED`** (не `COMPLETED`), т.к. по DEC-020-a
  фолбэк применяется только к `STARTED`.
- Проверить демо-финал: `PROCESS_COMPLETED` → «ЗАВЕРШЕНО» (DEC-019/020).
