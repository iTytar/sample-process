# Defects: TASK-011, TESTING, round-01

## DEF-001

- **Severity:** major
- **Критерий:** AC-06 (косвенно: `./mvnw -B verify` — BUILD SUCCESS; «существующие `*IT`
  не регрессируют») — не критерий продуктового поведения TASK-011
- **Статус:** open
- **Компонент:** тестовая инфраструктура (IT TASK-010 в `process-engine` + механизм
  `@EmbeddedKafka` spring-kafka 4.0.4), **не продуктовый код TASK-011**

### Описание

Латентное перекрёстное столкновение event-count-тестов TASK-010:
`GlobalNodeEventPublishingIT.sampleTaskPublishesNodeEventsExactlyOnce`
(«Expected size: 3 but was: 6» — одинаковый набор STARTED/COMPLETED/PROCESS_COMPLETED
для одного `processInstanceId` публикуется дважды) и, в зависимости от порядка/тайминга,
`TaskNameInCloudEventIT.taskLevelEventsHaveNullTaskName` («ожидается одно TASK_COMPLETED»).

### Механизм (подтверждено диагностикой, детали — test-report.md «DIAGNOSIS»)

1. `@EmbeddedKafka` → `EmbeddedKafkaKraftBroker` ставит JVM-на-уровне
   `System.setProperty("spring.kafka.bootstrap-servers", "<embedded-broker>:<port>")`
   (декомпилировано: `org.springframework.kafka.test.EmbeddedKafkaKraftBroker`), что
   перекрывает `application-test.yml` для **всех** Spring-контекстов в failsafe-JVM.
   Конфига-дампы всех producer'ов в логе прогона: `bootstrap.servers = [localhost:37453]`
   — в т.ч. контекст **без** `@EmbeddedKafka` (общий для `ProcessTaskAttributesIT`,
   `ProcessBpmnAndDeleteApiIT`, `ProcessesApiIT`, `ProcessStartApiIT`).
2. Все контексты публикуют node/task-события в **один** embedded-топик `task-events`.
3. Каждый контекст — свой H2 (`random.uuid`) со своим ID-счётчиком → разные контексты
   порождают **равные** `processInstanceId` (в логе: контексты `o-auto-1`/`o-auto-2`
   независимо запустили `sampleProcess` → одинаковый `processInstanceId=38`,
   07:21:45.223 и 07:21:45.718).
4. Тесты TASK-010 читают общий топик с оффсета 0 и фильтруют события **только по
   `processInstanceId`** → события чужого контекста (запуск `sampleProcess` в
   `ProcessBpmnAndDeleteApiIT.startProcessNotRegressed`) попадают в выборку → 6≠3.
5. `ProcessTaskAttributesIT` (TASK-011) добавляет ~7 деплоёв и 3 запуска инстансов в
   H2-счётчик не-embedded-контекста, сдвигая ID-последовательность: запуск
   `sampleProcess` в `ProcessBpmnAndDeleteApiIT` попадает ровно на 38 — совпадает с
   ID запуска в embedded-контексте → столкновение детерминированное.

### Ожидаемо / Фактически

- **Ожидаемо:** полный `./mvnw -B verify` — BUILD SUCCESS (AC-06); существующие IT TASK-010
  стабильно зелёные независимо от состава новых IT.
- **Фактически:** при наличии `ProcessTaskAttributesIT` — падение
  `GlobalNodeEventPublishingIT` (3/3 прогона) и/или `TaskNameInCloudEventIT` (1 прогон);
  без него — зелёно (3/3 прогона, 31/31).

### Шаги воспроизведения

1. `git stash` (или временно вынести) `process-engine/.../it/ProcessTaskAttributesIT.java`.
2. `./mvnw -B -pl process-engine verify -Dtest=NothingMatchesHere -Dsurefire.failIfNoSpecifiedTests=false`
   → 31/31 BUILD SUCCESS (стабильно, 3 запуска).
3. Восстановить файл, повторить команду → 37 IT, `GlobalNodeEventPublishingIT.
   sampleTaskPublishesNodeEventsExactlyOnce` FAIL «Expected size: 3 but was: 6»
   (стабильно, 3 запуска; в одном из прогонов дополнительно падал
   `TaskNameInCloudEventIT.taskLevelEventsHaveNullTaskName`).
4. Доказательство механизма: лог прогона (run3.log, сохранён при диагностике, удалён
   после анализа): две строки `Запуск процесса: processKey=sampleProcess,
   processInstanceId=38` из двух разных Tomcat-контекстов (`o-auto-1-exec-3` /
   `o-auto-2-exec-8`); `bootstrap.servers = [localhost:37453]` у всех producer'ов.

### Оценка влияния

- На продуктовое поведение TASK-011: **нет** (backend не изменялся — NFR-03; frontend —
  UI-зона; AC-01..05 подтверждены 6/6 новыми IT).
- На зелёный `./mvnw -B verify` (AC-06): **да** — пока не устранён, полный прогон
  завершается BUILD FAILURE по `process-engine`.
- На стабильность будущих раундов: **да** — любое изменение, сдвигающее H2-ID-счётчики
  не-embedded-контекста (новые деплои/запуски в IT этого контекста), может менять набор
  падающих тестов TASK-010.

### Варианты устранения (решение — менеджер, Q-TEST-01)

A) Принять как known issue TASK-010 с пометкой в истории задачи (AC-06 — с исключением).
B) Отдельная задача: изоляция event-топиков между контекстами (уникальные topic/groupId
   per context) или фильтрация в тестах TASK-010 по уникальному маркеру (напр.
   processVariable-метка на инстанс + фильтрация события по ней), либо фиксация
   `spring.kafka.bootstrap-servers` для не-embedded-контекстов (test-проверка/property
   после `@EmbeddedKafka`).
C) Реверк — нецелесообразен: продуктовый код TASK-011 не причастен; правки требуются
   в IT TASK-010 (зона другого раунда/задачи).
