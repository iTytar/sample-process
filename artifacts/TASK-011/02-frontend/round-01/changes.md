# Changes: FRONTEND_DEVELOPMENT, round-01 (TASK-011)

Зоны: `process-ui/frontend/**` (код) + `artifacts/TASK-011/02-frontend/**` (артефакты).
Backend не изменён (NFR-03). `utils/bpmnDiagram.ts`, `api/processesApi.ts`,
`types/process.ts`, `App.tsx`, `ProcessListView.tsx` — без изменений.

## process-ui/frontend

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `package.json` | `dependencies`: +4 **строгой** версии: `bpmn-js-properties-panel@5.0.0`, `@bpmn-io/properties-panel@3.3.2`, `camunda-bpmn-js-behaviors@1.0.0`, `zeebe-bpmn-moddle@0.19.0` (npm записал caret — приведено к строгим версиям по ADR-001; затем lock re-sync) | Официальный bpmn.io-стек свойств-панели поколения bpmn-js 13 (DEC-005, ADR-001/002); прямые зависимости — только bpmn.io-семейство (NFR-02) | T-01 |
| `package-lock.json` | +43 пакета (4 новых + транзитные codemirror/feelers/… из публичного реестра), `resolved` новых → `registry.npmjs.org`, остальные 276 — без изменений (`nexus.dev.ppod.cbr.ru`); lockfileVersion 3 | Репродуктивная установка для Maven-билда (`npm ci`, Node 22.11/npm 10.9); публичный реестр по DEC-003 (внутреннее зеркало не содержит новые bpmn-io-пакеты, DEC-010) | T-01 |
| `src/types/bpmn-js-properties-panel.d.ts` | **Новый**: `declare module 'bpmn-js-properties-panel'` (`BpmnPropertiesPanelModule`, `BpmnPropertiesProviderModule`, `CamundaPlatformPropertiesProviderModule` — `any`) + декларация CSS `@bpmn-io/properties-panel/assets/properties-panel.css` | Пакет без `.d.ts`; `strict` соблюдён (стиль `bpmn-moddle.d.ts`) | T-02 |
| `src/types/camunda-bpmn-js-behaviors.d.ts` | **Новый**: `declare module 'camunda-bpmn-js-behaviors/lib/camunda-platform'` (default export, `any`) | Пакет без `.d.ts`, корневая точка входа отсутствует в тарабале (гейт T-01); импортируется README-субпуть | T-02 |
| `src/components/ProcessEditorModal.tsx` | (1) Импорты: `BpmnPropertiesPanelModule`/`BpmnPropertiesProviderModule`/`CamundaPlatformPropertiesProviderModule`, behaviors (default, субпуть `lib/camunda-platform`), CSS панели; (2) `panelRef` + `additionalModules: [BpmnPropertiesPanelModule, BpmnPropertiesProviderModule, CamundaPlatformPropertiesProviderModule, camundaPlatformBehaviors]`, конфиг modeler `propertiesPanel: { parent: panelRef.current }`; `moddleExtensions` — без изменений; (3) ошибка инициализации modeler/панели → `setError(...)` (не проглатывается, §8/§9.5); (4) cleanup `modeler.destroy()` → ref null (панель — сервис моделлера, `diagram.destroy` → `detach` — отдельного `panel.destroy()` в API 5.0.0 нет, гейт T-01); (5) JSX: `.process-editor-body` с `.process-editor-canvas` + `.process-editor-props`; (6) текст ошибки незадействованного serviceTask — упоминание свойства-панели; логика `handleDeploy`/`handleFileChange`/`resolveFileName`/`ensureDiagram`/`ensureExecutable`/`findUnimplementedServiceTasks` — **без изменений** | FR-01..FR-05 (панель в обоих режимах, DEC-004; camunda-атрибуты, DEC-002; раскладка ADR-003; защита + понятная ошибка FR-05/AC-05) | T-03, T-05 |
| `src/styles.css` | `.modal-panel:has(.process-editor)`: `max-width: 64rem→88rem`, `width: 90vw→95vw`; новый `.process-editor-body` (row, gap 0.75rem); `.process-editor-canvas`: `width:100% → flex:1 1 auto; min-width:0`; новый `.process-editor-props` (flex 0 0 22rem, min 18rem, 60vh, overflow auto, border) | Раскладка canvas+панель справа, оба режима (ADR-003, design §9.1); локализация только `.process-editor*`-классами (NFR-04, R5 — внутренние классы панели не переопределяем) | T-04 |
| `tests/bpmnDiagram.unit.mjs` | **Новый**: unit-проверки `node:assert` + esbuild-бандл утилиты (esbuild уже в node_modules через vite — новых зависимостей нет; в проекте тест-раннера нет, состав deps ограничен NFR-02): 12 сценариев — 5 видов реализации serviceTask → `[]`; нереализованный → id в списке (смешанная схема); без serviceTask → `[]`; `ensureExecutable` (isExecutable + round-trip `camunda:*`); `ensureDiagram` (генерация DI + round-trip `camunda:assignee/candidateUsers/class`, схема с DI — без изменений) | Т-06: AC-02/AC-04/AC-05, FR-05/FR-06, DEC-014 не регрессирует. Запуск: `node tests/bpmnDiagram.unit.mjs` | T-06 |

## process-ui/frontend — без изменений (контроль)

`src/utils/bpmnDiagram.ts`, `src/api/processesApi.ts`, `src/api/tasksApi.ts`,
`src/types/process.ts`, `src/types/task.ts`, `src/types/bpmn-moddle.d.ts`,
`src/App.tsx`, `src/main.tsx`, `src/components/{Modal,ProcessListView,TaskListView,TaskCreateForm,LaunchControl,LaunchProcessModal,Sidebar}.tsx`,
`index.html`, `vite.config.ts`, `tsconfig*.json`, `bpmn-js@13.2.2`/`bpmn-moddle@8.1.0`/
`camunda-bpmn-moddle@7.0.1` (ADR-002/004).

## artifacts

| Файл | Что |
|---|---|
| `artifacts/TASK-011/02-frontend/round-01/plan.md` | план, результат гейта T-01 (R1), отклонения псевдокода §9.2 |
| `artifacts/TASK-011/02-frontend/round-01/changes.md` | данный файл |
| `artifacts/TASK-011/02-frontend/round-01/self-check.md` | команды, покрытия, ручной сценарий, dist до/после, git-зоны |
| `artifacts/TASK-011/02-frontend/round-01/questions-to-manager.md` | вопросы (см. файл) |
| `artifacts/TASK-011/02-frontend/round-01/step.json` | статус и вердикт |
