# Self-check: TASK-007, 02-development, round-01

## Команды и результат

| Команда | Результат | Примечание |
|---|---|---|
| `./mvnw -B -pl process-engine test` | BUILD SUCCESS — unit 41/41 (ProcessServiceTest 13, ProcessControllerTest 9 и др.) | Surefire `*Test.java` (зона разработчика); `*IT.java` исключены |
| `./mvnw -B -pl process-engine verify` | BUILD SUCCESS — unit 41 + IT 4/4 (ProcessStartApiIT, ProcessLifecycleEventsIT) | Failsafe `*IT.java` (зона тестировщика) — **не регрессируют**; существующий `POST .../start` контракт цел |
| `./mvnw -B -pl process-gateway verify` | BUILD SUCCESS — unit 1 + IT 2/2 | YAML-конфигурация валидна, GatewayWebIT зелёный |
| `./mvnw -B verify` (корень) | **BUILD SUCCESS** (все модули; NFR-01) | Полная сборка включая `process-model`, `process-ui` |
| Эксперимент `ParseExceptionProbeTest` (временный) | Удалён после определения FQCN | Не оставлен в репозитории; `scratch/` удалён |

## Покрытие (unit, зона разработчика)

**`ProcessServiceTest`** (Mockito, без Spring-контекста):
- `listProcesses`: latestVersion + orderByDeploymentTime().desc() вызваны; маппинг DTO (поля, `deploymentTime` → `Instant`); пусто → `[]` (AC-02).
- `deployProcess`: `createDeployment().name(...).addInputStream(...).enableDuplicateFiltering().deploy()` вызваны; имя деплоя = переданное либо имя файла; после деплоя возвращается DTO (AC-04).
- parse-ошибка (`ParseException`) → `InvalidBpmnException` (400); прочая `ProcessEngineException` **не перехватывается** → наружу (→ 500) — «не маскировать» (AC-05).
- null/пустой файл, неверное расширение → `InvalidBpmnException` (400).

**`ProcessControllerTest`** (MockMvc + mock service + `GlobalExceptionHandler`):
- `GET /api/v1/processes` → 200 + массив.
- `POST /api/v1/processes` (multipart) → 201 + DTO.
- отсутствующий `file` → 400; повреждённый → 400; `name` > 255 → 400.

## Чек-лист соответствия дизайну

- [x] DTO record `ProcessDefinition` (поля по design.md §4.1).
- [x] `GET /api/v1/processes` → 200 `ProcessDefinition[]` (ADR-001, latestVersion + desc).
- [x] `POST /api/v1/processes` → 201 `ProcessDefinition` (multipart `file`+опц.`name`, ADR-002, enableDuplicateFiltering).
- [x] `InvalidBpmnException` → 400; `MissingServletRequestPartException` → 400; `MaxUploadSizeExceededException` → 400.
- [x] Прочие ошибки движка → 500 (не маскируются, ADR-002).
- [x] Существующий `POST .../start` не изменён (термо NFR-05).
- [x] Тонкий контроллер, DI через конструктор, без `@Value` (NFR-06).
- [x] Маршрут gateway `process-engine-processes` `order: -1` до `/api/v1/**` (ADR-003, DEC-003).
- [x] Нет секретов (NFR-04); нет CORS/`@CrossOrigin` (NFR-03).
- [x] `pom.xml`/`package.json` без новых зависимостей (NFR-02).

## Известные ограничения / открытые вопросы

- **Q-DEV-01**: файл.не-XML (мусор с `.bpmn`) классово не `ParseException` → уйдёт в 500 при текущей реализации. Требуется решение менеджера (рекомендую вариант B — точечно по `SAXParseException`-причине). Сейчас реализовано строго по «не маскировать» (вариант A).
- **Q-DEV-02**: `ProcessDefinition.getDeploymentTime()` отсутствует в Camunda 7.24 → время берётся из `Deployment`; контракт DTO сохранён. Уточняющий вопрос.

## Очистка окружения

- Временный пробный тест `ParseExceptionProbeTest` и каталог `scratch/` удалены.
- Данные тестов H2 — in-memory (`jdbc:h2:mem:*`), на диск не писались; каталог `data/` не создан.
- Фоновых процессов/контейнеров не запускалось. `target/` — стандартное, git-игнорируется.
