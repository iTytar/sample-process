# ADR-007 (TASK-013): гарантия process-level завершающего listener'а в нормализации деплоя (DEC-010)

- Статус: принято (2026-12-20, основание **DEC-010** — решение менеджера
  по Q-DEV-01 round-02, вариант B)
- Ревизия: **1** (2026-12-20; часть design рев. 4, ARCHITECTURE_REVIEW
  round-02)
- Связь: DEC-009 (DELIVERY round-01, DELIVERY_REWORK), **DEC-010**,
  ADR-006 (state-машина — потребитель `PROCESS_COMPLETED`),
  TASK-012 ADR-002 (wait-state-нормализация `serviceTask` → `userTask` —
  **расширяется**), TASK-008 ADR-003 (process-level listener как
  единственный способ публикации `PROCESS_COMPLETED`), design.md §2/§3/
  §4.3/§13 (NFR-04)/§14 (AC-06)/§15 (R14–R16)

## Контекст

DELIVERY round-01: замечание пользователя — при запуске **своего
процесса** (загруженного в движок ранее) все шаги проскакивают
`started → completed`, а состояние задачи становится «НЕ ОПРЕДЕЛЕНО»
вместо «ЗАВЕРШЕНО» (DEC-009).

Диагностика round-02 (developer, `02-development/round-02/self-check.md`)
установила корневую причину (вариант B в форме B′): `PROCESS_COMPLETED`
не применяется, потому что старое определение **вообще не публикует**
его. Публичный механизм публикации `PROCESS_COMPLETED` — **единственный**:
process-level `camunda:executionListener event="end"`
`delegateExpression="${processCompletionListener}"` на `<process>` в
BPMN-XML (бин `ProcessCompletionListener`, TASK-008 ADR-003). Глобального
process-level механизма в движке нет (глобальный parse-listener TASK-010
покрывает только node-level `STARTED`/`COMPLETED`).

Следствие — **системный пробел**: любые определения, задеплоенные **без**
вшитого process-level end-listener'а (в т.ч. **созданные в UI** — UI
listener'а не добавляет, движок при деплое тоже), **никогда** не
публикуют `PROCESS_COMPLETED` → финал задачи «НЕ ОПРЕДЕЛЕНО» вместо
«ЗАВЕРШЕНО». Это тот же класс симптома, что у DEC-009, но системный
(встретится у любого нового процесса из UI).

Q-DEV-01 (developer → менеджер): как закрыть пробел. Решение —
**DEC-010, вариант B**.

## Варианты

- **A — глобальный process-level parse-listener в движке** (аналог
  `GlobalActivityNodeEventPublishingBpmnParseListener`, но для
  process-end): регистрирует публикацию `PROCESS_COMPLETED` для всех
  определений без правок XML.
  Отклонён: более тяжёл — новый механизм жизненного цикла процесса,
  риск дублирования `PROCESS_COMPLETED` для определений с уже вшитым
  listener'ом, шире зона влияния на весь движок.
- **B — вставка listener'а в `StepNormalizationService.normalize`
  (принят, DEC-010)**: нормализатор, который уже обязателен для каждой
  точки деплоя (REST `ProcessService.deployProcess` + classpath-
  автодеплой `EngineDeployer`), **гарантирует** process-level
  `camunda:executionListener event="end"`
  `delegateExpression="${processCompletionListener}"` на каждом
  `<process>`. Минимально инвазивно: одна общая точка, moddle-API
  (существующая зависимость), идемпотентно.
- **C — обходной путь + документация** (вшивать listener'а вручную при
  каждом деплое / передеплое): отклонён — не устраняет системный пробел,
  операционная нагрузка, легко пропустить.

## Решение

`StepNormalizationService.normalize(byte[])` (process-engine) —
помимо замены `serviceTask` → `userTask` (TASK-012) — вызывает
`ensureProcessCompletionListeners(model)`:

1. На **каждом** `<process>` модели гарантируется
   `camunda:executionListener event="end"`
   `delegateExpression="${processCompletionListener}"` (конвенция
   `sample-process.bpmn`, сверена по атрибутам/namespace).
2. Listener добавляется в `extensionElements` процесса (при отсутствии —
   создаётся типизированным сеттером moddle `setExtensionElements`);
   позиция среди дочерних элементов функционально не значима для
   парсера Camunda — формат элемента/атрибутов идентичен конвенции.
3. **Идемпотентность**: `hasProcessCompletionListener` — поиск
   идентичного listener'а (`event="end"` + тот же
   `delegateExpression`) по `extensionElements`; найден → дубль не
   добавляется; чужие listener'ы (иное событие/выражение) не мешают —
   свой гарантируется.
4. **Обе точки деплоя** покрыты одним механизмом:
   `ProcessService.deployProcess` (REST/UI) и `EngineDeployer`
   (classpath-автодеплой) вызывают общий `normalize` — в обоих
   изменения не требуется.
5. **Идемпотентность «исходные байты» расширена** (было TASK-012:
   «без `serviceTask`»): теперь — без `serviceTask` **и** со всеми
   process-level listener'ами → исходные байты без пересериализации.
   DEBUG-лог дополнен счётчиком добавленных listener'ов.
6. `process-engine/pom.xml` — **0 изменений** (moddle-API —
   существующая зависимость).

Итог: публикация `PROCESS_COMPLETED` становится свойством **любого**
деплоя (UI/API, старые определения при редеплое, classpath) →
state-машина process-model (ADR-006 §3) всегда получает событие и
применяет `{completed, «ЗАВЕРШЕНО»}`; ручное вшивание listener'а в XML
больше не требуется.

## Последствия

- **Scope TASK-013 расширен**: process-engine теперь **в scope**
  (изменения: `StepNormalizationService` + unit-тесты
  `StepNormalizationServiceTest` (+5 кейсов, 9→14) и `ProcessServiceTest`
  (1 кейс дополнен вшитым listener'ом)). Изменение принято решением
  менеджера (DEC-010); согласование архитектуры (итерация 3/3, DEC-007)
  покрывает задачу, расширение — через решение менеджера по Q-DEV-01.
- **Нерегрессия IT process-engine (TASK-012) — ОБЯЗАТЕЛЬНА**
  (TESTING round-02): контракт TASK-012 наружу (REST, `task-events`) —
  без изменений; меняется только результат нормализации моделей без
  listener'а. design.md §13 (NFR-04), §14 (AC-06) — уточнены.
- **Расширение TASK-012 ADR-002** (нормализация): нормализатор теперь
  обеспечивает не только wait-state шагов, но и гарантированный
  process-level завершающий listener'а; семантика идемпотентности
  «исходные байты» расширена (п.5).
- **R14** (design §15): остаточный двойной reorder (поздний `STARTED` →
  поздний `COMPLETED`) терминальным guard'ом (DEC-009) не закрывается —
  принят; DEC-010 устранил основную причину дефекта (отсутствие
  `PROCESS_COMPLETED`).
- **R15** (design §15): операционно — определениям, задеплоенным до
  TASK-012/DEC-010, нужен **редеплой через UI/API** (`GET
  …/processes/{key}/bpmn` → `POST …/processes`): новая версия
  нормализуется движком (wait-state + гарантированный listener).
  Документация — в changes.md round-02; на стенде продемонстрировано
  (Process_1 v3→v4; `demoProcess` без listener'а в XML → «ЗАВЕРШЕНО»,
  self-check.md §4).
- **R16** (design §15): DEC-010 меняет нормализованные байты моделей
  без вшитого listener'а (появляется `extensionElements`) → при
  редеплое «такого же» XML без listener'а создаётся новая версия
  определения (штатная семантика Camunda); дублей одинаковых версий нет
  (`enableDuplicateFiltering`, детерминизм сериализации — unit
  `serializationIsDeterministic`).
- **Наблюдаемость**: DEBUG-лог нормализации включает счётчик добавленных
  listener'ов (без PII).
