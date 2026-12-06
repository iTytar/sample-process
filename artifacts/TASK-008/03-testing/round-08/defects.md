# Дефекты — round-08 (ревизия 5, DEC-020/DEC-020-a, ADR-009 rev5)

## Плановый хэндофф (не дефект кода)

Оба падения `./mvnw -B verify` — **плановый хэндофф тестировщику** (зона `*IT.java`),
подтверждён архитектором в `01-architecture/review.md` (round-08, §4/§5) как следствие
одобренного изменения маппинга `COMPLETED` по rev5 (DEC-020) и переноса фолбэка
`! <key>` на `STARTED` (DEC-020-a). **НЕ дефекты реализации** — прямые следствия
DEC-019/DEC-020/DEC-020-a и ADR-009 (rev5).

| Тест | Причина падения | Устранено |
|---|---|---|
| `TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState` | ожидал `taskStatus` («На согласовании») для всех 3 событий (rev3/4); по rev5 `COMPLETED` → «НЕ ОПРЕДЕЛЕНО» | обновлён: «СОЗДАНА» → «На согласовании» (`STARTED`) → «НЕ ОПРЕДЕЛЕНО» (`COMPLETED`) → «ЗАВЕРШЕНО» (`PROCESS_COMPLETED`) |
| `TaskEventConsumerIT.consumerFallsBackToNotDefinitionKeyWhenTaskStatusBlank` | проверял фолбэк `! <key>` на `COMPLETED`; по DEC-020 фолбэк снят для `COMPLETED` | перенесён на событие `STARTED` (DEC-020-a) |

# Актуальные открытые дефекты

Открытых дефектов `blocker`/`major`: **нет**.

- DEF-001 (round-07, флейка `TaskEventConsumerIT`) — `fixed`/подтверждён в round-07;
  в round-08 изменён контракт того же теста под rev5, повторных флейков не зафиксировано
  (52 IT остальных + 8 `TaskEventConsumerIT` стабильно зелёные в `verify`).
