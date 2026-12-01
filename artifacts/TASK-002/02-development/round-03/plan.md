# План: TASK-002, 02-development round-03

- Роль: developer
- Дата: 2026-12-01
- Основание: **DELIVERY_REWORK** (DEC-019, замечания пользователя к DELIVERY round-02, итерация 1/3)
- Вход: код и сборка round-02 (BUILD SUCCESS, 27 unit + 22 IT)

## Закрытые пункты DEC-019

| # | Пункт DEC-019 | Работа |
|---|---|---|
| DEC-019.1 | Пакет `config` убрать | Перенос `TaskProperties` в корневой пакет `net.tyt.process.model` (аннотация `@ConfigurationProperties(prefix = "process-model")` и поведение без изменений); бин `Clock` (`@Bean Clock.systemUTC()`) — в `ModelApplication`; пакет `config/` удалить; `@EnableConfigurationProperties(TaskProperties.class)` остаётся на `ModelApplication` (теперь без импорта — один пакет) |
| DEC-019.2 | `ModuleInfo` удалить | Удаление `ModuleInfo.java` и `ModuleInfoTest.java` (скелет TASK-001) |
| DEC-019.3 | Аудит исходного кода на ненужные классы | Полный разбор каждого класса main/test (результат — раздел «Аудит» в `changes.md`); удалены: неиспользуемый 3-аргументный конструктор `Task(name, urgency, assignee)` (NB-01 из delivery-report round-02) и избыточный `src/main/resources/.gitkeep` (каталог не пуст — в нём `application.yml`) |

## Порядок выполнения

1. `TaskProperties` → `net.tyt.process.model` (новый файл, пакетная строка, Javadoc — упоминание DEC-019).
2. `ModelApplication`: удалить импорт `config.TaskProperties`; добавить `@Bean Clock clock() { return Clock.systemUTC(); }`; `@EnableConfigurationProperties(TaskProperties.class)` сохранить.
3. Обновить импорты: `TaskService.java` (main), `TaskServiceTest.java` (test).
4. Удалить `config/TaskProperties.java`, `config/ClockConfiguration.java` (каталог `config/` — с ними).
5. Удалить `ModuleInfo.java`, `ModuleInfoTest.java`.
6. Аудит: удалить неиспользуемый 3-аргументный конструктор `domain.Task` (NB-01); удалить `src/main/resources/.gitkeep`.
7. Сборки: `./mvnw -B -pl process-model verify` → `./mvnw -B verify`.

## Затрагиваемые файлы

- Изменены: `ModelApplication.java`, `service/TaskService.java`, `domain/Task.java`, `test/.../service/TaskServiceTest.java`
- Создан: `net.tyt.process.model.TaskProperties` (корневой пакет)
- Удалены: `config/TaskProperties.java`, `config/ClockConfiguration.java`, `ModuleInfo.java`, `ModuleInfoTest.java`, `src/main/resources/.gitkeep`
- Не трогалось: `*IT.java`, `src/test/resources/it/**`, `pom.xml` (ни корневой, ни модуля — изменений зависимостей не требуется), `01-architecture/**`, `03-testing/**`

## Риски

- Низкий: изменения — перенос класса/бина и удаление неиспользуемого кода; REST-контракт, схема БД, имена сущностей и колонки не меняются.
- IT-тесты ссылаются только на `ModelApplication` и `Urgency` (проверено) — на удаление `config`/`ModuleInfo` не влияют; подтверждено зелёным `./mvnw -B verify`.
