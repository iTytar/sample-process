# Test Report: TASK-012, 03-testing, round-01

- Роль: tester
- Статус: **DONE**
- База: `00-intake/requirements.md` (AC-01..07), `01-architecture/design.md` (рев. 2),
  `01-architecture/tasks.md` (T-07/T-08), ADR-001..005 (рев. 2), `01-architecture/review.md`

## Окружение

| Параметр | Значение |
|---|---|
| OS / Java | Linux; JDK 25.0.3 (runtime Maven; target 21) |
| Build | Maven 3.9.16 (wrapper `./mvnw`), модуль `process-engine` — Boot 4.0.4, Spring Kafka 4.0.4, kafka-clients 4.1.2, Camunda 7.24 |
| БД | H2 in-memory (профиль `test`: `jdbc:h2:mem:engine-test-${random.uuid}` — свежая на каждый тестовый контекст; restart-IT — именованная `jdbc:h2:mem:engine-restart-it;DB_CLOSE_DELAY=-1`) |
| Kafka для IT | `@EmbeddedKafka` (встроенный брокер; `@EmbeddedKafka` перевязывает `spring.kafka.bootstrap-servers` на него). Топология полного прогона (подтверждено по cluster-id и портам в логе): **2 встроенных брокера**, тестовые контексты делятся на 2 «семьи» по 5–8 классов; топик `task-events` на брокере **общий** для всех классов семьи (важно для DEF-001) |
| Docker-стенд | НЕ запускался, НЕ участвует в `verify` (embedded Kafka) |
| Frontend | `process-ui/frontend`: npm ci + `npx tsc --noEmit` |

## Прогнанные команды

1. `./mvnw -B -pl process-engine verify` — unit-тесты + все IT модуля
   (итерации: diag-прогон с диаг-логированием `engine-diag.log` — воспроизведение
   DEF-001; после фикса якоря чтения — `engine-fix1.log` (BUILD SUCCESS) и
   контрольный `engine-fix2.log`).
2. `./mvnw -B verify` — **T-08**, все модули (итоговый — `full-verify2.log`;
   первый `full-verify.log` — BUILD FAILURE, воспроизведение DEF-001).
3. Итеративные точечные прогоны (отладка IT-кода):
   `./mvnw -B -pl process-engine verify -Dit.test='<Класс>' -DfailIfNoTests=false`
   (`RestartStepCompletionIT`, тройка исправляемых классов, `StandardStepEventsIT`
   ×3 подряд).
4. `cd process-ui/frontend && npm ci && npx tsc --noEmit` — **TSC_EXIT=0** (зелёный).
5. Git-зоны (см. ниже).

Питфолл окружения: `-DskipTests` в этой сборке пропускает **и surefire, и failsafe**
(проверено эмпирически: прогон с `-DskipTests -Dit.test=...` завершился за ~10 с
без запуска IT, exit 0). Для точечного запуска IT:
`./mvnw -B -pl process-engine verify -Dit.test='<Класс>' -DfailIfNoTests=false`
(без `-DskipTests`; unit-тесты при этом прогоняются повторно — допустимо).

## Результат: процесс-engine (unit + IT)

- Unit-тесты: **136/136** зелёные (`StepNormalizationServiceTest` 9/9 в т.ч.).
- IT: **56/56** зелёные (14 классов, см. список).

| IT-класс | Тестов | Результат (engine-fix1) |
|---|---|---|
| `StandardStepDeploymentIT` (новый, AC-01) | 6 | PASS |
| `StandardStepEventsIT` (новый, AC-02/03) | 3 | PASS (28.6 с — окна «тишины» негативных кейсов) |
| `WaitingStepVisibilityIT` (новый, AC-04) | 1 | PASS |
| `StepCompletionApiIT` (новый, AC-07) | 6 | PASS |
| `RestartStepCompletionIT` (новый, AC-05) | 2 | PASS |
| `GlobalNodeEventPublishingIT` (① + ⑤-ресурс) | 2 | PASS |
| `ProcessLifecycleEventsIT` (②) | 1 | PASS |
| `ProcessStartWithTaskIdIT` (③) | 3 | PASS |
| `TaskNameInCloudEventIT` (④) | 2 | PASS |
| `ProcessTaskAttributesIT` (⑦) | 7 | PASS |
| `ProcessBpmnAndDeleteApiIT` | 11 | PASS |
| `ProcessesApiIT` (⑧ — 2 теста) | 8 | PASS |
| `ManualNodeListenerNoDuplicateIT` (⑥-ресурс) | 1 | PASS |
| `ProcessStartApiIT` | 3 | PASS |

Итого: **56 IT-тестов в 14 классах** (совпадает с суммой результатов failsafe).

## Матрица AC → результат

| AC | Критерий | Тесты | Результат |
|---|---|---|---|
| AC-01 | serviceTask без/с «чужой» реализацией — 201, стандартная реализация, демо нормализуется и ждёт | `StandardStepDeploymentIT` (6), `ProcessTaskAttributesIT.deployServiceTaskWithoutImplementationSucceedsAndIsNormalized`, `...WithDelegateExpressionNormalizedWaits...` | PASS |
| AC-02 | вход в шаг → `STARTED` в `task-events` (id/имя/инстанс), без дублей | `StandardStepEventsIT.startedEventsForBothSteps...`, обновлённые ①②③④ | PASS |
| AC-03 | сообщение по `step.id` во входном топике → завершение шага; процесс продолжается; чужой id и дубль — без эффекта | `StandardStepEventsIT` (3 кейса: happy/чужой id/дубль) | PASS |
| AC-04 | в ожидании шаг активен (user-задача, id/имя) — serviceTask- и userTask-шаги | `WaitingStepVisibilityIT` (1) | PASS |
| AC-05 | ожидающий шаг переживает перезапуск движка; завершение по REST и по топике | `RestartStepCompletionIT` (2: две жизни контекста на одной H2) | PASS |
| AC-06 | `./mvnw -B verify` — BUILD SUCCESS, регрессия не наблюдается | T-08 (все модули, `full-verify2.log`) | PASS |
| AC-07 | REST «закончить шаг» = обработка топика; 204/404/400-контракт | `StepCompletionApiIT` (6) | PASS |

**Покрытие AC: 7/7.**

## Обновление затронутых IT (T-07 ①..⑧)

См. таблицу в `test-plan.md` (①..⑦ — по таблице T-07; ⑧ — `ProcessesApiIT`,
2 теста: 400-сообщение изменено на parse-ошибку этапа нормализации — ожидаемое
следствие точки нормализации ADR-002 рев. 2; в таблице T-07 класс был помечен
«не затрагивается» — уточнение, не изменение контракта 400; Q-TEST-01).

## Дефекты

См. `defects.md`:

- **DEF-001 (blocker, тестовый, fixed)**: флейк `./mvnw -B verify`
  (`StandardStepEventsIT.duplicateCompletionMessageHasNoDoubleEffect`, 1 fail
  из 56 IT в первом полном прогоне). Корень — **pi-коллизия на общем топике**:
  топик `task-events` общий для всех IT-классов семьи брокера, а у каждого
  тестового контекста — свежая H2 → первый процесс каждого контекста получает
  одинаковый `processInstanceId` (pi=7). Тест читал с `seekToBeginning` и
  останавливался на `PROCESS_COMPLETED` **чужого** процесса с тем же pi
  (доказательство — diag-прогон, см. defects.md). Устранение (зона
  `*IT.java`): **якорь чтения** — конец топика, зафиксированный до старта
  собственного процесса (`endOffsets` + `seek`), `seekToEnd` в `setUp`,
  страховочная перемотка на якорь. Проверено: модульный verify ×2 — 56/56
  зелёные (в т.ч. ранее падавший тест), итоговый `./mvnw -B verify` — зелёный.
- T1..T7 — не-продуктовые проблемы собственного IT-кода, устранены в раунде
  (таблица в `defects.md`). T7 (client-гонка kafka-clients 4.1.2,
  KIP-744/KIP-516) как корень DEF-001 **не подтвердилась** — в IT-среде гонка
  самоустраняется (все зависящие от обработки `step-completions` тесты зелёные
  при «invalid»-строках в том же окне логов); слой защиты (warm-up
  `partitionsFor`, дедлайны, перемотка) сохранён как страховка.
- R1 (риск, не блокирующий): латентная «слепота» production-консьюмера до
  `metadata.max.age.ms` при race KIP-744/KIP-516 — Q-TEST-02 (рекомендация:
  kafka-clients ≥4.2.x, KAFKA-20040).

Продуктивных дефектов нет.

## Git-зоны

| Зона | Статус |
|---|---|
| `src/main/**` (process-engine) | не тронута (только чтение) |
| `pom.xml` (все модули) | не тронуты |
| `process-model/**`, `process-gateway/**` | 0 изменений от тестировщика (pre-existing незакоммиченные изменения других задач — не от TASK-012; маркеров TASK-012 в diff: 0, датировка файлов — 2026-12-06) |
| `process-engine/src/main/**` | 0 изменений от тестировщика |
| Зона тестировщика | только `*IT.java`, `src/test/resources/it/**`, `artifacts/TASK-012/03-testing/round-01/**` |
| `SampleAutoCompleteDelegate` в main | отсутствует (0 вхождений) |

## Запущено/остановлено

- Фоновые Maven-прогоны (shell-сессии): все завершены (итоговые: `engine-fix1`,
  `engine-fix2`, `full-verify2`; промежуточные отладочные прогоны и 2 прогона,
  остановленные вручную при обнаружении дефектов IT-кода, — завершены/kill).
  Выходящих из-под контроля Maven-процессов нет.
- `npm ci`/`tsc` — завершены.
- Docker-стенд НЕ запускался; embedded Kafka — в рамках JVM-процесса Maven
  (завершается вместе с ним; порты освобождены).
- Временные файлы: `/tmp/opencode/*` (логи прогонов, выгрузки source) —
  удаляются по окончании шага.

## Вердикт

**PASS** — итоговый `./mvnw -B verify` (T-08, `full-verify2.log`): BUILD SUCCESS,
EXIT=0, 02:17 min, все 5 модулей (process-parent, process-ui, process-gateway
1+2, process-model 80 unit + 60 IT, process-engine 136 unit + 56 IT — все
зелёные; сводка в `evidence/full-verify2-summary.txt`).
Все AC-01..07 подтверждены IT; единственный дефект раунда (DEF-001) —
тестовый, устранён и верифицирован (модульный verify ×2: `engine-fix1.log`,
`engine-fix2.log` — 56/56 IT; + полный verify); открытых blocker/major нет;
git-зоны соблюдены.
Открытые (не блокирующие) вопросы менеджеру: Q-TEST-01, Q-TEST-02 (R1).
