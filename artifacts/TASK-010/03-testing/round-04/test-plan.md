# Test plan: TASK-010 — TESTING, round-04

- Задача: **TASK-010** (имя шага в событии движка node-level как значение состояния)
- Шаг: 03-testing, **round-04**
- Роль: tester
- Основание: `00-intake/requirements.md` (AC-01..05, NFR-01..05),
  `00-intake/decisions.md` (DEC-014 — лог-фикс + подтверждение фактической цепочки),
  `01-architecture/design.md` (§3.4/§3.7), `01-architecture/adr/ADR-012` (вариант B),
  `01-architecture/review.md` (round-03 — APPROVED),
  `02-development/round-04/{changes.md, self-check.md, step.json}`.
- Причина раунда: **DELIVERY_REWORK round-3 → лог-фикс (DEC-014)**. После сдачи
  глобальной публикации пользователь сообщил: «статус — не определено, процесс не дошёл
  до шага 3», «в логах при получении события не выводится название шага». Менеджер
  зафиксировал две задачи (DEC-014): (1) **лог-фикс** — INFO-строка
  `TaskEventConsumer` «Применено событие движка» должна выводить `taskName`;
  (2) **подтверждение фактической цепочки** — дошёл ли процесс до userTask «Шаг 3»
  и попадает ли имя шага в `TaskState.state`.
- Область раунда: **проверка лог-фикса и подтверждение цепочки «дошёл до шаг 3 →
  state=имя шага»**, плюс полная сборка (NFR-01/AC-04) и NFR-05.

## Контекст

Разработчик (round-04) изменил только INFO-строку в
`process-model/.../kafka/TaskEventConsumer.java`: в «Применено событие движка» добавлены
`taskName`, `taskStatus`, `taskDefinitionKey`. Извлечение `taskName` из события и
прокидывание в `applyProcessEvent` уже были (ADR-011). Логика состояния (вариант B,
DEC-006) не изменена. Задача тестировщика — интеграционно подтвердить оба пункта
DEC-014 и что лог-фикс не сломал сборку/контракт.

## Матрица покрытия `AC-... / DEC-... → тест → тип → что проверяем`

| Критерий | Тест | Тип | Что проверяем |
|---|---|---|---|
| **DEC-014.1** (INFO-лог «Применено событие движка» несёт `taskName`) | `TaskEventConsumerIT#consumerInfologCarriesTaskNameAndReachesStep3`, `...#consumerInfoLogCarriesTaskNameForNodeCompleted` | integration | Перехват INFO-лога `TaskEventConsumer` (`ListAppender`): строка «Применено событие движка» содержит `taskName="Шаг 3"` (и для node-`STARTED`, и для node-`COMPLETED`). Доказательство — фрагмент реального лога |
| **DEC-014.2** (процесс дошёл до userTask «Шаг 3» → `state=имя шага`) | движок: `GlobalNodeEventPublishingIT#publishesNodeEventsForAllModelerAddedTaskNodes` (не-регресс, перезапуск); модель: `TaskEventConsumerIT#consumerInfologCarriesTaskNameAndReachesStep3` | integration | (движок) процесс `itGlobalNodeEventsProcess` с userTask «Шаг 3» публикует node `STARTED` с `data.taskName="Шаг 3"` и корректным `taskDefinitionKey` — т.е. **дошёл** до шага 3; (модель) `TaskState.state == "Шаг 3"` при node-`STARTED` (а «НЕ ОПРЕДЕЛЕНО» — только после node-`COMPLETED`) |
| **AC-03** (имя шага как `state`) | `TaskEventConsumerIT#consumerUsesTaskNameAsStateForNodeLevelStarted`, `...#consumerInfologCarriesTaskNameAndReachesStep3` | integration | `STARTED` + непустой `taskName` → `state == taskName` (вариант B) |
| **AC-05** (обратная совместимость, COMPLETED → «НЕ ОПРЕДЕЛЕНО») | `TaskEventConsumerIT#consumerIgnoresTaskNameForNodeLevelCompleted`, `...#consumerInfoLogCarriesTaskNameForNodeCompleted` | integration | `COMPLETED` + `taskName` → state «НЕ ОПРЕДЕЛЕНО», но INFO-лог всё же несёт `taskName` (имя шага логируется, в state не подставляется) |
| **AC-04/NFR-01** (`./mvnw -B verify` BUILD SUCCESS) | `./mvnw -B verify` | build | Полная сборка всех модулей (unit+IT) зелёная, без регресса |
| **NFR-05** (зоны записи) | `git diff --name-only` / `git status` | зоны | Только `process-engine/**`, `process-model/**` (main+test), `artifacts/TASK-010/**`, `docker-compose.yml` (лог devops); `process-gateway`, `process-ui`, `pom.xml` — без изменений в раунде (прочие правки process-ui — внешние, TASK-009) |

## Сценарии (покрываю минимум по правилу пирамиды)

### DEC-014.1 — лог-фикс: `taskName` в INFO-логе (process-model)

`TaskEventConsumerIT` (встроенный Kafka, `@EmbeddedKafka`) — два новых теста:

- `consumerInfologCarriesTaskNameAndReachesStep3`:
  - публикуем node-level `STARTED` от `userStep3` (имя «Шаг 3»), как при входе в
    userTask (глобальная публикация, ADR-013);
  - ждём `awaitState(taskId, "Шаг 3")` (подтверждение цепочки, п. DEC-014.2);
  - перехватываем INFO-лог `TaskEventConsumer` (`ListAppender`) и ждём строку
    «Применено событие движка» c `taskName=Шаг 3`.
- `consumerInfoLogCarriesTaskNameForNodeCompleted`:
  - публикуем node-level `COMPLETED` от `userStep3`;
  - ждём состояние «НЕ ОПРЕДЕЛЕНО» (вариант B — имя в state не подставляется);
  - подтверждаем, что INFO-лог всё же несёт `taskName=Шаг 3`.

### DEC-014.2 — подтверждение цепочки «дошёл до шаг 3»

Дополняется двумя зонами (движок и модель — отдельные Spring Boot-приложения,
общаются через Kafka; сквозной сценарий в одном модуле невозможен, поэтому
подтверждение из расщеплённых IT — как принято для AC-04):

- **движок** (`GlobalNodeEventPublishingIT#publishesNodeEventsForAllModelerAddedTaskNodes`,
  перезапуск — не-регресс): процесс `itGlobalNodeEventsProcess`
  (`start → serviceTask autoStepA → userTask userStep3 «Шаг 3» → serviceTask autoStepB →
  end`) публикует для `userStep3` node `STARTED`/`COMPLETED` с `data.taskName == "Шаг 3"`
  и `taskDefinitionKey == "userStep3"`. То есть процесс **достигает** userTask «Шаг 3»
  (иначе `STARTED` с этим именем не пришёл бы).
- **модель** (`consumerInfologCarriesTaskNameAndReachesStep3`): node `STARTED` с
  `taskName "Шаг 3"` → `TaskState.state == "Шаг 3"`.

## Граничные случаи и безопасность

- Имя шага для `STARTED` → `state` (AC-03/вариант B); для `COMPLETED` → «НЕ ОПРЕДЕЛЕНО»
  (AC-05), имя в событии/логе остаётся.
- Обратная совместимость (старое событие без `taskName`, blank) — покрыта
  существующими IT (не-регресс в сборке).
- Транзакционность/дедупликация/корреляция — покрыты существующим `TaskEventConsumerIT`
  (не регрессированы).
- Безопасность: TASK-010 не меняет REST/авторизацию; логи без PII (NFR-04) —
  `taskName` это имя BPMN-узла.

## Команды

```bash
./mvnw -B verify   # полная сборка: unit (surefire) + IT (failsafe)
# целевая проверка лог-фикса/цепочки:
./mvnw -B -pl process-model verify -Dit.test='TaskEventConsumerIT' -Dfailsafe.failIfNoSpecifiedTests=false
```

## Вне проверки (не регрессировано в TASK-010)

- UI, `process-gateway`, `pom.xml` — не изменялись в раунде (правки в `process-ui/**`
  в рабочем дереве — из TASK-009 frontend, внешние).
- REST-контракты TASK-009 — не изменялись.
