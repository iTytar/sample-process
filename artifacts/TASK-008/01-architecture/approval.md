# Approval: TASK-008 (ARCHITECTURE_APPROVAL, ревизия 5)

- Роль: manager
- Раунд: 08 (DELIVERY_REWORK)
- Итерация: 5/5 (ревизия 5)
- Вердикт: APPROVED_BY_USER
- Дата: 2026-12-06

## Сводка решения

**DEC-020** — явный и простой маппинг состояния задачи по типу события:
- `STARTED` → `data.taskStatus`
- `COMPLETED` → «НЕ ОПРЕДЕЛЕНО»
- `PROCESS_COMPLETED` → «ЗАВЕРШЕНО»

**DEC-020-a** — фолбэк для `STARTED` при неопределённом `data.taskStatus`: `"! " + taskDefinitionKey` (только для STARTED; COMPLETED → всегда «НЕ ОПРЕДЕЛЕНО», PROCESS_COMPLETED → всегда «ЗАВЕРШЕНО»).

**Итоговая формула** (rev5, ADR-009):
```
stateTextFor(eventType, taskStatus, taskDefinitionKey) =
    eventType == "PROCESS_COMPLETED" ? "ЗАВЕРШЕНО"     // DEC-019/020
  : eventType == "COMPLETED"         ? "НЕ ОПРЕДЕЛЕНО"  // DEC-020
  : STARTED                          : taskStatus не пуст ? taskStatus : "! " + taskDefinitionKey  // DEC-020-a
```

**Демо-цепочка:** «На согласовании» (STARTED) → «НЕ ОПРЕДЕЛЕНО» (COMPLETED) → «ЗАВЕРШЕНО» (PROCESS_COMPLETED).

## Затрагиваемые файлы

**process-model (зона разработчика):** `service/TaskEventService` (`stateTextFor(eventType, taskStatus, taskDefinitionKey)`), `kafka/TaskEventConsumer` (передача `taskDefinitionKey`), unit-тесты.

**process-engine** — без изменений (контракт `data.taskStatus`/авто-прогресс демо сохранён, T-21/T-22/T-24).

**process-gateway, process-ui** — без изменений.

**Зона тестировщика:** `*IT.java` (демо-финал «ЗАВЕРШЕНО», `TaskEventConsumerIT` — STARTED/`! <key>`, COMPLETED→«НЕ ОПРЕДЕЛЕНО», PROCESS_COMPLETED→«ЗАВЕРШЕНО»).

## Проверка

`./mvnw -B verify` (BUILD SUCCESS), `./mvnw -B clean install` (BUILD SUCCESS), AC-04/AC-09.

## Ответ пользователя

Согласовано (ревизия 5: DEC-020/020-a, явный маппинг).
