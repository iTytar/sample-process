# Вопросы менеджеру — TASK-003, 01-architecture (round-01, ревизия 5)

Все вопросы Q-ARCH-01..05 **закрыты** решениями пользователя на
ARCHITECTURE_APPROVAL (итерации 1–3) и решением по БЛОКЕРУ (DEC-017). Новых
открытых вопросов — **один (Q-ARCH-06, проверка совместимости standalone-ядра ↔
Spring-линия Boot 4.0.x)**; он не блокирует проектирование (решение принято),
но требует проверки на первом же раунде разработки.

## Ответ менеджера (заполнил менеджер по ответам пользователя 2026-12-02)

- **Q-ARCH-01 → DEC-010**: подтверждена интеграция Camunda 7 с **понижением
  `process-engine` до Spring Boot 4.0.x / Jackson 3.1.x** (отклонение от NFR-02
  применительно к модулю); остальные модули остаются на 4.2.0. В ревизии 2 была
  выбрана интеграция через **Boot-стартер**; в ревизии 5 пересмотрена (см. ниже).
- **Q-ARCH-02 → DEC-011**: `POST /api/v1/processes/{processKey}/start` →
  **202 Accepted** (тело `StartProcessResponse`); 400/404.
- **Q-ARCH-03 → DEC-012**: `data.taskId` для события **COMPLETED допустим null**
  (задача может быть снята); для STARTED — гарантирован.
- **Q-ARCH-04 → DEC-013** (правка пользователя на согласовании ревизии 2):
  события переименованы — **ENTERED → STARTED**, **EXITED → COMPLETED**;
  `type` = `net.tyt.process.task.started` / `.completed`; `data.eventType` = `STARTED` | `COMPLETED`.
- **Q-ARCH-05 → DEC-014** (правка пользователя на согласовании ревизии 3):
  префикс события `type` исправлен **`com.tyt` → `net.tyt`**: `type` =
  **`net.tyt.process.task.started` / `.completed`**; `process-engine.kafka.type-prefix` =
  **`net.tyt.process.task`**.
- **Q-DEV-01 → DEC-015**: BOM-понижение — `spring-boot-dependencies:**4.0.4**`
  (корректный Jackson 3.1.x; `4.0.0` даёт 3.0.x).
- **Q-DEV-02 → DEC-016**: в `KafkaTaskEventPublisher` ловится
  `tools.jackson.core.JacksonException` (вместо удалённого в Jackson 3
  `JsonProcessingException`) → `IllegalStateException`.
- **Q-DEV-03 → DEC-017 (БЛОКЕР)**: интеграция Camunda 7 переведена на
  **standalone-ядро** — `camunda-engine` + `camunda-engine-spring-6` (7.24.0),
  ручная конфигурация через `SpringProcessEngineConfiguration` в `config/ProcessEngineConfig`;
  **Boot-стартер `camunda-bpm-spring-boot-starter` отменён** (автоконфигурация 7.24.0
  ссылается на `org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration` —
  класс, удалённый в Boot 4.0.x → контекст не стартует). Модуль остаётся на
  Boot 4.0.x / Jackson 3.1.x. **Пересмотр DEC-010/ADR-001 (вариант B → A).**

## Открытый вопрос к менеджеру — Q-ARCH-06 (проверка совместимости standalone-ядра ↔ Spring-линия Boot 4.0.x)

### Q-ARCH-06
- **Контекст:** DEC-017 переводит `process-engine` на **standalone-ядро**
  `camunda-engine` + `camunda-engine-spring-6` (7.24.0), сборку — на
  **Boot 4.0.x / Jackson 3.1.x** (DEC-010/DEC-015). `camunda-engine-spring-6`
  ориентировано на **Spring Framework 6**, тогда как Boot 4.0.x построен на
  **Spring Framework 7.0.x** (по аудиту `dependency:tree` из Q-DEV-03:
  `spring-framework` резолвится в 7.0.6). Потенциальная бинарная несовместимость
  Spring-интеграции ядра с базовой Spring-версией модуля.
- **Почему блокирует:** решение (standalone-ядро) уже принято (DEC-017) — проектирование
  не блокируется. Но если Spring-интеграция фактически несовместима, движок не
  поднимется (AC-02) и сломается весь контур (AC-03/04/05/06, NFR-05). Требуется
  проверка на фактическом `dependency:tree`/smoke в первом раунде разработки.
- **Варианты:**
  - A) Выровнять Spring-версии под `camunda-engine-spring-6` (выбрать линию Spring 6
    для модуля / исключить конфликтующие Spring-транзитивы) — проверить на `dependency:tree`.
  - B) `camunda-engine` + собственная Spring-инициализация **без**
    `camunda-engine-spring-6` (минимизировать Spring-код интеграции).
  - C) Иная интеграция/версия (например, CIB seven 3.x) — отдельное решение.
- **Рекомендация:** A (проверка/выравнивание Spring-версий) как первый шаг — он
  наименее инвазивен; при фактической несовместимости — B. Рекомендуется выполнить
  проверку в T-02 (`dependency:tree` + smoke `contextLoads`) и, при подтверждении
  проблемы, вернуться вопросом менеджеру (не «чинить молча»).
- **Влияние:** потенциально на `process-engine/pom.xml` (выравнивание Spring-версий),
  на `config/ProcessEngineConfig` (если откажемся от `camunda-engine-spring-6`),
  на фактическую совместимость в `mvn verify`; на наружные артефакты (design §0/§4/§16,
  ADR-001) — только при подтверждённой проблеме.
