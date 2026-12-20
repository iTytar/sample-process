# Defects: TASK-012, 03-testing, round-01

## Продуктовые дефекты

Продуктовых дефектов **не выявлено**. Все AC-01..07 подтверждены IT-тестами;
`./mvnw -B verify` (T-08) — см. `test-report.md` (итоговый вердикт).

Единственный дефект, зафиксированный в раунде, — **собственного IT-кода
тестировщика** (флейк, блокировавший T-08): устранён в зоне `*IT.java`
(main-код не затрагивался).

### DEF-001
- Severity: blocker (блокировал вердикт T-08: `./mvnw -B verify` — BUILD FAILURE)
- Критерий: AC-03, AC-05 (тесты `StandardStepEventsIT.duplicateCompletionMessageHasNoDoubleEffect`,
  потенциально — все read-хелперы `StandardStepEventsIT`/`RestartStepCompletionIT`)
- Ожидаемо: `readEventsUpToProcessCompleted(pi)` читает события **собственного**
  процесса и останавливается на его `PROCESS_COMPLETED`.
- Фактически: в полном прогоне (и в диаг-прогоне модуля) тест падал
  детерминированно за ~0.08 с: `poll[0]` возвращал 16 **чужих** записей с
  offset 0, среди них `STARTED/COMPLETED/PROCESS_COMPLETED` **чужого процесса с
  тем же `processInstanceId` (pi=7)**; условие остановки срабатывало на чужом
  `PROCESS_COMPLETED` → выборка не содержала `COMPLETED(stepB)` →
  `AssertionError: stepB/COMPLETED должен публиковаться ровно один раз`
  (assertExactlyOneNodeEvent, 0.073 с).
- Шаги воспроизведения:
  1. `./mvnw -B -pl process-engine verify` (полный модуль: 14 IT-классов,
     один JVM, встроенные брокеры `@EmbeddedKafka` делятся на 2 «семьи»
     тестовых контекстов — подтверждено по cluster-id/портам в логе).
  2. Topik `task-events` на брокере **общий** для всех классов семьи.
  3. У каждого тестового контекста — свежая in-memory H2
     (`engine-test-${random.uuid}`) → счётчик ID Camunda у всех начинается с
     одного значения → **первый процесс каждого контекста получает одинаковый
     pi (в прогоне — pi=7)**; несколько классов публиковали события процессов
     с pi=7 (в логе diag-прогона: чужие `STARTED(pi=7)` с offsets 0, 6, 13, 15
     в топике до старта `StandardStepEventsIT`).
  4. `StandardStepEventsIT` (первый тест — pi=7) читал с `seekToBeginning` →
     видел чужие pi=7 → ложное срабатывание условия остановки.
  5. JUnit-порядок классов детерминирован → флейк воспроизводился в каждом
     полном прогоне (full-verify: 1 fail из 56 IT).
- Доказательство: `/tmp/opencode/engine-diag.log` (diag-прогон модуля,
  воспроизведение 1/1):
  ```
  10:49:00.572 poll[0] pi=7 took=3ms records=16 firstOffset=0
  10:49:00.572   +seen offset=0 eventType=STARTED
  10:49:00.572   +seen offset=1 eventType=COMPLETED
  10:49:00.572   +seen offset=2 eventType=PROCESS_COMPLETED   ← чужой процесс, тот же pi=7
  10:49:00.572   +seen offset=6 eventType=STARTED
  10:49:00.573   +seen offset=13 eventType=STARTED
  10:49:00.573   +seen offset=14 eventType=COMPLETED
  10:49:00.573   +seen offset=15 eventType=STARTED
  [ERROR] StandardStepEventsIT.duplicateCompletionMessageHasNoDoubleEffect -- Time elapsed: 0.073 s <<< FAILURE!
  [ERROR]   ... [stepB/COMPLETED должен публиковаться ровно один раз]
  ```
  Чужой `PROCESS_COMPLETED(pi=7)` — от `RestartStepCompletionIT`
  (pi=7, опубликован 10:48:51–52, до старта `StandardStepEventsIT`); остальная
  атрибуция — по логу запуска процессов (`Запуск процесса: ... processInstanceId=7`
  у 4 разных классов на том же брокере).
- Устранение (зона тестировщика, `*IT.java`): **якорь чтения** —
  `anchorToTopicEnd()`: до старта собственного процесса фиксируется текущий
  конец топика (`consumer.endOffsets`) и консьюмер ставится на него
  (`consumer.seek`); в `setUp` — `seekToEnd` вместо `seekToBeginning`;
  одноразовая «страховочная» перемотка — на якорь, а не на начало топика.
  Применено в `StandardStepEventsIT` (якорь в `startProcessAndReturnId`)
  и `RestartStepCompletionIT` (якорь в начале обоих тестов, до
  `deployStartAndAssertWaiting`). Слой защиты от client-гонки (T7) сохранён.
- Статус: **fixed** (верификация — прогоны `engine-fix1.log` и итоговый
  `./mvnw -B verify`, см. `test-report.md`).

## Не-продуктовые наблюдения (зона тестировщика, устранены в раунде)

| # | Проблема | Устранение |
|---|---|---|
| T1 | `StandardStepEventsIT`: чтение событий из текущей позиции консьюмера без накопления — финальная выборка теряла ранее прочитанные события (позиция Kafka-консьюмера монотонна) | накопитель `seen` (инициализируется в `@BeforeEach`); «read-up-to» хелперы возвращают полную накопленную выборку |
| T2 | `StandardStepEventsIT`: «окно тишины» негативных кейсов поллилось с таймаутом 15 с/партия (до 90 с на тест) | короткий полл `QUIET_POLL=2 с`, окно `QUIET_BATCHES=7` (~14 с) |
| T3 | `RestartStepCompletionIT`: `SpringApplicationBuilder.properties()` — default-свойства (самый низкий приоритет) — не переопределили `spring.datasource.url` тестового профиля со `${random.uuid}`: каждая «жизнь» контекста получала собственную H2-БД → «перезапуск» не был перезапуском | оверрайды через `ApplicationContextInitializer` + `addFirst(MapPropertySource)` (приоритет выше `application*.yml`); подтверждено: `setEnvironment` → `applyInitializers` порядок в `SpringApplication.prepareContext` (Boot 4.0.4) |
| T4 | `RestartStepCompletionIT`: `WebApplicationType.RANDOM_PORT` не существует для ручного контекста | `SERVLET` + `server.port=0` (в `MapPropertySource`, см. T3) |
| T5 | `RestartStepCompletionIT`: сгенерированный в тесте BPMN не содержал process-level `camunda:executionListener event="end" delegateExpression="${processCompletionListener}"` (ADR-003, TASK-008) — `PROCESS_COMPLETED` для сгенерированного процесса не публикуется никогда | добавлен process-level listener в `bpmnXml()`; остальные 3 новых ресурса не утверждают `PROCESS_COMPLETED` — listener им не нужен (проверено) |
| T6 | `StandardStepDeploymentIT` (3 теста): `doesNotContain("camunda:class")`/`doesNotContain("delegateExpression")` срабатывали по **тексту XML-комментариев** хранимой модели | претензии уточнены до атрибутов: `doesNotContain("camunda:class=")`, `doesNotContain("camunda:delegateExpression=")`; для демо — `doesNotContain("sampleAutoCompleteDelegate")` + позитивный ассерт на process-level listener |
| T7 | **client-гонка kafka-clients 4.1.2 (KIP-744 fetch session + KIP-516 topic IDs)**: строки «Node 0 sent an invalid full fetch response with extraIds=...» в логах всех полных прогонов (app-консьюмеры `consumer-process-engine-*` и тестовые). Первоначально рассматривалась как корень флейка; **как корень DEF-001 НЕ подтвердилась**: в diag-прогоне (воспроизведение падения) app-консьюмер сообщений не терял, а падение — на чтении чужих событий тест-консьюмером. В IT-среде гонка **самоустраняется**: после «invalid»-ответа следующие поллы читают данные (подтверждено: `StepCompletionApiIT` 6/6 и `RestartStepCompletionIT` 2/2 зелёные при «invalid»-строках на их app-консьюмерах в том же окне) | слой защиты сохранён как страховка: статическое `assign` + **синхронный `consumer.partitionsFor(TOPIC)`** в `@BeforeEach` (блокирующе доводит кэш метаданных, вкл. topic-id) до первого fetch; wall-clock дедлайны (60 с / 90 с) и одноразовая перемотка (теперь на якорь) в read-хелперах. Латентный production-риск (слепота до `metadata.max.age.ms` при долгоживущем консьюмере) — Q-TEST-02 |

## Изменение наблюдаемого поведения (не дефект — ожидаемое следствие дизайна)

| # | Наблюдение | Обоснование |
|---|---|---|
| B1 | `ProcessesApiIT.deployNonXmlFileReturns400` / `deployInvalidModelBpmnReturns400`: текст 400-сообщения изменён на «Не удалось разобрать BPMN-модель для нормализации» | Точка нормализации (design §7.1, ADR-002 рев. 2): `normalize()` — до `createDeployment()`; parse-ошибка всплывает раньше. HTTP-контракт (400, ApiError, определение не регистрируется) сохранён. Обновление ⑧ зафиксировано в test-plan/test-report; согласование — Q-TEST-01 |
| B2 | Демо-процесс больше не само-завершается (ждёт «закончить шаг») | DEC-008 (intended) — обновлённые демо-тесты ①..④ фиксируют новую семантику |
| B3 | Bare serviceTask (без реализации) теперь деплоится (201) вместо 400 | DEC-001/FR-01 (intended) — `ProcessTaskAttributesIT` ⑦(г) |

## Риски (не блокирующие)

| # | Риск | Статус |
|---|---|---|
| R1 | kafka-clients 4.1.2: race KIP-744/KIP-516 («invalid full fetch response»). В IT-среде самоустраняется (см. T7), в production-консьюмере долгоживущем теоретически возможна «слепота» к топiku до планового обновления метаданных (5 мин) | Q-TEST-02 — менеджеру (рекомендация: апгрейд kafka-clients ≥4.2.x — KAFKA-20040; main-код — зона разработчика/архитектора) |
