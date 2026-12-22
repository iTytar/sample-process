# TASK-014 — Вопросы архитектора менеджеру (round 1)

### Q-ARCH-01
- Контекст: FR-05/AC-04 требуют удалить пакеты `net.tyt.process.model.event`
  (`CloudEvent`, `TaskEventPayload`) и дубли `ApiError`/`EngineOutcome`
  (перенос в `process-common`, design.md §4, T-05). При этом 3 интеграционных
  тестов **зоны тестировщика** импортируют удаляемые классы и после T-05 не
  скомпилируются:
  - `process-model/src/test/java/net/tyt/process/model/TaskCompleteStepApiIT.java`
    (import `net.tyt.process.model.event.CloudEvent`,
    `net.tyt.process.model.event.TaskEventPayload`);
  - `process-model/src/test/java/net/tyt/process/model/TaskEventConsumerIT.java`
    (те же 2 импорта);
  - `process-model/src/test/java/net/tyt/process/model/ProcessStepStateIT.java`
    (те же 2 импорта).
  Остальные IT (model и engine) на Java-импорты удаляемых пакетов не
  ссылаются (проверено grep-ом; engine-IT работают с JSON — `JsonNode`).
- Почему блокирует: Development gate требует «`mvn -B verify` зелёный», но
  `mvn verify` не пройдёт: test-compile упадёт на этих 3 IT. Разработчику
  запись в `*IT.java` запрещена зонами (AGENTS.md п. 4), тестировщик работает
  позже (TESTING), поэтому разработчик физически не может закрыть свой гейт
  сам.
- Варианты:
  - A) Пользователь даёт прямое указание: разработчик в T-05 выполняет
    **механическое** обновление только импортов в этих 3 IT
    (`net.tyt.process.model.event.*` → `net.tyt.process.common.event.*`) без
    изменения ассертов и логики; отклонение от зоны записи — точечное,
    проверяемое по `git diff` (только строки import).
  - B) Гейт разработки принять по «`mvn -B verify` без test-compile IT»
    (`-DskipTests` не помогает — компиляция test-исходников идёт всегда;
    потребуется исключение IT из компиляции, например временный profile) —
    искажает гейт и сборку.
  - C) Разбить TASK-014 на две задачи: сначала перенос без удаления
    `model.event` (дубли остаются), удаление дублей — отдельная задача после
    того, как IT перейдут на common — увеличивает объём и время.
- Рекомендация: **A** — минимальное, механическое, проверяемое отклонение;
  ассерты IT (JSON-контракты) не трогаются, NFR-01/AC-05 не затрагиваются.
- Влияние на артефакты/сроки: при A — ничего; T-05 получает подпункт
  «импорты 3 IT». При B/C — пересмотр tasks.md (рев. 2) и, при C,
  пересогласование scope (DEC + новая задача).
