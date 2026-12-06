# Дефекты — round-06 (ревизия 3)

По итогам обновления `*IT.java` под ревизию 3 (DEC-012..DEC-017, ADR-009/010) и
полного прогона `./mvnw -B verify` **открытых дефектов `blocker`/`major` не выявлено**.

### DEF-NONE
- Severity: —
- Статус: open (неприменимо — дефекта нет)
- Критерии AC-01..AC-10 подтверждены; сборка `./mvnw -B verify` — **BUILD SUCCESS**
  (71 IT, 0 failures, 0 errors).

## Примечание (не дефект — плановый хэндофф `*IT.java`, закрыт в этом раунде)

Ранее (round-06, `02-development/self-check.md` / `01-architecture/review.md` §5) падения
`verify` были только на `*IT.java` тестировщика из-за устаревшего контракта:
- `ProcessLifecycleEventsIT`/`ProcessStartWithTaskIdIT` — ожидали 5 событий и активный
  user-task (было ревизия 1/2; стало 3 события, без user-task — DEC-016);
- `TaskEventConsumerIT` — ожидал состояние из `eventType`/«НЕ ОПРЕДЕЛЕНО» (стало из
  `taskStatus`/fallback/«ЗАВЕРШЕНО» — DEC-012/014, и «СОЗДАНА» после `associateProcess`);
- `TaskProcessLinkIT` — ожидал запись «НЕ ОПРЕДЕЛЕНО» после `associateProcess`.

Это **не дефект реализации**, а следствие одобренных решений пользователя (DEC-012..DEC-017).
Контракт области `*IT.java` обновлён в этом раунде; сборка зелёная.

## Наблюдения (минорные, не блокируют; зафиксированы архитектором round-06 §3)

1. `process-model/.../service/TaskController.java:103`, `dto/TaskProcessLink.java:14` —
   устаревший javadoc о записи «НЕ ОПРЕДЕЛЕНО» (по ревизии 3 запись состояния не создаётся).
2. `process-model/.../service/TaskEventService.java` — поле `taskProperties` осталось в
   конструкторе, но не используется (после удаления `eventStateMapping`/`undefinedState`).
3. `changes.md`/`self-check.md` разработчика — неточные имена unit-тестов маппинга.
4. `SetTaskStatusDelegateTest` — частично самореферентный тест (косметика).

Ни одно из наблюдений не влияет на поведение/гарантии AC; `minor`-класс, согласовано
архитектором как косметика в рамках ревизии 3.

## Итог

Открытых дефектов `blocker`/`major`: **0**. Вердикт **PASS** (открытые `minor` —
согласованы, допустимы без блокировки по регламенту при явной фиксации).
