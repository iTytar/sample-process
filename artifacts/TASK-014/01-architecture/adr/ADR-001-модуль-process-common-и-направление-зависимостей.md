# ADR-001 — Новый Maven-модуль process-common и направление зависимостей

Статус: принято (round 1, 2026-12-22)
Основание: DEC-002, FR-04, FR-05

## Контекст

Общие контракты (CloudEvents-события `task-events`, формат ошибок `ApiError`,
исход вызова движка `EngineOutcome`) дублируются в `process-model` и
`process-engine` либо заперты в одном из модулей (`EngineOutcome` в
`process-model.client`). Модули model и engine друг от друга не зависят
(ADR-004 TASK-003: «модуль независим от process-model»), поэтому общие типы
вынужденно дублируются. Требуется один источник истины (DEC-002 — все общие
контракты).

## Варианты

- **A.** Новый jar-модуль `process-common` (parent `process-parent`), от него
  зависят `process-model` и `process-engine`; модель/движок друг от друга
  не зависят.
- **B.** Общие контракты оставить в `process-model`, engine зависит от model.
  Нарушает принятую модульную независимость (ADR-004 TASK-003), втягивает JPA/H2
  в classpath движка.
- **C.** Дубли оставить как есть, договориться по контракту. Противоречит DEC-002
  и FR-05 (дубли удалены).

## Решение

Вариант **A**:

- `process-common` — `packaging=jar`, parent `process-parent` (0.0.1-SNAPSHOT),
  корневой пакет `net.tyt.process.common`, подпакеты `api`, `event`, `engine`.
- Зависимости: только `com.fasterxml.jackson.core:jackson-annotations`
  (версия из BOM root) + `spring-boot-starter-test` (test). Без Spring/JPA/Kafka —
  модуль — чистые контракты (NFR-04).
- Без `spring-boot-maven-plugin` (нет main-класса) и без активации Jib
  (`skip=true` по дефолту из root `pluginManagement`).
- В root `pom.xml` модуль добавляется первым в `<modules>` (reactor-порядок
  не критичен, но читаемо): `process-common, process-gateway, process-ui,
  process-model, process-engine`.
- `process-model` и `process-engine` получают зависимость `net.tyt.process:
  process-common:${project.version}` (scope compile). `process-gateway`
  зависимость не получает (общие контракты не использует).

## Последствия

+ Один источник общих контрактов; дубли удаляются (FR-05).
+ Направление зависимостей acyclic и совпадает с текущей архитектурой.
− Ещё один модуль в сборке (минимально: 4 класса, 3 секунды reactor-времени).
− Версионный разнобой Jackson между model (Boot 4.2.0) и engine (Boot 4.0.4):
  `jackson-annotations` разрешается BOM-ом потребителя; аннотационный API
  (`@JsonInclude`) стабилен в Jackson 3.x — риск принят (design.md R3).
+ Процесс: модуль собирается первым; его unit-тесты идут в reactor
  (`mvn -B verify`).
