# Requirements: TASK-001

## Цель

Создать структуру многомодульного Maven-проекта в корне репозитория `sample-process`
с четырьмя модулями: `process-gateway`, `process-ui`, `process-model`, `process-engine`.

## Контекст

- Проект сейчас пустой: только `.opencode/`, `AGENTS.md`, `opencode.jsonc`.
- Java-репозиторий отсутствует (git-репозиторий ещё не инициализирован).
- Кодовая база и существующие зависимости отсутствуют — структура создаётся с нуля.
- Стек по умолчанию (references/stacks/java-spring.md): Java 21, Maven 3.9+/wrapper, Spring Boot 3.x.

## Функциональные требования

- FR-01: В корне проекта создаётся родительский `pom.xml` (packaging `pom`) со списком модулей
  `process-gateway`, `process-ui`, `process-model`, `process-engine`.
- FR-02: Каждый модуль имеет собственный `pom.xml` и стандартное расположение
  `src/main/java`, `src/test/java`, `src/main/resources`.
- FR-03: Схема зависимостей между модулями (DEC-005): `process-model`,
  `process-engine`, `process-gateway` — взаимно независимые; единственная
  межмодульная зависимость — `process-gateway` → `process-ui`.
- FR-04: В каждом модуле создана базовая пакетная структура под будущий код
  (в соответствии с design.md).
- FR-05: Минимальный исполняемый каркас Spring Boot 4.2.0 в модулях-приложениях
  (по решению архитектора, зафиксированному в design.md); groupId —
  `net.tyt.process` (DEC-003). Пересмотр (DEC-010): `process-gateway` строится
  на Spring Cloud Gateway (реактивный WebFlux-стек), версия Spring Cloud —
  по ADR-006.

## Нефункциональные требования

- NFR-01: `mvn -B -DskipTests package` из корня проекта завершается успешно для всех модулей.
- NFR-02: `mvn -B verify` из корня проекта завершается успешно (unit-тесты).
- NFR-03: Java 21, Spring Boot 4.2.0 (DEC-004), Maven 3.9+ (или Maven Wrapper).
- NFR-04: Секреты и реальные данные в коде и конфигурации отсутствуют.
- NFR-05: Команды сборки выполняются из корня проекта.

## Критерии приёмки

- AC-01: `mvn -B -DskipTests package` из корня завершается `BUILD SUCCESS`
  и собирает все 4 модуля.
- AC-02: `mvn -B verify` из корня завершается `BUILD SUCCESS`.
- AC-03: Родительский `pom.xml` содержит ровно модули
  `process-gateway`, `process-ui`, `process-model`, `process-engine`
  (проверка: визуальная + `mvn -B -DskipTests validate`).
- AC-04: Схема зависимостей между модулями соответствует схеме из `design.md`
  (проверка: `mvn dependency:tree` + review архитектора).
- AC-05: В каждом модуле присутствует пакетная структура согласно `design.md`
  (проверка: review архитектора).

## Ограничения

- Ограничения по зонам записи ролей согласно AGENTS.md.
- Разработчик не пишет `*IT.java`; тестировщик не пишет `src/main`.
- `git push` запрещён.

## Вне scope

- Реализация бизнес-логики процессов (движок, API, UI-экраны) — только структура.
- Базы данных, миграции, инфраструктура (Docker/CI/CD) — если не требуется для сборки.
- Интеграционные E2E-сценарии сквозного функционала.

## Открытые вопросов

Все вопросы intake (Q-MGR-01 ... Q-MGR-06) закрыты; ответы зафиксированы в
`decisions.md` (DEC-002 ... DEC-007).
