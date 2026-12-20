# Test-plan: TASK-013, TESTING round-01 (T-07)

- Роль: tester
- Дата: 2026-12-20
- Основание: `00-intake/requirements.md` (FR-01..05, AC-01..06, NFR-01..06),
  `01-architecture/design.md` (рев. 3, §5/§5.3/§8/§14), ADR-001..006,
  `01-architecture/tasks.md` (T-07/T-08)

## Конвенции IT

- `@SpringBootTest(webEnvironment = RANDOM_PORT)`, реальный HTTP (Tomcat) через
  JDK `HttpClient`, JSON — Jackson 3 (`JsonNode`) — конвенция существующих
  IT process-model (`TaskApiIT` и др.).
- Файловый H2 во временном каталоге (`@TempDir` + `@DynamicPropertySource`),
  защитный тест `usesOnlyFileH2InTempDir` (DEC-007).
- События движка — `@EmbeddedKafka(partitions=1, topics="task-events")`,
  публикация structured-CloudEvents зеркального контракта
  `event.CloudEvent`/`event.TaskEventPayload` (конвенция `TaskEventConsumerIT`).
- Фейковый движок для `TaskCompleteStepApiIT` — JDK
  `com.sun.net.httpserver.HttpServer` на 127.0.0.1 (0 зависимостей, NFR-02),
  подмена property `process-model.engine.base-url`; фиксирует
  метод/путь/тело вызовов и режим ответа (204 / 404-инстанс / 404-шаг /
  500 / разрыв соединения).
- Запуск: `./mvnw -B verify` (failsafe подхватывает `*IT.java`).

## Матрица AC → тест

| AC | Тип | Тест / кейс | Что проверяем |
|---|---|---|---|
| **AC-01** (кликабельна только при процессе + активном шаге; иначе текст) | IT + ручной | `ProcessStepStateIT`: `startedEventSetsProcessStepStateInStateEndpointAndList` (state={stepA,…} — не-системный id в `/state` и в списке), `newTaskHasInitialStateWithIdInitial` (задача без процесса → {initial,…}, `hasActiveStep` **нет** — клик-сигнал только из `state.id`); обновлённые ①②④ (форма state, acknoledged); ручной сценарий на стенде: «СОЗДАНА»/«НЕ ОПРЕДЕЛЕНО»/«ЗАВЕРШЕНО» — span (не кликабельно), шаг — кнопка | UI-контракт кликабельности (ADR-006 §5): `pi != null && state.id != null && state.id ∉ системных` |
| **AC-02** (клик → движок получает именно текущий шаг; процесс продолжается) | IT + ручной | `TaskCompleteStepApiIT`: `completeStepSendsCurrentStepToEngineAndReturnsTask` (ТОЧНОЕ тело `{"step":{"id","name"}}`, путь/метод контракта TASK-012, без `comment`), `completeStepWithTwoBranchesSendsFirstStartedStep` (ADR-005 — первый по startedAt), `completeStepAfterCompletedFirstBranchSendsRemainingStep` (DEC-005: после COMPLETED(A) — `step.id == stepB`); ручной сценарий: клик → 200 → процесс дошёл до конца (история: шаг → тест_id → ЗАВЕРШЕНО) | Модель шлёт конкретный `step.id`/`step.name` для `processInstanceId`; UI id шага не знает (DEC-002) |
| **AC-03** (после клика не кликабельно; конец — нет; следующий шаг — да) | IT + ручной | `ProcessStepStateIT`: `completedOfFirstBranchKeepsRemainingStepAsState` (COMPLETED(A) → {stepB,…} — следующий шаг кликабельно), `completedOfLastBranchFallsBackToUndefined` (→ {undefined,…} — текст), `processCompletedWithActiveStepsMapsToCompleted` (→ {completed,…} — текст); `TaskCompleteStepApiIT`: `completeStepReturns503WhenEngineUnavailable` (retry 200 — повторный клик возможен), self-heal-кейсы (повторный клик → 409 без вызова движка); ручной сценарий: после 200 — «НЕ ОПРЕДЕЛЕНО» (1 s) → «ЗАВЕРШЕНО» (2 s), опрос ≤10 s | Состояние актуализируется событиями; кликабельность пересчитывается из состояния |
| **AC-04** (ошибки — видимы; бездействие молча отсутствует) | IT + ручной | `TaskCompleteStepApiIT`: 404 «Задача не найдена», 400 «Некорректный идентификатор задачи», 409×3 («У задачи нет запущенного процесса», «Активный (ожидающий) шаг не найден: задача {id}», повторный клик после self-healing — count вызовов движка == 1), self-heal 404-инстанс/404-шаг (409 + трекер очищен), 503 «Движок процессов временно недоступен», 502 «Движок процессов вернул ошибку (код 500)» — везде `ApiError` (status/error/message/timestamp); ручной сценарий: негативный клик при завершённом процессе → 409, состояние **не** изменилось (seq=6 до и после) | Видимые ошибки (FR-05); сообщения по таблице design §5.1; состояние append-only — не правится |
| **AC-05** (сборка) | Сборка | `./mvnw -B verify` (все модули: unit + IT + npm build process-ui) — BUILD SUCCESS; `npx tsc --noEmit` — 0 ошибок | NFR-01 |
| **AC-06** (нерегрессия) | IT + git + ручной | Обновлённые IT ①..⑤ — зелёные (ожидаемое следствие DEC-005/DEC-006, R13 — НЕ регрессия); IT process-engine (TASK-012, 13 классов) — без изменений, зелёные (56); IT process-gateway — зелёные; `git diff 869dbaa..HEAD -- process-engine process-gateway` — **пусто**; `git diff 869dbaa..HEAD -- pom.xml* package.json` — **пусто**; docker-compose — ровно 1 строка T-05; ручной сценарий: запуск процесса из контура (start/associate) и завершение шага — работают без изменений | process-engine/gateway — 0 изменений (NFR-03/04); контракты TASK-012 и task-events — без изменений |

## Матрица FR/DEC → тест (дополнительно к AC)

| Требование | Тест |
|---|---|
| FR-03 / ADR-002/006 (state-машина `ProcessStep`) | `ProcessStepStateIT` (13 тестов): STARTED±имя; COMPLETED одиночный/ветки/DEC-005; PROCESS_COMPLETED; дедупликация (activeCount==1); цикл; TASK_* → unknown + трекер не трогает; {initial}; история append-only в форме {id,name} |
| FR-05 + self-healing (design §8) | `TaskCompleteStepApiIT`: self-heal 404-инстанс (`clearProcess`), 404-шаг (`removeStep`), повторный клик без вызова движка, 503 (трекер не повреждён) |
| DEC-005 п.3 / ADR-006 §5 (кликабельность из состояния) | `ProcessStepStateIT.newTaskHasInitialStateWithIdInitial` (`hasActiveStep` **отсутствует** в DTO) + форма state во всех ответах |
| DEC-006 (`launchable` → `acknoledged`) | Обновлённые IT ①②④⑤ (ассерты/имена/DisplayName), ③ — флаг не использовался (проверено) |
| NFR-02 (0 зависимостей) | `git diff 869dbaa..HEAD -- pom.xml* package.json` — пусто; фейковый движок — JDK |
| NFR-06 (идемпотентность/дедупликация) | `ProcessStepStateIT.duplicateStartedEventIsDeduplicatedTrackerCountsOnce`; обновлённый `TaskEventConsumerIT` (дедуп-кейс сохранён) |

## Новые IT (создаются)

1. `process-model/src/test/java/net/tyt/process/model/ProcessStepStateIT.java`
   — state-машина (FR-03, ADR-002/006), @EmbeddedKafka, 13 тестов.
2. `process-model/src/test/java/net/tyt/process/model/TaskCompleteStepApiIT.java`
   — endpoint complete-step + фейковый движок (FR-02/05, ADR-001/003/005),
   12 тестов.

## Обновление существующих IT (обязательно, T-07; R13 — ожидаемое
следствие DEC-005/DEC-006, НЕ регрессия AC-06)

| # | IT | Правки |
|---|---|---|
| ① | `TaskApiIT` | `state.asText()` → `state.name` (+ассерты `state.id`); `PUT /state` — новое тело `{"state":{"name":"…"}}` (+кейс с id, +400 под новое DTO: пустой name → «state.name», отсутствие объекта → «state»); `launchable` → `acknoledged` (ассерты, DisplayName, кейс «возврат в СОЗДАНА с id=initial») |
| ② | `TaskListIT` | `currentState.state` → объект {id,name} (ассерты); `launchable` → `acknoledged` (ассерты, DisplayName) |
| ③ | `PersistenceIT` | `state.name` (+`state.id`: initial/null); PUT — новое тело; флаг не используется (проверено — изменений по нему нет) |
| ④ | `TaskProcessLinkIT` | «СОЗДАНА» → `state.name` (+`state.id`); `launchable` → `acknoledged` (ассерты, имена методов/DisplayName); кейс «возврат {initial, СОЗДАНА} + pi → false» |
| ⑤ | `TaskEventConsumerIT` | хелперы `awaitState`/`assertState`/`assertHistoryState` → `state.name` (тексты — без изменений); `launchable` → `acknoledged`; **новые кейсы**: STARTED → `state.id == taskDefinitionKey`; COMPLETED при остаточной ветке → `state.id` остаточного шага. **Предсуществующие правки TASK-010 (taskName, 7-арг TaskEventPayload, read-compat) сохранены — не откатывались** |

Bodies тестов, не зависящие от формы `state`, — без изменений.
