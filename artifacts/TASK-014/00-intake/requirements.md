# TASK-014 — Требования (Intake)

## Цель

Внутренний рефакторинг Java-кода без изменения внешнего поведения:

1. Выделить JPA-слой модуля `process-model` в пакет `jpa`: сущности переименовать в `*Entity` и дать каждой конвертацию в/из доменной модели.
2. Переименовать пакет `net.tyt.process.model.dto` в `net.tyt.process.model.domain` — он становится доменной моделью.
3. Вынести общие (service) контракты в новый Maven-модуль `process-common` (минимум `EngineOutcome`, по DEC-002 — все общие контракты).

Источник: файл `TODO.md` (3 пункта) + ответы пользователя на вопросы intake (DEC-001..DEC-003).

## Контекст

- Мульти-модульный Maven-проект: `process-gateway`, `process-ui`, `process-model`, `process-engine`.
- Сейчас в `net.tyt.process.model.domain` лежат JPA-сущности `Task`, `TaskState`, `ProcessStep` (с `@Entity`) и enum `Urgency`; в `net.tyt.process.model.dto` — DTO `Task`, `TaskState`, `ProcessStep`, `TaskPage`, `TaskEntry`, `TaskProcessLink`, `ApiError`.
- `EngineOutcome` — в `net.tyt.process.model.client`. Типы `CloudEvent`, `TaskEventPayload`, `ApiError` дублируются в `process-model` и `process-engine`.
- Итоговое целевое состояние модуля `process-model`:
  - `domain` — доменная модель (нынешние классы `dto`);
  - `jpa` — персистентные сущности `TaskEntity`, `TaskStateEntity`, `ProcessStepEntity`;
  - общие контракты — в новом модуле `process-common`.

## Функциональные требования

- **FR-01.** Пакет `net.tyt.process.model.jpa` содержит JPA-сущности `TaskEntity`, `TaskStateEntity`, `ProcessStepEntity` с прежними JPA-аннотациями и маппингом полей (схема БД не меняется).
- **FR-02.** Каждая сущность `*Entity` имеет метод `toDomain()` (возврат соответствующего класса доменной модели) и статический фабричный метод `fromDomain(...)` (обратная конвертация). Точный набор/сигнатуры — по `design.md`.
- **FR-03.** Пакет `net.tyt.process.model.dto` удаляется; его классы (`Task`, `TaskState`, `ProcessStep`, `TaskPage`, `TaskEntry`, `TaskProcessLink` и др.) живут в `net.tyt.process.model.domain` без изменения структуры полей.
- **FR-04.** Новый Maven-модуль `process-common`, включён в root `pom.xml`, содержит `EngineOutcome` и остальные общие контракты из `design.md`.
- **FR-05.** Модули-потребители (`process-model`, `process-engine`, при необходимости `process-gateway`) зависят от `process-common`; дубли общих типов (например `CloudEvent`, `TaskEventPayload`, `ApiError`) удалены и заменяются одним классом из `process-common`.
- **FR-06.** Слои сервисов `process-model` используют доменные классы (`domain`) в публичных сигнатурах; конвертация entity↔domain происходит на границе (repository/service) через `toDomain()`/`fromDomain()`.
- **FR-07.** Enum `Urgency` и прочие общие для `domain`/`jpa` типы размещаются по `design.md` (рекомендация — `domain`), без потери совместимости с БД.

## Нефункциональные требования

- **NFR-01.** Внешние REST/Kafka API (пути, форматы JSON, имена полей, статусы кодов) не изменяются (DEC-003).
- **NFR-02.** Схема БД и миграции не изменяются.
- **NFR-03.** Сборка `mvn -B verify` зелёная; все существующие unit- и интеграционные тесты проходят (обновляются только импорты/имена пакетов).
- **NFR-04.** Не вводить новые внешние зависимости, кроме стандартных (Spring/JPA, уже используемые в проекте).
- **NFR-05.** Код `process-ui/**` не изменяется (UI-скоуп отсутствует).

## Критерии приёмки

- **AC-01.** Пакет `net.tyt.process.model.jpa` существует и содержит `TaskEntity`, `TaskStateEntity`, `ProcessStepEntity` с JPA-аннотациями; в пакете `net.tyt.process.model.domain` классов с `@Entity` нет.
- **AC-02.** У каждого `*Entity` есть `toDomain()` и обратная конвертация `fromDomain(...)`; round-trip `entity → domain → entity` сохраняет все поля (покрывается unit-тестами).
- **AC-03.** Пакет `net.tyt.process.model.dto` отсутствует; классы из него доступны в `net.tyt.process.model.domain`.
- **AC-04.** Модуль `process-common` существует, подключён в root `pom.xml`, содержит `EngineOutcome` и остальные общие контракты из `design.md`; в `process-model`/`process-engine` дубли этих типов отсутствуют.
- **AC-05.** `mvn -B verify` проходит успешно (unit + интеграционные тесты), поведение REST/Kafka API не изменилось (подтверждается проходом интеграционных тестов без изменения их утверждений по JSON-контрактам).

## Ограничения

- Зоны записи по регламенту: разработчик — `src/main/**`, `src/test/**` (кроме `*IT.java`), `pom.xml`; тестировщик — `*IT.java`, `src/test/resources/it/**`.
- Язык артефактов и отчётов — русский.
- Коммиты по шагам: `TASK-014: <шаг> round-NN`.

## Вне scope

- Изменение поведения сервиса, новых API-эндпоинтов, BPMN-моделей.
- Изменение UI (`process-ui/**`).
- Изменение схемы БД, миграций, Docker/CI-конфигураций.
- Переименования и рефакторинг за пределами описанных пакетов (кроме вынужденных импортов).
