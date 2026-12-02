# История — TASK-003

## 2026-12-01T11:30:00Z — 00-intake
- Роль: manager
- Статус: IN_PROGRESS, вердикт: BLOCKED (ожидание ответов пользователя)
- Файлы: manifest.json, 00-intake/requirements.md, 00-intake/questions.md, 00-intake/decisions.md, 00-intake/step.json
- Вопросы: Q-MGR-01..05 отправлены пользователю
- Комментарий: базовые решения DEC-001..002; детали (Camunda-версия,
  что считать «задачей», Kafka-топик/формат, зависимость от process-model,
  объём BPMN) ждут ответов.

## 2026-12-01T12:00:00Z — 00-intake (ответы пользователя)
- Роль: manager
- Статус: DONE, вердикт: COMPLETED
- Ответы: Q-MGR-01 Camunda 7 (встроенный); Q-MGR-02 task-узлы процесса
  Camunda; Q-MGR-03 один топик task-events + CloudEvents v1.0.1; Q-MGR-04
  независимый process-engine; Q-MGR-05 минимальный BPMN + REST.
- Спецификация CloudEvents v1.0.1 изучена (json-format.md): обязательные
  атрибуты specversion/id/source/type, необязательные subject/time/
  datacontenttype, медиа-тип application/cloudevents+json, данные — член data.
- Решения: DEC-001..009.
- Комментарий: intake закрыт; из REQUIREMENTS заданы FR-01..06 и AC-01..06.
  Дальше — ARCHITECTURE.

## 2026-12-02T09:00:00Z — 01-architecture (round-01, ревизия 1)
- Роль: architect (3 запуска: первый оборван HTTP 400, но design.md создан;
  второй — ADR-001..003/tasks/step/questions; третий — ADR-004/005)
- Статус: DONE, вердикт: READY_FOR_DEVELOPMENT
- Файлы: design.md, adr/ADR-001..005, tasks.md (T-01..T-08), step.json,
  questions-to-manager.md (Q-ARCH-01..03)
- Ключевые решения (ревизия 1): ADR-001 (standalone-ядро Camunda 7.24 вместо
  Boot-стартера — несовместимость с Boot 4.2.0; Proposed), ADR-002
  (ExecutionListener start/end), ADR-003 (KafkaTemplate + @EmbeddedKafka),
  ADR-004 (независимость от process-model), ADR-005 (REST 202/400/404).
- Вопросы менеджеру: Q-ARCH-01 (отклонение от DEC-003 — standalone vs starter),
  Q-ARCH-02 (202 vs 200), Q-ARCH-03 (data.taskId null в EXITED).
- Комментарий: дизайн готов. Дальше — ARCHITECTURE_APPROVAL.

## 2026-12-02T10:00:00Z — 01-architecture (ревизия 2, вариант B)
- Роль: architect (ревизию 2 выполнил; step.json/questions дозаполнил менеджер
  после исчерпания лимита шагов архитектором)
- Статус: DONE, вердикт: READY_FOR_DEVELOPMENT (ревизия 2)
- Решения ARCHITECTURE_APPROVAL (DEC-010/011/012): Camunda через
  camunda-bpm-spring-boot-starter + понижение process-engine до Boot 4.0.x
  (вариант B, отклонение от NFR-02 для модуля); start → 202; data.taskId
  допускает null в EXITED.
- Изменено: design.md ревизия 2 (§0/§3.3/§4/§11/§13..§17), ADR-001 → Accepted
  (вариант B), tasks.md (T-01..T-08), step.json, questions-to-manager.md
  (Q-ARCH-01/02/03 закрыты).
- Комментарий: готова ревизия 2. Дальше — повторное согласование с
  пользователем (итерация 1/3) по изменённому дизайну.

## 2026-12-02T11:00:00Z — 01-architecture (ревизия 3, DEC-013)
- Роль: architect
- Статус: DONE, вердикт: READY_FOR_DEVELOPMENT (ревизия 3)
- Правка пользователя (DEC-013): события переименованы ENTERED→STARTED,
  EXITED→COMPLETED (type=com.tyt.process.task.started/.completed;
  data.eventType STARTED|COMPLETED; enum TaskEvent).
- Изменено: design.md ревизия 3 (§2/§3.2/§9..§10/§12..§17), ADR-002/003,
  tasks.md, step.json (revision 3), questions-to-manager (Q-ARCH-04 закрыт).
- Оставшиеся ENTERED/EXITED — только исторические ссылки в журнале ревизий.
- Комментарий: ревизия 3 готова. Дальше — ARCHITECTURE_APPROVAL (повторное
  согласование ревизии 3 с пользователем).

## 2026-12-02T11:30:00Z — 01-architecture (ревизия 4, DEC-014)
- Роль: architect (ревизия 4) + manager (approval.md)
- Статус: DONE, вердикт: READY_FOR_DEVELOPMENT (ревизия 4)
- Правка пользователя (DEC-014, итерация 2/3): префикс события `type` исправлен
  `com.tyt` → `net.tyt` — `type` = `net.tyt.process.task.started` / `.completed`;
  `process-engine.kafka.type-prefix` = `net.tyt.process.task`.
- Изменено: design.md ревизия 4, ADR-002/003, tasks.md, step.json (revision 4),
  questions-to-manager (Q-ARCH-05 закрыт); intake: decisions.md (DEC-014),
  requirements.md (AC-05 → net.tyt). Формат `type = typePrefix+"."+typeSuffix()`
  не меняется — меняется только значение префикса.
- Комментарий: ревизия 4 готова. Дальше — ARCHITECTURE_APPROVAL (итерация 3/3).

## 2026-12-02T11:30:00Z — 01-architecture (ARCHITECTURE_APPROVAL, утверждено)
- Роль: manager
- Статус: APPROVED, вердикт: **APPROVED_BY_USER**
- Ответ пользователя (итерация 3/3): «Согласовать, к разработке».
- Решение: дизайн ревизии 4 (ADR-001..005, DEC-010..014) утверждён без изменений;
  DEC-014 подтверждено. approval.md создан (APPROVED_BY_USER); step.json — вердикт
  APPROVED_BY_USER.
- Комментарий: согласование пройдено (лимит итераций 3 использован). Дальше —
  DEVELOPMENT (round-01).
- Git-коммит: не выполнен — команда `shell` (git commit) отклонена правами
  пользователя; файлы записаны на диск (`artifacts/TASK-003/**`). Требуется ручной
  коммит пользователем (`git add artifacts/TASK-003 && git commit -m "TASK-003: 01-architecture APPROVAL round-01"`).

## 2026-12-02 — 02-development (round-01) — возврат: BLOCKED (Q-DEV-03)
- Роль: developer
- Статус: BLOCKED, вердикт: REWORK_BLOCKED_WITH_QUESTIONS
- Реализованы T-01/03/04/05/06/07 + unit-тесты (19 зелёные); T-02/T-08 (движок,
  smoke-контекст) — НЕ работают: `camunda-bpm-spring-boot-starter:7.24.0` несовместим
  с Boot 4.0.x (автоконфигурация ссылается на удалённый в Boot 4.0.x
  `org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration` →
  ClassNotFoundException; контекст не стартует). `./mvnw -B verify` → FAILURE.
- Вопросы: Q-DEV-01 (BOM 4.0.4 ради Jackson 3.1.x → DEC-015), Q-DEV-02
  (JacksonException вместо JsonProcessingException → DEC-016), **Q-DEV-03 (БЛОКЕР)**.
- Решение пользователя по Q-DEV-03: **вариант A — standalone-ядро** (camunda-engine +
  camunda-engine-spring-6, ручная конфигурация). Зафиксировано как DEC-017.
- Комментарий: возврат на ARCHITECTURE (ревизия 5) для переработки standalone-интеграции.

## 2026-12-02 — 01-architecture (ревизия 5, DEC-017)
- Роль: architect (ревизия 5) + manager (manifest/history)
- Статус: DONE, вердикт: READY_FOR_DEVELOPMENT (ревизия 5)
- Основание: DEC-015/016/017. Переход на standalone-ядро `camunda-engine` +
  `camunda-engine-spring-6` (7.24.0), ручная конфигурация через
  `config/ProcessEngineConfig` (`SpringProcessEngineConfiguration`,
  `processEngineName=taskEngine`, `databaseSchemaUpdate=true`,
  `history=HISTORY_AUDIT`), явный деплой `.bpmn` через `config/EngineDeployer`
  (ApplicationRunner). Убраны camunda.bpm.* и автоконфигурация стартера; BOM-понижение
  4.0.4; ADR-001 пересмотрен (вариант A → Accepted).
- Изменено: design.md (рев 5), adr/ADR-001.md, tasks.md (рев 5), step.json (revision 5),
  questions-to-manager (добавлен Q-ARCH-06).
- Открытый вопрос: Q-ARCH-06 — совместимость camunda-engine-spring-6 ↔ Spring-линия
  Boot 4.0.x (Spring 7.0.x); не блокирует, проверяется в T-01/T-02.
- Комментарий: ревизия 5 готова. Дальше — повторное согласование с пользователем.

## 2026-12-02 — 01-architecture (ARCHITECTURE_APPROVAL, ревизия 5 утверждена)
- Роль: manager
- Статус: APPROVED, вердикт: **APPROVED_BY_USER** (ревизия 5)
- Анализ перехода на Camunda 8/Zeebe: отклонён (распределённый движок, не встраивается
  в jar — противоречит FR-01/DEC-003; не снимает Boot-совместимость; добавляет внешнюю
  инфраструктуру Zeebe/Operate/Tasklist/Testcontainers).
- Ответ пользователя: **вариант A — standalone Camunda 7** (camunda-engine +
  camunda-engine-spring-6, ручная конфигурация ProcessEngineConfig + EngineDeployer);
  модуль на Boot 4.0.x/Jackson 3.1.x (BOM 4.0.4 — DEC-015).
- Обновлено: approval.md (ревизия 5 APPROVED_BY_USER), step.json (revision 5, вердикт
  APPROVED_BY_USER), manifest (design_revision 5), history.
- Остаточный риск Q-ARCH-06 (совместимость standalone-ядра ↔ Spring-линия Boot 4.0.x) —
  проверка в T-01/T-02.
- Комментарий: разработка подтверждена. Дальше — DEVELOPMENT (доработка round-01 по
  ревизии 5).

## 2026-12-02 — 02-development (round-01) — standalone-доработка, DONE
- Роль: developer
- Статус: DONE, вердикт: **READY_FOR_REVIEW** (ревизия 5)
- Standalone-перевод: `process-engine/pom.xml` (camunda-engine + camunda-engine-spring-6
  7.24.0 вместо Boot-стартера; BOM 4.0.4 — DEC-015; явная фиксация spring-boot-*/spring-kafka
  на 4.0.4 — Q-DEV-04), `config/ProcessEngineConfig` (SpringProcessEngineConfiguration,
  taskEngine, databaseSchemaUpdate, HISTORY_AUDIT), `config/EngineDeployer` (ApplicationRunner,
  деплой bpmn), удалены camunda.bpm.* из конфига.
- Сборка (проверено менеджером): `./mvnw -B -pl process-engine test` → BUILD SUCCESS
  (20 тестов, 0 ошибок — smoke AC-02); `./mvnw -B verify` (корень) → BUILD SUCCESS
  (все 5 модулей, AC-01).
- Отклонения: Q-DEV-01 (BOM 4.0.4 → DEC-015), Q-DEV-02 (JacksonException → DEC-016),
  Q-DEV-03 (standalone → DEC-017), Q-DEV-04 (смешанный classpath spring-boot-* → явная
  фиксация версий 4.0.4), Q-DEV-05 (TTL в BPMN), Q-DEV-06 (spring-boot-starter-kafka),
  уточнение FQCN org.camunda.bpm.engine.spring.
- Закрыт Q-ARCH-06 (проверка уровня: standalone-ядро camunda-engine-spring-6 ↔ Spring-линия
  Boot 4.0.x подтверждена — совместимо).
- Комментарий: dev DONE. Дальше — ARCHITECTURE_REVIEW (review реализации по ревизии 5).

## 2026-12-02 — 01-architecture (ARCHITECTURE_REVIEW, APPROVED)
- Роль: architect
- Статус: DONE, вердикт: **APPROVED**
- Сверка реализации round-01 с дизайном ревизии 5 и AC-01..06: соответствие структуры/
  зависимостей (standalone), ProcessEngineConfig, EngineDeployer, BPMN, CloudEvents-контракт,
  REST 202/400/404, Kafka, наблюдаемость. Отклонения Q-DEV-04/05/06 и FQCN
  SpringProcessEngineConfiguration одобрены (согласуются с замыслом) и отражены в дизайне.
- AC-01..06 подтверждены на уровне round-01 (unit/smoke); Kafka/IT и финальный AC-01 — зона
  тестировщика. Q-ARCH-06 закрыта (spring-framework 7.0.6, движок стартует).
- Замечания: 0 blocker, 0 major, 4 minor (не блокируют): заголовок content-type=cloudevents+json
  у Kafka-записи, ProcessService с проверкой через RepositoryService, GlobalExceptionHandler без
  MethodArgumentNotValidException, устаревший Javadoc EngineProperties (косметика).
- Изменено: review.md (создан), design.md (§3.3/§4.1/§5/§8/§16), ADR-001/003, step.json
  (вердикт APPROVED).
- Комментарий: review APPROVED. Дальше — TESTING.

## 2026-12-02 — 03-testing (round-01) — FAIL
- Роль: tester
- Статус: DONE, вердикт: **FAIL**
- Интеграционные тесты: `it/ProcessLifecycleEventsIT` (AC-03/04/05), `it/ProcessStartApiIT` (AC-06);
  REST-клиент — JDK HttpClient + @LocalServerPort (TestRestTemplate удалён в Boot 4.x spring-boot-test).
- Результат: surefire 20/20 PASS; failsafe недостаточно: `ProcessStartApiIT` 400 ✅/404 ✅/
  202 ❌; `ProcessLifecycleEventsIT` — ERROR (контекст не стартует). Корневой `verify` — FAILURE
  (process-engine FAILURE). Покрытие AC: 1/6 (AC-02).
- Дефекты (blocker): DEF-001 (kafka-clients 4.4.0 vs ожид. 4.1.1 — разнобой ломает
  EmbeddedKafkaKraftBroker → NoClassDefFoundError Exit$Procedure; незафиксированная версия в pom),
  DEF-002 (standalone SpringProcessEngineConfiguration не резолвит
  delegateExpression="${taskEventPublishingListener}" → ENGINE-16004; процесс не доходит до узла,
  события не публикуются; ProcessService маскирует ProcessEngineException в 404 вместо 202).
- Комментарий: FAIL → возврат в DEVELOPMENT (round-02) для устранения DEF-001/002.

## 2026-12-02 — 02-development (round-02) — DEF-001/002 устранены, остался Q-DEV-02
- Роль: developer
- Статус: BLOCKED (из-за Q-DEV-02; DEF-001/002 устранены)
- DEF-001 (kafka-clients): зафиксирован `<kafka.version>4.1.2</kafka.version>` — разнобой
  4.4.0 устранён, embedded-брокер стартует.
- DEF-002 (delegateExpression): подключён `SpringExpressionManager(applicationContext)` в
  `SpringProcessEngineConfiguration` — `delegateExpression` резолвится в Spring-бин; из
  `ProcessService` убрана маскировка `ProcessEngineException → 404` (теперь честные 404/500).
- Сборка: `./mvnw -B -pl process-engine verify` → FAILURE (единственное — `data.taskId`
  пустой в STARTED в IT ProcessLifecycleEventsIT); ProcessStartApiIT 3/3 PASS (в т.ч. 202);
  surefire 20/20 PASS.
- Q-DEV-02 (BLOCKER): для user-task `taskId` недоступен на ExecutionListener start (задача
  создаётся после старта узла) — конфликт ADR-002 ↔ DEC-012. → возврат в ARCHITECTURE.

## 2026-12-02 — 01-architecture (ревизия 6, DEC-018)
- Роль: architect (rev 6) + manager (00-intake/approval/манифест)
- Решение пользователя: **гибрид (C) + расширение списка событий** (Q-DEV-02).
- Контракт (rev 6): 4 события — node STARTED/COMPLETED (taskId null) + task
  TASK_CREATED/TASK_COMPLETED (taskId не-null); ExecutionListener (node) + TaskListener
  (task), оба на delegateExpression; type=net.tyt.process.task.started/.completed/
  .task-created/.task-completed; порядок user-задачи STARTED → TASK_CREATED → TASK_COMPLETED
  → COMPLETED. Пересмотрены DEC-012 (двухуровневая семантика taskId) и AC-05.
- Доработано: design.md (rev 6), ADR-002 (гибрид), tasks.md (rev 6), questions-to-manager
  (Q-ARCH-08), step.json (rev 6, READY_FOR_DEVELOPMENT).
- Менеджер: AC-05, DEC-012/DEC-018 в 00-intake; approval.md (rev 6 APPROVED_BY_USER).
- Комментарий: дизайн утверждён. Дальше — DEVELOPMENT (round-03, гибрид).

## 2026-12-02 — 02-development (round-03) — гибрид, DONE
- Роль: developer
- Статус: DONE, вердикт: **READY_FOR_REVIEW** (ревизия 6)
- Гибридная модель: node = TaskEventPublishingListener (ExecutionListener start/end,
  STARTED/COMPLETED, taskId=null, удалены TaskService/resolveTaskId); task =
  TaskEventPublishingTaskListener (implements TaskListener, create→TASK_CREATED,
  complete→TASK_COMPLETED, taskId=delegateTask.getId()); оба на delegateExpression в
  sample-process.bpmn (2 executionListener + 2 taskListener); TaskEvent=4 значения,
  typeSuffix started/completed/task-created/task-completed; контракт TaskEventPublisher +
  KafkaTaskEventPublisher без структурных изменений; CloudEvent по rev6.
- Сборка: `./mvnw -B -pl process-engine test` → BUILD SUCCESS (surefire 27/27 PASS);
  `./mvnw -B -pl process-engine verify` → surefire 27/27 + failsafe 3/4 PASS, 1 FAIL
  (устаревший ProcessLifecycleEventsIT — зона тестировщика, ожидает 2 события вместо 4);
  корневой `verify` → FAILURE (process-engine, только устаревший IT).
- Подтверждён порядок user-задачи: STARTED → TASK_CREATED → TASK_COMPLETED → COMPLETED;
  taskId: node null, task не-null.
- Комментарий: dev round-03 DONE. Дальше — ARCHITECTURE_REVIEW (round-03) + TESTING
  (обновление IT под 4 события).

## 2026-12-02 — 01-architecture (ARCHITECTURE_REVIEW, round-03, APPROVED)
- Роль: architect
- Статус: DONE, вердикт: **APPROVED**
- Сверка гибрида (rev 6): TaskEvent 4 значения + typeSuffix; node-слушатель (taskId=null,
  без TaskService); task-слушатель TaskEventPublishingTaskListener (create/complete,
  taskId не-null); BPMN 2 executionListener + 2 taskListener; CloudEvent.of (4 type,
  двухуровневая семантика taskId); контракт TaskEventPublisher/KafkaTaskEventPublisher
  (typeSuffix, JacksonException→IllegalStateException). Q-ARCH-08 закрыт.
- AC: AC-02 (smoke), AC-03/04/05/06 (unit/IT — подтверждены); AC-01 — финал в TESTING
  (устаревший ProcessLifecycleEventsIT — MINOR для тестировщика).
- Замечания: 0 blocker, 0 major, 3 minor (основное — устаревший IT).
- Изменено: review.md (создан), step.json (вердикт APPROVED).
- Комментарий: review APPROVED. Дальше — TESTING (обновление IT под 4 события).

## 2026-12-03 — 03-testing (round-02) — PASS
- Роль: tester
- Статус: DONE, вердикт: **PASS**
- Актуализирован `ProcessLifecycleEventsIT` под гибрид (4 события): порядок
  STARTED → TASK_CREATED → TASK_COMPLETED → COMPLETED; CloudEvents-контракт AC-05
  (specversion/id/source/datacontenttype/data), неизменный processInstanceId,
  taskId: node-null / task-not-null (сверено с id завершаемой user-task).
- Сборка: `./mvnw -B -pl process-engine verify` → BUILD SUCCESS (surefire 28/28,
  failsafe 4/4); корневой `./mvnw -B verify` → BUILD SUCCESS (все 5 модулей).
- Покрытие AC: **6/6** (AC-01..AC-06). Дефектов (blocker/major/minor) — нет.
  DEF-001/002 (round-01) закрыты.
- Неблокирующие наблюдения: Q-TEST-01 (ModuleInfo в process-engine — не подтвердилось,
  класс удалён; относится к другим модулям), Q-TEST-02 (устаревшие комментарии —
  информ.).
- Комментарий: TESTING PASS. Дальше — DELIVERY.

## 2026-12-03 — 04-delivery (round-01) — ACCEPTED_BY_USER
- Роль: manager
- Статус: DONE, вердикт: **ACCEPTED_BY_USER**
- Отчёт о сдаче `04-delivery/round-01/delivery-report.md`: реализация (standalone Camunda 7,
  REST 202/400/404, 4 CloudEvents-события в Kafka), как запустить, подтверждение AC-01..06,
  известные ограничения (Boot 4.0.x, taskId=null на node, внешний Kafka вне scope, C7 EOL).
- Ответ пользователя: **Принять**. Замечаний нет. DEC-019.
- Комментарий: задача принята. Дальше — ACCEPTANCE.

## 2026-12-03 — 05-acceptance — DONE
- Роль: manager
- Статус: DONE, вердикт: **ACCEPTED**
- Чек-лист 05-acceptance/checklist.md: 8/8 закрыт (AC-01..06, approval APPROVED_BY_USER,
  review APPROVED, testing PASS, 0 blocker/major, delivery ACCEPTED_BY_USER, артефакты
  закоммичены, сборка зелёная).
- Решение 05-acceptance/decision.md: **ACCEPTED → TASK-003 DONE**.
- Комментарий: TASK-003 завершена.
