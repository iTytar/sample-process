# Вопросы менеджеру: TASK-002, 02-development, round-01

Оба вопроса — **не блокирующие**: реализация завершена, сборка зелёная,
фиксация — в `changes.md` и в коде. Прошу подтвердить решения при review
(и при необходимости поправить design.md/TASK-003+ материалы).

### Q-DEV-01
- Контекст: design.md §3.1 включает зависимость `org.flywaydb:flyway-database-h2`
  (runtime, «поддержка H2 в Flyway 10+ (обязательна)»). В reality этого
  артефакта **нет в Maven Central**: `maven-metadata.xml` → 404; в каталоге
  `org/flywaydb/` (проверено 2026-12-01) нет `flyway-database-h2` для ни
  одной версии. Поддержка H2 в Flyway 12.11.0 (версия `flyway-core` из BOM
  Boot 4.2.0) **входит в `flyway-core`** — проверено содержимым jar
  (`org/flywaydb/core/internal/database/h2/*.class` внутри
  `flyway-core-12.11.0.jar`).
- Почему блокирует: не блокирует. Зависимость исключена из `pom.xml`;
  миграции Flyway по H2 работают (проверено smoke-запуском, self-check.md
  раздел 6: `Migrating schema ... to version 1`).
- Варианты: A) подтвердить (использовано: `flyway-core` только, без
  `flyway-database-h2`); B) указать иной механизм.
- Рекомендация: A.

### Q-DEV-02
- Контекст: design.md §6.1 предполагает автоконфигурацию Flyway «по
  умолчанию при наличии flyway-core» (поведение Boot 3.x). В Spring Boot
  4.2.0 автоконфигурация Flyway вынесена в отдельный модуль
  `org.springframework.boot:spring-boot-flyway` (стартер
  `spring-boot-starter-flyway`): ни один из модулей `org.springframework.boot:4.2.0`
  в BOM-класспахе `process-model` не содержит `FlywayAutoConfiguration`
  (проверено по jar). Без модуля приложение не стартует:
  `SchemaManagementException: Schema validation: missing table [task]`
  (Flyway не запускался, таблицы не созданы) — фиксация в self-check.md
  раздел 6.1.
- Почему блокирует: не блокирует. Добавлен `spring-boot-starter-flyway`
  (версия из BOM Boot 4.2.0) в `process-model/pom.xml` — стандартный
  Boot-4-механизм того же дизайна (Flyway → миграции до валидации
  Hibernate). После фикса smoke-запуск прошёл: миграция применена,
  `ddl-auto: validate` пройден, все 5 эндпоинтов + actuator отвечают
  корректно (self-check.md раздел 6).
- Варианты: A) подтвердить стартер (использовано); B) bare-модуль
  `spring-boot-flyway` вместо стартера (функционально то же, стартер —
  канонический выбор Boot 4); C) ручной `Flyway`-бин в `@Configuration`
  (не рекомендуется: дублирует то, что даёт автоконфигурация).
- Рекомендация: A.

### Дополнительно (не вопрос — зафиксированные факты стека)
- Jackson 3.1.8 (из BOM 4.2.0): core-аннотации Jackson поставляются
  артефактом `com.fasterxml.jackson.core:jackson-annotations:2.21`, пакет —
  `com.fasterxml.jackson.annotation` (не `tools.jackson.annotation` — такого
  пакета на classpath нет; проверено `dependency:list` и содержимым jar).
  В `ApiError` использован `com.fasterxml.jackson.annotation.JsonInclude`.
  Семантика совпадает; решений не требует.
