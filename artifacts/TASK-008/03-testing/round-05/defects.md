# Дефекты — round-05 (live-e2e диагностика)

### DEF-NONE
- Severity: —
- По цепочке событий (`STARTED → TASK_CREATED → TASK_COMPLETED → COMPLETED → PROCESS_COMPLETED`) **дефектов НЕ выявлено**. Корреляция по `businessKey` работает, дубликатов нет, `processInstanceId` неизменен. Полная цепочка из 5 событий подтверждена при завершении userTask тестом `ProcessLifecycleEventsIT`.
- «Только 2 события» — **ожидаемое поведение** (manual userTask `sampleTask`), а не баг.

### Наблюдение (не дефект цепочки)
- Код в репозитории соответствует **ревизии 2** дизайна, тогда как `design.md` — **ревизия 3** (DEC-012..015, ADR-009): отсутствует поле `taskStatus` в `TaskEventPayload`, переменная `taskStatus` в `sample-process.bpmn`, маппинг состояния (`stateTextFor`) остался на `eventStateMapping`/`undefinedState`. Фактические `state` в истории задачи — `STARTED`/`TASK_CREATED` вместо «На согласовании»/fallback.
- Оформлено как Q-TEST-02 (к менеджеру). Не блокирует вердикт по цепочке событий.
