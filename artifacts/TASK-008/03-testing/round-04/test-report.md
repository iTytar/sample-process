# Тест-отчёт: TASK-008 — 03-testing, round-04 (ревизия 2)

- Роль: tester
- Раунд: 04
- Причина цикла: `TESTING` — проверка ревизии 2 (DEC-010 / ADR-007 / ADR-008) после
  `ARCHITECTURE_REVIEW round-04 (APPROVED)`.
- Вердикт: **PASS**
- Дата: 2026-12-05
- База проверки: `00-intake/requirements.md` (AC-01..10), `00-intake/decisions.md`
  (DEC-005..DEC-010), `01-architecture/design.md` (ревизия 2: §4.2, §4.3, §5.3, §5.5,
  §6.1, §8.2, §9.1, §11), `01-architecture/adr/ADR-007.md`, `ADR-008.md`,
  `01-architecture/tasks.md` (T-13..T-20), `01-architecture/review.md` (round-04 APPROVED),
  `02-development/round-04/changes.md` + `self-check.md`, `02-frontend/round-04/changes.md`
  + `self-check.md`, `03-testing/round-03/test-report.md` (PASS 7/7 — база).

## Окружение

- Java 25 (среда сборки; проект — Java 21-воркинг), Maven Wrapper (`./mvnw`),
  Spring Boot 4.2.0, Jackson 3 (`tools.jackson`), Camunda 7.24 (engine), Kafka 4.x
  embedded (`@EmbeddedKafka`), H2 (файловый во временном каталоге для model-IT).
- Инструменты тестировщика: JUnit 5 + AssertJ, JDK `HttpClient` (RANDOM_PORT),
  `@EmbeddedKafka`. Весь стек — модульные/модульные-IT; docker/live-стек не поднимался.

## Прогнанные команды

| Команда | Результат | Лог |
|---|---|---|
| `./mvnw -B -pl process-model verify` (диагностика перед правкой IT) | **BUILD FAILURE** — 1 падение `TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState` (`expected: "TASK_COMPLETED" but was: "НЕ ОПРЕДЕЛЕНО"`) | `/tmp/opencode/task008-r04-*.log` |
| `./mvnw -B verify` (корень, после обновления IT) | **BUILD SUCCESS** (EXIT=0) | `/tmp/opencode/task008-r04-verify.log` |
| `./mvnw -B -pl process-model verify` (после обновления IT) | **BUILD SUCCESS** — unit **75/75**, IT **51/51** | `/tmp/opencode/task008-r04-model.log` |

> Диагностический прогон подтвердил **плановый хэндофф Q-DEV-01** (rev 1 → 2): до
> обновления контракта IT падал **только** `TaskEventConsumerIT` (3/4 → «НЕ ОПРЕДЕЛЕНО»)
> — ровно то, что зафиксировано в `review.md` round-04 §4 и `design.md` §11 (AC-09).
> Прочие unit/IT — зелёные. После обновления контракта (зона `*IT.java`) — BUILD SUCCESS.

### Reactor summary (`./mvnw -B verify`)

| Модуль | Результат | Тесты | Примечание |
|---|---|---|---|
| process-ui | SUCCESS [5.915 s] | `frontend:npm` `npm run build` | `npm ci` + `npm run build` (NFR-01 часть; AC-01/05/07/10 UI-контракт) |
| process-gateway | SUCCESS [50.599 s] | unit **1/1**; IT `GatewayWebIT` **2/2** | маршрут `/api/v1/processes/**` → engine без изменений (no регресс) |
| process-model | SUCCESS [28.258 s] | unit **75/75**; IT **51/51** | включая `TaskProcessLinkIT` 8/8, `TaskEventConsumerIT` 5/5 |
| process-engine | SUCCESS [34.107 s] | unit **51/51**; IT **15/15** | `ProcessLifecycleEventsIT` (5 событий) + start-контракты |
| **Итого** | **BUILD SUCCESS** | EXIT=0 | |

## Обновление контракта IT (Q-DEV-01, rev 1 → 2)

`TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState` (зона `*IT.java`)
обновлён под одобренную ревизию 2 (design §5.5/§11, AC-09, ADR-007):

| Индекс истории | Было (rev 1) | Стало (rev 2) |
|---|---|---|
| 0 | `СОЗДАНА` | `СОЗДАНА` |
| 1 | `STARTED` | `STARTED` |
| 2 | `TASK_CREATED` | `TASK_CREATED` |
| 3 | `TASK_COMPLETED` | **`НЕ ОПРЕДЕЛЕНО`** |
| 4 | `COMPLETED` | **`НЕ ОПРЕДЕЛЕНО`** |
| 5 | `PROCESS_COMPLETED` | `PROCESS_COMPLETED` |

Финальное состояние — `PROCESS_COMPLETED` (seq=6) сохранено. Дополнительно в основной
сценарий добавлена проверка **резервной записи** `processInstanceId` на задачу (ADR-007
§5.5): после событий `GET /tasks/{id}` → `processInstanceId == pi`, `processKey == null`
(в событии ключа нет). Это плановый хэндофф, не дефект (подтверждено review round-04 §4).

## Добавленные/расширенные IT (ревизия 2, AC-08/09/10)

### `TaskProcessLinkIT` (новый, 8 тестов) — эндпоинт `POST /api/v1/tasks/{id}/process`

| Тест | AC | Результат |
|---|---|---|
| `associateProcessWritesProcessFieldsAndMakesTaskNonLaunchable` | AC-08/09/10 | ✅ 200: `processKey`/`processInstanceId` записаны, `launchable=false`, состояние «НЕ ОПРЕДЕЛЕНО» (seq=2), история `[СОЗДАНА, НЕ ОПРЕДЕЛЕНО]` |
| `associateProcessTwiceReturns409` | AC-08 | ✅ повторный POST → **409** `Conflict` + `"Задача уже в процессе: {id}"`, поля не перезаписаны |
| `associateProcessForUnknownTaskReturns404` | AC-08 | ✅ 404 `"Задача не найдена: {id}"` |
| `associateProcessWithBlankFieldsReturns400` | AC-08 | ✅ 400 Bean Validation: пустой `processKey`/`processInstanceId` → field-ошибки |
| `launchableRemainsFalseWhenStateReturnsToInitialWithProcessBound` | AC-08 | ✅ возврат в `СОЗДАНА` при `processInstanceId != null` → `launchable=false` (`launchable = state==initial && processInstanceId==null`) |
| `taskDtoCarriesNullableProcessFieldsBeforeAndAfter` | AC-10 | ✅ `processKey`/`processInstanceId` `null` до привязки, заполнены после |
| `taskListEntriesCarryProcessFields` | AC-10 | ✅ каждая строка списка несёт `processKey`/`processInstanceId` (nullable); без процесса → null, с процессом → заполнены |
| `usesOnlyFileH2InTempDir` | (окружение) | ✅ файловый H2 во временном каталоге |

### `TaskEventConsumerIT` (расширен 3 → 5 тестов)

| Тест | AC | Результат |
|---|---|---|
| `consumerAppliesProcessEventsUpToCompletedState` (обновлён) | AC-04/09 | ✅ 6 записей; индексы 3/4 = «НЕ ОПРЕДЕЛЕНО»; финал `PROCESS_COMPLETED`; `sourceEventId` не выводится; резервная запись `processInstanceId` |
| `consumerUsesReserveCorrelationByProcessInstanceIdWhenBusinessKeyMissing` | AC-04 | ✅ событие с `businessKey==null`, но корректным `processInstanceId` → резервная ветка резолвит задачу → статус меняется «НЕ ОПРЕДЕЛЕНО» → `STARTED` |
| `consumerWritesReserveProcessInstanceIdWhenTaskNotAssociated` | AC-08 | ✅ при событии для непривязанной задачи потребитель записывает `processInstanceId`; `processKey` — null; `launchable=false` |
| `consumerDeduplicatesByIdempotentEventId` | AC-04 | ✅ дедупликация по `sourceEventId` (не изменён) |
| `consumerCorrelatesByBusinessKeyOnly` | AC-04 | ✅ корреляция по `businessKey` (не изменён) |

## Матрица покрытия критериев приёмки

| AC | Статус | Чем подтверждён |
|---|---|---|
| AC-01 | ✅ | `launchable` корректен (TaskApiIT/TaskListIT); `LaunchControl` по `task.launchable`; литерал `'СОЗДАНА'` только в JSDoc; `npm run build` (process-ui SUCCESS). Регресса нет (round-01/02) |
| AC-02 | ✅ (контракт) | `LaunchProcessModal` + `listProcesses()` — UI-контракт, без изменений; `npm run build` (SUCCESS) |
| AC-03 | ✅ | `ProcessStartWithTaskIdIT` (3/3), `ProcessLifecycleEventsIT` (1/1, 5 событий), `ProcessStartApiIT`; `start` без тела → 202 (обратная совместимость) |
| AC-04 | ✅ | `TaskEventConsumerIT` (5/5, `@EmbeddedKafka` end-to-end): статус из события, финал из `PROCESS_COMPLETED`, корреляция по `businessKey`/`processInstanceId`, дедупликация |
| AC-05 | ✅ | Создание/пагинация/разделы без регресса (TaskApiIT 24/24, TaskListIT 13/13); `StateChangeControl` не вернулся; `changeState` из UI не вызывается; `npm run build` |
| AC-06 | ✅ | `./mvnw -B verify` — **BUILD SUCCESS**; существующие IT (model 51, engine 15, gateway 2) без регресса; контракт `start` обратно совместим |
| AC-07 | ✅ (контракт) | `LaunchProcessModal` (пустой выбор/`ApiError.message`, модал не закрывается); `App.onLaunched` — при ошибке привязки модал остаётся; `npm run build` |
| **AC-08** | ✅ | `TaskProcessLinkIT` (200/404/409/400; `launchable=false` после привязки; `launchable=false` при возврате в СОЗДАНА с `processInstanceId != null`): `launchable = state==initial && processInstanceId==null`; резервная запись инстанса в `TaskEventConsumerIT` |
| **AC-09** | ✅ | `TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState` (`COMPLETED`/`TASK_COMPLETED` → «НЕ ОПРЕДЕЛЕНО`; `STARTED`/`TASK_CREATED` → реальное; `PROCESS_COMPLETED` → финал); `TaskProcessLinkIT` (привязка → «НЕ ОПРЕДЕЛЕНО», state/history) |
| **AC-10** | ✅ | `TaskProcessLinkIT.taskDtoCarriesNullableProcessFieldsBeforeAndAfter` + `taskListEntriesCarryProcessFields`; `TaskEventConsumerIT.getTask`; `TaskListView` колонка «процесс» (`renderProcess`, `-` при null) + `npm run build`; `types/task.ts` (`processKey`/`processInstanceId` nullable) |

**Покрытие: 10/10.** Открытых `blocker`/`major` дефектов нет.

## NFR

- NFR-01: `./mvnw -B verify` — **BUILD SUCCESS** (включая фронтенд-сборку process-ui
  `npm run build`).
- NFR-02: новых зависимостей не добавлено ревизией 2 (только поля/эндпоинт/доработка
  потребителя; `pom.xml` не изменялся; debug-логи — через `log.debug`).
- NFR-03: `processesApi`/`tasksApi` — относительные пути; gateway без CORS/изменений.
- NFR-04: секреты не вводились; DEBUG-логи — идентификаторы/состояния без PII
  (ADR-008, проверено unit `TaskEventConsumerTest`/`TaskEventServiceTest`);
  тестовые данные сгенерированы; локальный H2.
- NFR-05: контракт `dto.Task` расширен добавочными nullable-полями
  `processKey`/`processInstanceId` (в конец record); `POST /api/v1/tasks` без них →
  201 (не регресс — DEF-001 закрыт DEC-009); `sourceEventId` не выводится; `PUT /tasks/{id}/state`
  сохранён; `start` без тела → 202.
- NFR-06: конвенции сохранены (подтверждено ревью round-04 и кодом).

## Заключение

Плановый хэндофф `Q-DEV-01` (контракт IT ревизии 1 → 2) закрыт обновлением
`TaskEventConsumerIT` до переходного состояния **«НЕ ОПРЕДЕЛЕНО»** (AC-09) — это
ожидаемое поведение по одобренной ревизии 2, подтверждённое `review.md` round-04.
Ревизия 2 (DEC-010/ADR-007/ADR-008) подтверждена сквозными IT: эндпоинт обратной связи
(200/404/409/400), защита повторного запуска (`launchable = state==initial &&
processInstanceId==null`), переходное «НЕ ОПРЕДЕЛЕНО», резервная корреляция и резервная
запись `processInstanceId`, контракт полей процесса в DTO/списке (AC-08/09/10).
AC-01..AC-07 — без регресса (`./mvnw -B verify` — BUILD SUCCESS).
`./mvnw -B verify` (корень) — BUILD SUCCESS, покрытие AC **10/10**.

**Вердикт: PASS.** Задача готова к передаче в DELIVERY (в части backend/контракта —
включая ревизию 2; новых открытых blocker/major нет).

## Ограничения (не блокируют, как в round-03)

- AC-02/AC-05/AC-07/AC-10 (UI-контракт) подтверждаются типажом/сборкой и соответствием
  контракту; сквозной live-e2e UI ↔ backend ↔ Kafka автоматизированно не запускается
  (см. Q-TEST-01).
- Сквозной жизненный цикл AC-04 подтверждается зеркальным CloudEvents-контрактом на
  стороне `process-model` (движок и модель — отдельные приложения); движковый контракт
  — отдельно (`ProcessLifecycleEventsIT`).
- Первопричина «статус не меняется» (§5.6 п.2 — корреляция по `businessKey`) не
  подтверждена сквозным live-e2e; ревизия 2 спроектирована избыточно (синхронное
  «НЕ ОПРЕДЕЛЕНО» + резервная корреляция + хранение `processInstanceId` + debug-логи) —
  зафиксировано в design §5.6/§14.

## Очистка окружения

- Запуск Maven не оставляет фоновых процессов/контейнеров; временные каталоги тестов —
  только `target/` (сборочный мусор, в git не попадает) и `@TempDir`/embedded-Kafka
  (освобождается JVM; `@EmbeddedKafka` останавливается автоматически). Фоновых
  сервисов/Docker-контейнеров не поднималось.
- Логи сборки/диагностики — `/tmp/opencode/task008-r04-*.log` (вне репозитория).
- Замечание окружения (не дефект, наследуется): при teardown embedded-Kafka эмитится
  шумная `KafkaStorageException`/`RejectedExecutionException`; сборка зелёная.

## Открытые вопросы

Q-TEST-01 (round-01, не блокирует) — перенесён без изменений (см. `questions-to-manager.md`).
Новых вопросов менеджеру нет: ревизия 2 однозначна (DEC-010, ADR-007/008, design §15),
`ARCHITECTURE_REVIEW round-04` — APPROVED; дефектов нет.
