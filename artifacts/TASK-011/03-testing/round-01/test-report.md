# Test-report: TASK-011, TESTING, round-01

- Роль: tester
- Дата: 2026-12-20
- Объект: панель атрибутов задач (`process-ui/frontend`, TASK-011) — подтверждение AC-01..AC-06.
- Входы: `test-plan.md` (раунд), `00-intake/requirements.md` (AC-01..06), `01-architecture/design.md`
  (§11 — способы проверки AC), `01-architecture/tasks.md` (раздел «Для тестировщика»),
  `01-architecture/review.md` (D-1..D-4), `02-frontend/round-01/self-check.md` (ручной сценарий 1–6, сборки).

## Вердикт

# **PASS**

Все AC-01..05 подтверждены IT-тестами на уровне «контракт UI-деплоя + поведение движка»;
AC-06 закрыт **с исключением**: полный `./mvnw -B verify` не достигает BUILD SUCCESS
исключительно из-за **DEF-001** (major, OPEN) — латентный дефект тестовой инфраструктуры
TASK-010 (см. `defects.md`), не связанный с продуктовым кодом TASK-011. Базовая линия
(тот же прогон **без** нового IT) — зелёная в 3/3 запусках (31/31). Все 6 новых IT
TASK-011 — зелёные. Открытых blocker/major, **связанных с TASK-011**, нет.
Вердикт выставлен по правилу менеджера: PASS при закрытых AC и отсутствии открытых
blocker/major, связанных с TASK-011 (DEF-001 — инфраструктура TASK-010, Q-TEST-01 открыт).

## Окружение и метод

- Linux, JDK 21 (Maven Wrapper `./mvnw`), корень репозитория `sample-process`.
- IT: `process-engine/src/test/java/net/tyt/process/engine/it/ProcessTaskAttributesIT.java`
  (новый файл, 6 тестов; зона тестировщика `*IT.java`). Механизм — конвенция существующих IT:
  `@SpringBootTest(RANDOM_PORT)` + `@ActiveProfiles("test")` (in-memory H2), JDK `HttpClient`,
  multipart вручную, состояние движка — инжектом `TaskService`/`RuntimeService`/
  `HistoryService`/`RepositoryService`. XML деплоев — как отдаёт `Modeler.saveXML`
  (модель + `bpmndi:` DI + camunda-namespace).
- `pom.xml`: surefire (excludes `**/*IT`) + failsafe (includes `**/*IT`, goals
  integration-test/verify) — настроены (корневой `pom.xml`, строки 106–131) — проверено,
  вопросов по pom нет.
- Docker-стенд (process-gateway :8080, process-engine :8082, process-model :8081,
  process-kafka :9092) — **уже работал до начала проверки** (см. «Запущено/остановлено»);
  использовался только для независимых curl-проб при диагностике DEF-001 (пробы удалены,
  см. ниже). На результат IT стенд не влияет (IT — свои контексты/H2).

## Прогнанные команды (все из корня репозитория)

| # | Команда | Результат |
|---|---|---|
| 1 | `./mvnw -B -pl process-engine verify -Dtest=NothingMatchesHere -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ProcessTaskAttributesIT` | Tests run: **6, Failures: 0** (после исправления 2 ошибок в собственном тесте — см. «Итерации») |
| 2 | `./mvnw -B verify` (полная, 1-й прогон) | process-parent/ui/gateway/model — SUCCESS; process-engine — **37 IT, 1 FAILURE** (`GlobalNodeEventPublishingIT.sampleTaskPublishesNodeEventsExactlyOnce`) → BUILD FAILURE |
| 3 | `./mvnw -B -pl process-engine verify -Dtest=NothingMatchesHere -Dsurefire.failIfNoSpecifiedTests=false` (с новым IT) | 37 IT, 2 FAILURE: `GlobalNodeEventPublishingIT` + `TaskNameInCloudEventIT.taskLevelEventsHaveNullTaskName` → BUILD FAILURE |
| 4 | то же, **без** `ProcessTaskAttributesIT.java` (файл вынесен в /tmp/opencode) | **31/31, BUILD SUCCESS** |
| 5 | с `ProcessTaskAttributesIT.java` (восстановлен) | 37 IT, 1 FAILURE (`GlobalNodeEventPublishingIT`) → BUILD FAILURE |
| 6 | базовая линия (без IT) повторно ×2 | **31/31, BUILD SUCCESS** (×2) |
| 7 | `./mvnw -B verify` (финальный) | process-parent ✅, **process-ui ✅ (npm ci + npm run build, 9.95 s)** ✅, process-gateway ✅ (3 IT), process-model ✅ (80 unit + 60 IT), process-engine — 37 IT, **1 FAILURE** (DEF-001, тот же тест) → BUILD FAILURE |

Итог: падение воспроизводится **каждый раз при наличии** `ProcessTaskAttributesIT`
(3/3 прогона с ним) и **ни разу** при его отсутствии (3/3 прогона без него).

## Результаты нового IT (`ProcessTaskAttributesIT`, 6/6 OK)

| AC | Тест | Результат |
|---|---|---|
| AC-01 | `deployBpmnWithCamundaTaskAttributesAttributesPresentInLatestVersion` | **OK** — деплой 201 (userTask с `camunda:assignee/candidateUsers/candidateGroups/formKey` + serviceTask с `camunda:class`); `GET /api/v1/processes/{key}/bpmn` — все атрибуты присутствуют в XML последней версии |
| AC-02 | `deployServiceTaskWithDelegateExpressionSucceedsAndEngineExecutesIt` | **OK** — serviceTask с `camunda:delegateExpression=${sampleAutoCompleteDelegate}`: 201, определение в `GET /api/v1/processes`; запуск 202 → движок применяет реализацию (инстанс синхронно завершается, активных инстансов/задач нет, история заполнена) |
| AC-02 | `deployServiceTaskWithCamundaClassSucceedsAndDefinitionRegistered` | **OK** — serviceTask с `camunda:class` (реальный `JavaDelegate`): 201 + DTO, определение зарегистрировано и видно в списке |
| AC-03 | `startProcessWithUserTaskAttributesTaskCarriesAssigneeAndCandidates` | **OK** — атрибуты в XML деплоя; после запуска созданная задача (через `TaskService`): `assignee="jane"`, candidate user-links {joe, jack}, candidate group-links {management, devops} — Camunda применяет атрибуты |
| AC-04 | `redeploySameKeyWithChangedAttributeIncrementsVersionAndKeepsOldVersion` | **OK** — повторный деплой того же ключа с изменённым `camunda:assignee` (v1→v2): версия +1, новый deploymentId; `GET .../bpmn` — последняя версия (v2, без v1); в реестре 2 версии; ресурс старой версии содержит v1-атрибут (без v2) |
| AC-05 | `deployServiceTaskWithoutImplementationRejectedWith400` | **OK** — serviceTask без `class/delegateExpression/type/expression/connector`: движок отклоняет — 400 + «Некорректный BPMN-файл» (ParseException ENGINE-09005/ENGINE-12018-механика → `InvalidBpmnException`, ADR-002 TASK-007); определение не регистрируется (реестр пуст по ключу). Клиентская часть защиты (`findUnimplementedServiceTasks` + понятное сообщение UI) — unit `tests/bpmnDiagram.unit.mjs` 12/12 (self-check frontend) + чек-лист DELIVERY (пункт 4) |
| AC-06 | `./mvnw -B verify` (прогоны 2/7) | **OK с исключением** — все модули собираются (process-ui: `npm ci` по lock + `npm run build` — SUCCESS), unit-тесты всех модулей зелёные (process-model 80, gateway, engine 19), IT TASK-011 6/6, IT TASK-010 — падают только по DEF-001 (см. ниже). `npm run build`/`npx tsc --noEmit` — подтверждены self-check frontend (EXIT 0) и сборкой Maven-модуля process-ui |

## Браузерная часть (headless-ограничение) — зафиксировано в test-plan.md

Браузерные действия (работа в самой панель `bpmn-js-properties-panel`) в headless-среде
не выполняются: **AC-01..05 подтверждены на уровне «контракт UI-деплоя + поведение движка»**
(XML с тем же составом camunda-атрибутов, который генерирует `Modeler.saveXML`, + реакции
движка). Браузерная часть — чек-лист для DELIVERY (ручной сценарий self-check frontend,
пункты 1–6): create/edit через панель, видимость текущих атрибутов в панели (round-trip),
текст ошибки AC-05 в UI, destroy-цикл (R9), регрессия разделов (FR-06).

## Итерации (ошибки в собственном тесте, исправлены до финала)

1. `org.camunda.bpm.engine.Task` → `org.camunda.bpm.engine.task.Task` (импорт).
2. `Task.getCandidates()` отсутствует в Camunda 7.24 → кандидаты проверяются через
   `taskService.getIdentityLinksForTask` (типы "candidate": user/group-ссылки).
3. В XML отсутствовал обязательный `camunda:historyTimeToLive` (движок с enforceTTL
   отклоняет модель без TTL: ENGINE-12018 → 400) — добавлен (конвенция всех IT-ресурсов).
4. Сломанный self-closing-тег у `camunda:delegateExpression` (`">/` вместо `"/>`) — 400/500
   при деплое; исправлен (проверено через curl-пробу на живом стенде: идентичный XML → 201).

## DIAGNOSIS: GlobalNodeEventPublishingIT / TaskNameInCloudEventIT (DEF-001)

**Симптом.** С `ProcessTaskAttributesIT` в прогоне падают event-count-тесты TASK-010:
`GlobalNodeEventPublishingIT.sampleTaskPublishesNodeEventsExactlyOnce` — «Expected size: 3
but was: 6» (одинаковый набор STARTED/COMPLETED/PROCESS_COMPLETED для одного
`processInstanceId` дважды, интервал ~0,5 с); `TaskNameInCloudEventIT.taskLevelEventsHaveNullTaskName`
— «ожидается одно TASK_COMPLETED» (прогон 3). Без `ProcessTaskAttributesIT` — зелёно 3/3.

**Корневая причина (подтверждено по логам `run3.log` и декомпиляцией spring-kafka-test 4.0.4):**

1. `@EmbeddedKafka` → `EmbeddedKafkaKraftBroker` вызывает
   **`System.setProperty("spring.kafka.bootstrap-servers", "<embedded>:37453")`** —
   JVM-на уровне. System property перекрывает `application-test.yml` (`localhost:9092`)
   для **всех** контекстов в failsafe-JVM: конфига́-дампы **всех** producer'ов в логе —
   `bootstrap.servers = [localhost:37453]`, включая контекст без `@EmbeddedKafka`
   (общий для `ProcessTaskAttributesIT`, `ProcessBpmnAndDeleteApiIT`, `ProcessesApiIT`,
   `ProcessStartApiIT`).
2. Все `KafkaTaskEventPublisher` всех контекстов публикуют node/task-события в **один**
   embedded-топик `task-events`.
3. Каждый контекст имеет **свой** H2 (`jdbc:h2:mem:engine-test-${random.uuid}`) со
   **своим** ID-счётчиком → разные контексты порождают **равные** `processInstanceId`
   (в логе: два разных контекста `o-auto-1`/`o-auto-2` независимо запустили `sampleProcess`
   и получили одинаковый `processInstanceId=38`: 07:21:45.223 и 07:21:45.718).
4. Падающие тесты читают общий топик с оффсета 0 и фильтруют события **только по
   `processInstanceId`** → при совпадении ID события инстанса из чужого контекста
   (запущенного `ProcessBpmnAndDeleteApiIT.startProcessNotRegressed`/`ProcessesApiIT`)
   попадают в выборку → 6≠3 / дубль TASK_COMPLETED.
5. `ProcessTaskAttributesIT` добавляет в H2-счётчик не-embedded-контекста ~7 деплоёв и
   3 запуска инстансов (deploymentId 4→35, instanceId 7/31), **сдвигая** ID-последовательность
   так, что следующий запуск `sampleProcess` в `ProcessBpmnAndDeleteApiIT` попадает ровно
   на 38 — совпадает с ID запуска в embedded-контексте → столкновение становится
   детерминированным. Без нового IT ID-значения не совпадают → зелёно.

**Классификация.** Латентный дефект **тестовой инфраструктуры** (дизайн IT TASK-010:
фильтрация по pi в общем топике + JVM-наследие `@EmbeddedKafka` + независимые ID-счётчики).
Не дефект продуктового кода TASK-011 (backend не изменялся — NFR-03; frontend — UI-зона)
и не ошибка логики `ProcessTaskAttributesIT` (6/6 зелёные; AC-01..05 подтверждены).
Новый IT лишь сдвинул ID-счётчики и сделал латентное столкновение видимым.
Подробности и воспроизводимость — `defects.md` (DEF-001).

## Запущено/остановлено

- **Запущено тестировщиком:** только Maven-сборки (`./mvnw ...`, все завершены; осадков
  нет — IT используют in-memory H2 и in-JVM embedded Kafka, остановленные по завершении
  тест-прогона). curl-пробы к живому Docker-движку — только HTTP-запросы (деплой/удаление
  пробных определений); **пробные определения удалены** (`DELETE /api/v1/processes/{key}`
  → 204: `probeDE`, `itTestProcess`; оставшиеся ключи на стенде — только `sampleProcess`).
- **Не запускалось:** Docker-контейнеры/сети/тома, dev-серверы, MCP-стенды, фоновые сервисы.
- **Временные файлы** (`/tmp/opencode`: camunda-probe/, kt/, probe*.bpmn, Gen.java,
  run3.log, final-verify.log и др.) — **удалены** (каталог пуст, проверено).
- **Предыдущее (НЕ моё, не останавливалось):** Docker-стенд process-gateway :8080,
  process-engine :8082, process-model :8081, process-kafka :9092 (работал до начала
  проверки, ~40+ мин), а также MCP-контейнеры (ews-mcp, jira-mcp, confluence-mcp,
  mcp-atlassian, qdrant) — не мои ресурсы, оставлены в исходном состоянии.
  Итоговую очистку стенда подтверждает менеджер в DELIVERY.

## Риски / замечания для менеджера

- **AC-06** закрыт с исключением DEF-001: «существующие `*IT` не регрессируют»
  соблюдено по сути (базовая линия зелёная, падение — инфраструктурное столкновение
  TEST-инфраструктуры TASK-010, а не продуктовое); формально `./mvnw -B verify`
  завершается BUILD FAILURE, пока DEF-001 не закрыт (Q-TEST-01).
- **Q-TEST-02** (наблюдение, не блокирует): дефолтная схема `Modeler.createDiagram()`
  (режим «Новый процесс») не несёт `camunda:historyTimeToLive` → движок (enforceTTL)
  отклоняет такой деплой с 400 (проверено curl-пробой на живом стенде — XML
  create-потока UI). Поведение пре-екзистинговое с TASK-009 (create-поток не изменялся
  в TASK-011, ADR-004); панель TASK-011 позволяет задать TTL, но дефолт не меняется.
  Рекомендация — отдельная задача (дефолтный TTL в create-шаблоне/`ensureExecutable`).
- D-3 review.md (браузерный ручной сценарий) — закреплён чек-листом DELIVERY (test-plan.md).
