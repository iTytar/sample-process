# Defects: TASK-010 — TESTING, round-03

Открытых дефектов (`blocker`/`major`/`minor`) **нет**.

## Позиции для протокола (не дефекты)

### Пояснение №1 — демо-контракт 3 → 5 событий (не дефект, корректировка тестов)

- **Симптом в сборке до корректировки:** `./mvnw -B verify` — FAILURE в
  `process-engine` (failsafe), три IT падали с `Expected size: 3 but was: 5`:
  `ProcessLifecycleEventsIT`, `ProcessStartWithTaskIdIT`,
  `TaskNameInCloudEventIT#nodeLevelEventsCarryTaskNameAndProcessCompletedIsNull`.
- **Причина:** глобальная публикация node-событий (DEC-010/DEC-011, ADR-013,
  T-13/T-14) автопроставила node-listener на **все** `serviceTask` демо-процесса,
  включая `setTaskStatus` (ранее не публиковал). Демо `sampleProcess` теперь эмитит
  **5** событий (`setTaskStatus` STARTED/COMPLETED + `sampleTask` STARTED/COMPLETED +
  PROCESS_COMPLETED) вместо прежних **3**.
- **Оценка:** это **ожидаемое поведение** по дизайну (design.md §3.7 прямо фиксирует
  «node-события теперь публикуются и для `setTaskStatus` ... которые раньше их не
  генерировали») и согласовано решением DEC-013 (architecture approval).
  **Дефектом продукта не является.**
- **Действие тестировщика:** три ранее написанных IT (зона тестировщика) обновлены
  под новый корректный контракт; дополнительно в assertions учтено, что
  `STARTED(setTaskStatus)` несёт `taskStatus == null` (переменная задаётся делегатом
  после входа узла). Поведение не «замаскировано» — новый контракт явно проверен.
- **Статус:** закрыто (не дефект).

## Итог

| Severity | Открыто | Закрыто |
|---|---|---|
| blocker | 0 | 0 |
| major | 0 | 0 |
| minor | 0 | 0 |
