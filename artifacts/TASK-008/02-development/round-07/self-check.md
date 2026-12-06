# Self-check: TASK-008 — 02-development, round-07 (диагностика `mvn clean install`)

## Окружение

- JAVA_HOME=`/home/.devtools/java/jdk-21.0.5` (Java 21.0.5 LTS — как в проекте).
- `./mvnw` → Apache Maven 3.9.16 (wrapper); `mvn` → Apache Maven 3.8.8.
- Docker: **UP** (доступен, Jib может строить образы).

## Команды и результат

| Команда | Результат |
|---|---|
| `./mvnw -B clean install` (корень) | **BUILD FAILURE** — падает только IT тест тестировщика: `TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState:129 expected: 4L but was: 3L` (мент `-rf :process-model`). UI, gateway — SUCCESS; `process-engine` — SKIPPED (остановлено падением `process-model`). |
| `./mvnw -B clean verify` (корень) | **BUILD FAILURE** — тот же IT-тест (та же ошибка). Подтверждает: проблема НЕ на фазе `install`, а в `verify`-IT. |
| `./mvnw -B verify` (корень, без clean) — прогон №1 | **BUILD SUCCESS** (process-ui 26с, gateway, model unit 54+IT 54, engine unit 53+IT 15). |
| `./mvnw -B verify` (корень, без clean) — прогон №2 | **BUILD FAILURE** — тот же флейки-тест. |
| `mvn -B clean install` (корень, Maven 3.8.8, как у пользователя) | **BUILD SUCCESS** (флейки-тест в этот раз прошёл). |
| `./mvnw -B clean install -DskipITs` (корень) | **BUILD SUCCESS** — все 5 модулей: `process-parent`, `process-ui` (npm/бандл), `process-gateway` (Jib `dockerBuild` на `install`), `process-model` (Jib), `process-engine` (Jib). Итог: **зона разработчика полностью зелёная**, все фазы `install`/плагины работают. |

## Вывод

1. **Гипотезы менеджера (фаза `install`/плагины/порядок модулей) — НЕ подтвердились.**
   Единственное отличие `install` от `verify` — фаза `install` (Jib-образы) и установка модулей
   в локальный repo; обе отработали корректно (`clean install -DskipITs` → SUCCESS).
2. **Первопричина** — нестабильный (флейки) IT-тест тестировщика
   `TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState`: race condition —
   ждёт метку состояния, одинаковую для всех 3 демо-событий, и возвращается после первого
   события, но затем проверяет `seq == 4` → `expected 4 but was 2/3`.
3. **Основной код разработчика корректен** (демо-цепочка обрабатывается, все события
   применяются). Изменения в `pom.xml`/main — **не требуются**.

## Покрытие

- Unit-тесты разработчика: `process-model` 69 шт. и `process-engine` 53 шт. — **без изменений,
  зелёные** (результат round-06).
- IT-тесты: падение только в 1 флейки-тесте `TaskEventConsumerIT` (зона тестировщика).

## Известные ограничения

- Флейки-тест находится в `*IT.java` — **зона тестировщика**, я его не изменял (запрещено).
  Пока тестировщик не устранит race condition, `clean install`/`clean verify` из корня
  **нестабильны** (могут пройти или упасть). Это **не** дефект основного кода.
- Диагностика проведена на локальной машине (Docker доступен). На CI без Docker Jib
  `dockerBuild` на фазе `install` потребовал бы `-Djib.docker.skip=true` — вне рамок этого
  раунда (в задачах этого проекта Docker-окружение предусмотрено).

## Заключение

Зона разработчика (`process-engine`, `process-model`, `process-ui`, `process-gateway`,
`pom.xml`) — **зелёная**. Несборка `mvn clean install` вызвана **флейки-IT-тестом
тестировщика** (`TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState`).
Исправление — в зоне тестировщика; я его не выполнял. Вердикт — **BLOCKED** (блокируется
зональным дефектом теста, а не работой разработчика).
