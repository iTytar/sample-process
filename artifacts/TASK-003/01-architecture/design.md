# Design: TASK-003 — модуль process-engine: встроенный Camunda 7 + CloudEvents-события в Kafka при входе/выходе из task-узла

- Роль: architect
- Раунд: 02
- Ревизия: 6 (2026-12-02, **основание DEC-018** — пользователь выбрал **ГИБРИД (вариант C)**: `ExecutionListener` (start/end) → node-уровневые события + `TaskListener` (create/complete) → task-уровневые события; **расширенный список событий** `TaskEvent` = {STARTED, COMPLETED, TASK_CREATED, TASK_COMPLETED}; семантика `data.taskId` по уровням: node-уровень — `null`, task-уровень — гарантированно non-null. **Решение подтверждено пользователем (DEC-018)**; имя-суффиксы task-событий — см. Q-ARCH-08)
- Входы: `00-intake/requirements.md` (FR-01..FR-06, AC-01..AC-06, NFR-01..NFR-06),
  `00-intake/decisions.md` (DEC-001..DEC-017, **DEC-018**),
  `00-intake/questions.md` (Q-MGR-01..05),
  `02-development/round-01/questions-to-manager.md` (Q-DEV-01/02/03 — факты),
  `02-development/round-02/questions-to-manager.md` (Q-DEV-02 — факт: `taskId` в STARTED недоступен через `ExecutionListener start`),
  `artifacts/TASK-001/01-architecture/design.md` (конвенции проекта, ADR-003/005 Boot 4.x),
  `artifacts/TASK-002/01-architecture/design.md` (ревизия 3 — эталон схемы пакетов/
  конвенций Spring Boot-сервиса: `@ConfigurationProperties`, DI конструктором,
  `ApiError`/`@RestControllerAdvice`, конвенция импортов),
  корневой `pom.xml`, `process-engine/pom.xml`, `AGENTS.md`,
  `references/stacks/java-spring.md`
- Статус: READY_FOR_DEVELOPMENT (см. `step.json`)

## История ревизий

| Ревизия | Дата | Основание / суть |
|---|---|---|
| 1 | 2026-12-02 | Первичный дизайн: **standalone**-интеграция ядра Camunda 7.24 (`camunda-engine` + `camunda-engine-spring`), Boot 4.2.0, ADR-001 в статусе Proposed; вопросы Q-ARCH-01/02/03 менеджеру. |
| 2 | 2026-12-02 | **Ревизия по результатам ARCHITECTURE_APPROVAL (итерация 1/3), основание DEC-010/011/012.** Переход на вариант **B**: подключение Camunda 7 через **`camunda-bpm-spring-boot-starter` (Camunda 7.24.0)** с **module-level downgrade** `process-engine` на Boot **4.0.x / Jackson 3.1.x** (переопределение BOM только в `process-engine`; остальные модули — на 4.2.0). Закреплены: REST — **202** (DEC-011, ADR-005), допуск `data.taskId = null` в COMPLETED (DEC-012, ADR-002). |
| 3 | 2026-12-02 | **Ревизия по результатам ARCHITECTURE_APPROVAL (итерация 1/3), основание DEC-013.** События переименованы: **ENTERED → STARTED**, **EXITED → COMPLETED**; `data.eventType` (STARTED \| COMPLETED), enum `TaskEvent`/слушателя и все текстовые упоминания. |
| 4 | 2026-12-02 | **Ревизия по результатам ARCHITECTURE_APPROVAL (итерация 2/3), основание DEC-014.** Префикс события `type` исправлен **`com.tyt` → `net.tyt`**: `type` = **`net.tyt.process.task.started` / `.completed`**; `process-engine.kafka.type-prefix` = **`net.tyt.process.task`**. |
| 5 | 2026-12-02 | **Ревизия после БЛОКЕРА round-01 DEVELOPMENT (Q-DEV-03 → DEC-017).** **Переход с Boot-стартера на STANDALONE-ядро** Camunda 7: `camunda-engine` + `camunda-engine-spring-6` (7.24.0), ручная конфигурация через `SpringProcessEngineConfiguration` в `config/ProcessEngineConfig`; Boot-стартер `camunda-bpm-spring-boot-starter` **отменяется** (его автоконфигурация 7.24.0 ссылается на `org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration` — класс, удалённый в Boot 4.0.x → контекст не стартует). Модуль остаётся на **Boot 4.0.x / Jackson 3.1.x**; BOM-понижение уточнено до `spring-boot-dependencies:4.0.4` (**DEC-015** — даёт jackson-bom 3.1.0 = Jackson 3.1.x). Внесено: §0, §3.2/§3.3, §4 (полностью), §4.3, §11.1/§11.2, §12.1/§12.2, §13–§17, ADR-001 (пересмотрен: вариант A → Accepted), tasks.md (T-01/T-02 переработаны), step.json. Прочее (STARTED/COMPLETED — DEC-013, префикс `net.tyt` — DEC-014, REST 202 — DEC-011, `taskId` null — DEC-012, Kafka — DEC-005/ADR-003) — без изменений по сути. |
| 6 | 2026-12-02 | **Ревизия после БЛОКЕРА round-02 DEVELOPMENT (Q-DEV-02 → Q-ARCH-07 → DEC-018), подтверждена пользователем.** **Пользователь выбрал ГИБРИД (вариант C) + расширение списка событий** (DEC-018), *вместо* ослабления DEC-012 (вариант B, который был подготовлен предварительно). **Механизм:** `ExecutionListener` (start/end) → **node-уровневые** события **STARTED/COMPLETED** (вход/выход узла, покрывают user **и** service — FR-04); `TaskListener` (create/complete) → **task-уровневые** события **TASK_CREATED/TASK_COMPLETED** (создание/завершение Camunda-задачи, **гарантированно не-null `taskId`** для user-задач). **Семантика `data.taskId` по уровням:** node-уровень — **`null`** (STARTED/COMPLETED; узловой event описывает переход BPMN-узла, а не ресурс Camunda Task); task-уровень — **гарантированно non-null** (TASK_CREATED/TASK_COMPLETED). **Пересмотр DEC-012/AC-05 → новая формулировка AC-05 (предлагается менеджеру, см. §17/отчёт):** не-null `taskId` гарантируется в task-событиях, а не в STARTED. Внесено: §5, §9.1, §9.2, §10, §12.1, §12.2, §16, §17, ADR-002 (пересмотр на гибрид), tasks.md (T-04/T-05/T-06 + IT-контракт). `data.eventType` расширен до 4 значений; префикс `type` (`net.tyt.process.task`) — без изменений (DEC-014). Имя-суффиксы task-событий — **Q-ARCH-08** (рекомендация: `.task-created` / `.task-completed`). |

---

## 0. Ключевые факты по совместимости Camunda ↔ Spring Boot (проверено 2026-12-02)

Это сердце задачи. Ниже — проверенные по официальным источникам и **фактам
реализации (round-01, Q-DEV-01/02/03)** сведения, на которых строится решение
(ADR-001 **Accepted**, вариант A — **standalone-ядро**; DEC-017).

| Факт | Источник | Дата достоверности |
|---|---|---|
| `camunda-bpm-spring-boot-starter` (Camunda 7) — последний **community** релиз `7.24.0` (в ветке `7.24.1`); мир выложен на Maven Central. | Maven Central (`org.camunda.bpm.springboot`), форум Camunda | 2026-12 |
| Camunda 7.24 LTS официально поддерживает **Spring Boot 3.5** и (после Environment Update Release, апрель 2026) **Spring Boot 4.0**. | docs.camunda.org/enterprise/announcement | 2026-12 |
| **Фактическая несовместимость стартера с Boot 4.0.x (Q-DEV-03, проверено на реальном артефакте 7.24.0 из Maven Central):** `camunda-bpm-spring-boot-starter:7.24.0` содержит `CamundaBpmAutoConfiguration` с аннотацией `@AutoConfigureAfter(org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration.class)`. Класс `HibernateJpaAutoConfiguration` существует только в Boot 2.7.x/3.5.x; в **Boot 4.0.x** он **удалён** (JPA-автоконфигурация перенесена в `spring-boot-data-jpa` и переименована). Итог — `ClassNotFoundException`, контекст Boot-приложения **не стартует**. Официальная поддержка Boot 4.0 в стартере не означает его работоспособности на Boot 4.0.x: заявленная в ревизиях 2–4 «поддержка Boot 4.0» **не подтвердилась фактически**. | Аудит локальных артефактов/`dependency:tree` (Q-DEV-03) | 2026-12 |
| **Поддержка Spring Boot 4.2 — только в «Environment Update Release – April 2027»** (план; на 2026-12-02 недоступно). | docs.camunda.org/enterprise/announcement | 2026-12 |
| Community-форк CIB seven (совместим с Camunda 7): версия 3.0.0 поддерживает Boot 4.1 + Jackson 3.1.x; прямо сказано «Boot 4.2 и Jackson 3.2 не поддерживаются CIB seven 3.0… поддержка запланирована в 3.1». | docs.cibseven.org — Spring Boot Version Compatibility | 2026-12 |
| Camunda 8/Zeebe (`io.camunda`, `camunda-spring-boot-4-starter` 8.10) — **распределённый** движок, не встраивается в jar (Q-MGR-01 выбрал встроенный; вариант отклонён). | docs.camunda.io | 2026-12 |
| `spring-boot-dependencies:4.0.0` тянет **jackson-bom 3.0.2** (Jackson **3.0.x**, не 3.1.x) — противоречит цели «Jackson 3.1.x». **DEC-015:** BOM-понижение — **`spring-boot-dependencies:4.0.4`** (единственный патч линии 4.0.x, фактически дающий jackson-bom 3.1.0 = Jackson 3.1.x; spring-kafka 4.0.4). | Проверка содержимого BOM (Q-DEV-01) | 2026-12 |
| В Jackson **3** (`tools.jackson`) класс `JsonProcessingException` удалён; `ObjectMapper.writeValueAsString(...)` объявляет `throws tools.jackson.core.JacksonException`. **DEC-016:** в `KafkaTaskEventPublisher` ловим `JacksonException` → `IllegalStateException` (замысел сохранён). | API Jackson 3 (Q-DEV-02) | 2026-12 |
| **Module-level downgrade через `import` BOM переопределяет не все версии (аудит Q-DEV-03):** понизились `spring-framework` и `jackson-databind`, но `spring-boot` и `spring-kafka` **остались на 4.2.0** (унаследованные от `spring-boot-starter-parent` свойства `<spring-boot.version>`/`<spring-kafka.version>` разрешаются внутри импортированной BOM, перекрывая её версии). Это риск версионного разнобоя — зафиксировано в §16, решается аудитом `dependency:tree` и, при необходимости, явным переопределением версий в модульном pom. | `mvn dependency:tree` (Q-DEV-03) | 2026-12 |

**Вывод (ревизия 1):** стартер `camunda-bpm-spring-boot-starter` 7.24.x
**несовместим** с Boot **4.2.0** (официальная поддержка 4.2 — только с апреля 2027).
Поэтому напрашивалось standalone-ядро (`camunda-engine` + `camunda-engine-spring-6`).

**Ревизия 2–4 (DEC-010):** пользователь выбрал вариант **B** — Boot-стартер
`camunda-bpm-spring-boot-starter` c понижением модуля до Boot **4.0.x / Jackson 3.1.x**
(module-level downgrade BOM только для `process-engine`; остальные модули — 4.2.0).
ADR-001 переведён в Acceptt (вариант B).

**Ревизия 5 (DEC-017, пересмотр после БЛОКЕРА Q-DEV-03):** фактическая проверка
показала, что автоконфигурация Boot-стартера **7.24.0 несовместима с Boot 4.0.x**
(ссылка на удалённый класс `HibernateJpaAutoConfiguration`) — контекст не стартует,
AC-02 и нижележащий контур (AC-03/04/05/06) не выполняются. Пользователь (ответ на
Q-DEV-03) выбрал **вариант A** — **переход на standalone-ядро**:

- подключается **`camunda-engine` + `camunda-engine-spring-6` (7.24.0)** (без
  автоконфигурации стартера);
- движок конфигурируется **вручную** через `SpringProcessEngineConfiguration`
  в `config/ProcessEngineConfig` (`processEngineName=taskEngine`,
  `databaseSchemaUpdate=true`, `history=HISTORY_AUDIT`, DataSource/TransactionManager);
- **`camunda-bpm-spring-boot-starter` отменяется** (пересмотр DEC-010/ADR-001:
  вариант B → A);
- модуль остаётся на **Boot 4.0.x / Jackson 3.1.x** (DEC-010 сохраняется в части
  версии), BOM-понижение — **`4.0.4`** (DEC-015).

### Как выполняется понижение версии (module-level downgrade, DEC-010/DEC-015)

Родитель `process-engine` — `process-parent` (наследует `spring-boot-starter-parent:4.2.0`);
сменить `<parent>` на `spring-boot-starter-parent:4.0.x` **нельзя** (родитель уже
`process-parent`, иначе модуль выпадает из реактора). Поэтому версии Boot для
модуля переопределяются через **`import` BOM `spring-boot-dependencies:4.0.4`**
в собственном `dependencyManagement` модульного pom (вариант B, §3.3):

```xml
<dependencyManagement>
  <dependencies>
    <dependency>
      <groupId>org.springframework.boot</groupId>
      <artifactId>spring-boot-dependencies</artifactId>
      <version>4.0.4</version>
      <type>pom</type>
      <scope>import</scope>
    </dependency>
  </dependencies>
</dependencyManagement>
```

> **DEC-015:** версия BOM уточнена с буквального `4.0.0` (из текста ревизий 2–4) на
> `4.0.4` — единственный патч линии 4.0.x, фактически дающий требуемую цель
> «Jackson 3.1.x» (jackson-bom 3.1.0), а не Jackson 3.0.x (как у `4.0.0`).

Правило Maven: `dependencyManagement` в текущем (дочернем) pom **ближе**, чем
унаследованный от родителя, поэтому версии из импортированной BOM 4.0.4
**переопределяют** унаследованные 4.2.0 для совпадающих координат. Ограничение
(аудит Q-DEV-03): свойства `<spring-boot.version>`/`<spring-kafka.version>`,
заданные в `spring-boot-starter-parent:4.2.0`, разрешаются **внутри** импортированной
BOM и могут перекрыть её версии для этих координат — поэтому `spring-boot`/`spring-kafka`
могут остаться на 4.2.0. Это риск версионного разнобоя (см. §16); на первом
`dependency:tree` проверяем фактическую картину и, если нужно, задаём
`<spring-boot.version>`/`<spring-kafka.version>`/`<version>` явно в модульном pom
(через ADR-вопрос менеджеру, не «чинить молча»).

Следствия (при успешном согласованном понижении):

- все `spring-boot-*` зависимости и Jackson (3.1.x) приводятся к 4.0.x-линии;
- `spring-boot-maven-plugin` (репак) управляется `pluginManagement` родителя (4.2.0)
  и формально остаётся 4.2.0 — для `repackage` Boot-приложения 4.0.x совместим,
  но при расхождении может потребоваться явный `<version>4.0.4</version>` у плагина
  (см. риск §16 — проверяется на первом `./mvnw verify`).

### Риски разнобоя Boot в реакторе (см. §16, NFR-02a/AC-01)

- **Целостность корневого `./mvnw -B verify`**: `process-engine` собирается на
  Boot 4.0.x, остальные — на 4.2.0, общий `process-parent` — на 4.2.0. Каждый
  модуль — отдельный jar без межмодульных `net.tyt.process`-зависимостей
  (DEC-006/ADR-004), поэтому версии Boot/Jackson **не смешиваются в одном
  classpath**, реактор собирается независимо по модулям. Риск остается в
  конфликтах транзитивов внутри `process-engine` (см. ниже).
- **Неполнота import-BOM (Q-DEV-03)**: может оставить `spring-boot`/`spring-kafka`
  на 4.2.0 — проверяется `dependency:tree`, при конфликте — явные версии (ADR-вопрос).
- **Jackson 3.1 (engine) vs 3.2 (остальные)**: не пересекаются, т.к. нет общих
  зависимостей между модулями; опасность — только если какой-то общий артефакт
  (например, родительское `dependencyManagement` spring-cloud) попадёт в engine
  класс; у engine нет spring-cloud-зависимостей.
- **Транзитивы ядра Camunda 7.24** (`camunda-engine-spring-6`, `camunda-commons`,
  `mybatis`, `groovy` и др.) могут тянуть версии, конфликтующие с 4.0.x;
  решается `dependency:tree`-аудитом при T-01/T-02 и при необходимости явным
  `<version>`/`exclusions` (требует ADR-вопрос, не «чинить молча»).
- **Совместимость `camunda-engine-spring-6` (Spring Framework 6) ↔ Spring-линия
  Boot 4.0.x**: Boot 4.0.x построен на Spring Framework **7.0.x**; `camunda-engine-spring-6`
  ориентировано на Spring **6**. Бинарная совместимость подлежит проверке на первом
  же `dependency:tree`/smoke-тесте; при несовместимости — ADR-вопрос менеджеру
  (не «чинить молча»), см. §16 и §17.

---

## 1. Контекст и цели

Превратить модуль `process-engine` из jar-скелета (TASK-001) в **самостоятельное
Spring Boot-приложение** (порт **8082**), внутри которого **встроен движок
Camunda 7** (в том же JVM-процессе), который **публикует в Kafka событие при
входе и при выходе из task-узла процесса** в формате CloudEvents v1.0.1.

Стек (наследуется, DEC-001): Java 21, Spring Boot 4.2.0 (`spring-boot-starter-parent`
в корне), Maven wrapper 3.9.16, groupId `net.tyt.process`, пакетная база
`net.tyt.process.engine`. Специфика Boot 4.x (ADR-003 TASK-001): используется
`spring-boot-starter-webmvc` (не deprecated `starter-web`), Spring Framework 7,
JSON-стек — **Jackson 3** (`tools.jackson`). **Отклонение для `process-engine`
(DEC-010)**: модуль — на **Boot 4.0.x / Jackson 3.1.x** (см. §0).

Поскольку `process-engine` — **сервис, а не библиотека**, он наследует схему
«Boot-приложение + REST + наблюдаемость», аналогичную `process-model`
(TASK-002, ревизия 3), но с Camunda- и Kafka-составляющими.

### Цели (по FR)

- FR-01: движок Camunda встроен в Spring Boot-приложение `process-engine`.
- FR-02 + FR-04: при входе/выходе **task-узла процесса** (user/service task)
  публикуется событие (вход = старт узла, выход = завершение).
- FR-03: события — в один топик `task-events`, CloudEvents v1.0.1
  (JSON, `application/cloudevents+json`), `datacontenttype=application/json`.
- FR-05: `process-engine` независим от `process-model` (DEC-006).
- FR-06: минимальный `.bpmn` с одним user-заданием + REST-эндпоинт запуска.

## 2. Границы решения и что вне scope

Входит:

- `process-engine` как Spring Boot-приложение (pom, main class, `application.yml`,
  `spring-boot-maven-plugin` + `repackage`);
- встроенный движок Camunda 7.24 — **standalone-ядро** (`camunda-engine` +
  `camunda-engine-spring-6`) с ручной конфигурацией (`config/ProcessEngineConfig`) и
  собственным H2-хранилищем схемы движка;
- минимальный `.bpmn` (один user-task) и его деплой при старте
  (`config/EngineDeployer` через `RepositoryService`);
- механизм публикации STARTED/COMPLETED как CloudEvents-сообщений в топик `task-events`;
- KafkaTemplate-продюсер (spring-kafka, autoconfiguration Boot) + контракт
  для IT на embedded-брокере (`@EmbeddedKafka`, spring-kafka-test);
- REST-эндпоинт запуска процесса `POST /api/v1/processes/{processKey}/start`;
- DTO и единый формат ошибок (`ApiError`/`@RestControllerAdvice`, как TASK-002);
- unit-тесты (зона разработчика) и контракт для IT-тестов (зона тестировщика).

Вне scope (requirements.md + DEC):

- реализация бизнес-процессов, UI, аутентификация/авторизация;
- реальный Kafka-брокер (внешний) — для сборки/тестов достаточно embedded
  (NFR-03); реальный брокер — отдельный (DEV_OPS/деплой);
- маршрутизация через `process-gateway` — **межмодульных зависимостей не создаём**
  (DEC-005/DEC-006): `process-engine` остаётся независимым со своим REST;
- Camunda Cockpit/Tasklist Webapp, Camunda REST API, Camunda-консоль — не подключаем
  (минимальный движок; standalone-ядро не тянет Webapp-автоконфигурацию);
- миграции схемы движка (Camunda сам создаёт схему через `databaseSchemaUpdate=true`).

## 3. Архитектура и структура модуля `process-engine`

### 3.1 Тип модуля и место в реакторе

`process-engine` — **Spring Boot-приложение** (`packaging: jar`, `repackage`),
по аналогии с `process-model` (ADR-005 TASK-002). Родитель — `process-parent`
(неизменен, версии наследуются). Межмодульных зависимостей `net.tyt.process`
**нет** (ADR-004). Схема модулей из TASK-001 §3 не меняется.

### 3.2 Слои и структура пакетов

```text
process-engine/src/main/java/net/tyt/process/engine
├── EngineApplication.java          # @SpringBootApplication
│                                   # @EnableConfigurationProperties(EngineProperties.class)
├── EngineProperties.java           # @ConfigurationProperties("process-engine") — только kafka.*
│                                   # (параметры движка — в ProcessEngineConfig, §4.2)
├── config/
│   ├── ProcessEngineConfig.java    # @Configuration: SpringProcessEngineConfiguration (standalone-ядро, §4.1/§4.2)
│   │                               # бины ProcessEngine/RepositoryService/RuntimeService/TaskService/HistoryService
│   └── EngineDeployer.java         # ApplicationRunner: деплой bpmn/*.bpmn через RepositoryService (§4.3)
├── controller/
│   └── ProcessController.java      # POST /api/v1/processes/{processKey}/start (§7)
├── service/
│   ├── ProcessService.java         # запуск процесса (RuntimeService)
│   └── TaskEventPublisher.java     # интерфейс (4 значения TaskEvent) — публикация CloudEvents
├── event/
│   ├── TaskEvent.java              # enum {STARTED, COMPLETED, TASK_CREATED, TASK_COMPLETED} (ревизия 6)
│   ├── TaskEventPayload.java       # record: processInstanceId, taskId, taskDefinitionKey, eventType, timestamp
│   └── CloudEvent.java             # record CloudEvents-обёртки (specversion,id,source,type,subject,time,datacontenttype,data)
├── listener/
│   ├── TaskEventPublishingListener.java      # implements ExecutionListener; start→STARTED(node), end→COMPLETED(node)
│   └── TaskEventPublishingTaskListener.java  # implements TaskListener; create→TASK_CREATED, complete→TASK_COMPLETED (ревизия 6)
├── kafka/
│   └── KafkaTaskEventPublisher.java     # implements TaskEventPublisher; KafkaTemplate<String,String>
├── dto/
│   ├── StartProcessResponse.java   # record: processInstanceId
│   └── ApiError.java               # единый формат ошибок (как TASK-002)
└── exception/
    ├── ProcessNotFoundException.java     # extends RuntimeException (404)
    └── GlobalExceptionHandler.java      # @RestControllerAdvice
```

Конвенция импортов (как TASK-002 §8): DTO `dto.*` импортируются simple-name в
`service`/`controller`; доменных `domain.*` в engine **нет** (движок Camunda
работает через собственные объекты `DelegateExecution` — это не домен модуля).
Валидация входа — Bean Validation; DI через конструктор (NFR-06).

> **Ключевое изменение ревизии 5:** **`config/` теперь обязателен** — при
> standalone-интеграции (DEC-017) движок конфигурируется вручную
> (`ProcessEngineConfig`), а `.bpmn` деплоится явно (`EngineDeployer`). В
> ревизиях 2–4 `config/` был помечен «не требуется» (автоконфигурация стартера).

Замечание (аудит скелета, аналогично TASK-002 ревизия 3): `ModuleInfo.java` и
`ModuleInfoTest.java` (скелет TASK-001) **удаляются** — идентификатор модуля в
логике движка не используется (T-08). `service/package-info.java` (плейсхолдер)
заменяется реальным `service/`.

### 3.3 Зависимости модуля (все версии — из BOM/без явного `<version>`; ВНИМАНИЕ — версии BOM 4.0.x, см. §0)

> **Ключевое отличие ревизии 5:** модуль `process-engine` собирается на **Boot 4.0.x /
> Jackson 3.1.x** (понижение через `import` BOM `spring-boot-dependencies:4.0.4`, §0/DEC-010/DEC-015).
> **Camunda подключается standalone-ядром** — `camunda-engine` + `camunda-engine-spring-6`
> (7.24.0), **без** Boot-стартера `camunda-bpm-spring-boot-starter` (DEC-017).

| Зависимость | scope | Назначение |
|---|---|---|
| `org.springframework.boot:spring-boot-starter-webmvc` | compile | REST API (MVC/Tomcat; Boot 4 — ADR-003 TASK-001) |
| `org.springframework.boot:spring-boot-starter-jdbc` | compile | `DataSource` (H2) + `PlatformTransactionManager` — передаются в `SpringProcessEngineConfiguration` (§4.2) |
| `org.springframework.boot:spring-boot-starter-validation` | compile | Bean Validation (`@Valid`, `@NotBlank`) |
| `org.springframework.boot:spring-boot-starter-actuator` | compile | health/info (наблюдаемость, §11) |
| `org.camunda.bpm:camunda-engine:7.24.0` | compile | **Ядро Camunda 7** (ProcessEngineConfiguration, ProcessEngine, service-API; версия явно, не из BOM, §0) |
| `org.camunda.bpm:camunda-engine-spring-6:7.24.0` | compile | **Spring-интеграция ядра** (`SpringProcessEngineConfiguration` для Spring Framework 6-линии, Boot 4.0.x; версия явно) — **замена** стартера (DEC-017) |
| `com.h2database:h2` | runtime | файловое хранилище движка (ход/история Camunda, §6) |
| `org.springframework.boot:spring-boot-starter-kafka` | compile | `KafkaTemplate`, автоконфигурация Boot (продюсер, §8). **Q-DEV-06:** в Boot **4.x** Kafka-автоконфигурация вынесена из `spring-boot-autoconfigure` в отдельный модуль `spring-boot-kafka`; без starter-а (`spring-kafka` сам по себе) бина `KafkaTemplate` нет. (Замечание: в ревизии 5 было указано «только `spring-kafka`» — неверно для Boot 4.x; исправлено по факту реализации, замысел — авто-продюсер `KafkaTemplate` — сохранён.) |
| `org.springframework.kafka:spring-kafka-test` | test | `@EmbeddedKafka`/`@EmbeddedKafkaBroker` (NFR-03) |
| `org.springframework.boot:spring-boot-starter-test` | test | JUnit 5 + AssertJ + Mockito |

> Версия Camunda задана явно (`7.24.0`) в `<properties>` (`camunda.version=7.24.0`) —
> в BOM проекта её нет (это не Spring/Cloud артефакт). **Boot-стартер
> `camunda-bpm-spring-boot-starter` (и его автоконфигурация) НЕ подключается**
> (DEC-017) — его автоконфигурация 7.24.0 ссылается на класс, удалённый в Boot 4.0.x,
> из-за чего контекст не стартует (см. §0, Q-DEV-03). Ядро + `camunda-engine-spring-6`
> подключаются напрямую. Транзитивы (`camunda-commons`, `mybatis`, `groovy` и др.)
> приводятся к 4.0.x-линии через переопределённую BOM (при конфликте — `exclusions`,
> не «чинить молча», ADR-вопрос менеджеру).

### Механизм понижения версии в `process-engine/pom.xml` (DEC-010/DEC-015, §0)

Родитель остаётся `process-parent` (чтобы модуль не выпал из реактора),
поэтому в `process-engine/pom.xml`:

```xml
<properties>
  <java.version>21</java.version>
  <camunda.version>7.24.0</camunda.version>
</properties>

<dependencyManagement>
  <dependencies>
    <!-- IMPORT: переопределяет унаследованный от process-parent Boot 4.2.0 -> 4.0.4 (Dec-015) -->
    <dependency>
      <groupId>org.springframework.boot</groupId>
      <artifactId>spring-boot-dependencies</artifactId>
      <version>4.0.4</version>
      <type>pom</type>
      <scope>import</scope>
    </dependency>
  </dependencies>
</dependencyManagement>
```

> **Q-DEV-04 (отражено, замысел сохранён):** `import` BOM 4.0.4 в собственном
> `dependencyManagement` **сам по себе НЕ переопределяет** версии `spring-boot-*` и
> `spring-kafka` — они разрешаются из унаследованного `spring-boot-starter-parent:4.2.0`
> (свойства `<spring-boot.version>`/`<spring-kafka.version>` родителя перекрывают
> импортированную BOM). На практике это давало смешанный класс-путь
> (`spring-boot`/`spring-kafka` = 4.2.0, `spring-framework` = 7.0.6, `jackson` = 3.1.0,
> `micrometer` = 1.16.4) и падение контекста
> (`NoSuchMethodError: DefaultMeterObservationHandler.builder`, AC-02). Поэтому в
> `process-engine/pom.xml` версии **всех** `spring-boot-*` артефактов и `spring-kafka`
> **зафиксированы явно** на **4.0.4** в `dependencyManagement` (прямые `<version>`;
+> `<spring-boot.version>`/`<spring-kafka.version>` = 4.0.4) — это и есть вариант,
> который design §16 называл «при расхождении — явные версии в модульном pom».
> `import` BOM 4.0.4 сохранён (для management `jackson`/`micrometer`/`kafka`).
> Итоговый стек — цельный Boot **4.0.4 / Jackson 3.1.0 / Spring 7.0.6 / micrometer 1.16.4**.
>
> Импортированная BOM в собственном `dependencyManagement` **ближе** к модулю, чем
> унаследованная от родителя — Maven отдаёт ей приоритет для совпадающих координат.
> Это и есть корректный механизм module-level downgrade. Побочное: `spring-boot-maven-plugin`
> версии 4.2.0 (из `pluginManagement` родителя) продолжает выполнять `repackage` —
> для Boot 4.0.x приложения работает, но при расхождении фиксируем
> `<version>4.0.4</version>` у плагина (риск §16). Ограничение import-BOM по
> `spring-boot`/`spring-kafka` — см. §0 (Q-DEV-03, §16).

`spring-boot-maven-plugin` (execution `repackage` уже в pluginManagement
starter-parent — не дублируем, как TASK-002 §3).

## 4. Встроенный движок Camunda 7 — standalone-ядро (`camunda-engine` + `camunda-engine-spring-6`, ADR-001 Accepted, вариант A; FR-01, AC-02)

### 4.1 Standalone-интеграция ядра вместо Boot-стартера (DEC-017)

Из §0 (ревизия 5, DEC-017): **Boot-стартер `camunda-bpm-spring-boot-starter`
отменён** — его автоконфигурация 7.24.0 ссылается на `HibernateJpaAutoConfiguration`
(класс, удалённый в Boot 4.0.x) и контекст не стартует (Q-DEV-03). Вместо него
подключено **standalone-ядро**: `camunda-engine` + `camunda-engine-spring-6` (7.24.0).

Движок конфигурируется **вручную** в `config/ProcessEngineConfig.java` через
`SpringProcessEngineConfiguration` (Spring-интеграция ядра) и стандартные Spring-бины
`DataSource`/`PlatformTransactionManager` (из `spring-boot-starter-jdbc`). Никакой
автоконфигурации Camunda нет — движок, `RepositoryService`, `RuntimeService`,
`TaskService`, `HistoryService` создаются и регистрируются как бины самим
конфигом и доступны для DI в `service/`, `listener/`, `controller/`.

```java
@Configuration
public class ProcessEngineConfig {

    @Bean
    public SpringProcessEngineConfiguration springProcessEngineConfiguration(
            DataSource dataSource, PlatformTransactionManager transactionManager) {
        SpringProcessEngineConfiguration cfg = new SpringProcessEngineConfiguration();
        cfg.setProcessEngineName("taskEngine");                 // §4.2
        cfg.setDataSource(dataSource);
        cfg.setTransactionManager(transactionManager);
        cfg.setDatabaseSchemaUpdate(ProcessEngineConfiguration.DB_SCHEMA_UPDATE_TRUE);
        cfg.setHistory(ProcessEngineConfiguration.HISTORY_AUDIT);
        cfg.setJdbcMaxActiveConnections(10);
        // примечание: автодеплой bpmn здесь НЕ делаем — его берёт EngineDeployer (§4.3)
        return cfg;
    }

    @Bean
    public ProcessEngine processEngine(SpringProcessEngineConfiguration cfg) {
        return cfg.buildProcessEngine();
    }

    @Bean
    public RepositoryService repositoryService(ProcessEngine processEngine) {
        return processEngine.getRepositoryService();
    }
    @Bean
    public RuntimeService runtimeService(ProcessEngine processEngine) {
        return processEngine.getRuntimeService();
    }
    @Bean
    public TaskService taskService(ProcessEngine processEngine) {
        return processEngine.getTaskService();
    }
    @Bean
    public HistoryService historyService(ProcessEngine processEngine) {
        return processEngine.getHistoryService();
    }
}
```

- `SpringProcessEngineConfiguration` (реальный FQCN — **`org.camunda.bpm.engine.spring.SpringProcessEngineConfiguration`**
  из `camunda-engine-spring-6`) наследует `ProcessEngineConfiguration` — это
  «родной» для Spring интеграционный путь ядра (то же, что использует стартер из
  коробки), но **без** Boot-автоконфигурации/`spring.factories`, ломающейся на
  Boot 4.0.x. Контекст стартует, движок строится вручную (`buildProcessEngine`).
- DataSource/`PlatformTransactionManager` — стандартные бины `spring-boot-starter-jdbc`
  (H2 + `DataSourceTransactionManager`); их передаём в конфигурацию явно. Пулом
  соединений управляет Boot (HikariCP), при необходимости — `spring.datasource.hikari.*`.
- `camunda-engine-spring-6` тянет `spring-context`, `spring-tx` и др. — версии
  приводятся к 4.0.x-линии через переопределённую BOM (§3.3).

### 4.2 Конфигурация движка (в Java-конфиге, НЕ в `camunda.bpm.*`)

Параметры движка — **в `config/ProcessEngineConfig`** (Java-конфиг), а не в
`camunda.bpm.*` в `application.yml` (свойства стартера при standalone-ядре смысла
не имеют и не читаются):

| Параметр | Значение | Смысл |
|---|---|---|
| `processEngineName` | `taskEngine` | имя движка (по умолчанию `default`) |
| `databaseSchemaUpdate` | `DB_SCHEMA_UPDATE_TRUE` | Camunda создаёт/обновляет собственную схему (`ACT_*`) при старте (для локального/тестового H2 корректно; для прод-БД — `false` + ручные миграции, вне scope) |
| `history` | `HISTORY_AUDIT` | включается история аудита уровня audit (нужна для задачи и доступа к Camunda task/history из слушателя/IT) |
| `jdbcMaxActiveConnections` | `10` | пул соединений движка |
| `dataSource` / `transactionManager` | стандартные Spring-бины | интеграция ядра в Spring-транзакции |

Опционально параметры можно вынести в наш `@ConfigurationProperties`
(`process-engine.engine.*`), но в рамках задачи фиксируем значения в Java-конфиге
(минимальность, §2); при необходимости расширяем `EngineProperties` без россыпи
`@Value` (NFR-06). Значения конфигурации движка **не** попадают в `application.yml`
(см. §11.1).

### 4.3 Автодеплой `.bpmn`

При standalone-ядре встроенного деплоя Boot-стартера **нет** — деплой `.bpmn`
выполняем **явно** через `RepositoryService` в конфиге: `config/EngineDeployer.java`
(реализация `ApplicationRunner`), который при старте контекста создаёт деплой
ресурса `bpmn/sample-process.bpmn` (с `addClasspathResource` и `deploy()`),
с фильтрацией дубликатов (повторный деплой по имени ресурса/кэш-ключу — идемпотентно).

```java
@Component
public class EngineDeployer implements ApplicationRunner {
    private final RepositoryService repositoryService;
    public EngineDeployer(RepositoryService repositoryService) { this.repositoryService = repositoryService; }

    @Override
    public void run(ApplicationArguments args) {
        DeploymentBuilder deployment = repositoryService.createDeployment()
                .name("sample-process-deployment")
                .addClasspathResource("bpmn/sample-process.bpmn")
                .enableDuplicateFiltering();       // идемпотентный деплой
        deployment.deploy();
    }
}
```

Деплой выполняется **при старте контекста** (после создания `RepositoryService`
в `ProcessEngineConfig`; якорная зависимость от `SpringProcessEngineConfiguration`)
— это обеспечивает AC-02 (движок поднимается) и AC-06 (запуск процесса из IT,
когда `sampleProcess` уже задеплоен). Альтернатива — `setDeploymentResources(
"classpath*:bpmn/*.bpmn")` прямо в `SpringProcessEngineConfiguration` (деплой
внутри `buildProcessEngine`); принимаем явный `EngineDeployer` как более
контролируемый (имя деплоя, duplicate-filtering) и лёгкий в тестировании
(T-02). Паттерн ресурса `classpath*:bpmn/*.bpmn` всегда соответствует
`src/main/resources/bpmn/`.

Деплой при старте (AC-02: движок поднимается; AC-06: запуск процесса из IT).

## 5. Минимальный BPMN (`src/main/resources/bpmn/sample-process.bpmn`)

Процесс с ключом `sampleProcess`, одним **userTask** `sampleTask`
(FR-04 — task-узел). На узле — **гибридные слушатели** (ревизия 6, DEC-018):
- **node-уровень** — `camunda:executionListener` `start`/`end` на Spring-бин
  `taskEventPublishingListener` (вход/выход узла → STARTED/COMPLETED);
- **task-уровень** — `camunda:taskListener` `create`/`complete` на Spring-бин
  `taskEventPublishingTaskListener` (создание/завершение Camunda-задачи →
  TASK_CREATED/TASK_COMPLETED, дают гарантированно не-null `taskId`).

Ниже — значимые фрагменты полностью корректного BPMN 2.0 XML (без сокращений тегов):

```xml
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
             xmlns:camunda="http://camunda.org/schema/1.0/bpmn"
             targetNamespace="http://net.tyt.process/bpmn">
  <process id="sampleProcess" name="Sample process (task event audit)" isExecutable="true"
           camunda:historyTimeToLive="30">
    <startEvent id="startEvent" name="Start"/>
    <sequenceFlow id="flow1" sourceRef="startEvent" targetRef="sampleTask"/>
    <userTask id="sampleTask" name="Sample user task" camunda:assignee="demo">
      <extensionElements>
        <!-- node-уровень (вход/выход узла; работает и для user, и для service) -->
        <camunda:executionListener event="start" delegateExpression="${taskEventPublishingListener}"/>
        <camunda:executionListener event="end"   delegateExpression="${taskEventPublishingListener}"/>
        <!-- task-уровень (создание/завершение Camunda-задачи; только для user/external task) -->
        <camunda:taskListener event="create"   delegateExpression="${taskEventPublishingTaskListener}"/>
        <camunda:taskListener event="complete" delegateExpression="${taskEventPublishingTaskListener}"/>
      </extensionElements>
    </userTask>
    <sequenceFlow id="flow2" sourceRef="sampleTask" targetRef="endEvent"/>
    <endEvent id="endEvent" name="End"/>
  </process>
</definitions>
```

- `delegateExpression` (в Camunda) ссылается на именованный **Spring-бин** —
  стандартный способ внедрить DI в слушатель без `new` (NFR-06).
- `@{...}` бин зарегистрирован в контексте как `taskEventPublishingListener`
  (имя бина по умолчанию = имя класса с маленькой буквы).
- **Q-DEV-05 (отражено, замысел сохранён):** на `<process>` добавлен
  `camunda:historyTimeToLive="30"` — Camunda 7.24 с `history=HISTORY_AUDIT` требует
  не-null `historyTimeToLive`, иначе деплой падает (`ENGINE-12018`, AC-02/AC-06). В
  ревизии 5 атрибута не было; добавлен по факту реализации как необходимая часть
  корректного BPMN.
- Деплой файла `bpmn/sample-process.bpmn` при старте — **явный `config/EngineDeployer`**
  через `RepositoryService` (см. §4.3; встроенного деплоя стартера при standalone-ядре
  нет). Отдельный ресурс-паттерн не требуется — `addClasspathResource` + `deploy()`.

## 6. Хранилище движка (H2) и транзакционные границы

- Приложение: `jdbc:h2:file:./data/h2/engine;DB_CLOSE_DELAY=-1` (файловый H2,
  как в process-model, §10.1). Каталог `./data/h2` создаётся H2 автоматически.
  `data/` уже в корневом `.gitignore` (DEC-008 TASK-002).
- Тесты: **in-memory** `jdbc:h2:mem:engine-<random>;DB_CLOSE_DELAY=-1`
  (см. §11.2) — движку не нужна персистентность между запусками в тестах;
  требование NFR-03 касается Kafka (без внешнего брокера), для БД in-memory
  достаточно и не создаёт мусор на машине разработчика.
- Консоль H2 не включается.
- Camunda-схема (`ACT_*`) создаётся движком при старте (`databaseSchemaUpdate=true`,
  §4.2); это **не** миграции приложения (не через `ddl-auto` JPA — JPA в engine не
  подключаем, только `spring-boot-starter-jdbc`).
- Транзакционные границы: запуск процесса и прохождение task-узла выполняются
  в транзакции Spring, управляемой `PlatformTransactionManager` (передан в
  `SpringProcessEngineConfiguration`, §4.1); слушатель публикует событие **в рамках
  потока выполнения движка** (см. §9 про опасность потери события при откате —
  решение в ADR-002).

## 7. REST-контракт (порт 8082) — запуск процесса

Базовый путь: `/api/v1/processes`. Сервер: Tomcat (MVC). Формат — JSON (UTF-8).

| # | Метод | Путь | Описание | Успех | Ошибки |
|---|---|---|---|---|---|
| 1 | POST | `/api/v1/processes/{processKey}/start` | Запустить процесс по ключу (деплой `.bpmn` §5). `processKey` — путь (напр. `sampleProcess`) | **202** `Accepted`, тело `StartProcessResponse` (`processInstanceId`) | 400 (пустой/null `processKey`), 404 (процесс не найден), 500 |

Код ответа — **202 Accepted** (`processInstanceId` в теле): запуск процесса —
событие «принято к исполнению», продолжение выполнения двигается движком
(потенциально асинхронно, напр. job executor). **Решение закреплено пользователем
(DEC-011)** и отражено в ADR-005. Альтернатива `200` (Q-ARCH-02) отклонена
пользователем в пользу `202`.

`dto/StartProcessResponse` (record):

```json
{ "processInstanceId": "01a2b3c4-...-uuid" }
```

`dto/ApiError` + `exception/GlobalExceptionHandler` — **полностью по образцу
TASK-002 §7.3** (единый формат, `fields` для 400, без стектрейсов):

```json
{
  "timestamp": "2026-12-02T12:00:00.000Z",
  "status": 404,
  "error": "Not Found",
  "message": "Процесс не найден: sampleProcess"
}
```

Ошибки: `400` — `processKey` пуст/`@NotNull` нарушен (`MethodArgumentNotValidException`
для `@PathVariable` валидации — но т.к. `processKey` путь, проверяем сами в
контроллере/сервисе и кидаем `IllegalArgumentException` → 400); `404` —
`ProcessNotFoundException` (ключ процесса не задеплоен); `500` — остальное.

## 8. Kafka: продюсер и embedded-брокер (ADR-003)

- **Q-DEV-06 (отражено):** подключается **`spring-boot-starter-kafka`** (а не только
  `spring-kafka`). **Q-DEV-06:** в Boot **4.x** Kafka-автоконфигурация вынесена из
  `spring-boot-autoconfigure` в отдельный модуль `spring-boot-kafka`; без starter-а
  (`spring-kafka` сам по себе) бина `KafkaTemplate` нет. С `spring-boot-starter-kafka`
  формируются бины `ProducerFactory`/`KafkaTemplate` по `spring.kafka.*`.
- Топик `task-events` (DEC-005), ключ сообщения — `processInstanceId`
  (для сохранения порядка событий одной задачи; см. ADR-003).
- Сериализация ключа/значения — `StringSerializer` (мы публикуем готовый
  JSON-массив CloudEvents как строку). Продюсер — `KafkaTemplate<String, String>`.
- Включение автоконфигурации подтверждается на старте контекста (smoke-тест
  T-07/E); `KafkaTemplate` создаётся **лениво**, подключение к брокеру при
  старте не требуется — smoke-тест обходится без брокера (NFR-03).

`kafka/KafkaTaskEventPublisher.java` (фрагмент; **правка DEC-016** — `JacksonException`
вместо `JsonProcessingException`):

```java
@Service
public class KafkaTaskEventPublisher implements TaskEventPublisher {
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;           // Jackson 3 (tools.jackson)
    private final EngineProperties props;

    public KafkaTaskEventPublisher(KafkaTemplate<String, String> kafkaTemplate,
                                   ObjectMapper objectMapper, EngineProperties props) {
        ...
    }

    @Override
    public void publish(TaskEvent event, TaskEventPayload payload) {
        CloudEvent ce = CloudEvent.of(event, payload, props);        // §9.2
        String id = payload.processInstanceId();
        try {
            String json = objectMapper.writeValueAsString(ce);
            kafkaTemplate.send(props.getKafka().getTopic(), id, json);
        } catch (tools.jackson.core.JacksonException e) {   // Jackson 3 (DEC-016)
            throw new IllegalStateException("Не удалось сериализовать CloudEvent", e);
        }
    }
}
```

## 9. Модель событий и механизм публикации (ADR-002, FR-02/03/04)

### 9.1 Механизм — **ГИБРИД**: `ExecutionListener` (node) + `TaskListener` (task) (ревизия 6, DEC-018)

Выбран **гибрид** (ревизия 6, DEC-018; **вместо** варианта B «ослабить DEC-012»
из предварительной формулировки). Причина — FR-04 требует покрыть **и user, и
service** task-узлы (node-уровень), а правильный **не-null `taskId`** для
resource-событий Camunda-задачи можно получить только на task-уровне. Итоговый
механизм — **два независимых уровня публикации**, каждый — своим слушателем,
оба используют общий `TaskEventPublisher`:

| Уровень | Слушатель (Spring-бин) | BPMN-элемент | События | Покрывает | `data.taskId` |
|---|---|---|---|---|---|
| **node** (вход/выход узла) | `taskEventPublishingListener` | `camunda:executionListener` `start`/`end` | **STARTED** / **COMPLETED** | user **и** service (FR-04) | **`null`** (всегда) |
| **task** (ресурс Camunda `Task`) | `taskEventPublishingTaskListener` | `camunda:taskListener` `create`/`complete` | **TASK_CREATED** / **TASK_COMPLETED** | только user/external | **не-null** (гарантированно) |

Обоснование уровня `node` (ExecutionListener):

- `ExecutionListener` `start`/`end` — **единственный** механизм, покрывающий и
  user, и **service** task. Точно соответствует FR-04/DEC-004 («вход = старт узла» →
  STARTED, «выход = завершение» → COMPLETED, правка DEC-013). **Принят на node-уровень.**
- `TaskListener` (`create`/`complete`) работает **только** для user/external tasks —
  **не покрывает service task**; потому сам по себе **не заменяет** node-уровень, а
  **дополняет** его (см. ниже).
- BPMN event-подписка/граничные события — семантика «вход/выход» выражается менее
  естественно, риск дублирования. Отклонён ещё в ADR-002.

Обоснование уровня `task` (TaskListener, **добавлен в ревизии 6**):

- **Факт платформы (round-02, Q-DEV-02, проверено на Camunda 7.24):** для user-task
  `ExecutionListener start` срабатывает **до** создания Camunda-задачи
  (`taskService...list()` = size 0) → `taskId` на «входе» узла **недоступен**; в `end`
  задача ещё существует (size 1). Для **service-task** camunda-задачи **нет вовсе** →
  `taskId` всегда `null`. → **`taskId` (атрибут ресурса Camunda `Task`) нельзя
  достоверно получить на node-уровне** (ни `null`-не-null-гарантия невозможна).
- **`TaskListener` `create`/`complete`** получает готовый `DelegateTask` с
  корректным `getId()` → **гарантированно не-null `taskId`** для user-задач. Это
  закрывает Q-DEV-02/DEC-012 по правильной семантике (без ослабления контракта).
  **Принят на task-уровень.**

Оба слушателя — отдельные Spring-бины, регистрируемые через `delegateExpression`
(избегаем `class`+`new` — потребовал бы ручного DI; `delegateExpression` даёт
Spring-бин с инжекцией, NFR-06). Общая точка — `service/TaskEventPublisher`
(интерфейс `publish(TaskEvent, TaskEventPayload)`), а не общий слушатель: у
`ExecutionListener` и `TaskListener` разный тип делегата (`DelegateExecution` vs
`DelegateTask`) и разный способ получения `taskId`, поэтому два бина логичнее одного.

### 9.1.1 Порядок и корреляция событий для user-task (ревизия 6, DEC-018)

Для одного user-task между входом и выходом из узла публикуются **4 события**
(заданный гибрид — это ожидаемое поведение, **не** дублирование/избыточность; оба
уровня независимы и отражают разные факты — переход узла и жизненный цикл ресурса):

| Порядок | Событие | Факт | Когда срабатывает |
|---|---|---|---|
| 1 | **STARTED** | вход (старт) узла | `executionListener start` (до создания задачи) |
| 2 | **TASK_CREATED** | Camunda-задача создана | `taskListener create` (после создания задачи) |
| 3 | **TASK_COMPLETED** | Camunda-задача завершена | `taskListener complete` (до снятия задачи) |
| 4 | **COMPLETED** | выход (завершение) узла | `executionListener end` |

Корреляция «это один и тот же узел одной и той же задачи» — по
**`processInstanceId` + `taskDefinitionKey`** (и `subject` = `pi:taskKey`), которые
стабильны на обоих уровнях; `taskId` связывает task-события дополнительно, а
node-события несут `taskId = null` и коррелируются по ключу узла. **Для service-task
(если появится в BPMN) публикуются только 2 события** (STARTED/COMPLETED, node-уровень,
без TASK_*), т.к. `TaskListener` для service-узла не применим.

Потребитель, которому нужен lifecycle Camunda-задачи, читает только `TASK_CREATED/
TASK_COMPLETED` (там не-null `taskId`); решение о маршрутизации процесса — по
`STARTED/COMPLETED`. Фильтрация — по `data.eventType` или `type` (см. §9.2).

### 9.2 Контракт CloudEvents v1.0.1 (DEC-008/009 → `event/CloudEvent.java`)

Медиа-тип сообщения — **`application/cloudevents+json`** (CloudEvents JSON-binding,
FR-03/AC-05). В Kafka передаём **structured**-представление (все атрибуты —
полями JSON), ибо это единственный полностью детерминированный способ
удовлетворить AC-05 (проверка полей `specversion`,`id`,`source`,`type`...).

Медиа-тип, structured-представление и общий формат сообщения — **как в ревизиях
2–5**, с тем отличием, что теперь **четыре** типа события (`type`) и четыре
значения `data.eventType` (см. §9.1). Пример сообщения в топик `task-events`
(**task-создание**, `TASK_CREATED`, не-null `taskId`):

```json
{
  "specversion": "1.0",
  "id": "7c9e6679-7425-40de-944b-e07fc1f90ae7",
  "source": "process-engine",
  "type": "net.tyt.process.task.task-created",
  "subject": "01a2b3c4-...-uuid:sampleTask",
  "time": "2026-12-02T10:15:30.123Z",
  "datacontenttype": "application/json",
  "data": {
    "processInstanceId": "01a2b3c4-...-uuid",
    "taskId": "5c8e...-uuid",
    "taskDefinitionKey": "sampleTask",
    "eventType": "TASK_CREATED",
    "timestamp": "2026-12-02T10:15:30.123Z"
  }
}
```

Пример сообщения для **node-события** `STARTED` (см. ревизии 2–5) — тот же каркас,
`type = net.tyt.process.task.started`, `data.eventType = STARTED`, **`data.taskId = null`**.

### Расширенный контракт событий (ревизия 6, DEC-018)

| Уровень | `TaskEvent` | `data.eventType` | `type` (полный) | `data.taskId` | Источник (Camunda) |
|---|---|---|---|---|---|
| node | `STARTED` | `STARTED` | `net.tyt.process.task.started` | **`null`** | `executionListener start` |
| node | `COMPLETED` | `COMPLETED` | `net.tyt.process.task.completed` | **`null`** | `executionListener end` |
| task | `TASK_CREATED` | `TASK_CREATED` | `net.tyt.process.task.task-created` | **не-null** | `taskListener create` |
| task | `TASK_COMPLETED` | `TASK_COMPLETED` | `net.tyt.process.task.task-completed` | **не-null** | `taskListener complete` |

**Обоснование имён `type` / `data.eventType`:**

- Префикс `net.tyt.process.task` — **без изменений** (DEC-014, приведение к groupId).
- **node-уровень** сохраняет суффиксы `.started` / `.completed` и `eventType`
  `STARTED`/`COMPLETED` (**DEC-013**) — это уже согласованный контракт; узловой
  смысл «вход = старт узла» / «выход = завершение» сохранён.
- **task-уровень** получает **новые** суффиксы `.task-created` / `.task-completed`
  и `eventType` `TASK_CREATED`/`TASK_COMPLETED`. Суффикс `task`-префикс исключает
  коллизию с `.started/.completed` и однозначно сигнализирует «это событие
  **жизненного цикла ресурса Camunda `Task`**» (в отличие от перехода узла), что
  точно отражает разделение уровней из DEC-018. Малозаметная «избыточность»
  (`...task.task-created`) — намеренная: она делает тип самоидентифицируемым и
  не требует введения нового namespace-сегмента/префикса (иного варианта не
  предлагаем, чтобы не плодить контрактные сущности).
  - **Альтернатива (отражена в Q-ARCH-08):** `.created` / `.completed` — короче, но
    `.completed` **коллизирует** с node-`.completed`; `.created`/`.completed` без
    `task`-квалификатора не отделяют «создание узла» от «создания задачи». Отклонено
    как недетерминирующее уровень. Рекомендация — `.task-created` / `.task-completed`.

**Атрибуты CloudEvents-конверта** — идентичны ревизиям 2–5, с уточнённым `type` и
`subject` (не штампуем `time`/`timestamp` от события, см. следующее замечание):

| Атрибут | Источник | Значение |
|---|---|---|
| `specversion` | DEC-008 | `"1.0"` |
| `id` | DEC-008 | `UUID.randomUUID()` |
| `source` | DEC-009 | `process-engine` (из `EngineProperties.kafka.source`) |
| `type` | DEC-008/DEC-014 | `net.tyt.process.task.{started,completed,task-created,task-completed}` (из `EngineProperties.kafka.typePrefix` + суффикс) |
| `subject` | DEC-009 | `processInstanceId:taskDefinitionKey` |
| `time` | DEC-008 | `Instant` ISO-8601 UTC (момент события) |
| `datacontenttype` | DEC-008 | `application/json` |
| `data` | DEC-009 | `TaskEventPayload`: `processInstanceId`, `taskId`, `taskDefinitionKey`, `eventType`, `timestamp` |

**Источники полей в двух слушателях:**

- **node-уровень** (`TaskEventPublishingListener`, `ExecutionListener`):
  `processInstanceId`/`taskDefinitionKey` — из `DelegateExecution`
  (`getProcessInstanceId()`, `getCurrentActivityId()`); **`taskId = null` всегда**
  (узловой event описывает переход BPMN-узла, а не ресурс `Task`; `TaskService`
  **не используется** — на «входе» узла задача ещё не создана, на «выходе» уже
  снята и/или для service-узла её нет — Q-DEV-02).
- **task-уровень** (`TaskEventPublishingTaskListener`, `TaskListener`):
  `processInstanceId`/`taskDefinitionKey`/`taskId` — из `DelegateTask`
  (`getProcessInstanceId()`, `getTaskDefinitionKey()`, **`getId()`** — гарантированно
  не-null для `create`/`complete`, т.к. ресурс `Task` существует).

**Факт платформы (round-02, Q-DEV-02, проверено на Camunda 7.24), подтверждён и
учтён:** для user-task `ExecutionListener start` срабатывает **до** создания
Camunda-задачи (`taskService...list()` = size 0) → `taskId` на «входе» узла
недоступен; в `end` задача ещё существует (size 1). Для **service-task** задачи нет
вовсе → `taskId` всегда `null`. Именно поэтому **не-null `taskId` гарантируется на
task-уровне** (`TaskListener`), а node-уровень несёт `null`.

> **Ревизия 6 (DEC-018, подтверждено):** **DEC-012 пересмотрен.** Ранее
> (ревизии 2–5) DEC-012 гарантировал **не-null** `data.taskId` в **STARTED** и
> допускал `null` в **COMPLETED**; это оказалось невыполнимо на node-уровне
> (Q-DEV-02). **Новая семантика `data.taskId` (двухуровневая):**
> - **node-уровень** (`STARTED`/`COMPLETED`): `data.taskId = null` (всегда) — событие
>   описывает переход узла, ресурс `Task` здесь не идентифицируется; корреляция не
>   теряется — `processInstanceId` + `taskDefinitionKey` + `subject` стабильны.
> - **task-уровень** (`TASK_CREATED`/`TASK_COMPLETED`): `data.taskId` **не-null**
>   (гарантированно, ресурс `Task` существует в момент события).
> Это **не** «ослабление контракта», а **перемещение** гарантии не-null `taskId`
> с узлового события на ресурсное событие — контракт остаётся строгим, просто
> меняется носитель. Значит, вместо прежнего «не-null `taskId` в STARTED»
> требование формулируется так: **«не-null `taskId` в TASK_CREATED/TASK_COMPLETED;
> в STARTED/COMPLETED — `null`».** Применяется в unit/IT-контракте (см. §12.1–12.2).

`event/CloudEvent.java` (record, Jackson 3):

```java
public record CloudEvent(
    String specversion,
    String id,
    String source,
    String type,
    String subject,
    Instant time,
    String datacontenttype,
    TaskEventPayload data) {

    public static CloudEvent of(TaskEvent event, TaskEventPayload payload, EngineProperties props) {
        return new CloudEvent(
            "1.0",
            UUID.randomUUID().toString(),
            props.getKafka().getSource(),
            props.getKafka().getTypePrefix() + "." + event.typeSuffix(),   // started|completed|task-created|task-completed (ревизия 6)
            payload.processInstanceId() + ":" + payload.taskDefinitionKey(),
            payload.timestamp(),
            "application/json",
            payload);
    }
}
```

> Примечание: `application/cloudevents+json` — медиа-тип привязки (binding);
> атрибут `datacontenttype` внутри = `application/json` (DEC-008). Именно
> сочетание удовлетворяет и FR-03 (медиа-тип `application/cloudevents+json`),
> и AC-05 (`datacontenttype=application/json`). Для явной передачи media-type
> Kafka-записи дополнительно ставим заголовок записи `content-type` =
> `application/cloudevents+json` (деталь реализации; проверка AC-05 — по JSON).

## 10. Публичный интерфейс сервиса (контракт для unit-тестов)

`service/TaskEventPublisher`:

```java
public interface TaskEventPublisher {
    void publish(TaskEvent event, TaskEventPayload payload);
}
```

`listener/TaskEventPublishingListener implements ExecutionListener` (node-уровень;
**ревизия 6**: `taskId` всегда `null`, `TaskService` **не используется**):

```java
@Component("taskEventPublishingListener")
public class TaskEventPublishingListener implements ExecutionListener {
    private final TaskEventPublisher publisher;

    public TaskEventPublishingListener(TaskEventPublisher publisher) { this.publisher = publisher; }

    @Override
    public void notify(DelegateExecution execution) {
        TaskEvent event = switch (execution.getEventName()) {
            case ExecutionListener.EVENTNAME_START -> TaskEvent.STARTED;
            case ExecutionListener.EVENTNAME_END   -> TaskEvent.COMPLETED;
            default -> null;
        };
        if (event == null) return;
        // node-уровень: taskId = null всегда (событие описывает переход узла, а не
        // ресурс Camunda Task; на «входе» узла задача ещё не создана, для service — нет
        // вовсе, на «выходе» уже снята — Q-DEV-02). Корреляция — pi+taskDefinitionKey.
        TaskEventPayload payload = new TaskEventPayload(
            execution.getProcessInstanceId(),
            null,                                // taskId — всегда null (node-уровень, §9.2)
            execution.getCurrentActivityId(),    // taskDefinitionKey
            event, Instant.now());
        publisher.publish(event, payload);
    }
}
```

`listener/TaskEventPublishingTaskListener implements TaskListener` (**добавлен в
ревизии 6, task-уровень**; `taskId` — гарантированно не-null):

```java
@Component("taskEventPublishingTaskListener")
public class TaskEventPublishingTaskListener implements TaskListener {
    private final TaskEventPublisher publisher;

    public TaskEventPublishingTaskListener(TaskEventPublisher publisher) { this.publisher = publisher; }

    @Override
    public void notify(DelegateTask delegateTask) {
        TaskEvent event = switch (delegateTask.getEventName()) {
            case TaskListener.EVENTNAME_CREATE   -> TaskEvent.TASK_CREATED;
            case TaskListener.EVENTNAME_COMPLETE -> TaskEvent.TASK_COMPLETED;
            default -> null;
        };
        if (event == null) return;
        // task-уровень: taskId = delegateTask.getId() — ресурс Camunda Task существует
        // (create/complete), поэтому идентификатор гарантированно не-null (DEC-018).
        TaskEventPayload payload = new TaskEventPayload(
            delegateTask.getProcessInstanceId(),
            delegateTask.getId(),                // taskId — не-null (task-уровень, §9.2)
            delegateTask.getTaskDefinitionKey(),
            event, Instant.now());
        publisher.publish(event, payload);
    }
}
```

`service/ProcessService` (запуск процесса):

```java
@Service
public class ProcessService {
    private final RuntimeService runtimeService;
    public ProcessService(RuntimeService runtimeService) { this.runtimeService = runtimeService; }

    public String startProcess(String processKey) {
        // processKey == null/blank -> IllegalArgumentException (400)
        // нет определений -> ProcessNotFoundException (404)
        ProcessInstance pi = runtimeService.startProcessInstanceByKey(processKey);
        return pi.getProcessInstanceId();
    }
}
```

## 11. Конфигурация и наблюдаемость

### 11.1 `src/main/resources/application.yml`

```yaml
spring:
  application:
    name: process-engine
  datasource:
    url: jdbc:h2:file:./data/h2/engine;DB_CLOSE_DELAY=-1
    driver-class-name: org.h2.Driver
    username: sa
    password: ""                 # локальное файловое H2, секретов нет (NFR-04)
  kafka:
    bootstrap-servers: ${KAFKA_BOOTSTRAP_SERVERS:localhost:9092}
    producer:
      key-serializer: org.apache.kafka.common.serialization.StringSerializer
      value-serializer: org.apache.kafka.common.serialization.StringSerializer
      acks: all

server:
  port: 8082                     # предложено в задании; конфликт с 8081(модель)/8080(gateway) исключён

process-engine:
  kafka:
    topic: task-events
    source: process-engine
    type-prefix: net.tyt.process.task

management:
  endpoints:
    web:
      exposure:
        include: health,info
```

`EngineProperties` (`@ConfigurationProperties("process-engine")`, в корневом
пакете, как TASK-002 ревизия 3): теперь содержит **только** вложенный **`Kafka`**
(`topic`, `source`, `type-prefix`). Параметры движка (`process-engine-name`,
`database-schema-update`, `history`, `jdbc-max-active-connections`) в `application.yml`
**отсутствуют** — они заданы в `config/ProcessEngineConfig` (Java-конфиг, §4.2);
в ревизиях 2–4 они были в `camunda.bpm.*` (свойства Boot-стартера), при
standalone-ядре **блок `camunda.bpm.*` удалён** (свойства стартера не читаются).

Значения по умолчанию — в коде; россыпи `@Value` не используем (NFR-06). Секретов
нет (NFR-04). Переопределение при запуске — стандартные переменные Boot
(`SERVER_PORT`, `SPRING_KAFKA_BOOTSTRAP_SERVERS`, `SPRING_DATASOURCE_URL`,
`PROCESS_ENGINE_KAFKA_TOPIC`...).

> **Актуально для ревизии 5:** конфигурация движка больше **не** через
> `camunda.bpm.*` и **не** через Boot-автоконфигурацию стартера — блок этого
> свойства удалён из `application.yml`. Движок настраивается Java-конфигом
> `ProcessEngineConfig` (см. §4.1/§4.2).

### 11.2 Тестовый профиль (зона разработчика)

`src/test/resources/application-test.yml` (для smoke-контекста и unit-тестов):

```yaml
spring:
  datasource:
    url: jdbc:h2:mem:engine-test-${random.uuid};DB_CLOSE_DELAY=-1
    driver-class-name: org.h2.Driver
    username: sa
    password: ""
  kafka:
    bootstrap-servers: localhost:9092   # KafkaTemplate ленив; подключение при старте не происходит
process-engine:
  kafka:
    topic: task-events
    source: process-engine
    type-prefix: net.tyt.process.task
```

> Блок `camunda.bpm.*` удалён (standalone-ядро, §4.2). Настройки движка
> (`database-schema-update=true`, `history=audit`) — в `ProcessEngineConfig` и на
> оба профиля распространяются из Java-конфига; для тестов **не** требуют
> отдельного Spring-профиля, т.к. заданы кодом.

### 11.3 Наблюдаемость (NFR)

- Health: `GET /actuator/health` (включая check БД), `GET /actuator/info`.
- Логи: Logback (default Boot), уровень INFO; PII/секретов нет (логируем только
  `processInstanceId`, `taskDefinitionKey`, тип события — идентификаторы, без
  данных пользователей).
- Метрики: Micrometer через actuator (jvm, http, kafka), наружу не экспонируются.

## 12. Требования к тестам

### 12.1 Unit-тесты (разработчик, surefire, без Spring-контекста где возможно)

| Тест | Что проверяет |
|---|---|
| `CloudEventTest` | `CloudEvent.of(...)`: `specversion="1.0"`, `type` по всем **4 значениям** `TaskEvent` — `...started`, `...completed`, `...task-created`, `...task-completed` (ревизия 6), `source="process-engine"`, `subject` = `pi:task`, `datacontenttype=application/json`, `id` — UUID; `data` зеркально (FR-03, AC-05). |
| `KafkaTaskEventPublisherTest` | mock `KafkaTemplate`: `send(topic, processInstanceId, json)`; json парсится обратно в CloudEvents-объект с нужными полями; `JacksonException` → `IllegalStateException` (**правка DEC-016**). |
| `TaskEventPublishingListenerTest` | mock `DelegateExecution` (`getEventName`): `start` → publish(STARTED), `end` → publish(COMPLETED), иные события → без публикации; `payload` содержит `processInstanceId`/`taskDefinitionKey`; **`taskId` = `null` в STARTED и в COMPLETED (ревизия 6 — node-уровень несёт только `null`; `TaskService` не используется)**. |
| `TaskEventPublishingTaskListenerTest` (**новый, ревизия 6**) | mock `DelegateTask` (`getEventName`): `create` → publish(TASK_CREATED), `complete` → publish(TASK_COMPLETED), иные → без публикации; `payload` содержит `processInstanceId`/`taskDefinitionKey`; **`taskId` = `delegateTask.getId()` — не-null** в обоих. |
| `ProcessServiceTest` | mock `RuntimeService`: возврат `processInstanceId`; `processKey` пустой → `IllegalArgumentException`; нет определения → `ProcessNotFoundException`. |
| `ProcessControllerTest` | MockMvc + mock `ProcessService`: `POST /.../start` → 202 + `processInstanceId`; пустой `processKey` → 400 (через `GlobalExceptionHandler`). |
| `EngineApplication` smoke (`EngineApplicationTests.contextLoads`) | `@SpringBootTest` + `@ActiveProfiles("test")` — контекст стартует, **движок Camunda инициализируется через `ProcessEngineConfig` (standalone)** (AC-02), `KafkaTemplate` создаётся без брокера (NFR-03). |

### 12.2 Интеграционные тесты (контракт для тестировщика, failsafe, `*IT.java`)

Механизмы (зона тестировщика): `@SpringBootTest(webEnvironment=RANDOM_PORT)` +
`@EmbeddedKafka(partitions=1, topics="task-events")`, тестовый профиль (§11.2),
`KafkaTestUtils`/`@EmbeddedKafkaBroker` для консумера. БД — in-memory H2. Движок
конфигурируется standalone-конфигом `ProcessEngineConfig` (те же бины, что в
боевом контексте; `application-test.yml` без `camunda.bpm.*`).

Контракты сценариев:

- **AC-03/AC-04/AC-05 (ревизия 6 — расширенный контракт, DEC-018):** старт
  процесса `POST /api/v1/processes/sampleProcess/start` → завершить user-task
  (`taskService.createTaskQuery().processInstanceId(pi).singleResult()` затем
  `taskService.complete(taskId)`); потребить из топика `task-events` **все события
  данного `processInstanceId`**. Для одного user-task между входом и выходом —
  **четыре (4)** сообщения в фиксированном порядке (см. §9.1.1):
  1. `type=net.tyt.process.task.started`, `data.eventType=STARTED`, **`taskId=null`**;
  2. `type=net.tyt.process.task.task-created`, `data.eventType=TASK_CREATED`,
     **`taskId` не-null** (== id завершаемой user-task);
  3. `type=net.tyt.process.task.task-completed`, `data.eventType=TASK_COMPLETED`,
     **`taskId` не-null**;
  4. `type=net.tyt.process.task.completed`, `data.eventType=COMPLETED`, **`taskId=null`**.
  У **каждого** проверить CloudEvents-контракт AC-05 (`specversion=1.0`, `id` —
  UUID, `source=process-engine`, `datacontenttype=application/json`, `data`
  содержит `processInstanceId`, `taskDefinitionKey`, `eventType`, `timestamp`) и
  **неизменный `processInstanceId`** во всех четырёх (FR-02/03/04). Проверка
  `data.taskId` **по новой семантике (ревизия 6, DEC-018)**: в `STARTED/COMPLETED`
  (node-уровень) — `taskId == null`; в `TASK_CREATED/TASK_COMPLETED` (task-уровень) —
  `taskId` **не-null и `isNotBlank()`** (тест не должен требовать не-null в STARTED —
  проверять его нужно в task-событиях). Ожидается ровно **4 события** (не 2);
  если тестировщик считает целесообразным, дополнительно проверить корреляцию
  `processInstanceId + taskDefinitionKey + subject` во всех четырёх.
- AC-06 (часть): `POST .../processes/sampleProcess/start` → **202**, тело —
  `StartProcessResponse` с корректным `processInstanceId`; `POST
  .../processes/` (пустой/`null` `processKey`) → **400**; `POST
  .../processes/nonexistent/start` → **404**.
- AC-01: `./mvnw -B verify` из корня → `BUILD SUCCESS` (проверка сборки — на
  тестировщика в раунде TESTING).

## 13. Нефункциональные требования — как достигаются

| NFR | Механизм |
|---|---|
| NFR-01 (`mvn -B verify` зелёный) | T-08 (корневой `verify`), IT — failsafe (настроен в TASK-001); unit в surefire |
| NFR-02 (Java 21, Boot 4.2.0) | **Отклонение для `process-engine` (DEC-010):** модуль на Boot **4.0.x / Jackson 3.1.x** (понижение через `import` BOM `spring-boot-dependencies:4.0.4` — **DEC-015**, §0/§3.3). Остальные модули — на **4.2.0** (не изменены). Аналогия — ADR-001 (Accepted). |
| NFR-02a (корневой `./mvnw -B verify` — целостность реактора при разнице Boot) | §0, ADR-001, ADR-004: модули независимы (нет межмодульных `net.tyt.process`), версии не смешиваются; T-08 проверяет корневой `verify`; риск разнобоя — см. §16 |
| NFR-03 (тесты без внешнего брокера) | Kafka — `@EmbeddedKafka` (spring-kafka-test); smoke-контекст — ленивый `KafkaTemplate` без брокера |
| NFR-04 (нет секретов) | пустой пароль локального H2; `data/` в `.gitignore`; лог без PII |
| NFR-05 (совместимость Camunda ↔ выбранная версия Boot `process-engine` 4.0.x, Camunda 7.24) | **ADR-001 (Accepted), вариант A (standalone-ядро, DEC-017):** движок подключается через `camunda-engine` + `camunda-engine-spring-6` и конфигурируется вручную — **без** Boot-автоконфигурации стартера, которая на Boot 4.0.x не стартует (Q-DEV-03). Совместимость взаимодействия standalone-ядра ↔ Boot 4.0.x подтверждается smoke-тестом AC-02 (T-02/T-08); отдельно проверяется совместимость `camunda-engine-spring-6` (линия Spring 6) ↔ Spring-линия Boot 4.0.x (риск §16). Понижение `process-engine` — DEC-010, BOM `4.0.4` — DEC-015 |
| NFR-06 (правила стека) | DI конструктором, Bean Validation, `@ConfigurationProperties` (EngineProperties для `process-engine.kafka.*`), транзакции на сервисе, `ApiError`/`@RestControllerAdvice`, без `@Value` |

## 14. Трассировка требований

| Требование | Где в дизайне | Задачи |
|---|---|---|
| FR-01 (движок Camunda в module) | §4, ADR-001 | T-01, T-02 |
| FR-02 (события при входе/выходе) | §9, ADR-002 | T-03, T-05, T-06 |
| FR-03 (один топик, CloudEvents) | §8, §9.2, ADR-003 | T-06 |
| FR-04 (task-узел = вход/выход) | §5, §9.1 | T-03, T-04 |
| FR-05 (независимость от process-model) | §3.1, ADR-004 | T-01 |
| FR-06 (минимальный bpmn + REST) | §5, §7 | T-03, T-07 |
| NFR-01..NFR-06 | §13 | T-01..T-08 |
| AC-01 | §13 (NFR-01), §0 (NFR-02a) | T-08; финал — TESTING |
| AC-02 (движок стартует) | §4, §4.3, §12.1 (smoke, standalone) | T-02, T-08 |
| AC-03 (событие на входе) | §9, §12.2 (IT): node STARTED + task TASK_CREATED | T-03..T-06; IT — тестировщик |
| AC-04 (событие на выходе) | §9, §12.2 (IT): task TASK_COMPLETED + node COMPLETED | T-03..T-06; IT — тестировщик |
| AC-05 (формат CloudEvents) | §9.2, §12.1–12.2: 4 типа/`eventType`; `taskId` — null (node) / не-null (task) | T-06; IT — тестировщик |
| AC-06 (REST + сборка) | §7, §12.2 (IT) | T-07; IT — тестировщик |

> Ревизия 6: трассировка AC-03/AC-04/AC-05 и FR-02/FR-04 актуализирована под
> **гибрид (DEC-018)**: события «входа/выхода» (FR-02/FR-04) теперь покрываются
> node-уровнем (STARTED/COMPLETED) и дополняются task-уровнем
> (TASK_CREATED/TASK_COMPLETED, не-null `taskId`). Новый слушатель
> `TaskEventPublishingTaskListener` (T-04) и его unit-тест (T-06) отражены в tasks.md.
> Ревизия 5 — standalone-ядро (Q-DEV-16? нет — ADE-017): AC-02 через `ProcessEngineConfig`,
> NFR-05 — ручная интеграция ядра; DEC-015/016 — в §0/§13/§12.1.

## 15. ADR

| ADR | Тема | Статус |
|---|---|---|
| ADR-001 | **Camunda 7 через standalone-ядро** (`camunda-engine` + `camunda-engine-spring-6` 7.24.0) с ручной конфигурацией `SpringProcessEngineConfiguration` в `config/ProcessEngineConfig`; модуль `process-engine` на Boot **4.0.x / Jackson 3.1.x** (module-level downgrade, DEC-010/DEC-015); **отклонение от NFR-02** | **Accepted** (пересмотрен, DEC-017) |
| ADR-002 | Механизм публикации — **ГИБРИД (ревизия 6, DEC-018):** `ExecutionListener` (`start`/`end` → STARTED/COMPLETED, node-уровень) + `TaskListener` (`create`/`complete` → TASK_CREATED/TASK_COMPLETED, task-уровень, не-null `taskId`); `data.taskId` — node: `null`, task: не-null (**пересмотр DEC-012**) | принято (пересмотрен, DEC-018) |
| ADR-003 | Kafka-продюсер (KafkaTemplate, ключ=processInstanceId) + embedded-брокер для тестов (`@EmbeddedKafka`) | принято |
| ADR-004 | Независимость `process-engine` от `process-model` (DEC-006) | принято |
| ADR-005 | REST-контракт запуска процесса: `POST .../start`, **202** + `StartProcessResponse`, 400/404 (DEC-011) | принято |

## 16. Риски и снижение

| Риск | Влияние | Снижение |
|---|---|---|
| **Разнобой версий Boot в реакторе**: `process-engine` на Boot 4.0.x, остальные (включая `process-parent`) на 4.2.0 (NFR-02a/AC-01, DEC-010) | Риск несогласованности версий транзитивов реактора; корневой `./mvnw -B verify` может упасть при пересечении BOM | Модули независимы (нет межмодульных `net.tyt.process`, ADR-004) → версии Boot/Jackson не смешиваются в одном classpath. Сборка идёт по модулям; `process-engine` собирается отдельно на 4.0.x. Проверка — T-08 корневой `verify` + `mvn dependency:tree` на первом же раунде. Если реактор «не переваривает» разнобой — вопрос менеджеру (не «чинить молча»). |
| **Неполнота import-BOM**: `spring-boot`/`spring-kafka` остаются на 4.2.0 (свойства `<spring-boot.version>`/`<spring-kafka.version>` из стартер-parent:4.2.0 перекрывают импортированную BOM) | Смешанный класс-путь (Boot 4.2.0 / Spring 7.0.x / Jackson 3.1.x), нецельный стек 4.0.x; падение контекста `NoSuchMethodError` (AC-02) | **Q-DEV-04 — проявился; устранён:** версии всех `spring-boot-*`/`spring-kafka` зафиксированы явно на 4.0.4 в `dependencyManagement` модульного pom (прямые `<version>` + `<spring-boot.version>`/`<spring-kafka.version>`); стек цельный (Boot 4.0.4 / Spring 7.0.6 / Jackson 3.1.0 / micrometer 1.16.4). Проверено `dependency:tree` + `./mvnw verify`. |
| **Транзитивы ядра Camunda 7.24** (`camunda-engine-spring-6`, `camunda-commons`, `mybatis`, `groovy`...) конфликтуют с BOM 4.0.x | Версии могут поехать; движок может не подняться | `mvn dependency:tree`-аудит при T-01/T-02; при конфликте — явные `exclusions`/`<version>` (требует ADR-примечания/вопроса менеджеру, не «чинить молча»); smoke-тест AC-02 (T-02/T-08) выявляет на первом `verify`. |
| **Несовместимость `camunda-engine-spring-6` (линия Spring Framework 6) ↔ Spring-линия Boot 4.0.x** (Boot 4.0.x построен на Spring 7.0.x) | Бинарная несовместимость Spring-интеграции ядра; движок не стартует или падает в рантайме | **Q-ARCH-06 ЗАКРЫТА (round-01/self-check):** фактический резолв `spring-framework` = **7.0.6**, `camunda-engine-spring-6` тянет `spring-context`/`spring-beans`/`spring-tx` = 7.0.6; бинарная совместимость подтверждена эмпирически — smoke `EngineApplicationTests.contextLoads` стартует контекст и создаёт движок `taskEngine`. Риск снят для текущей сборки; при смене версии — перепроверить. |
| **Jackson 3.1 (engine, Boot 4.0) vs 3.2 (остальные, Boot 4.2)** | Если какой-то артефакт с Jackson попадёт в общий classpath — конфликт десериализации | Общего classpath между модулями нет (ADR-004); в `process-engine` Jackson 3.1.x (из переопределённой BOM 4.0.4 — DEC-015). Сериализация `Instant` в 3.1 — см. строку ниже. Проверяется `dependency:tree` и сборкой. |
| **`spring-boot-maven-plugin` (repackage) версии 4.2.0** (из `pluginManagement` родителя) применяется к приложению 4.0.x | Возможна несовместимость репака Boot-приложения 4.0.x | Если `repackage`/запуск jar не поднимает контекст — явно зафиксировать `<version>4.0.4</version>` у плагина в `process-engine/pom.xml` (риск, проверяется T-01/T-08). |
| **Сбой ручной конфигурации движка (standalone)**: неверные бины `SpringProcessEngineConfiguration`, потеря интеграции в Spring-транзакции | Движок не поднимается / не участвует в транзакциях сервиса | Конфигурация в `config/ProcessEngineConfig` строго по §4.1 (DataSource/TransactionManager явно, `buildProcessEngine`, регистрация service-бинов); smoke-тест AC-02 (T-02) + unit/IT; расхождения — вопрос менеджеру. |
| **Потеря/идемпотентность событий при откате транзакции** (слушатель публикует «в потоке» движка) | Событие может «улететь» при откате после слушателя | ADR-002: принимаем «в потоке» (простой сценарий, без ролбэков после узла); outbox/Transactional Outbox — **вне scope**; в IT — только happy-path. |
| `taskId` недоступен на «входе» узла (в `start` user-task задача ещё не создана; для service-task задачи нет вовсе) | На node-уровне нельзя достоверно получить `taskId` (Q-DEV-02) | **Ревизия 6 (DEC-018):** перешли на **гибрид** — **не-null `taskId` гарантируется на task-уровне** (`TaskListener` create/complete → TASK_CREATED/TASK_COMPLETED), а node-уровень (`STARTED`/`COMPLETED`) несёт `taskId = null` всегда. **DEC-012 пересмотрен** (не-null `taskId` теперь в task-событиях, а не в STARTED). Закреплено в §9.1–9.2, §10, §12.1–12.2. Корреляция — `processInstanceId`+`taskDefinitionKey`+`subject` (стабильны на обоих уровнях). |
| **4 события на user-task** (node STARTED/COMPLETED + task TASK_CREATED/TASK_COMPLETED) — потребитель может счесть избыточным/дублирующим | Путаница у потребителя, двойной счёт событий «входа/выхода» | **Задокументировано (DEC-018, §9.1.1):** это заданная двухуровневая модель, а не дубль — node (переход узла) и task (жизненный цикл ресурса `Task`) отражают разные факты. Разделение — по `data.eventType`/`type`; корреляция — `processInstanceId`+`taskDefinitionKey`+`subject`. IT (§12.2) ожидает ровно 4 события в фиксированном порядке. |
| `camunda:taskListener` (`create`/`complete`) применим **только к user/external-task**; для service-task не сработает | Для service-узла no TASK_*-события (только node STARTED/COMPLETED) | Это **ожидаемо** (FR-04 покрывается node-уровнем); для добавления service-узла в BPMN дополнительных слушателей не требуется — TASK_* просто не публикуются. Зафиксировано в §9.1.1; unit-test на node-слушатель для service не зависит от task-уровня. |
| Каталог `bpmn/sample-process.bpmn` не попадает под деплой | `sampleProcess` не задеплоен → 404 на `POST .../start` и нет событий | `config/EngineDeployer` деплоит явно (`addClasspathResource("bpmn/sample-process.bpmn")`, `enableDuplicateFiltering`, §4.3); IT AC-06 проверяет 202 + запуск, smoke AC-02 — движок поднялся. |
| Порт 8082 занят | Не влияет на сборку (AC без ручного запуска) | `SERVER_PORT` (§11.1) |
| Camunda 7 CE после 7.24 больше не развивается (EOL); поддержка Boot 4.0 — фиксированная версия; далее — апрель 2027 | Долгосрочная зависимость от замороженного C7 | Задокументировано в ADR-001; путь миграции — Camunda 8/CIB seven 3.1 или апгрейд до Boot-поддерживаемого окружения (отдельное решение). |
| Jackson 3 (`tools.jackson`) сериализация `Instant` в CloudEvents (в т.ч. Jackson 3.1 в `process-engine`) | Формат времени отличается от ISO-8601 `Z` | В `CloudEvent`/`TaskEventPayload` поля `Instant`; Jackson 3 c `JavaTimeModule` + запись `Z` (настройка `spring.jackson`/`@JsonFormat`, как ADR-003 TASK-002); unit/IT проверяют ISO-8601 UTC. |

## 17. Открытые вопросы (см. `questions-to-manager.md`)

- **Q-ARCH-01** → **ЗАКРЫТ (DEC-010)**: понижение `process-engine` до Boot 4.0.x / Jackson 3.1.x.
- **Q-ARCH-02** → **ЗАКРЫТ (DEC-011)**: `POST .../start` → **202**.
- **Q-ARCH-03** → **ЗАКРЫТ (DEC-012)**, далее **пересмотрен DEC-018**: `data.taskId`
  **по новой двухуровневой семантике** — node-уровень (`STARTED`/`COMPLETED`): `null`;
  task-уровень (`TASK_CREATED`/`TASK_COMPLETED`): **не-null**. См. §9.2.
- **Q-ARCH-04** → **ЗАКРЫТ (DEC-013, правка пользователя)**: события переименованы
  **ENTERED → STARTED**, **EXITED → COMPLETED**; `type` = `net.tyt.process.task.started`
  / `.completed` (префикс `net.tyt` — **правка DEC-014**, ревизия 4); `data.eventType` =
  `STARTED` | `COMPLETED` (внесено в ревизию 3). **В ревизии 6 расширено (DEC-018):**
  добавлены `TASK_CREATED`/`TASK_COMPLETED`.
- **Q-ARCH-05** → **ЗАКРЫТ (DEC-014)**: префикс `type` — `net.tyt.process.task`.
- **Q-DEV-01** → **ЗАКРЫТ (DEC-015)**: BOM-понижение — `spring-boot-dependencies:4.0.4`.
- **Q-DEV-02** → **ЗАКРЫТ (DEC-016)**: Ловим `tools.jackson.core.JacksonException`.

- **Q-ARCH-06** → **ЗАКРЫТ (round-01, проверка фактом)**: совместимость
  `camunda-engine-spring-6` (линия Spring Framework 6) ↔ **Spring-линия Boot 4.0.x
  (Spring Framework 7.0.x)**. Фактический резолв `spring-framework` = **7.0.6**,
  `camunda-engine-spring-6` тянет `spring-context`/`spring-beans`/`spring-tx` = 7.0.6;
  бинарная совместимость подтверждена эмпирически — smoke
  `EngineApplicationTests.contextLoads` стартует контекст и создаёт движок `taskEngine`.
  Риск снят для текущей сборки; при смене версии — перепроверить.
- **Q-ARCH-07** → **ЗАКРЫТ (DEC-018)**: конфликт ADR-002 ↔ DEC-012 (`data.taskId` в
  STARTED через `ExecutionListener start` недоступен) разрешён **гибридом (вариант C)** +
  расширением списка событий. См. §9.1.

**Открытый вопрос менеджеру — Q-ARCH-08** (контекст и варианты — в
`questions-to-manager.md`): **уточнение имён-суффиксов `type`/`data.eventType` для
task-уровневых событий.** Дизайн принял **рекомендацию** `type` =
`net.tyt.process.task.task-created` / `net.tyt.process.task.task-completed`,
`eventType` = `TASK_CREATED` / `TASK_COMPLETED` (см. §9.2, «Обоснование имён»).
Альтернатива (более короткие `.created`/`.completed`) отклонена из-за коллизии
`.completed` с node-событием. Вопрос — подтверждение/альтернативный выбор имени
(контракт `type` — зона согласования пользователя, как DEC-013/014). **Влияние при
изменении имени — только суффикс/`eventType` + тексты AC-05/ADR-002/tasks; механика
гибрида не меняется.**
