# Дефекты — round-07 (флейка `clean install`, DEC-018)

### DEF-001
- Severity: major
- Критерий: AC-04 / AC-09 (IT `consumerAppliesProcessEventsUpToCompletedState`), сборка
  `./mvnw -B clean install` (нестабильность, DEC-018)
- Тип: **дефект теста** (зона `*IT.java`), не кода.
- Ожидаемо: тест стабильно проходит — после публикации демо-цепочки из 3 событий
  (STARTED, COMPLETED, PROCESS_COMPLETED) ждёт применения **всех 4 записей** состояния
  (`seq == 4L`, размер истории == 4) независимо от порядка/скорости событий, затем проверяет
  финальное состояние («На согласовании»), `sourceEventId` и резервную запись `processInstanceId`.
- Фактически (до исправления): `awaitState(taskId, "На согласовании")` возвращался уже после
  **первого** события, т.к. все 3 демо-события несут одинаковый `taskStatus="На согласовании"`
  (DEC-013/016). Далее `assertThat(current.get("seq")).isEqualTo(4L)` читал `seq == 2` или `3`
  → периодический `expected: 4L but was: 3L` (флейки, нестабильный `mvn clean install`).
- Шаги воспроизведения (до исправления): `./mvnw -B clean install` несколько раз →
  недетерминированный `TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState`
  (PASS/FAIL в зависимости от темпа применения событий потребителем Kafka).
- Доказательство (до исправления, из `02-development/round-07`): первопричина — race condition;
  `awaitState(taskId, "На согласовании")` наступает на первом событии; вычитываемый `seq`
  `2`/`3` против ожидаемого `4`.
- Статус: **fixed** — исправлен в этом раунде (`awaitSeq(taskId, 4L)`); подтверждено
  5 прогонами целевого IT и `clean install` x2 без флейков. Открытых `blocker`/`major` нет.
