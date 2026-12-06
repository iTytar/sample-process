# Вопросы менеджеру — round-06 (ревизия 3)

**Открытых вопросов по итогам round-06 нет.** Раунд выполнен без блокирующих вопросов.

## Закрытые вопросы (из прошлых раундов — резолюция)

### Q-TEST-02 (round-05) — закрыт DEC-016
- Вопрос: авто-прогресс демо-процесса — ручной `userTask sampleTask`, никто не завершает,
  цепочка не доходит до `PROCESS_COMPLETED`.
- Резолюция: **DEC-016** — ручной `userTask` заменён на автоматически завершающийся
  `serviceTask` (`SampleAutoCompleteDelegate`) + шаг `setTaskStatus` (`taskStatus='На
  согласовании'`, DEC-013; реализован serviceTask-делегатом по DEC-017). Демо само доходит
  до `PROCESS_COMPLETED`; цепочка `STARTED → COMPLETED → PROCESS_COMPLETED` (3 события).
- Подтверждено в этом раунде: `ProcessLifecycleEventsIT` (3 события, нет активного
  user-task, `data.taskStatus` == «На согласовании»), `ProcessStartWithTaskIdIT`.

### Q-TEST-03 (round-05) — закрыт ревизией 3 (round-06 development)
- Вопрос: код = ревизия 2, дизайн = ревизия 3 (нет `taskStatus`, `stateTextFor` на
  `eventStateMapping`/`undefinedState`).
- Резолюция: ревизия 3 реализована в `02-development/round-06` (T-21..T-24):
  `taskStatus` в `TaskEventPayload` и слушателях движка; `stateTextFor` = `taskStatus` /
  fallback `! <key>` / «ЗАВЕРШЕНО»; удалены `undefinedState`/`eventStateMapping`;
  демо-BPMN переведено на auto-progress. Подтверждено `architect` (round-06 — APPROVED)
  и этим раундом (IT зелёные, AC-09 подтверждён).

## Открытых вопросов `Q-TEST-0N` для manager

Нет.
