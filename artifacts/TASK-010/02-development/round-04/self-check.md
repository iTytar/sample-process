# Self-check: TASK-010 — round-04 (лог-фикс)

## Команды и результат

```bash
./mvnw -B -pl process-model -am test
```

Итог:
- `Tests run: 81, Failures: 0, Errors: 0, Skipped: 0`
- `process-model` — SUCCESS, `process-parent` — SUCCESS
- `BUILD SUCCESS` (29.659 s)

## Покрытие

Unit-тесты `process-model` (81) прошли без регресса, включая:
- `TaskEventConsumerTest` (13) — корреляция по businessKey / processInstanceId,
  прокидывание `taskName` в `applyProcessEvent` (T-05, строки 137-153), старое событие
  без `taskName` → `null` (обратная совместимость), DEBUG-логи по умолчанию отсутствуют
  при INFO (`debugLogsAreAbsentByDefaultInfoLevel`).
- `TaskEventServiceTest` (16) — маппинг состояния по ADR-012 (STARTED → имя шага,
  COMPLETED → «НЕ ОПРЕДЕЛЕНО», PROCESS_COMPLETED → «ЗАВЕРШЕНО»), дедупликация,
  обратная совместимость 6-арг. overload.

Никаких существующих проверок не ослаблено. Тесты `*IT.java` и `src/test/resources/it/**`
не изменялись (зона тестировщика).

## Пример INFO-строки после правки

```text
INFO net.tyt.process.model.kafka.TaskEventConsumer -- Применено событие движка: taskId=d3df6a62-..., eventType=STARTED, eventId=evt-taskname, taskName=Sample auto task (demo), taskStatus=На согласовании, taskDefinitionKey=sampleTask, seq=2
```

Из фактического вывода сборки (для события с taskName):

```
Применено событие движка: taskId=1ad6f144-..., eventType=STARTED, eventId=evt-taskname,
taskName=Sample auto task (demo), taskStatus=На согласовании, taskDefinitionKey=sampleTask, seq=2
```

## Известные ограничения

- Правка лога информационная; имя шага для node-level `STARTED` выводится в `state` и в
  логе. Для `COMPLETED` имя шага выводится в логе (`taskName`), но в `state` остаётся
  «НЕ ОПРЕДЕЛЕНО» — это не дефект, а согласованное решение DEC-006 (вариант B).
- Состояние «НЕ ОПРЕДЕЛЕНО» после `COMPLETED` (пункт 2 DEC-014) — отдельная
  диагностика на пересобранном стенде (вне scope текущего лог-фикса), фиксируется
  тестировщиком/менеджером при перезапуске.
