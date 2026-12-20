# План: FRONTEND_DEVELOPMENT, round-02 (TASK-009)

## Основание

- **DEC-009**: использовать ядровой `bpmn-js/lib/Modeler` без свойств-панели; `camunda-bpmn-js`/`bpmn-js-properties-panel` в бандл **не включаются**.
- **DEC-011**: убрать из `package.json` неиспользуемый `camunda-bpmn-js` (он тянет peer `@camunda/example-data-properties-provider` → `@bpmn-io/properties-panel@>=3.41.2`, которой **нет** во внутреннем зеркале `ppod-npm-trusted` → `npm ci` падает с `ETARGET`). Свойств-панель не используется. В зависимостях оставить **только реально импортируемые** bpmn-io-пакеты (ядровой `bpmn-js/lib/Modeler`; `bpmn-moddle`/`diagram-js` — по факту импорта в `src`). Обход через `--legacy-peer-deps`/публичный реестр — отклонён.
- **NFR-02 / ADR-004**: только bpmn.io, минимум, без свойств-панели и иконочных наборов.

## Задачи (закрываем)

Доработка раунда round-01, вызванная DEC-011: чистка неиспользуемых зависимостей bpmn-io в `process-ui/frontend`. Это напрямую относится к **T-05** (зависимость bpmn-io) и косвенно к NFR-02/ADR-004/AC-08 (bpmn-io собирается во фронтенд-сборке без ошибок), NFR-01/AC-06 (воспроизводимый `npm ci` в сборке).

## Факт импорта в `src/**`

| Пакет | Прямой импорт в `src` | Нужен? |
|---|---|---|
| `bpmn-js` | `src/components/ProcessEditorModal.tsx`: `import BpmnModeler from 'bpmn-js/lib/Modeler'` + CSS `bpmn-js/dist/assets/*.css`, `bpmn-font/css/bpmn-embedded.css` | **да — оставить** |
| `bpmn-moddle` | нет прямого импорта | нет как прямая зависимость (приходит транзитивно из `bpmn-js`) |
| `diagram-js` | нет прямого импорта | нет как прямая зависимость (приходит транзитивно из `bpmn-js`) |
| `camunda-bpmn-js` | нет импорта | **нет — удалить** (источник ETARGET) |
| `@bpmn-io/*`, `@camunda/*` | нет импорта | нет (только транзитивные, исчезают с `camunda-bpmn-js`) |

`bpmn-moddle` и `diagram-js` остаются в `node_modules` как **транзитивные** зависимости `bpmn-js` (14.0.0-standalone/de ps bpmn-js 13.2.2 зависит от `bpmn-moddle@^8.0.0` и `diagram-js@^12.2.0`), поэтому сборка/типизация не ломаются — см. `self-check.md`.

## Порядок действий

1. `process-ui/frontend/package.json`: в `dependencies` удалить `camunda-bpmn-js`, `bpmn-moddle`, `diagram-js`; оставить только `bpmn-js` (13.2.2) + `react`/`react-dom`.
2. `npm install` — пересобрать `package-lock.json` (убедиться, что `properties-panel`/`camunda-bpmn-js` исчезли).
3. Проверка: `npm ci` → ок (без ETARGET); `npm run build` → ок; `npx tsc --noEmit` → 0 ошибок.
4. (Доп.) Попытка `./mvnw -B -pl process-ui verify` — подтвердить `npm ci` в Maven-контексте.
5. Записать артефакты `02-frontend/round-02/`.

## Затрагиваемые файлы

- `process-ui/frontend/package.json` — удаление 3 неиспользуемых зависимостей.
- `process-ui/frontend/package-lock.json` — пересборка (пересчёт tree, удаление `camunda-bpmn-js` и его транзитивных).
- `artifacts/TASK-009/02-frontend/round-02/**` — артефакты шага.

## Не затрагиваются

- `src/**` (импорт моделлера уже ядровой `bpmn-js/lib/Modeler` — правка не требуется).
- `process-engine/**`, `process-gateway/**`, `process-model`, `pom.xml`, `01-architecture/**`, `00-intake/**`, `03-testing/**`.
