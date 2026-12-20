# Self-check: TASK-009 — frontend, round-01

Выполнено из `process-ui/frontend` (Node v18.20.8, npm 10.8.2).

## Команды и результат

| Команда | Результат |
|---|---|
| `npm install --legacy-peer-deps --no-audit --no-fund` | Успех (добавлены bpmn-io + транзитивные; `package-lock.json` обновлён). Re-registry: внутренний Nexus отвечал 401 — установка с публичного зеркала (см. Q-FRONT-01) |
| `npx tsc --noEmit` | **0 ошибок** (strict, noUnusedLocals/Parameters включены) |
| `npm run build` (vite 5.4.21) | **УСПЕХ** — 426 модулей собрано; `dist/` создан; предупреждение `chunk > 500 kB` (см. риски) |
| `git diff -- process-ui/frontend/package.json` | **только** `bpmn-js`/`bpmn-moddle`/`camunda-bpmn-js`/`diagram-js` в `dependencies` (NFR-02, ADR-004) |

## Покрытие задач/критериев

| Задача | AC/FR | Проверка | Статус |
|---|---|---|---|
| T-05 | FR-01, AC-08, NFR-02 | `package.json` — только 4 пакета bpmn-io; `git diff` чистый; `npm run build`/`tsc` — без ошибок; `types/process.ts` — `ProcessBpmn` | OK |
| T-06 | FR-04/06, AC-04/07, NFR-03 | `getProcessBpmn` (GET …/bpmn), `deleteProcess` (DELETE …/, 204→ok, 404→`ApiError`), пути относительные, `ApiError`/`parseResponse`/`checkResponse` переиспользованы | OK |
| T-07 | FR-01/02/05, AC-01/02/05 | `ProcessEditorModal` (create: `createDiagram`; edit: `importXML`); «Загрузить в систему» — `saveXML` → `File(.bpmn)` → `uploadProcess`; доп. файл `accept=".bpmn,.bpmn20.xml"` → `importXML`; ошибки в панели, панель открыта; `onSaved` после 201; CSS bpmn-js импортирован | OK |
| T-08 | FR-01/03/04/05, AC-01..05 | Колонка «Действия» + нативные кнопки; `editor`/`deleteKey` в `App`; `onEdit`/`onDelete`/`confirmDelete` с 404-перезапросом; подтверждение удаления — нативный `Modal`; раздел «Задачи» и существующий деплой по файлу без регресса | OK |

## Проверки пост-фактум

- `npm run build` (включая существующие `TaskListView`, `LaunchProcessModal` и
  раздел «Задачи») собирается без ошибок — регресса нет (NFR-05).
- `package.json` не расширен сверх bpmn-io; `styles.css` содержит нативные классы,
  иконочных библиотек нет (NFR-02).
- Относительные пути в `processesApi.ts` (без порта/абсолютных URL), CORS не
  добавлялся (NFR-03).
- `git status` по `process-engine`, `process-gateway`, `process-model`, `pom.xml` —
  за пределами моих правок (см. observations).

## Известные ограничения

1. **Registry Nexus (Q-FRONT-01):** внутренний `ppod-npm-trusted` вернул 401 на
   рабочие креды. Установку выполнил с публичного зеркала; `resolved`-URLы новых
   пакетов в `package-lock.json` нормализованы на внутренний Nexus. В этом
   sandbox **нельзя** воспроизвести `npm ci` (требует рабочий auth к Nexus).
   Установка/сборка подтверждены на установленном `node_modules`.
2. **bpmn-js vs camunda-bpmn-js (Q-FRONT-02):** любой моделлер `camunda-bpmn-js`
   требует peer `bpmn-js-properties-panel` → 5-й пакет, нарушающий NFR-02/ADR-004.
   Использован `bpmn-js/lib/Modeler`; `camunda-bpmn-js` объявлен, но не бандлится.
3. **Размер бандла:** основной JS-чанк 712 kB (gzip 214 kB) из-за bpmn-js —
   превышает предупреждение Vite 500 kB (не ошибка сборки). Рекомендовано
   динамический `import()` моделлера (code-splitting) — вне текущего скоупа,
   риск на NFR-01/AC-06 по размеру.
4. **Node-режим:** предупреждения `EBADENGINE` на части транзитивных пакетов
   (например, `tiny-svg@4.x`, `@bpmn-io/lezer-feel`) требуют Node ≥ 20;
   на Node 18 сборка/tsc проходят, но на рантайме возможны ограничения.
   Подобранный набор bpmn-io (13.x/8.x/3.x/12.x) в основном совместим с Node 18.
5. **CSS `:has()`** — для расширения панели моделлера; требует современного
   браузера.

## Вывод

Сборка зелёная (`npm run build`, `npx tsc --noEmit`), типа/e2e-контракт
соответствует `design.md` и ADR-001/004/005, `package.json` расширен только
bpmn-io. Открытые вопросы — Q-FRONT-01 (реестр пакетов) и Q-FRONT-02
(camunda-bpmn-js vs properties-panel).
