# Plan: FRONTEND_DEVELOPMENT, round-01 (TASK-011)

- Роль: frontend
- Входы: `01-architecture/design.md` (рев. 1), ADR-001..004, `tasks.md` (T-01..T-07),
  `00-intake/decisions.md` (DEC-001..DEC-006, стек свойств-панели — DEC-005).
- Зоны записи: `process-ui/frontend/**`, `artifacts/TASK-011/02-frontend/**` (NFR-05).

## Задачи и порядок (последовательно, как в tasks.md)

| # | Задача | Что делаю | Файлы |
|---|---|---|---|
| 1 | T-01 | Установка 4 bpmn-io-зависимостей строгой версии из публичного `registry.npmjs.org` (DEC-003), без `--legacy-peer-deps`; **гейт R1** — проверка экспортов установленного пакета | `package.json`, `package-lock.json` |
| 2 | T-02 | TS-декларации пакетов без типов (стиль `bpmn-moddle.d.ts`) | `src/types/bpmn-js-properties-panel.d.ts`, `src/types/camunda-bpmn-js-behaviors.d.ts` |
| 3 | T-03 | Инициализация свойств-панели в `ProcessEditorModal` (additionalModules + `propertiesPanel: { parent }`), контейнер `.process-editor-props`, cleanup, ошибка инициализации → `setError` | `src/components/ProcessEditorModal.tsx` |
| 4 | T-04 | Раскладка canvas+панель справа, расширение модала, стили панели (локализация `.process-editor*`) | `src/styles.css` |
| 5 | T-05 | Текст ошибки `findUnimplementedServiceTasks` — упоминание свойства-панели (логика без изменений) | `src/components/ProcessEditorModal.tsx` |
| 6 | T-06 | Unit-проверки `findUnimplementedServiceTasks`/`ensureExecutable`/`ensureDiagram` + round-trip `camunda:*`; ручной сценарий 1–6 → `self-check.md` | `tests/bpmnDiagram.unit.mjs` |
| 7 | T-07 | `./mvnw -B verify` — BUILD SUCCESS; размер dist до/после, состав `package.json`, git-diff-зоны → `self-check.md` | — (проверка) |

## Результат гейта T-01 (R1) — экспорты установленного `bpmn-js-properties-panel@5.0.0`

Проверено по `dist/index.esm.js` (единственный ESM-вход; `package.json` пакета
без `exports`/`types`), README пакета, `@bpmn-io/properties-panel@3.3.2` и
`camunda-bpmn-js-behaviors@1.0.0` (после установки):

- **Camunda Platform 7 provider — присутствуюЕТ.** Именованный экспорт
  `CamundaPlatformPropertiesProviderModule` (модуль-провайдер camunda-атрибутов).
  В бандле подтверждены поля: `camunda:class`, `camunda:delegateExpression`,
  `camunda:type`, `camunda:expression`, `camunda:Connector` (serviceTask) и
  `camunda:assignee`, `camunda:candidateUsers`, `camunda:candidateGroups`,
  `camunda:formKey` (userTask) → FR-02/FR-03 закрываются.
- Экспорты пакета: `BpmnPropertiesPanelModule`, `BpmnPropertiesProviderModule`,
  `CamundaPlatformPropertiesProviderModule`, `ZeebePropertiesProviderModule`,
  `ZeebeTooltipProvider`, `useService`. **`PropertiesPanelModule`/default-пресет
  и `CamundaPlatform7Module` в этой версии НЕ существуют** (имена из
  псевдокода design §9.2 — неактуальны; design §9.2/§14 R1 передавал точные
  имена/пути на проверку T-01 — фолбэк на другую 5.x **не требуется**).
- `PropertiesPanel` (класс) — в `@bpmn-io/properties-panel` (экспорт
  `PropertiesPanel` подтверждён) и используется **внутри**
  `BpmnPropertiesPanelModule`: панель — внутренний сервис моделлера,
  монтируется в контейнер через конфиг `propertiesPanel: { parent: HTMLElement }`
  (в README пакета; в бандле: `config.propertiesPanel` → `attachTo(parent)`,
  `diagram.destroy` → `detach()`).
- **Порядок разрушения (§9.2/§14 R9):** отдельного объекта панели с
  `destroy()` нет — панель разрушается в `modeler.destroy()`
  (`diagram.destroy` → `detach`). Cleanup: `modeler.destroy()` → ref = null.
  Наблюдаемое поведение R9 проверяется ручным сценарием (открыть/закрыть N раз).
- **Behaviors:** корневой `main` пакета `camunda-bpmn-js-behaviors` —
  `lib/index.js`, **файл отсутствует в npm-тарабале** → импорт из корня пакета
  невозможен; документированный в README субпуть:
  `import camundaPlatformBehaviors from 'camunda-bpmn-js-behaviors/lib/camunda-platform'`
  (default export — diagram-js модуль behaviors Camunda Platform 7:
  conditional flows, copy-paste, user-task forms).
- **CSS:** `@bpmn-io/properties-panel/assets/properties-panel.css`
  (не `dist/assets/…`, как в псевдокоде design — путь подтверждён по
  README/структуре пакета 3.3.2).
- Путь импорта moddle-дескриптора `camunda-bpmn-moddle/resources/camunda.json` —
  без изменений (как в TASK-009). `camunda-bpmn-moddle@7.0.1` не содержит
  `lib/` (CamundaExtensionModule недоступен и **не требуется**: панель читает
  camunda-атрибуты через moddle-дескриптор, round-trip уже работает — DEC-012).
- `zeebe-bpmn-moddle@0.19.0` — только для peer `camunda-bpmn-js-behaviors`
  (design §7.1), в `moddleExtensions` не регистрируется.

**Вывод гейта: PASS.** Provider Camunda Platform 7 в `bpmn-js-properties-panel@5.0.0`
присутствует → фолбэк не нужен, BLOCKED не требуется, работа продолжена.

## Отклонения от псевдокода design §9.2 (уточнены гейтом T-01, в рамках design)

| design §9.2 (псевдокод) | Реализация (фактический API 5.0.0) |
|---|---|
| `import { PropertiesPanel, PropertiesPanelModule } from 'bpmn-js-properties-panel'` | `import { BpmnPropertiesPanelModule, BpmnPropertiesProviderModule, CamundaPlatformPropertiesProviderModule } from 'bpmn-js-properties-panel'` |
| `import { CamundaPlatform7Module } from 'camunda-bpmn-js-behaviors'` | `import camundaPlatformBehaviors from 'camunda-bpmn-js-behaviors/lib/camunda-platform'` |
| `new PropertiesPanel({ root })` + `panel` в конфиге modeler | `propertiesPanel: { parent: panelRef.current }` в конфиге modeler |
| `panel.destroy()` → `modeler.destroy()` | `modeler.destroy()` (панель — сервис моделлера, `diagram.destroy` → `detach`) |
| CSS `@bpmn-io/properties-panel/dist/assets/…` | `@bpmn-io/properties-panel/assets/properties-panel.css` |

Намерения ADR-001/002/003/004 и DEC-001..DEC-005 сохранены полностью:
официальная панель bpmn.io, Camunda-7 provider, behaviors, без апгрейда ядра,
canvas+панель справа, конвейер деплоя без изменений.

## Замечания по зоне

- В рабочем дереве git **до начала раунда** уже были незакоммиченные изменения
  других задач (process-engine/process-model/… и часть process-ui из
  TASK-009/010) — не мои; коммит этого шага включает **только** файлы зон
  `process-ui/frontend/**` (изменённые/новые по TASK-011) и
  `artifacts/TASK-011/02-frontend/**`.
- Файлы без изменений (по ТЗ): `utils/bpmnDiagram.ts`, `api/processesApi.ts`,
  `types/process.ts`, `App.tsx`, `ProcessListView.tsx`, ядро `bpmn-js@13.2.2`
  (ADR-002), backend.
