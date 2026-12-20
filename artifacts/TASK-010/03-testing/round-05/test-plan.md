# Test plan: TASK-010 — TESTING, round-05

- Задача: **TASK-010** (имя шага в событии движка node-level; глобальная публикация — ADR-013)
- Шаг: 03-testing, **round-05** (проверка фикса **двойной публикации** node-событий —
  developer round-05, риск №6 ADR-013 / DEC-013)
- Роль: tester
- Дата: 2026-12-06
- Основание: `00-intake/{requirements,decisions}.md` (DEC-009/DEC-010/DEC-011/DEC-013,
  риск №6 ADR-013), `01-architecture/design.md` §3.7, `01-architecture/adr/ADR-013`,
  `01-architecture/tasks.md` (T-13, T-16), `01-architecture/review.md` (round-04 APPROVED),
  `02-development/round-05/{changes.md,self-check.md,step.json}`,
  `00-devops/round-03/diagnostics.md` (§5 «Побочная находка» — дубли на шаг 2).

## Цель раунда

Проверить, что фикс round-05 устраняет **двойную публикацию** node-level `STARTED`/
`COMPLETED` для узла, где в задеплоенной BPMN остался **ручной**
`camunda:executionListener delegateExpression="${taskEventPublishingListener}"`
(риск №6 ADR-013). Требование задачи (сквозное «ровно один»): узел с ручным node-listener'ом
и узел без ручного — оба публикуют одинаковое node-событие **ровно один раз**
(итоговый счётчик одинаковых событий на узел == 1).

## Матрица покрытия

| Критерий / требование | Тест | Тип | Что проверяем |
|---|---|---|---|
| Риск №6 ADR-013 — узел **с ручным** node-listener'ом не дублирует | `ManualNodeListenerNoDuplicateIT#manualAndGlobalNodesPublishExactlyOnce` | integration (engine, `*IT.java` + ручной тест-ресурс без `src/main`) | Деплой BPMN, где `manualStepA` (serviceTask) **вручную** прописан `camunda:executionListener event="start"/"end" delegateExpression="${taskEventPublishingListener}"` → узел публикует `STARTED`/`COMPLETED` ровно **один раз** (счётчик == 1), `data.taskName == name`, `data.taskDefinitionKey == key`. Глобальный parse-listener **распознаёт** ручного публикующего слушателя (по тождеству/делегат-выражению) и **не добавляет** свой → дубля нет. |
| Риск №6 ADR-013 — узел **без ручного** node-listener'а публикует один раз | тот же | integration | `globalStepB` (serviceTask) **без ручного** node-listener'а → глобальный `GlobalActivityNodeEventPublishingBpmnParseListener` автопроставляет свой слушатель → `STARTED`/`COMPLETED` ровно **один раз**. |
| Сквозное «ровно один» (счётчик одинаковых событий на узел == 1) | тот же | integration | Итоговый счётчик одинаковых node-событий на каждый узел (`manualStepA`, `globalStepB`) == 1; общий набор событий == 5 (2 узла × (STARTED+COMPLETED) + PROCESS_COMPLETED); `PROCESS_COMPLETED` — единственный, `data.taskName == null` (DEC-003). |
| AC-04 / NFR-01 — полная сборка без регресса | `./mvnw -B verify` | build | **BUILD SUCCESS** во всех модулях (parent, engine, model, gateway, ui); unit + IT без Fail/Err/Skip. Фикс round-05 не сломал сборку/не дал регресса. |
| NFR-05 — зоны записи | `git status`/`git diff --name-only` | zone | Изменения round-05 только в `process-engine` (main parse-listener + config test + `*IT.java` + тест-BPMN) и `artifacts/TASK-010/**`. `process-model`, `process-gateway`, `process-ui`, `pom.xml` — не затронуты данным раундом. |
| Не-регресс: `sampleTask` демо публикует ровно один раз (T-15) | `GlobalNodeEventPublishingIT` (реегресс) + полный `verify` | integration | `sample-process.bpmn` (без ручных node-listener'ов) → `sampleTask`/`setTaskStatus` публикуют node-события ровно один раз. |
| Обратная совместимость/не-регресс по `taskName`, task-/process-уровню | полный `verify` (существующие IT), не-регресс | integration | `TaskNameInCloudEventIT`, `ProcessLifecycleEventsIT`, `TaskEventConsumerIT` (model) — зелёные; контракт `taskName`/корреляция/дедупликация не изменены. |

## Окружение (план)

- Java 21+ (Maven Wrapper `./mvnw`), Spring Boot 4.x / Spring 7.x, Camunda 7 (standalone-ядро).
- `@SpringBootTest(RANDOM_PORT)` + `@EmbeddedKafka` (Kafka 4.x) + H2 (in-memory), профиль `test`.
- Testcontainers не требуется (дизайн использует `@EmbeddedKafka`).
- Запуск: `./mvnw -B verify` (surefire — unit `*Test`, failsafe — `*IT`).

## Зоны (правила)

- Только `process-engine/src/test/java/**/*IT.java` (новый) + `process-engine/src/test/resources/it/**`
  (новый тест-BPMN) — зона тестировщика.
- `src/main`, `pom.xml`, `process-gateway`, `process-ui` — **не изменяются**.

## Покрытие критериев приёмки — ожидание

| Критерий | Статус (ожидание) |
|---|---|
| AC-01 | ✅ (подтверждён round-04; не-регресс в round-05) |
| AC-02 | ✅ (подтверждён round-04; не-регресс) |
| AC-03 | ✅ (подтверждён round-04; не-регресс) |
| AC-04 | ✅ `./mvnw -B verify` — BUILD SUCCESS |
| AC-05 | ✅ (не-регресс) |
| Риск №6 ADR-013 (round-05 фикс) | ✅ новый IT «ровно один» |
| NFR-01 | ✅ |
| NFR-05 | ✅ |
