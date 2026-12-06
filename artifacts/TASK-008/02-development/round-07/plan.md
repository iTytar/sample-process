# Plan: TASK-008 — 02-development, round-07 (DELIVERY_REWORK DEC-018, диагностика `mvn clean install`)

## Цель раунда

Клиентский факт: `mvn clean install` из корня НЕ собирается (на сдаче, DELIVERY_REWORK
DEC-018). Нужно диагностировать первопричину и устранить в зоне разработчика так, чтобы
`./mvnw clean install` → BUILD SUCCESS без регресса `verify`/UI-сборки.

## Гипотезы менеджера (проверены, НЕ подтвердились)

| Гипотеза | Проверка | Итог |
|---|---|---|
| Порядок/установка модулей в локальный repo | reactor переупорядочивает по зависимостям (ui→gateway→model→engine); `-DskipITs install` — все модули SUCCESS | не причина |
| frontend-maven-plugin на фазе install | process-ui собрался (SUCCESS, `npm ci`+`build`), бандл скопирован | не причина |
| resource-filtering | нет конфигураций filtering | не причина |
| лишний цикл / конфликт профилей | отсутствуют | не причина |
| Jib/plugin-привязка на install | Jib `dockerBuild` на фазе `install` отработал для gateway/model/engine (`-DskipITs` → SUCCESS, Docker UP, образы собраны) | не причина |

## Фактическая первопричина

`mvn clean install` из корня падает **не** на фазе `install`-плагинов, а в **IT тесте
тестировщика** (зона tester, `*IT.java`), и падение **нестабильно (флейки)**:

- `process-model/src/test/java/net/tyt/process/model/TaskEventConsumerIT.java`
  → `consumerAppliesProcessEventsUpToCompletedState` (строка ~127).

Ошибка: `expected: 4L but was: 3L` (иногда `2L`) на `assertThat(current.get("seq")...) == 4L`.

### Корень (race condition в тесте)
Тест публикует 3 события (STARTED, COMPLETED, PROCESS_COMPLETED) с **одинаковым**
`taskStatus = "На согласовании"` (DEC-013/016). Метод `awaitState(taskId, TASK_STATUS)`
(строка ~413) ждёт, пока `state == "На согласовании"`. Но это значение становится текущим
уже **после первого** события (STARTED), т.к. все три события дают одну и ту же метку
состояния. Поэтому `awaitState` возвращается слишком рано — после применения **одного**
события, а затем тест читает `seq` (2 или 3) и ждёт `4`. Потребитель асинхронный (Kafka) —
`seq` к моменту чтения зависит от гонки → тест **нестабилен**.

Это **дефект теста** (в зоне тестировщика), **не** дефект основного кода: демо-цепочка
обрабатывается корректно, `blocker`-логики нет.

## Что делаю в этом раунде

1. Воспроизвожу `./mvnw clean install` и `mvn clean install` — фиксирую точную ошибку/файл/строку.
2. Проверяю гипотезы (см. выше) — исключаю проблемы фаз/плагинов.
3. Доказываю, что зона разработчика зелёная: `./mvnw clean install -DskipITs` → BUILD SUCCESS
   (все 5 модулей, включая Jib-образы на фазе `install`).
4. Убеждаюсь, что **код и `pom.xml` разработчика менять не нужно** (основной код корректен).
5. Фиксирую первопричину (флейки-IT в зоне тестировщика) и оформляю рекомендацию/вопрос менеджеру
   на маршрутизацию к тестировщику. `*IT.java` и `03-testing/**` **не трогаю** (зона тестировщика).

## Затрагиваемые файлы (только артефакты, зона разработчика)

- `02-development/round-07/{plan,changes,self-check,questions-to-manager}.md`, `step.json`.

## Вне scope (зоны вне разработчика)

- `*IT.java`, `src/test/resources/it/**`, `03-testing/**` — зона тестировщика (**исправление
  флейки-теста — там**); в этом раунде **не изменяю**.
- `01-architecture/**`; `process-ui/**`; `process-gateway/**` (backend-логика гейтвея).
- Основной код `process-engine/**, process-model/**`, `pom.xml` — изменений **не требуется**
  (зона разработчика уже зелёная).
