# Дефекты — TASK-003, round-02 (TESTING)

- Роль: tester
- Раунд: 02
- Дата: 2026-12-02

## Итог

**Открытых дефектов `blocker`/`major`/`minor` — нет.**

Дефекты round-01 (DEF-001, DEF-002) были `blocker` и **устранены разработчиком** в
round-02/round-03:

- **DEF-001 (blocker, round-01)** — `kafka-clients` резолвился 4.4.0 и ломал встроенный
  брокер `spring-kafka-test:4.0.4` (`NoClassDefFoundError: Exit$Procedure`). Устранено:
  в `process-engine/pom.xml` зафиксирован `<kafka.version>4.1.2</kafka.version>`
  (код-ревью: pom, зона разработчика). Это **не** дефект тестировщика; в зоне
  `src/main`/`pom.xml` не правился.
- **DEF-002 (blocker, round-01)** — standalone `SpringProcessEngineConfiguration` не
  резолвил `delegateExpression="${taskEventPublishingListener}"` в Spring-бин
  (ENGINE-16004) → запуск процесса падал, REST отдавал 404 вместо 202. Устранено
  разработчиком: конфигурация движка резолвит Spring-бины слушателей через
  `delegateExpression`. Подтверждено в round-02: `ProcessStartApiIT` 202 PASS,
  `ProcessLifecycleEventsIT` публикует 4 события.

Оба подтверждены результатом текущего раунда (см. `test-report.md`): контекст стартует,
встроенный брокер работает, процесс доходит до user-task и публикует 4 события, 202/400/404
корректны. Новых дефектов при переписанном `ProcessLifecycleEventsIT` не выявлено.

## Формальные записи (отсутствуют)

Записей `DEF-NNN` в этом раунде нет, поскольку ни один `AC-01..AC-06` не нарушен и
фактическое поведение соответствует эталонному контракту (design ревизия 6, §12.2/§9.1.1).
