# Вопросы менеджеру: TASK-013, DEVELOPMENT round-02

### Q-DEV-01 — ЗАКРЫТ (DEC-010)
- **Суть вопроса** (было): системный пробел — определения без вшитого
  process-level end-listener'а (в т.ч. созданные в UI) не публикуют
  `PROCESS_COMPLETED` → финал «НЕ ОПРЕДЕЛЕНО» вместо «ЗАВЕРШЕНО»; варианты
  A) глобальный process-level parse-listener в движке, B) вставка listener'а в
  `StepNormalizationService.normalize`, C) обходной путь + документация.
- **Решение менеджера**: **DEC-010 — вариант B**, реализован в этом раунде
  (round-02): `StepNormalizationService` гарантирует
  `camunda:executionListener event="end"`
  `delegateExpression="${processCompletionListener}"` на каждом `<process>`
  при нормализации, на обеих точках деплоя (REST + classpath), идемпотентно.
- **Статус**: закрыт — реализация + 5 unit-кейсов + демо на стенде
  (`demoProcess` v1 задеплоен **без** listener'а → «ЗАВЕРШЕНО», выдержки —
  self-check.md §4). Данных, препятствующих закрытию, нет.

Открытых вопросов (в т.ч. блокирующих) **нет**.
