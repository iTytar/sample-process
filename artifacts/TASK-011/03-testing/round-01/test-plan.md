# Test-plan: TASK-011, TESTING, round-01

- Роль: tester
- Дата: 2026-12-20
- Объект: панель атрибутов задач (TASK-011, `process-ui/frontend`) — подтверждение AC-01..AC-06
  на уровне **«контракт UI-деплоя + поведение движка»**: IT деплоят BPMN-XML с тем же составом
  camunda-атрибутов, который генерирует панель моделлера (saveXML → multipart → `POST /api/v1/processes`),
  и проверяют поведение движка (Camunda 7.24, `process-engine`) на этих XML.
- **Ограничение (зафиксировано в test-report):** браузерные действия (работа в самой панели
  `bpmn-js-properties-panel`) в headless-среде не выполняются — браузерная часть AC-01..05
  закреплена чек-листом для DELIVERY (ручной сценарий frontend self-check.md, пункты 1–6).

## Механизм IT (конвенция существующих `*IT` в `process-engine`)

- `@SpringBootTest(webEnvironment = RANDOM_PORT)` + `@ActiveProfiles("test")` (in-memory H2,
  `jdbc:h2:mem:engine-test-${random.uuid}`) — как в `ProcessBpmnAndDeleteApiIT`/`ProcessesApiIT`.
- REST-клиент — JDK `HttpClient`; multipart строится вручную (конвенция TASK-007/TASK-009 IT).
- Проверки состояния движка — инжектом бинов `TaskService`/`RuntimeService`/`HistoryService`/
  `RepositoryService` (конвенция `ProcessStartWithTaskIdIT` — `TaskService` для задач).
- Каждый тест — уникальный `processKey` (UUID-суффикс) → независимость от порядка, общий
  Spring-контекст.
- XML деплоев включает `bpmndi:BPMNDiagram`/`BPMNPlane` (DI) — как отдаёт `Modeler.saveXML`
  (репрезентация «что отдаёт UI»).
- Запуск: `./mvnw -B verify` (failsafe, `**/*IT.java`, настроен в корневом `pom.xml` — проверено).
- `@EmbeddedKafka` не требуется: контракты AC-01..05 от брокера не зависят (ленивый KafkaTemplate,
  конвенция `ProcessBpmnAndDeleteApiIT`).

## Матрица AC → тест → тип → что проверяем

| AC | Тест (`ProcessTaskAttributesIT`) | Тип | Что проверяем |
|---|---|---|---|
| AC-01 (атрибут задачи из панели в XML новой версии) | `deployBpmnWithCamundaTaskAttributesAttributesPresentInLatestVersion` | integration (API+движок) | деплой XML с `camunda:class` (serviceTask) и `camunda:assignee`/`candidateUsers`/`candidateGroups`/`formKey` (userTask) — 201; `GET /api/v1/processes/{key}/bpmn` → 200, `bpmnXml` последней версии содержит все атрибуты |
| AC-02 (реализация serviceTask; деплой успешен) | `deployServiceTaskWithDelegateExpressionSucceedsAndEngineExecutesIt` | integration (API+движок) | serviceTask с `camunda:delegateExpression` — 201, определение зарегистрировано (список); запуск → 202; движок **применяет** реализацию: инстанс синхронно завершается (no-op делегат), активных инстансов/задач нет |
| AC-02 (вариант `camunda:class`) | `deployServiceTaskWithCamundaClassSucceedsAndDefinitionRegistered` | integration (API) | serviceTask с `camunda:class` — 201 + DTO (processKey/version/deploymentId), определение видно в `GET /api/v1/processes` |
| AC-03 (userTask: атрибуты в XML; Camunda применяет) | `startProcessWithUserTaskAttributesTaskCarriesAssigneeAndCandidates` | integration (API+движок) | деплой userTask с `assignee`/`candidateUsers`/`candidateGroups` → 201; атрибуты в `GET .../bpmn`; запуск → 202; созданная задача (через `TaskService`) имеет `assignee="jane"` и candidates {joe, jack, management, devops} |
| AC-04 (round-trip/версионирование) | `redeploySameKeyWithChangedAttributeIncrementsVersionAndKeepsOldVersion` | integration (API+движок) | повторный деплой того же ключа с изменённым атрибутом (`assignee` v1→v2) → версия +1; `GET .../bpmn` отдаёт последнюю версию (v2, без v1); старая версия сохранена в реестре (`RepositoryService`: 2 версии) и её ресурс содержит v1-атрибут (без v2) |
| AC-05 (защита: serviceTask без реализации) | `deployServiceTaskWithoutImplementationRejectedWith400` | integration (API+движок) | serviceTask без `class`/`delegateExpression`/`type`/`expression`/`connector` → движок отклоняет: 400 + «Некорректный BPMN-файл» (ParseException ENGINE-09005 → `InvalidBpmnException`, ADR-002 TASK-007); определение не регистрируется. Клиентская часть защиты (`findUnimplementedServiceTasks`, понятное сообщение UI) — unit `tests/bpmnDiagram.unit.mjs` 12/12 (self-check) + чек-лист DELIVERY (пункт 4) |
| AC-06 (`./mvnw -B verify` — BUILD SUCCESS, без регрессий) | полная сборка | build+all IT/e2e | `./mvnw -B verify`: все модули (process-parent/model/gateway/ui/engine), `process-ui`: `npm ci` (lock) + `npm run build`; все существующие IT (31) + новые (6) зелёные — нет регрессий деплоя/запуска/удаления (FR-06) |

## Граничные/отказные сценарии (в составе матрицы выше)

- Повторный деплой **изменённого** ресурса vs идентичного: идентичный → идемпотентно без новой
  версии (`enableDuplicateFiltering`, проверено в `ProcessesApiIT` — не регрессирует, AC-04
  использует изменённый XML, чтобы версия именно инкрементировалась).
- Отказной деплой (AC-05): не 500, а 400 (ошибка клиента) + фиксированное сообщение + откат
  деплоя (определение не создано).
- Уникальные ключи (UUID) — независимость от порядка и от других IT/автодеплоя `sampleProcess`.

## Чек-лист для DELIVERY (браузерная часть, headless-ограничение)

1. create: serviceTask → панель → `camunda:delegateExpression`/`camunda:class` → «Загрузить в
   систему» → 201 (AC-02, UI).
2. create: userTask → панель → `assignee`/`candidateUsers`/`candidateGroups` → деплой → атрибуты
   по `GET .../bpmn` (AC-03, UI).
3. edit: текущие `camunda:*` видны в панели (round-trip, AC-01/AC-04, UI); изменение → деплой →
   версия +1 (AC-01/AC-04, UI).
4. serviceTask без реализации → «Укажите реализацию для узл(а/ов): …» — деплой не выполняется,
   панель открыта (AC-05, UI).
5. Открыть/закрыть редактор N раз — без ошибок консоли (R9).
6. Регрессия: импорт `.bpmn`, удаление процесса, запуск, раздел «Задачи» (FR-06).
