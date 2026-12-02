# План разработки — TASK-003, round-02 (устранение блокеров TESTING round-01)

- Роль: developer
- Шаг: 02-development, round 02
- Раунд-обнаружения: TESTING round-01 (defects.md DEF-001, DEF-002; test-report.md FAIL)
- Причина раунда: `FAIL` (TESTING) → возврат в DEVELOPMENT (новый round-02)
- Дата: 2026-12-02

## Цель

Устранить два blocker-дефекта (DEF-001, DEF-002) в продакшн-коде `process-engine`
(НЕ в `*IT.java` и `src/test/resources/it/**`), чтобы интеграционные тесты
`ProcessLifecycleEventsIT` и `ProcessStartApiIT` стали зелёными:
- DEF-001 — версионный разнобой `kafka-clients`/`kafka-server` → embedded-брокер не стартует.
- DEF-002 — `delegateExpression="${taskEventPublishingListener}"` не резолвится в
  Spring-бин (standalone `SpringProcessEngineConfiguration`) → ENGINE-16004, процесс не
  доходит до task-узла, события не публикуются; плюс маскировка `ProcessEngineException`
  в 404 вместо реальной ошибки.

## Задачи (закрываемые в этом раунде)

Задачи `T-...` из tasks.md в этом раунде формально **не переоткрывались** — мы
закрываем дефекты, обнаруженные на шаге TESTING. Правки затрагивают уже
реализованные артефакты round-01:

| Что | Файл | Дефект |
|---|---|---|
| Зафиксировать версию `kafka-clients`/`kafka-server` на линии spring-kafka 4.0.4 | `process-engine/pom.xml` (свойство `<kafka.version>`) | DEF-001 |
| Подключить резолвер выражений Spring (`SpringExpressionManager`) в конфигурацию движка | `config/ProcessEngineConfig.java` | DEF-002 |
| Убрать маскировку `ProcessEngineException` → 404 в `ProcessService` | `service/ProcessService.java` | DEF-002 |
| Переосмыслить unit-тест `ProcessServiceTest` под отсутствие маскировки | `service/ProcessServiceTest.java` | DEF-002 |
| Оформить артефакты раунда | `artifacts/TASK-003/02-development/round-02/**` | — |

## Порядок

1. Зафиксировать `<kafka.version>` в `process-engine/pom.xml`; проверить `dependency:tree`.
2. Подключить `SpringExpressionManager` в `ProcessEngineConfig` (инъекция `ApplicationContext`).
3. Убрать маскировку в `ProcessService`; привести unit-тест в соответствие.
4. `./mvnw -B -pl process-engine verify` — судьба surefire (unit) и failsafe (IT).
5. `./mvnw -B verify` — корневая сборка (все 5 модулей).

## Почему шаг 1 — свойство, а не прямая зависимость

`spring-boot-starter-parent:4.2.0` (родитель) задаёт `<kafka.version>4.4.0</kafka.version>`,
и его (унаследованный) dependencyManagement управляет `kafka-clients`/`kafka-server`
через `${kafka.version}`. Импортированный в модульный `dependencyManagement` BOM
`spring-boot-dependencies:4.0.4` понижает `spring-boot-*/spring-kafka`, но **внешняя BOM
не импортирует свои `<properties>`** — поэтому свойство `${kafka.version}` остаётся
унаследованным (4.4.0) и перекрывает версию импортированного BOM. Устранение — явная
фиксация свойства `<kafka.version>` в `<properties>` модуля на согласованное значение.

## Ограничения

- НЕ правим `*IT.java` и `src/test/resources/it/**` (зона тестировщика).
- НЕ меняем `01-architecture/**` и `03-testing/**`.
- НЕ трогаем корневой `pom.xml`, другие модули.
- При конфликте дизайна/контракта, требующем архитектурного решения, — вопрос менеджеру
  (НЕ «чинить молча»).
