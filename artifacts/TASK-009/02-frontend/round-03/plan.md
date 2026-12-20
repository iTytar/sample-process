# План: FRONTEND_DEVELOPMENT, round-03 (TASK-009)

- Роль: frontend
- Раунд: round-03
- Причина: **DELIVERY_REWORK, DEC-012** — дефект пользователя «при „Редактировать“ — не удалось загрузить схему процесса».
- Основа: `00-intake/decisions.md` (DEC-009, DEC-011, DEC-012), `00-intake/requirements.md` (NFR-02, AC-08), `01-architecture/design.md` (§9.2, ADR-004/005), `01-architecture/tasks.md` (T-07), код `process-ui/frontend/**`, `process-engine/src/main/resources/bpmn/sample-process.bpmn`.

## Диагноз (DEC-012)

Деплоенный `sample-process.bpmn` использует namespace **`camunda:`** (`camunda:historyTimeToLive="30"`, `camunda:executionListener`, `camunda:delegateExpression`), а ядровой `bpmn-js/lib/Modeler` (оставшийся после DEC-009/DEC-011) **не знает Camunda-расширение** → `importXML(initialBpmn)` в `ProcessEditorModal.tsx` (стр. ~58) отклоняет схему → «Не удалось загрузить схему процесса». Деплой при создании не зависел от моделлера (идёт через сервер, который понимает `camunda:`), поэтому падало только редактирование.

## Задачи раунда

| № | Что | Затрагиваемые файлы | Задача |
|---|---|---|---|
| 1 | Добавить в `dependencies` легковесное расширение **`camunda-bpmn-moddle`** явной версии, совместимой с `bpmn-js@13.2.2`, без свойства-панели | `process-ui/frontend/package.json`, `package-lock.json` | T-07 (T-05 — зависимость bpmn-io) |
| 2 | Зарегистрировать Camunda moddle-расширение в `BpmnModeler` через `moddleExtensions` | `process-ui/frontend/src/components/ProcessEditorModal.tsx` | T-07 |
| 3 | Проверки: `npm ci`, `npm run build`, `npx tsc --noEmit` | — | NFR-02, AC-08 |
| 4 | Проверка `git diff package.json` — добавлен только `camunda-bpmn-moddle` (в рамках bpmn-io, свойства-панели нет) | — | NFR-02, ADR-004 |
| 5 | Подтвердить `./mvnw -B -pl process-ui verify` (npm-ci + build) | — | NFR-01, AC-06 |

## Подход к fix

1. **Выбор версии.** Внутреннее зеркало `ppod-npm-trusted` содержит `camunda-bpmn-moddle` версий `3.2.0`, `5.1.2`, `7.0.1`. `5.1.2` объявляет peer `bpmn-js ^6||^7||^8` → с `bpmn-js@13.2.2` даст `ERESOLVE` на `npm ci`. `7.0.1` — **descriptor-only** пакет (`resources/camunda.json`, без `peerDependencies`/`dependencies`, 4 kB), совместим с любым `bpmn-js` и именно он соответствует новой «лёгкой» схеме Camunda moddle для bpmn-io — выбираю **`7.0.1`** (явная версия).
2. **Импорт/регистрация.** `camunda-bpmn-moddle@7.0.1` **не** содержит `lib/camunda-bpmn-moddle` (путь из ТЗ для этого пакета неверен — он есть только в старых JS-версиях). Правильный модуль — descriptor-файл **`camunda-bpmn-moddle/resources/camunda.json`** (JSON-объект moddle-дескриптора с `name: Camunda`, `uri`, `prefix: camunda`, `types`). Импортирую его как default (в `tsconfig.json` включён `resolveJsonModule: true`, Vite собирает JSON-импорты) и передаю в `moddleExtensions: { camunda: camundaModdle }` (тип `ModdleExtension = {}` в `bpmn-js` — совместим).
3. **Проверка работоспособности.** Pегрессионный smoke-тест: через установленный транзитивно `bpmn-moddle` + `resources/camunda.json` распарсить исходный `sample-process.bpmn` → подтвердить, что Camunda-атрибуты читаются (`historyTimeToLive=30`, 0 warnings).
4. `importXML(initialBpmn)` для `edit` остаётся как есть — теперь с Camunda-расширением он проходит; `createDiagram`/`saveXML` для `create` — без изменений.

## Ограничения

- Зона записи: `process-ui/frontend/package.json`, `package-lock.json`, `src/components/ProcessEditorModal.tsx`, `artifacts/TASK-009/02-frontend/round-03/**`. Backend/gateway/model, `pom.xml`, `00-intake/**`, `01-architecture/**`, `03-testing/**` — не трогаю.
- Свойства-панель (`@bpmn-io/properties-panel`, `camunda-bpmn-js`) в бандл не входит (DEC-009/011, NFR-02, ADR-004).
- Секреты не выводить (`.npmrc` не изменялся и не коммитится).
