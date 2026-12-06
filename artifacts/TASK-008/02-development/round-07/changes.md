# Changes: TASK-008 — 02-development, round-07 (диагностика `mvn clean install`, DELIVERY_REWORK DEC-018)

## Итог

**Изменений в коде и `pom.xml` разработчика НЕТ.** Основной код (`process-engine/**`,
`process-model/**`), `process-ui/**`, `process-gateway/**` и `pom.xml` — корректны и собираются.
Зона разработчика уже зелёная. Добавлены только диагностические артефакты этого раунда.

Фактическая первопричина несборки `mvn clean install` — **нестабильный IT-тест
тестировщика** (зона `*IT.java`), а не проблема фазы `install`/плагинов/порядка модулей.

## Таблица изменений (этот раунд)

| Файл | Изменение | Зачем | Задача |
|---|---|---|---|
| `02-development/round-07/plan.md` | план диагностики: гипотезы менеджера и их опровержение | задокументировать подход | DEC-018 |
| `02-development/round-07/self-check.md` | команды, результат, первопричина, известные ограничения | прозрачность проверки | DEC-018 |
| `02-development/round-07/changes.md` | данный файл | учёт изменений | DEC-018 |
| `02-development/round-07/questions-to-manager.md` | Q-DEV-01: маршрутизация флейки-IT к тестировщику | фиксация вне зоны | DEC-018 |
| `02-development/round-07/step.json` | статус/вердикт | артефакт шага | DEC-018 |

## Изменений вне артефактов (основной код / pom) — нет

- `pom.xml` (корневой, `process-*/pom.xml`, `process-ui/pom.xml`) — **без изменений**.
  Все фазы `install` (в т.ч. Jib `dockerBuild` для gateway/model/engine, frontend-сборка
  `process-ui`) отработали корректно при `-DskipITs`.
- `process-engine/**`, `process-model/**` (main + unit-тесты) — **без изменений**.
- `process-ui/**`, `process-gateway/**` — **без изменений**.
- `*IT.java`, `src/test/resources/it/**`, `03-testing/**` — **не изменялись** (зона тестировщика).

## Проблема, требующая действия тестировщика (не зона разработчика)

`process-model/src/test/java/net/tyt/process/model/TaskEventConsumerIT.java`, тест
`consumerAppliesProcessEventsUpToCompletedState` (~строка 127): **race condition**.

- 3 публикуемых события (STARTED, COMPLETED, PROCESS_COMPLETED) несут **одинаковый**
  `taskStatus="На согласовании"` (DEC-013/016) → состояние задачи одно и то же для всех.
- `awaitState(taskId, "На согласовании")` (~строка 413) возвращается уже после **первого**
  события; затем `assertThat(current.get("seq")).isEqualTo(4L)` читает `seq` равным 2 или 3 →
  **флейки** (`expected: 4L but was: 3L` / `2L`).

Рекомендация тестировщику: ждать не метку состояния (одинакова для всех событий), а
целевой критерий «все события применены» — например, `seq == 4L` (или размер истории == 4),
введя помощник `awaitSeq(taskId, 4L)` либо ожидание по `seq`. Ждать `"На согласовании"`
бессмысленно, т.к. оно наступает на первом событии.
