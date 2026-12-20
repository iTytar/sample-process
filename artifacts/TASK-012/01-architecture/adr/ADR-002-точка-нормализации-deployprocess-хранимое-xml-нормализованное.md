# ADR-002 (TASK-012): Точка нормализации — `ProcessService.deployProcess` (модель до деплоя); хранимое/отдаваемое BPMN-XML — нормализованное; демо-автодеплой без изменений

- Статус: принято
- Дата: 2026-12-20
- Связь: FR-01/FR-06, AC-01/AC-06, DEC-001, ADR-001, NFR-03

## Контекст

DEC-001: все шаги, деплоенные через `POST /api/v1/processes`, получают
единую стандартную реализацию независимо от содержимого BPMN. Вопрос:
где применять нормализацию — в XML/модели до деплоя, на уровне парсинга
(parse-listener/сабкласс парсера) или в рантайме — и что
в итоге отдают `GET /api/v1/processes/{key}/bpmn` (используется UI
«Редактировать», TASK-009/011).

Входные точки деплоя в системе:

1. `ProcessService.deployProcess` (REST `POST /api/v1/processes`) —
   пользовательские схемы из UI;
2. `config/EngineDeployer` — автодеплой classpath-ресурса
   `bpmn/sample-process.bpmn` (демо, DEC-017 TASK-007/008);
3. прямой `RepositoryService.createDeployment` в IT (обход REST).

`GET .../bpmn` возвращает `repositoryService.getProcessModel(definitionId)`
— ресурс, сохранённый в деплое, т.е. ровно то, что парсит исполняющая
часть.

## Варианты

- **A — нормализация модели до деплоя в `ProcessService.deployProcess`**
  (выбран): Bpmn-модельный API (уже на classpath, используется в
  `ProcessService.nodeNames`), serviceTask → userTask (§ADR-001),
  сериализация, деплой нормализованных байтов под тем же именем ресурса.
  Хранимое XML = нормализованное → `GET .../bpmn` отдаёт нормализованное.
- **B — нормализация на уровне парсинга** (parse-listener / сабкласс
  `BpmnParse`), исходный XML остаётся в репозитории. Отклонено: штатный
  callback `BpmnParseListener.parseServiceTask` не позволяет надёжно
  переопределить activity behavior — `BpmnParse` устанавливает behavior
  узла после callback'а (существующий
  `GlobalActivityNodeEventPublishingBpmnParseListener` лишь добавляет
  execution-listener'ы; замену behavior стандартные pre-listeners не
  выполняют). Реализация потребовала бы сабклассинга парсера («магическая»
  скрытая замена), при этом репозиторный XML расходился бы с исполняемой
  семантикой (редактор показал бы serviceTask, а исполняется wait-state) —
  противоречивое состояние для round-trip UI.
- **C — нормализация в контроллере/фильтре** (обёртка multipart).
  Отклонено: нарушает конвенцию «тонкий контроллер, логика в сервисе»
  (TASK-003/009); дублирует путь деплоя.
- **D — нормализовать и демо (`EngineDeployer`)**. Отклонено (см. решение):
  AC-06 требует, чтобы существующие IT (в т.ч. `sampleProcess` и
  task-events) не регрессировали; IT `sampleTaskPublishesNodeEventsExactlyOnce`
  и демо-семантика (авто-завершение, DEC-016 TASK-008) были бы разбиты;
  демо — classpath-автодеплой, не «шаги, создаваемые в UI» (цель DEC-001).
  Подтверждение — Q-ARCH-01.

## Решение

**A** (демо — не нормализуется, п. D):

- `ProcessService.deployProcess`: после `validateFile`, до
  `createDeployment()` — `StepNormalizationService.normalize(bytes)`;
  деплоятся нормализованные байты; `enableDuplicateFiltering` сохранён.
- `EngineDeployer`, `ProcessEngineConfig`, parse-listener — без изменений.
- `GET .../{key}/bpmn` — **нормализованное** XML (инвариант: хранимая
  модель = исполняемая модель). Обоснование выбора видимости:
  (1) round-trip UI безопасен (userTask — валидный узел; повторный деплой
  идемпотентен); (2) пользователь видит реальное поведение шага (wait-state,
  а не «выполняющийся» serviceTask); (3) AC-01 не требует исходного XML;
  (4) альтернатива (B) недостижима штатными крючками (см. контекст).
- Поведение версий: сериализация moddle-модели детерминирована →
  повторный деплой той же схемы (в т.ч. с изменёнными camunda-атрибутами
  serviceTask, которые сбрасываются) → те же нормализованные байты →
  `enableDuplicateFiltering` не создаёт новую версию; изменение топологии —
  новая версия (как раньше, TASK-009).

## Последствия

- AC-01: любой serviceTask (с/без реализации) деплоится (201) и работает по
  стандартному механизму (ADR-001).
- AC-06: демо `sampleProcess` и его IT — без изменений (R9); IT,
  деплоящие serviceTask напрямую через `RepositoryService`
  (`GlobalNodeEventPublishingIT`, `ManualNodeListenerNoDuplicateIT`), —
  без изменений (нормализация не применяется).
- Ожидаемое следствие: 2 теста `ProcessTaskAttributesIT` (TASK-011),
  утверждающие применение реализаций serviceTask при REST-деплое,
  обновляются тестировщиком в этой задаче (Q-ARCH-02).
- Риск R1 (механика замены элемента модельным API) — coverage unit-тестами
  T-01; fallback — ревизия дизайна, а не обход.
