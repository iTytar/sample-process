# Plan: FRONTEND_DEVELOPMENT, rework round-02 (TASK-011)

- Роль: frontend
- Причина раунда: `TESTING_REWORK` — фикс **DEC-008** (ответ пользователя на Q-TEST-02):
  гарантировать дефолтный `camunda:historyTimeToLive` у новых процессов (create-поток),
  чтобы деплой новой схемы не падал 400 (enforceTTL, ENGINE-12018 →
  «Некорректный BPMN-файл»).
- Входы: `00-intake/decisions.md` (DEC-008), `03-testing/round-01/test-report.md`
  (раздел Q-TEST-02) и `questions-to-manager.md` (Q-TEST-02), код
  `process-ui/frontend/src/components/ProcessEditorModal.tsx`,
  `src/utils/bpmnDiagram.ts`, `tests/bpmnDiagram.unit.mjs`, backend-конвенция
  (только чтение): `process-engine/src/main/resources/bpmn/sample-process.bpmn`,
  `process-engine/src/test/resources/it/*.bpmn`,
  `ProcessTaskAttributesIT.java`/`ProcessBpmnAndDeleteApiIT.java`.
- Зоны записи: `process-ui/frontend/**`, `artifacts/TASK-011/02-frontend/round-02/**`.
  DEF-001 (DEC-007) — зона tester, в этот раунд не входит.

## Задачи

| # | Рабочий пункт (DEC-008) | Что делаю | Файлы |
|---|---|---|---|
| 1 | Дефолтный TTL в create-потоке | Новая утилита `ensureHistoryTtl(xml)` + константа `DEFAULT_HISTORY_TIME_TO_LIVE` в `utils/bpmnDiagram.ts` | `src/utils/bpmnDiagram.ts` |
| 2 | Подключение в конвейер деплоя | Вызов `ensureHistoryTtl` в `handleDeploy` сразу после `ensureExecutable` (единая точка нормализации XML перед POST — покрывает create, edit и «доп. загрузка .bpmn») | `src/components/ProcessEditorModal.tsx` |
| 3 | Unit-тесты (create / edit / idempotency) | 4 новых сценария в `tests/bpmnDiagram.unit.mjs` (см. self-check) | `tests/bpmnDiagram.unit.mjs` |
| 4 | Проверки | `node tests/bpmnDiagram.unit.mjs`, `npx tsc --noEmit`, `npm run build` — без ошибок | — |

Полный `./mvnw -B verify` **не выполняю** (по ТЗ: прогонит тестировщик в
TESTING round-02 вместе с фиксом DEF-001).

## Выбор места установки дефолта TTL — обоснование

Два кандидата по ТЗ: (A) в `ProcessEditorModal` после `modeler.createDiagram()`
через live-модель; (B) утилита в `utils/bpmnDiagram.ts` в конвейере деплоя.
**Выбран (B)** — самый чистый вариант:

1. **Единая точка нормализации deploy-XML.** `handleDeploy` — единственное место,
   где все потоки (create, edit, «доп. загрузка .bpmn» в любом режиме) сходятся
   перед `POST /api/v1/processes`; паттерн уже установлен `ensureExecutable`
   (дефект B, round-04) — новая функция — его точный аналог.
2. **Тестируемость.** ТЗ требует unit-тесты в `tests/bpmnDiagram.unit.mjs`
   (чистые XML-сценарии «XML в → XML на выход») — только функция-утилита
   поддается этим проверкам; вариант (A) живёт в React-цикле жизненного цикла
   и unit-проверкой в этом файле не покрыт.
3. **Бонус-покрытие «доп. загрузки файла».** Пользователь в режиме create/edit
   может импортировать внешний `.bpmn` без TTL и задеплоить — вариант (A)
   (только после `createDiagram`) эту дыру не закрывает, вариант (B) — закрывает.
4. **Не затирает edit-поток.** Функция ставит TTL **только если его нет**:
   если у всех процессов TTL задан — возвращает исходный XML byte-в-byte
   (без повторной сериализации) → существующие значения «не задеты» логикой.
5. Вариант (A) дополнительно требует обращения к live-модели
   (`canvas.getRootElement()` + `modeling.updateProperties`) — больше кода,
   больше surface для ошибок, при этом не даёт ничего сверх (B).

## Выбор значения дефолта — `"30"` (числовая форма)

- Серверная конвенция (проверено чтением, backend не менял): **все** IT-ресурсы
  `process-engine/src/test/resources/it/*.bpmn` (`test-process.bpmn`,
  `task-user-process.bpmn`, `global-node-events-process.bpmn`,
  `manual-node-listener-process.bpmn`, `invalid-model.bpmn`), демо
  `sample-process.bpmn` и строковые конструкторы моделей в
  `ProcessTaskAttributesIT.java`/`ProcessBpmnAndDeleteApiIT.java` используют
  `camunda:historyTimeToLive="30"` — число (дни, спецификация Camunda 7;
  комментарий в IT: «конвенция всех IT-ресурсов», движок с enforceTTL
  отклоняет модель без TTL — ENGINE-12018).
- Значение `"30"` — то, что принимают IT/движок; ISO-8601 `"P30D"` в проектную
  конвенцию не входит и не использовалась ни в одном BPMN-артефакте проекта,
  поэтому не применялась.
- Эмпирически подтверждено (node-проверка перед реализацией):
  `camunda-bpmn-moddle@7.0.1` дескриптор `camunda:Process`
  (extends `bpmn:Process`) читает `historyTimeToLive` как свойство типа String
  и корректно сериализует его обратно (round-trip цел); `$type` остаётся
  `bpmn:Process` → фильтр процессов в стиле `ensureExecutable` работает без
  изменений.
- Значение вынесено в константу `DEFAULT_HISTORY_TIME_TO_LIVE` (не «магическая»
  строка), доступна тестам.

## Ограничения/не ломается

- Round-trip `camunda:*` (assignee, candidateUsers, delegateExpression и т.д.)
  через moddle не меняется: `ensureHistoryTtl` использует тот же
  `createModdle()` (bpmn-moddle + camunda-bpmn-moddle), что и
  `ensureExecutable`/`ensureDiagram`; повторная сериализация происходит только
  при фактическом изменении.
- Backend (`src/main/**`, `pom.xml`, `*IT.java`), ADR/design-артефакты, ядро
  `bpmn-js@13.2.2` — не затрагиваются (NFR-03/ADR-004).
