# Test Report — round-07 (устранение флейки `clean install`, DEC-018)

- TASK: TASK-008
- Шаг: 03-testing, раунд 07
- Роль: tester
- Дата: 2026-12-06
- Статус: **DONE**
- Вердикт: **PASS**

## Контекст

`./mvnw -B clean install` был нестабилен из-за **race condition** в интеграционном тесте
`process-model/src/test/java/net/tyt/process/model/TaskEventConsumerIT.java`, метод
`consumerAppliesProcessEventsUpToCompletedState` (диагностировано в
`02-development/round-07` как первопричина несборки — зона тестировщика, DEC-018).

Причина: демо-цепочка ревизии 3 издаёт 3 события (`STARTED`, `COMPLETED`,
`PROCESS_COMPLETED`) с **одинаковым** `taskStatus="На согласовании"` (DEC-013/016).
`awaitState(taskId, "На согласовании")` возвращался уже после **первого** события (состояние
стало «На согласовании»), затем тест читал `seq` с ожиданием `4`, а фактически `2` или `3`
→ `expected: 4L but was: 3L` (флейки). Это **дефект теста, не кода**: основная демо-цепочка
обрабатывается корректно.

## Что исправлено (зона `*IT.java`)

`TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState`:

- `awaitState(taskId, TASK_STATUS)` → заменено на **`awaitSeq(taskId, 4L)`** — ожидание
  применения **всех 4 записей** состояния (`СОЗДАНА(1) + STARTED(2) + COMPLETED(3) +
  PROCESS_COMPLETED(4)`), а не метки состояния, одинаковой для всех демо-событий.
- Добавлен помощник `awaitSeq(UUID taskId, long expectedSeq)`: ждёт по `seq`, не зависит от
  порядка/темпа событий (polling 200 мс до `AWAIT_TIMEOUT`, как в `awaitState`).
- Остальные проверки метода (история размера 4, `sourceEventId` не выводится, резервная
  запись `processInstanceId`, `processKey == null`) остались без изменений.
- Другие тесты IT и main/unit/pom — **не изменялись**.

## Окружение

| Параметр | Значение |
|---|---|
| Platform | linux (git-репозиторий sample-process) |
| Java | 21 (`./mvnw`, Maven 3.9.x) |
| Модули | process-gateway, process-ui, process-model, process-engine |
| Конфигурация | root `pom.xml`: surefire (exclude `*IT.java`) + failsafe (include `*IT.java`) — корректны, правка не потребовалась |

## Запущенные команды

```bash
# 1) Стабильность целевого IT — 5 прогонов
./mvnw -B -pl process-model verify -Dit.test=TaskEventConsumerIT   # x5

# 2) Полная чистая сборка — 2 прогона
./mvnw -B clean install                                           # x2

# 3) Полный verify (регресс всех IT) — 1 прогон
./mvnw -B verify
```

## Результаты

### 1. Стабильность `TaskEventConsumerIT` (5 прогонов)

| Прогон | Tests run | Failures | Errors | Skipped | Итог |
|---|---|---|---|---|---|
| 1 | 8 | 0 | 0 | 0 | BUILD SUCCESS |
| 2 | 8 | 0 | 0 | 0 | BUILD SUCCESS |
| 3 | 8 | 0 | 0 | 0 | BUILD SUCCESS |
| 4 | 8 | 0 | 0 | 0 | BUILD SUCCESS |
| 5 | 8 | 0 | 0 | 0 | BUILD SUCCESS |

Все 5 прогонов зелёные без флейков. Ключевое: `consumerAppliesProcessEventsUpToCompletedState`
больше не зависит от порядка событий — ожидает `seq == 4L`.

### 2. `./mvnw -B clean install` (2 прогона)

| Прогон | Итог | Всего тестов | Failures | Errors |
|---|---|---|---|---|
| 1 | BUILD SUCCESS | gate 2/IT, model 69 unit + 54 IT, engine 53 unit + 15 IT | 0 | 0 |
| 2 | BUILD SUCCESS | то же | 0 | 0 |

Оба прогона — **BUILD SUCCESS** (~4:11 мин). Итоговые суммы IT по модулям:
process-model `TaskEventConsumerIT` 8 + `TaskApiIT` 24 + `TaskListIT` 13 + `TaskProcessLinkIT` 8
+ `PersistenceIT` 1 = 54; process-engine 1+3+8+3 = 15; gateway 2. Все без failures/errors.

### 3. `./mvnw -B verify` (регресс, 1 прогон)

Реактор: `process-parent SUCCESS`, `process-ui SUCCESS`, `process-gateway SUCCESS`,
`process-model SUCCESS`, `process-engine SUCCESS` → **BUILD SUCCESS** (~1:30 мин).
Failures/Errors по всем модулям — 0. Регресса в других IT нет.

> Логи Kafka при завершении embedded-брокера (`LogDirFailureChannel`/`NoSuchFileException` на
> `__cluster_metadata` snapshot, а также ожидаемые `ENGINE-09005`/`ENGINE-09003` для
> `garbage.bpmn` в `ProcessesApiIT`) — не-фатальные предупреждения штатного выключения
> брокера/негативных сценариев; на результат кода не влияют (подтверждены в round-06).

## Матрица покрытия критериев приёмки

| AC | Результат | Подтверждение |
|---|---|---|
| AC-01..AC-10 | ✅ | Полностью подтверждены в round-06 (10/10); этот раунд — стабилизация AC-04/AC-09-теста без изменения контракта. Все IT зелёные в `clean install` x2 и `verify`. |

Регресса критериев приёмки не выявлено: изменён только способ ожидания в одном IT-тесте,
сам контракт/поведение не тронуты. Покрытие AC: **10/10** (без изменений с round-06).

## Дефекты

См. `defects.md`. Исправленный тест — устранение собственного дефекта-флейки тестировщика
(зафиксирован как DEF-001 в этом раунде, статус `fixed` → проверил = полностью стабильно).
Открытых `blocker`/`major` в коде нет.

## Открытые вопросы

Открытых вопросов: **нет** (Q-TEST-02/03 закрыты в round-06). См. `questions-to-manager.md`.

## Вердикт

**PASS.** `TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState` исправлен
(ожидание применения всех 4 записей по `seq == 4L`, введён `awaitSeq`), флейка устранена: 5 прогонов целевого IT —
все зелёные; `./mvnw -B clean install` — **BUILD SUCCESS** дважды; `./mvnw -B verify` —
**BUILD SUCCESS** без регресса других IT. Открытых `blocker`/`major` нет.
