# Changes: TASK-007, 02-development, round-01

> Все изменения строго в зоне разработчика (process-engine/**), gateway-конфиге.
> `process-model`, `POST /api/v1/processes/{processKey}/start`, `*IT.java`,
> `src/test/resources/it/**` — не изменялись.

## Файлы → изменения → зачем → задача

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `process-engine/src/main/java/net/tyt/process/engine/dto/ProcessDefinition.java` | **новый** record `(String processKey, String name, int version, Instant deploymentTime, String deploymentId, String resourceName)` | Единый DTO определения: элемент списка `GET` и результат деплоя `POST` (ADR-001, минимум DTO, переиспользование) | T-01 |
| `process-engine/src/main/java/net/tyt/process/engine/exception/InvalidBpmnException.java` | **новый** `extends RuntimeException`, константа `MESSAGE = "Некорректный BPMN-файл"` | Маркер ошибки запроса клиента (невалидный/повреждённый BPMN, неверное расширение) → HTTP 400, а не скрытие сбоя движка (ADR-002) | T-01 |
| `process-engine/src/main/java/net/tyt/process/engine/service/ProcessService.java` | Добавлены `listProcesses()`, `deployProcess(MultipartFile,String)` + приватные `deploymentTime`, `findDeployed`, `isBpmnParseError`, `toDto`, `validateFile`; расширен Javadoc, добавлены импорты. **Доработка (DEC-007, вариант B):** `isBpmnParseError` теперь распознаёт и `ProcessEngineException` с причиной `SAXParseException` в цепочке (файл-не-XML → 400), помимо `ParseException` | Логика списка (Query.latestVersion + orderByDeploymentTime.desc) и деплоя (DeploymentBuilder + enableDuplicateFiltering); перевод parse-ошибки (невалидная модель + файл-не-XML) → 400, прочие ошибки движка НЕ перехватываются → 500 (ADR-001/002, «не маскировать»; DEC-007 вариант B) | T-01, T-02, T-05 |
| `process-engine/src/main/java/net/tyt/process/engine/controller/ProcessController.java` | Добавлены `GET /api/v1/processes` (200) и `POST /api/v1/processes` (multipart `file`+опц.`name`, 201 + DTO); `POST .../{processKey}/start` — **без изменений** | Тонкий контроллер (NFR-06): вся валидация/логика в `ProcessService`; существующий контракт запуска не регрессирует (NFR-05) | T-02 |
| `process-engine/src/main/java/net/tyt/process/engine/exception/GlobalExceptionHandler.java` | Добавлены `@ExceptionHandler(InvalidBpmnException)` → 400, `MissingServletRequestPartException` → 400 («Не указан файл BPMN»), `MaxUploadSizeExceededException` → 400 («Слишком большой файл»); существующие (NotFound/IllegalArgument/TypeMismatch/generic 500) — без изменений | Единый `ApiError` для 400-сценариев деплоя; прочие ошибки движка остаются 500 (suществующий generic-обработчик) | T-04 |
| `process-gateway/src/main/resources/application.yml` | Добавлен маршрут `process-engine-processes` (`order: -1`, `Path=/api/v1/processes/**` → `http://localhost:8082`) **перед** существующим `process-model-api` (`/api/v1/**` → 8081) | Вывод движка (8082) через gateway для same-origin без CORS; порядок гарантирован явным `order: -1` (DEC-003, ADR-003) | T-09 |
| `process-engine/src/test/java/net/tyt/process/engine/service/ProcessServiceTest.java` | Добавлены тесты `listProcesses`/`deployProcess` (14 всего; маппинг DTO, empty, имя деплоя, null/пустой/неверное расширение, `ParseException` → `InvalidBpmnException`, `SAXParseException`-причина → `InvalidBpmnException`, прочая `ProcessEngineException` НЕ маскируется) | Покрытие логики сервиса (AC-02/AC-04/AC-05 частично, ADR-002 «не маскировать», DEC-007 вариант B) | T-03 |
| `process-engine/src/test/java/net/tyt/process/engine/controller/ProcessControllerTest.java` | Добавлены тесты `GET` → 200 массив; `POST` → 201; missing part → 400; damaged → 400; name>255 → 400 | Покрытие HTTP-контракта и обработчиков 400 | T-03 |

## Фактический тип parse-исключения Camunda (ADR-002, ADR-001)

Эксперимент (standalone in-memory Camunda 7.24, `ParseExceptionProbeTest` — временный, удалён):
- **Невалидная BPMN-модель** (корректный XML, нарушенная структура процесса) → **`org.camunda.bpm.engine.ParseException`** (подкласс `org.camunda.bpm.engine.ProcessEngineException`, код **ENGINE-09005** «Could not parse BPMN process»).
- **Файл, не являющийся корректным XML** (например, чистый текст) → **`org.camunda.bpm.engine.ProcessEngineException`** (базовый класс) с корневой причиной **`org.xml.sax.SAXParseException`** (код **ENGINE-09003** «Could not parse '<file>'»).

### Принятый маппинг в `ProcessService` (DEC-007, вариант B)
- `ParseException` (подкласс, признак «невалидная BPMN-модель») → переводится в `InvalidBpmnException` → 400 (`isBpmnParseError` = `instanceof ParseException`).
- Случай **не-корректного XML** (базовый `ProcessEngineException` с корневой причиной `SAXParseException`, ENGINE-09003) — **тоже переводится в `InvalidBpmnException` → 400** (точечно по цепочке причин, а не глухим сворачиванием). Это **решение менеджера DEC-007 (вариант B)**: загруженный «мусорный» файл с расширением `.bpmn` — это ошибка запроса клиента (AC-05), а не сбой движка.
- Реализация: `isBpmnParseError` возвращает `true`, если исключение — `ParseException`, **или** если у `ProcessEngineException` в цепочке `getCause()` есть `org.xml.sax.SAXParseException`. Любая **другая** `ProcessEngineException` (конфигурация/DI/выполнение, причины без `SAXParseException`) пробрасывается как есть → 500 («не маскировать», ADR-002, наследует ADR-005 TASK-003). Произвольные `ProcessEngineException` в 400 **не** сворачиваются.

## 💡 Расхождение с design.md §4.1 — `deploymentTime`

`design.md`/ADR-001 предполагают `processDefinition.getDeploymentTime()` (→ `Instant`). **Экспериментально проверено**: интерфейс `org.camunda.bpm.engine.repository.ProcessDefinition` в Camunda 7.24 **не имеет** `getDeploymentTime()` (он есть на `ResourceDefinition`, но не на `ProcessDefinition`). Реализующий класс `ProcessDefinitionEntity` также не expone его через интерфейс.

Реализованный обход: `deploymentTime` резолвится через `Deployment` (`RepositoryService.createDeploymentQuery().deploymentId(deploymentId).singleResult().getDeploymentTime()`) на основе `processDefinition.getDeploymentId()`. Контракт DTO (`deploymentTime` как `Instant`, ISO-8601 UTC) сохранён полностью. **Вынесен менеджеру Q-DEV-02** (не догадывался молча).

## Не изменялось (подтверждение NFR-05)

- `POST /api/v1/processes/{processKey}/start` — сигнатура и поведение не измены (см. git-diff контроллера).
- `process-model/**` — без изменений.
- `*IT.java`, `src/test/resources/it/**` — не создавались и не правились (зона тестировщика).
- `pom.xml` (engine/gateway) — **без изменений** (новых зависимостей не потребовалось; Camunda и multipart уже есть, surefire/failsafe в родительском pom).
