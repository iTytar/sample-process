# Changes: TASK-002, 02-development round-03

- Роль: developer
- Дата: 2026-12-01
- Основание: DELIVERY_REWORK (DEC-019)

## Таблица изменений

| Файл | Действие | Что изменено | Зачем | Пункт |
|---|---|---|---|---|
| `process-model/src/main/java/net/tyt/process/model/TaskProperties.java` | создан | `TaskProperties` в корневом пакете `net.tyt.process.model`; содержание идентично: `@ConfigurationProperties(prefix = "process-model")`, подгруппа `task.initialState`, дефолт «СОЗДАНА»; Javadoc дополнен упоминанием DEC-019 | Перенос из пакета `config` | DEC-019.1 |
| `process-model/src/main/java/net/tyt/process/model/ModelApplication.java` | изменён | Удалён импорт `config.TaskProperties`; добавлен `@Bean Clock clock()` → `Clock.systemUTC()` (UTC, ADR-003, как в удалённом `ClockConfiguration`); `@EnableConfigurationProperties(TaskProperties.class)` сохранён на классе (теперь тот же пакет — импорта нет); Javadoc дополнен | Бин `Clock` перенесён из `config/ClockConfiguration` в main class | DEC-019.1 |
| `process-model/src/main/java/net/tyt/process/model/service/TaskService.java` | изменён | Импорт `net.tyt.process.model.config.TaskProperties` → `net.tyt.process.model.TaskProperties`; код не менялся | Перенос `TaskProperties` | DEC-019.1 |
| `process-model/src/test/java/net/tyt/process/model/service/TaskServiceTest.java` | изменён | Импорт `net.tyt.process.model.config.TaskProperties` → `net.tyt.process.model.TaskProperties`; тесты не менялись | Перенос `TaskProperties` | DEC-019.1 |
| `process-model/src/main/java/net/tyt/process/model/config/TaskProperties.java` | удалён | — | Заменён классом в корневом пакете; пакет `config` упразднён | DEC-019.1 |
| `process-model/src/main/java/net/tyt/process/model/config/ClockConfiguration.java` | удалён | — | Бин `Clock` перенесён в `ModelApplication` | DEC-019.1 |
| `process-model/src/main/java/net/tyt/process/model/ModuleInfo.java` | удалён | — | Скелет TASK-001, в логике сервиса не используется, требуется к удалению | DEC-019.2 |
| `process-model/src/test/java/net/tyt/process/model/ModuleInfoTest.java` | удалён | — | Тест удаляемого `ModuleInfo` | DEC-019.2 |
| `process-model/src/main/java/net/tyt/process/model/domain/Task.java` | изменён | Удалён публичный 3-аргументный конструктор `Task(name, urgency, assignee)` (использовал `Instant.now()`); Javadoc 4-аргументного конструктора сохранён | Конструктор не вызывается ни в main, ни в test-коде (поиск по репозиторию); «лишний конструктор `Task`» — NB-01 из delivery-report round-02; время создания задаётся сервисом из `Clock` (design §5.1, §9) | DEC-019.3 |
| `process-model/src/main/resources/.gitkeep` | удалён | — | Итог аудита: плейсхолдер TASK-001, каталог `src/main/resources` не пуст (`application.yml`) | DEC-019.3 |

## Аудит исходного кода (DEC-019.3)

Просмотрен **каждый** класс `process-model/src/main` и `src/test` (кроме `*IT.java` — зона тестировщика).

### main — удалено

| Объект | Причина |
|---|---|
| `ModuleInfo` | скелет TASK-001, не используется нигде (DEC-019.2) |
| `config/TaskProperties` + `config/ClockConfiguration` | переносы по DEC-019.1 (не «лишние», но пакет `config` упраздняется) |
| конструктор `Task(String, Urgency, String)` | не используется (NB-01); `createdAt` — только из `Clock` сервиса (design §5.1/§9) |
| `src/main/resources/.gitkeep` | плейсхолдер, каталог не пуст |

### main — сохранено (основание по дизайну/требованиям)

| Класс | Основание |
|---|---|
| `ModelApplication` | точка входа Boot-приложения (design §3); расширен `@Bean Clock` по DEC-019.1 |
| `TaskProperties` (корневой пакет) | дизайн §10.3: `process-model.task.initial-state` (DEC-005); по DEC-019.1 — в корневом пакете |
| `TaskController` | 5 эндпоинтов §7.1 (FR-05); тонкий контроллер без бизнес-логики (§8) |
| `domain.Task` (+`protected Task()` и пакетно-видимый `Task(UUID,…)`) | сущность §5.1 (FR-01); no-arg — требование JPA; 5-арг. конструктор — используется `fromDto` (ADR-008) и `TaskState.fromDto` |
| `domain.TaskState` (+`protected TaskState()`) | сущность §5.2 (FR-02, DEC-014, ADR-006); no-arg — JPA; `toDto()/fromDto()` — ADR-008, тесты §14.1 |
| `domain.Urgency` | enum LOW/MEDIUM/HIGH/CRITICAL (DEC-003) |
| `dto.Task`, `dto.TaskState` | ровно 2 DTO на сущность (ADR-008, §7.2) — публичный контракт REST |
| `dto.ApiError` | служебный DTO единого формата ошибок (ADR-004, §7.3) |
| `exception.TaskNotFoundException` | 404-контракт §7.3 |
| `exception.GlobalExceptionHandler` | единая обработка ошибок §7.3 (400 валидация/JSON/UUID, 404, 500); все обработчики покрыты IT-сценариями round-02 |
| `repository.TaskRepository` | §5.4 (стандартные методы JpaRepository) |
| `repository.TaskStateRepository` | §5.4: `findByTaskIdOrderBySeqAsc` (AC-03), `findFirstByTaskIdOrderBySeqDesc` (AC-04) |
| `service.TaskService` | §9: 5 публичных методов, транзакции §6.3 — вся бизнес-логика; публичные методы покрыты unit-тестами |

### test — решения

| Класс | Решение | Основание |
|---|---|---|
| `ModuleInfoTest` | удалён | вместе с `ModuleInfo` (DEC-019.2) |
| `TaskServiceTest` (15) | сохранён (изменён только импорт) | §14.1: сценарии createTask/getTask/getHistory/getCurrentState/changeState, фиксированный `Clock` |
| `TaskDtoTest` (6) | сохранён | §14.1: round-trip `Task` `toDto()/fromDto()` (ADR-008) |
| `TaskStateDtoTest` (5) | сохранён | §14.1: round-trip `TaskState`, отсоединённая ссылка `Task`, `toDto` без инициализации lazy-ссылки |
| `TaskApiIT`, `PersistenceIT` | не трогалось | зона тестировщика (`*IT.java`); на изменения round-03 не ссылаются (только `ModelApplication`, `Urgency`, HTTP) |

## Итог

REST API, схема БД, имена сущностей/колонок, поведение — **без изменений**. Net: −4 класса, −1 файл-плейсхолдер, −1 конструктор; +1 класс в другом пакете (перенос), +1 `@Bean` в main class.
