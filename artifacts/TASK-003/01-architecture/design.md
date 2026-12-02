# Design: TASK-003 — модуль process-engine: встроенный Camunda 7 + CloudEvents-события в Kafka при входе/выходе из task-узла

- Роль: architect
- Раунд: 01
- Ревизия: 1 (2026-12-02)
- Входы: `00-intake/requirements.md` (FR-01..FR-06, AC-01..AC-06, NFR-01..NFR-06),
  `00-intake/decisions.md` (DEC-001..DEC-009),
  `00-intake/questions.md` (Q-MGR-01..05),
  `artifacts/TASK-001/01-architecture/design.md` (конвенции проекта, ADR-003/005 Boot 4.x),
  `artifacts/TASK-002/01-architecture/design.md` (ревизия 3 — эталон схемы пакетов/
  конвенций Spring Boot-сервиса: `@ConfigurationProperties`, DI конструктором,
  `ApiError`/`@RestControllerAdvice`, конвенция импортов),
  корневой `pom.xml`, `process-engine/pom.xml`, `AGENTS.md`,
  `references/stacks/java-spring.md`
- Статус: READY_FOR_DEVELOPMENT (см. `step.json`)

---

## 0. Ключевые факты по совместимости Camunda ↔ Spring Boot 4.2.0 (проверено 2026-12-02)

Это сердце задачи. Ниже — проверенные по официальным источникам факты,
на которых строится архитектурное решение (ADR-001).

| Факт | Источник | Дата достоверности |
|---|---|---|
| `camunda-bpm-spring-boot-starter` (Camunda 7) — последний **community** релиз `7.24.0` (мир выложен на Maven Central; `7.24.1` — последний из ветки). | Maven Central (`org.camunda.bpm.springboot`), форум Camunda | 2026-12 |
| Camunda 7.24 LTS официально поддерживает **Spring Boot 3.5** и (после Environment Update Release, апрель 2026) **Spring Boot 4.0**. | docs.camunda.org/enterprise/announcement | 2026-12 |
| **Поддержка Spring Boot 4.2 — только в «Environment Update Release – April 2027»** (план; на 2026-12-02 недоступно). | docs.camunda.org/enterprise/announcement | 2026-12 |
| Community-форк CIB seven (полностью совместим с Camunda 7): версия 3.0.0 поддерживает **Spring Boot 4.1 + Jackson 3.1.x**; прямо сказано «Spring Boot 4.2 и Jackson 3.2 не поддерживаются CIB seven 3.0… поддержка запланирована в 3.1». | docs.cibseven.org — Spring Boot Version Compatibility | 2026-12 |
| Camunda 8/Zeebe (`io.camunda`, `camunda-spring-boot-4-starter` 8.10) — **распределённый** движок, не встраивается в jar (Q-MGR-01 выбрал вариант A — встроенный; вариант B отклонён). | docs.camunda.io | 2026-12 |

**Вывод:** встроенный стартер `camunda-bpm-spring-boot-starter` версии 7.24.x
**несовместим** с требуемым по DEC-001/AC-01 Spring Boot **4.2.0** (официальная
поддержка 4.2 — только с апреля 2027). Использовать его напрямую = принудительно
тащить Boot 4.0.x / Jackson 3.1.x в модуль, что ломает NFR-02 (Boot 4.2.0) и
становится источником конфликтов с остальным реактором.

Решение: **standalone (не-spring-boot-starter) интеграция движка Camunda 7.24**
непосредственно ядром `camunda-engine` + `camunda-engine-spring`
(Spring Framework 7, а не Boot-автоконфигурация). Ядро Camunda — обычная
библиотека, не привязанная к версии Boot; единственная Boot-привязка была именно
в автоконфигурации стартера. Это сохраняет модуль на Boot 4.2.0 (NFR-02/AC-01).
Полное обоснование, варианты и fallback — ADR-001.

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
JSON-стек — **Jackson 3** (`tools.jackson`).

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
- встроенный движок Camunda 7.24 (ядро + Spring-интеграция) с собственным
  H2-хранилищем схемы движка;
- минимальный `.bpmn` (один user-task) и его автодеплой при старте;
- механизм публикации ENTERED/EXITED как CloudEvents-сообщений в топик `task-events`;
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
- Camunda Cockpit/Tasklist Webapp, Camunda REST API (`camunda-bpm-spring-boot-starter-rest`),
  Camunda-консоль — не подключаем (минимальный движок);
- миграции схемы движка (Camunda сам создаёт схему через `databaseSchemaUpdate`).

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
├── EngineProperties.java           # @ConfigurationProperties("process-engine")
├── config/
│   ├── ProcessEngineConfig.java    # @Configuration: bean ProcessEngine (SpringProcessEngineConfiguration)
│   └── EngineDeployer.java         # ApplicationRunner: автодеплой *.bpmn из classpath:/bpmn/**
├── controller/
│   └── ProcessController.java      # POST /api/v1/processes/{processKey}/start (§7)
├── service/
│   ├── ProcessService.java         # запуск процесса (RuntimeService)
│   └── TaskEventPublisher.java     # интерфейс (ENTERED/EXITED) — публикация CloudEvents
├── event/
│   ├── TaskEvent.java              # enum {ENTERED, EXITED}
│   ├── TaskEventPayload.java       # record: processInstanceId, taskId, taskDefinitionKey, eventType, timestamp
│   └── CloudEvent.java             # record CloudEvents-обёртки (specversion,id,source,type,subject,time,datacontenttype,data)
├── listener/
│   └── TaskEventPublishingListener.java  # implements ExecutionListener; start→ENTERED, end→EXITED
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

Замечание (аудит скелета, аналогично TASK-002 ревизия 3): `ModuleInfo.java` и
`ModuleInfoTest.java` (скелет TASK-001) **удаляются** — идентификатор модуля в
логике движка не используется (T-08). `service/package-info.java` (плейсхолдер)
заменяется реальным `service/`.

### 3.3 Зависимости модуля (все версии — из BOM/без явного `<version>`)

| Зависимость | scope | Назначение |
|---|---|---|
| `org.springframework.boot:spring-boot-starter-webmvc` | compile | REST API (MVC/Tomcat; Boot 4 — ADR-003 TASK-001) |
| `org.springframework.boot:spring-boot-starter-jdbc` | compile | `DataSource` (H2) + `PlatformTransactionManager` для движка Camunda |
| `org.springframework.boot:spring-boot-starter-validation` | compile | Bean Validation (`@Valid`, `@NotBlank`) |
| `org.springframework.boot:spring-boot-starter-actuator` | compile | health/info (наблюдаемость, §11) |
| `org.camunda.bpm:camunda-engine:7.24.0` | compile | ядро движка Camunda 7 (WorkflowEngine; версия явно, не из BOM) |
| `org.camunda.bpm.spring:camunda-engine-spring:7.24.0` | compile | Spring Framework-интеграция (`SpringProcessEngineConfiguration`) — **не** Boot-стартер (ADR-001) |
| `com.h2database:h2` | runtime | файловое хранилище движка (ход/история Camunda, §6) |
| `org.springframework.kafka:spring-kafka` | compile | `KafkaTemplate`, автоконфигурация Boot (продюсер, §8) |
| `org.springframework.kafka:spring-kafka-test` | test | `@EmbeddedKafka`/`@EmbeddedKafkaBroker` (NFR-03) |
| `org.springframework.boot:spring-boot-starter-test` | test | JUnit 5 + AssertJ + Mockito |

> Версия Camunda задана явно (`7.24.0`) — в BOM проекта её нет (это не Spring/Cloud
> артефакт). Фиксируем как `camunda.version` в `<properties>` модульного pom.
> `camunda-engine-spring` транзитивно тянет `org.springframework:spring-context` /
> `spring-tx` — версии приводятся к 4.2.0-линии через parent (managed by Boot 4.2.0).

`spring-boot-maven-plugin` (execution `repackage` уже в pluginManagement
starter-parent — не дублируем, как TASK-002 §3).

## 4. Встроенный движок Camunda 7 (ADR-001, FR-01, AC-02)

### 4.1 Standalone-интеграция вместо Boot-стартера

Из §0: Boot-стартер несовместим с Boot 4.2.0. Берём ядро Camunda и его
**Spring Framework-интеграцию** (`camunda-engine-spring`), конфигурируя
`ProcessEngine` вручную как Spring-бин. Это единственный на 2026-12-02 способ
держать `process-engine` на Boot 4.2.0 с полноценным встроенным движком Camunda 7.

### 4.2 Конфигурация движка (фрагмент `config/ProcessEngineConfig.java`)

```java
package net.tyt.process.engine.config;

import net.tyt.process.engine.EngineProperties;
import org.camunda.bpm.engine.ProcessEngine;
import org.camunda.bpm.engine.spring.SpringProcessEngineConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import javax.sql.DataSource;

@Configuration
public class ProcessEngineConfig {

    @Bean
    public ProcessEngine processEngine(DataSource dataSource,
                                       PlatformTransactionManager transactionManager,
                                       EngineProperties props) {
        SpringProcessEngineConfiguration cfg = new SpringProcessEngineConfiguration();
        cfg.setProcessEngineName(props.getEngine().getProcessEngineName()); // "taskEngine"
        cfg.setDataSource(dataSource);
        cfg.setTransactionManager(transactionManager);
        cfg.setDatabaseSchemaUpdate(props.getEngine().getDatabaseSchemaUpdate()); // "true"
        cfg.setJdbcMaxActiveConnections(props.getEngine().getJdbcMaxActiveConnections());
        cfg.setHistory(org.camunda.bpm.engine.ProcessEngineConfiguration.HISTORY_AUDIT);
        return cfg.buildProcessEngine();
    }
}
```

- `DataSource` и `PlatformTransactionManager` — стандартные бины `spring-boot-starter-jdbc`
  (H2 + `DataSourceTransactionManager`).
- `databaseSchemaUpdate=true` (из `EngineProperties`) — Camunda создаёт/обновляет
  собственную схему (таблицы `ACT_*`) при старте. Для локального/тестового H2 —
  корректно; для прод-БД — `false` + ручные миграции (вне scope).
- Транзакции движка управляются Spring `PlatformTransactionManager` (Camunda
  честно встраивается в Spring-транзакции через `SpringProcessEngineConfiguration`),
  что удовлетворяет NFR-06 («транзакции — на уровне сервиса, границы явные»).

### 4.3 Автодеплой `.bpmn` (фрагмент `config/EngineDeployer.java`)

```java
@Component
public class EngineDeployer implements ApplicationRunner {
    private final ProcessEngine processEngine;
    public EngineDeployer(ProcessEngine processEngine) { this.processEngine = processEngine; }

    @Override
    public void run(ApplicationArguments args) {
        RepositoryService rs = processEngine.getRepositoryService();
        if (rs.createProcessDefinitionQuery().processDefinitionKey("sampleProcess").count() == 0) {
            rs.createDeployment()
              .name("task-audit-events")
              .addClasspathResource("bpmn/sample-process.bpmn")
              .enableDuplicateFiltering(true)
              .deploy();
        }
    }
}
```

Деплой при старте (AC-02: движок поднимается; AC-06: запуск процесса из IT).

## 5. Минимальный BPMN (`src/main/resources/bpmn/sample-process.bpmn`)

Процесс с ключом `sampleProcess`, одним **userTask** `sampleTask`
(FR-04 — task-узел). На узле — **execution listener** `start` и `end`, ссылающиеся
на Spring-бин `taskEventPublishingListener` (см. §9). Ниже — значимые фрагменты
полностью корректного BPMN 2.0 XML (без сокращений тегов):

```xml
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
             xmlns:camunda="http://camunda.org/schema/1.0/bpmn"
             targetNamespace="http://net.tyt.process/bpmn">
  <process id="sampleProcess" name="Sample process (task event audit)" isExecutable="true">
    <startEvent id="startEvent" name="Start"/>
    <sequenceFlow id="flow1" sourceRef="startEvent" targetRef="sampleTask"/>
    <userTask id="sampleTask" name="Sample user task" camunda:assignee="demo">
      <extensionElements>
        <camunda:executionListener event="start" delegateExpression="${taskEventPublishingListener}"/>
        <camunda:executionListener event="end"   delegateExpression="${taskEventPublishingListener}"/>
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

## 6. Хранилище движка (H2) и транзакционные границы

- Приложение: `jdbc:h2:file:./data/h2/engine;DB_CLOSE_DELAY=-1` (файловый H2,
  как в process-model, §10.1). Каталог `./data/h2` создаётся H2 автоматически.
  `data/` уже в корневом `.gitignore` (DEC-008 TASK-002).
- Тесты: **in-memory** `jdbc:h2:mem:engine-<random>;DB_CLOSE_DELAY=-1`
  (см. §11.2) — движку не нужна персистентность между запусками в тестах;
  требование NFR-03 касается Kafka (без внешнего брокера), для БД in-memory
  достаточно и не создаёт мусор на машине разработчика.
- Консоль H2 не включается.
- Camunda-схема (`ACT_*`) создаётся движком при старте (`databaseSchemaUpdate=true`);
  это **не** миграции приложения (не через `ddl-auto` JPA — JPA в engine не
  подключаем, только `spring-boot-starter-jdbc`).
- Транзакционные границы: запуск процесса и прохождение task-узла выполняются
  в транзакции Spring, управляемой `PlatformTransactionManager`; слушатель
  публикует событие **в рамках потока выполнения движка** (см. §9 про
  опасность потери события при откате — решение в ADR-002).

## 7. REST-контракт (порт 8082) — запуск процесса

Базовый путь: `/api/v1/processes`. Сервер: Tomcat (MVC). Формат — JSON (UTF-8).

| # | Метод | Путь | Описание | Успех | Ошибки |
|---|---|---|---|---|---|
| 1 | POST | `/api/v1/processes/{processKey}/start` | Запустить процесс по ключу (деклой `.bpmn` §5). `processKey` — путь (напр. `sampleProcess`) | **202** `Accepted`, тело `StartProcessResponse` (`processInstanceId`) | 400 (пустой/null `processKey`), 404 (процесс не найден), 500 |

Код ответа — **202 Accepted** (`processInstanceId` в теле): запуск процесса —
событие «принято к исполнению», продолжение выполнения двигается движком
(потенциально асинхронно, напр. job executor). Альтернатива `200` отражена в
ADR-005 (вопрос менеджеру Q-ARCH-02). Данное решение закрепляет контракт.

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

- Стартер: `spring-kafka` (без отдельного `spring-boot-starter-kafka` — его нет;
  Boot 4.x автоконфигурирует Kafka при наличии `spring-kafka` и настроек
  `spring.kafka.*`). Формируются бины `ProducerFactory`/`KafkaTemplate`.
- Топик `task-events` (DEC-005), ключ сообщения — `processInstanceId`
  (для сохранения порядка событий одной задачи; см. ADR-003).
- Сериализация ключа/значения — `StringSerializer` (мы публикуем готовый
  JSON-массив CloudEvents как строку). Продюсер — `KafkaTemplate<String, String>`.
- Включение автоконфигурации подтверждается на старте контекста (smoke-тест
  T-07/E); `KafkaTemplate` создаётся **лениво**, подключение к брокеру при
  старте не требуется — smoke-тест обходится без брокера (NFR-03).

`kafka/KafkaTaskEventPublisher.java` (фрагмент):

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
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Не удалось сериализовать CloudEvent", e);
        }
    }
}
```

## 9. Модель событий и механизм публикации (ADR-002, FR-02/03/04)

### 9.1 Механизм — ExecutionListener (`start`/`end`) на task-узле

Выбран **`ExecutionListener`** (BPMN `camunda:executionListener` с events
`start` и `end`) на элементе task-узла (§5). Причина — FR-04 требует покрыть обе
категории task-узлов (user **и service**):

- **TaskListener** (`create`/`complete`) работает **только** для user/external
  tasks — **не покрывает service task**. Отклонён.
- **BPMN event-подписка/граничные события** — сложнее, семантика «enter/exit»
  выражается менее естественно, риск дублирования. Отклонён.
- **ExecutionListener `start`** = вход в узел (ENTERED), **`end`** = завершение
  узла (EXITED). Покрывает и user, и service task; семантика точно совпадает
  с DEC-004 («вход = старт узла», «выход = завершение»). **Принят.**

Слушатель — один Spring-бин `taskEventPublishingListener`, регистрируемый
через `delegateExpression` (избегаем `class`+`new` — потребовал бы ручного
DI; `delegateExpression` даёт Spring-бин с инжекцией, NFR-06).

### 9.2 Контракт CloudEvents v1.0.1 (DEC-008/009 → `event/CloudEvent.java`)

Медиа-тип сообщения — **`application/cloudevents+json`** (CloudEvents JSON-binding,
FR-03/AC-05). В Kafka передаём **structured**-представление (все атрибуты —
полями JSON), ибо это единственный полностью детерминированный способ
удовлетворить AC-05 (проверка полей `specversion`,`id`,`source`,`type`...).

Пример сообщения в топик `task-events` (вход):

```json
{
  "specversion": "1.0",
  "id": "7c9e6679-7425-40de-944b-e07fc1f90ae7",
  "source": "process-engine",
  "type": "com.tyt.process.task.entered",
  "subject": "01a2b3c4-...-uuid:sampleTask",
  "time": "2026-12-02T10:15:30.123Z",
  "datacontenttype": "application/json",
  "data": {
    "processInstanceId": "01a2b3c4-...-uuid",
    "taskId": "5c8e...-uuid",
    "taskDefinitionKey": "sampleTask",
    "eventType": "ENTERED",
    "timestamp": "2026-12-02T10:15:30.123Z"
  }
}
```

| Атрибут | Источник | Значение |
|---|---|---|
| `specversion` | DEC-008 | `"1.0"` |
| `id` | DEC-008 | `UUID.randomUUID()` |
| `source` | DEC-009 | `process-engine` (из `EngineProperties.kafka.source`) |
| `type` | DEC-008 | `com.tyt.process.task.entered` / `com.tyt.process.task.exited` (из `EngineProperties.kafka.typePrefix`) |
| `subject` | DEC-009 | `processInstanceId:taskDefinitionKey` |
| `time` | с | `Instant` ISO-8601 UTC (вход: момент узла) |
| `datacontenttype` | DEC-008 | `application/json` |
| `data` | DEC-009 | `EventPayload`: `processInstanceId`, `taskId`, `taskDefinitionKey`, `eventType`, `timestamp` |

`taskId/processInstanceId/taskDefinitionKey` берутся из `DelegateExecution` в
слушателе; `taskId` для user-task — из `taskService`/`execution` (у исполнителя
`DelegateExecution` есть `getCurrentActivityId()` и `getProcessInstanceId()`;
идентификатор camunda-задачи определяем в слушателе `start` по
`processInstanceId` через `TaskService`; в слушателе `end` задача уже может быть
снята — тогда `taskId` = null/не требуется; детали — в unit-тестах). Для
минимального BPMN достаточно стабильных полей, перечисленных в AC-05.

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
            props.getKafka().getTypePrefix() + "." + event.typeSuffix(),   // entered / exited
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

`listener/TaskEventPublishingListener implements ExecutionListener`:

```java
@Component("taskEventPublishingListener")
public class TaskEventPublishingListener implements ExecutionListener {
    private final TaskEventPublisher publisher;

    @Override
    public void notify(DelegateExecution execution) {
        TaskEvent event = switch (execution.getEventName()) {
            case ExecutionListener.EVENTNAME_START -> TaskEvent.ENTERED;
            case ExecutionListener.EVENTNAME_END   -> TaskEvent.EXITED;
            default -> null;
        };
        if (event == null) return;
        TaskEventPayload payload = new TaskEventPayload(
            execution.getProcessInstanceId(),
            execution.getCurrentActivityId(),   // taskDefinitionKey
            execution.getCurrentActivityId(),   // (идентификация задачи; taskId — см. §9.2)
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
  engine:
    process-engine-name: taskEngine
    database-schema-update: true
    jdbc-max-active-connections: 10
  kafka:
    topic: task-events
    source: process-engine
    type-prefix: com.tyt.process.task

management:
  endpoints:
    web:
      exposure:
        include: health,info
```

`EngineProperties` (`@ConfigurationProperties("process-engine")`, в корневом
пакете, как TASK-002 ревизия 3): вложенные `Engine` и `Kafka` (соответствуют
yaml выше; значения по умолчанию заданы в коде). Россыпи `@Value` не используем
(NFR-06). Секретов нет (NFR-04). Переопределение при запуске — стандартные
переменные Boot (`SERVER_PORT`, `SPRING_KAFKA_BOOTSTRAP_SERVERS`,
`SPRING_DATASOURCE_URL`, `PROCESS_ENGINE_KAFKA_TOPIC`, ...).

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
  engine:
    database-schema-update: true
  kafka:
    topic: task-events
    source: process-engine
    type-prefix: com.tyt.process.task
```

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
| `CloudEventTest` | `CloudEvent.of(...)`: `specversion="1.0"`, `type` = `...entered`/`...exited`, `source="process-engine"`, `subject` = `pi:task`, `datacontenttype=application/json`, `id` — UUID; `data` зеркально (FR-03, AC-05). |
| `KafkaTaskEventPublisherTest` | mock `KafkaTemplate`: `send(topic, processInstanceId, json)`; json парсится обратно в CloudEvents-объект с нужными полями; `JsonProcessingException` → `IllegalStateException`. |
| `TaskEventPublishingListenerTest` | mock `DelegateExecution` (`getEventName`): `start` → publish(ENTERED), `end` → publish(EXITED), иные события → без публикации; `payload` содержит `processInstanceId`/`taskDefinitionKey`. |
| `ProcessServiceTest` | mock `RuntimeService`: возврат `processInstanceId`; `processKey` пустой → `IllegalArgumentException`; нет определения → `ProcessNotFoundException`. |
| `ProcessControllerTest` | MockMvc + mock `ProcessService`: `POST /.../start` → 202 + `processInstanceId`; пустой `processKey` → 400 (через `GlobalExceptionHandler`). |
| `EngineApplication` smoke (`EngineApplicationTests.contextLoads`) | `@SpringBootTest` + `@ActiveProfiles("test")` — контекст стартует, движок Camunda инициализируется (AC-02), `KafkaTemplate` создаётся без брокера (NFR-03). |

### 12.2 Интеграционные тесты (контракт для тестировщика, failsafe, `*IT.java`)

Механизмы (зона тестировщика): `@SpringBootTest(webEnvironment=RANDOM_PORT)` +
`@EmbeddedKafka(partitions=1, topics="task-events")`, тестовый профиль (§11.2),
`KafkaTestUtils`/`@EmbeddedKafkaBroker` для консумера. БД — in-memory H2.

Контракты сценариев:

- AC-03/AC-04/AC-05: старт процесса `POST /api/v1/processes/sampleProcess/start`
  → завершить user-task (`taskService.createTaskQuery().processInstanceId(pi).singleResult()`
  затем `taskService.complete(taskId)`); потребить из топика `task-events`:
  **два** сообщения — сначала `type=com.tyt.process.task.entered`
  (`eventType=ENTERED`), затем `type=com.tyt.process.task.exited`
  (`eventType=EXITED`); у каждого проверить CloudEvents-контракт AC-05
  (`specversion=1.0`, `id` — UUID, `source=process-engine`,
  `datacontenttype=application/json`, `data` содержит `processInstanceId`,
  `taskDefinitionKey`, `eventType`, `timestamp`) и неизменный `processInstanceId`
  в обоих (FR-02/03/04).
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
| NFR-02 (Java 21, Boot 4.2.0) | наследуется от `process-parent`; Camunda подключена standalone-ядром, не ломает Boot-версию (ADR-001) |
| NFR-03 (тесты без внешнего брокера) | Kafka — `@EmbeddedKafka` (spring-kafka-test); smoke-контекст — ленивый `KafkaTemplate` без брокера |
| NFR-04 (нет секретов) | пустой пароль локального H2; `data/` в `.gitignore`; лог без PII |
| NFR-05 (совместимость Camunda ↔ Boot 4.2.0 подтверждена) | **ADR-001**: выбор standalone-интеграции + версия 7.24.0 + fallback; smoke-тест AC-02 подтверждает старт движка |
| NFR-06 (правила стека) | DI конструктором, Bean Validation, `@ConfigurationProperties` (EngineProperties), транзакции на сервисе, `ApiError`/`@RestControllerAdvice`, без `@Value` |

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
| AC-01 | §13 (NFR-01) | T-08; финал — TESTING |
| AC-02 (движок стартует) | §4.2, §12.1 (smoke) | T-02, T-08 |
| AC-03 (событие на входе) | §9, §12.2 (IT) | T-03..T-06; IT — тестировщик |
| AC-04 (событие на выходе) | §9, §12.2 (IT) | T-03..T-06; IT — тестировщик |
| AC-05 (формат CloudEvents) | §9.2, §12.1–12.2 | T-06; IT — тестировщик |
| AC-06 (REST + сборка) | §7, §12.2 (IT) | T-07; IT — тестировщик |

## 15. ADR

| ADR | Тема |
|---|---|
| ADR-001 | Camunda 7: standalone-интеграция ядра (не Boot-стартер) из-за несовместимости с Boot 4.2.0; версия 7.24.0; fallback |
| ADR-002 | Механизм публикации — ExecutionListener (`start`/`end`) вместо TaskListener/BPMN-event |
| ADR-003 | Kafka-продюсер (KafkaTemplate, ключ=processInstanceId) + embedded-брокер для тестов (`@EmbeddedKafka`) |
| ADR-004 | Независимость `process-engine` от `process-model` (DEC-006) |
| ADR-005 | REST-контракт запуска процесса: `POST .../start`, 202 + `StartProcessResponse`, 400/404 |

## 16. Риски и снижение

| Риск | Влияние | Снижение |
|---|---|---|
| `camunda-engine-spring` 7.24.0 собран против Spring 6 (Boot 3.x/4.0); под Spring Framework 7 (Boot 4.2.0) возможны расхождения API (напр. в `PlatformTransactionManager`/`@Transactional`-интеграции) | Может не подняться движок в smoke/IT | ADR-001 фиксирует standalone + **fallback**: при несовместимости — (a) перевести `process-engine` на родителя `spring-boot-starter-parent:4.0.x` (нарушение NFR-02 — требует решения менеджера/пользователя, DEC), или (b) отложить/перейти на Camunda 8; smoke-тест AC-02 выявляет на первом же `verify`. При расхождении разработчик фиксирует вопрос в `questions-to-manager.md` (паттерн round-01 TASK-002). |
| Boot-стартер Camunda отвергнут — отклонение от буквы DEC-003 | Менеджер/пользователь могли ожидать именно starter | ADR-001 (обоснование проверенными фактами §0) + **Q-ARCH-01** менеджеру; fallback описан. Решение соответствует духу DEC-003 («иначе — подобрать схему с минимальными ограничениями»). |
| Idempотентность/потеря событий при откате транзакции (слушатель публикует «в потоке» движка) | Событие может «улететь» при откате после слушателя | ADR-002: в рамках первого раунда принимаем «в потоке» (простой сценарий, без ролбэков после узла); outbox/Transactional Outbox — **вне scope** (отмечено в ADR-002 как будущее); в IT — только happy-path. |
| `subject`/`taskId` в слушателе `end` могут быть недоступны (задача уже снята) | `data.taskId` может быть пуст в EXITED | Контракт AC-05 требует `taskId` — для минимального BPMN taskId в ENTERED гарантирован; в EXITED берём из исполнителя; если недоступен — `null` и фиксируется в unit/IT-контракте (решение — вопрос менеджеру Q-ARCH-03, если ИТ требует не-null). |
| Порт 8082 занят | Не влияет на сборку (AC без ручного запуска) | `SERVER_PORT` (§11.1) |
| Camunda 7 CE после 7.24 больше не развивается (EOL); поддержка 4.2 — апрель 2027, но точная версия патча неизвестна | Долгосрочная зависимость от замороженного C7 | Задокументировано в ADR-001; путь миграции — Camunda 8/CIB seven 3.1 или апгрейд до Boot-поддерживаемого окружения (отдельное решение); в scope — использование ядра 7.24 как библиотеки с фиксированной версией. |
| Jackson 3 (`tools.jackson`) сериализация `Instant` в CloudEvents | Формат времени отличается от ISO-8601 `Z` | В `CloudEvent`/`TaskEventPayload` поля `Instant`; Jackson 3 c `JavaTimeModule` + запись `Z` (настройка `spring.jackson`/`@JsonFormat`, как ADR-003 TASK-002); unit/IT проверяют ISO-8601 UTC. |

## 17. Открытые вопросы (см. `questions-to-manager.md`)

- **Q-ARCH-01**: подтверждение отклонения от DEC-003 (standalone вместо Boot-стартера).
- **Q-ARCH-02**: код ответа `start` — 202 (в design) vs 200; рекомендация 202.
- **Q-ARCH-03**: требование `data.taskId` не-null для события EXITED.
