# Tasks: TASK-011 — декомпозиция для frontend-разработчика

- Роль: architect (шаг ARCHITECTURE, round-01)
- Источник: `design.md` (ревизия 1), ADR-001..004
- Зона записи: `process-ui/frontend/**` + `artifacts/TASK-011/**` (NFR-05)
- Backend не изменяется (NFR-03). Раунд разработки = новый `round-NN` в
  `02-development`/`02-frontend`.

Зависимости: T-01 → T-02 → T-03 → T-04 → T-05 → T-06 → T-07 (последовательно).

## T-01. Зависимости свойств-панели (гейт: Camunda-7 provider присутствует)

- `package.json` → `dependencies` (строгие версии, ADR-001):
  `bpmn-js-properties-panel@5.0.0`, `@bpmn-io/properties-panel@3.3.2`,
  `camunda-bpmn-js-behaviors@1.0.0`, `zeebe-bpmn-moddle@0.19.0`.
- Установка — **публичный реестр** (DEC-003):
  `npm install --registry https://registry.npmjs.org <пакеты>`, без
  `--legacy-peer-deps`; обновлённый `package-lock.json` — в коммит
  (Maven-билд: `npm ci`, Node 22.11/npm 10.9).
- **Обязательная проверка (R1):** экспорты установленного
  `bpmn-js-properties-panel` — наличие provider'а Camunda Platform 7
  (camunda: поля serviceTask/userTask) и точные имена/пути импорта:
  `PropertiesPanel`, `PropertiesPanelModule` (default vs platform-презет),
  `CamundaPlatform7Module` из `camunda-bpmn-js-behaviors`, путь CSS
  (`dist/assets/…`). Зафиксировать в `plan.md`/`self-check.md`.
- Фолбэк (по design.md §14 R1): более новая `5.x` с peer `bpmn-js >= 11.5`;
  если ни в одной 5.x нет Camunda-7 provider'а — **остановиться**,
  `questions-to-manager.md` (BLOCKED), дальше не продолжать.
- Критерий готовности: `npm ci && npm run build` — без ошибок (declarations из
  T-02 ещё не требуются — до T-02 сборка может падать на TS-импортах, допустимо;
  критерий T-01 — установка + проверка экспортов + lock).

## T-02. TypeScript-декларации (пакеты без типов)

- `src/types/bpmn-js-properties-panel.d.ts`:
  `declare module 'bpmn-js-properties-panel'` — `PropertiesPanel`
  (constructor `{ root: HTMLElement }`, `destroy()`), `PropertiesPanelModule`.
- `src/types/camunda-bpmn-js-behaviors.d.ts`:
  `declare module 'camunda-bpmn-js-behaviors'` — `CamundaPlatform7Module`.
- Стиль — как `src/types/bpmn-moddle.d.ts` (упрощённая типизация, `any` где
  нужно; `strict` соблюдён).
- Критерий готовности: `npx tsc --noEmit` — без ошибок (после T-03 — итого).

## T-03. `ProcessEditorModal.tsx`: инициализация панели (ADR-003)

- Импорты: панель, модули, `PropertiesPanel`-CSS; `panelRef`.
- В существующем `useEffect` (инициализация modeler): `new PropertiesPanel({ root })`,
  `additionalModules: [PropertiesPanelModule, CamundaPlatform7Module]`,
  `panel` в конфиге modeler; `moddleExtensions` — без изменений.
- Cleanup: `panel.destroy()` → `modeler.destroy()` → refs null (порядок §9.2).
- Новая div-контейнер `.process-editor-props` рядом с canvas (в
  `.process-editor-body`).
- Ошибка инициализации — `setError(...)` (не проглатывать; §8).
- Логика `handleDeploy`/`handleFileChange`/`resolveFileName` — без изменений
  (кроме текста ошибки — T-05).
- Критерий готовности: `npx tsc --noEmit` + `npm run build` — без ошибок;
  ручной smoke: панель открывается в create и edit, выбор задачи показывает
  camunda-поля (T-04 после стилей).

## T-04. `styles.css`: раскладка и стили панели (ADR-003)

- `.process-editor-body` (row, gap), `.process-editor-canvas` (flex:1; 60vh),
  `.process-editor-props` (22rem; 60vh; overflow auto; border) — под
  `.process-editor`.
- `.modal-panel:has(.process-editor)`: `max-width: 88rem; width: 95vw`;
  узкие экраны — панель min 18rem.
- Локализация: только `.process-editor*`-классы; точечные переопределения CSS
  панели — только под `.process-editor-props` (R5).
- Критерий готовности: визуально — canvas + панель справа в обоих режимах,
  без конфликтов со стилистикой модала/остального UI.

## T-05. Текст ошибки `findUnimplementedServiceTasks` (FR-05, ADR-004)

- `handleDeploy`: сообщение «Укажите реализацию для узл(а/ов): …
  (задайте реализацию в свойства-панели: camunda:delegateExpression /
  camunda:class / camunda:type / camunda:expression / camunda:connector)».
- Логика `findUnimplementedServiceTasks` и порядок проверок — без изменений.
- Критерий готовности: сервис-task без реализации → деплой не выполняется,
  панель открыта, сообщение с указанием панели (AC-05).

## T-06. Unit-проверки и регрессия (AC-01..06, FR-06)

- Unit-тесты (frontend, зона разработчика): `findUnimplementedServiceTasks` —
  (а) реализованный serviceTask (каждый из 5 видов реализации) → `[]`;
  (б) нереализованный → id в списке (поведение DEC-014 не изменилось).
  Round-trip: `ensureExecutable`/`ensureDiagram` с `camunda:*` (assignee,
  delegateExpression, historyTimeToLive) → атрибуты в выходном XML.
- Ручной сценарий (зафиксировать в `self-check.md`):
  1. create: serviceTask → панель: delegateExpression → деплой → 201 (AC-02);
  2. create: userTask → assignee/candidateUsers/candidateGroups → деплой
     (AC-03, XML — по `GET .../bpmn`);
  3. edit `sampleProcess` → выбрать serviceTask → `camunda:delegateExpression`
     виден в панели (round-trip, AC-04); изменить атрибут → деплой →
     версия +1, старая сохранена (AC-01/AC-04);
  4. serviceTask без реализации → деплой блокируется сообщением (AC-05);
  5. открыть/закрыть редактор N раз (destroy без ошибок консоли, R9);
  6. регрессия: импорт `.bpmn`, удаление процесса, раздел «Задачи», запуск
     процесса (FR-06).
- Критерий готовности: пункты 1–6 пройдены; `npm run build`/`npx tsc --noEmit` —
  без ошибок.

## T-07. Сборка в Maven-контексте (NFR-01/AC-06)

- `./mvnw -B verify` (модуль `process-ui`: `npm ci` по закоммиченному lock →
  `npm run build` → копирование `dist`) — BUILD SUCCESS.
- В `self-check.md` зафиксировать: размер `dist/` до/после (R2), состав
  `package.json` (NFR-02: только +4 bpmn-io), что backend не изменён (git diff).
- Критерий готовности: `./mvnw -B verify` — BUILD SUCCESS; git diff ограничен
  `process-ui/frontend/**` и `artifacts/TASK-011/**` (NFR-03/05).

## Для тестировщика (TESTING, зона `*IT.java`)

- IT-сценарии (по AC-01..05): деплой XML с camunda-атрибутами (как отдаёт UI) →
  `GET /api/v1/processes/{key}/bpmn` — атрибуты присутствуют; запуск процесса с
  userTask → assignee/candidates у задачи в движке (AC-03); сервис-task без
  реализации → 400/500 от движка (защита AC-05 — клиентская, IT проверяет
  поведение движка); версия инкрементируется, старая сохраняется (AC-04).
- `./mvnw -B verify` — BUILD SUCCESS (AC-06).
