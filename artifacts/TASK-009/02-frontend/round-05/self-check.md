# Самопроверка: FRONTEND_DEVELOPMENT, round-05 (TASK-009)

## Команды и результат

Выполнено из `process-ui/frontend`:

| Команда | Результат |
|---|---|
| `npm ci --offline` | EXIT 0 — `added 280 packages, audited 281 packages`, `found 0 vulnerabilities`. Выполнено офлайн (из npm-кэша): по DEC-010 внутренний Nexus `ppod-npm-trusted` отдаёт 401 при сетевой установке (инфраструктурное ограничение, вне кода). Все `resolved`-URL в lock — Nexus (`nexus.dev.ppod.cbr.ru`); сборка воспроизводима из кэша/после восстановления auth |
| `npx tsc --noEmit` | EXIT 0 (без ошибок типов) |
| `npm run build` (vite 5.4.21) | EXIT 0 — `✓ 428 modules transformed`, `✓ built in 2.23s`. Предупреждение о `chunk > 500 kB` (bpmn-js) — не ошибка, ожидаемо (NFR-01/AC-06, риск из design §14) |
| Отладочные скрипты (`/tmp/opencode/probe1.cjs`, `probe2.cjs`, `probe3.cjs`) | Подтвердили: `camunda:*` сохраняются при round-trip; `serviceTask` без реализации детектируется |

## Диагностика (key findings)

1. **`camunda:*` НЕ теряются при round-trip.** `new BpmnModdle({ camunda })`
   `fromXML`→`toXML` на `sample-process.bpmn` сохраняет
   `camunda:delegateExpression` (оба serviceTask), `camunda:executionListener`
   (process + sampleTask), `camunda:historyTimeToLive` и `xmlns:camunda`.
   Моделлер (через `BaseViewer._createModdle` → `new BpmnModdle(moddleOptions)`)
   строит тот же moddle. **Гипотеза (А) DEC-014 опровергнута.**
2. **Первопричина — `serviceTask` без реализации** (гипотеза (Б) подтверждена):
   в ядровом `bpmn-js/lib/Modeler` нет свойств-панели (DEC-009), поэтому новый
   `serviceTask` из палитры не может получить `class`/`delegateExpression`/
   `type`/`expression`/`connector` → `ParseException ENGINE-09005` на деплое.

## Что исправлено

- `findUnimplementedServiceTasks(xml)` в `src/utils/bpmnDiagram.ts` — детектирует
  `serviceTask` без реализации (по `class`/`delegateExpression`/`type`/`expression`
  и `camunda:Connector`).
- `ProcessEditorModal.handleDeploy()` — перед `uploadProcess` вызывает
  `findUnimplementedServiceTasks`; при нахождении проблемных узлов деплой
  отменяется, в панели выводится точное сообщение (не «маскируем»).

## Покрытие

- `sample-process.bpmn` через валидацию → `[]` (нет проблемных узлов) — исходная
  рабочая схема не ломается.
- Документ с `serviceTask` без реализации → выявлен (`stNoImpl`); с
  `delegateExpression` и с `camunda:connector` — корректно не флагуются.
- `npx tsc --noEmit` и `npm run build` — зелёные (исправление не нарушает сборку).

## Известные ограничения

- Полный браузерный `importXML`/`saveXML` в Node/jsdom не запускается (нет
  SVG-геометрии `getBBox`/`transform.baseVal`); подтверждено на moddle-уровне и
  по источнику `BaseViewer.js` (идентичный `BpmnModdle`). То же ограничение — в
  round-04.
- Валидация охватывает `bpmn:ServiceTask` в `flowElements` каждого `bpmn:Process`;
  `serviceTask` в подпроцессе/коллаборациях — через соответствующие in-line
  элементы процесса (охват ошибки движка ENGINE-09005 специфичен для
  `serviceTask`). Вне охвата: `Task`/`BusinessRuleTask`/`ScriptTask` (движок для
  них не выдаёт ENGINE-09005).
- `npm ci` из сети к внутреннему Nexus даёт 401 (DEC-010) — инфраструктурное
  ограничение, вне скоупа кода; для CI требуется восстановить auth к
  `ppod-npm-trusted` и наличие бандлов bpmn-io (отдельный шаг devops/инфры).

## Git-статус зоны

- Изменены только `process-ui/frontend/src/utils/bpmnDiagram.ts` и
  `process-ui/frontend/src/components/ProcessEditorModal.tsx` (эта зона).
- `git diff package.json` — **без изменений от round-05** (новых зависимостей не
  добавлено; в diff к HEAD уже были bpmn-js/bpmn-moddle/camunda-bpmn-moddle из
  прошлых раундов).
- В `package.json`/`package-lock.json` — **0 совпадений** по
  `properties-panel` / `@bpmn-io/properties-panel` / `camunda-bpmn-js`
  (NFR-02/ADR-004/DEC-009/011 соблюдены).
