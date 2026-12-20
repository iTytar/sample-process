# Изменения: FRONTEND_DEVELOPMENT, round-02 (TASK-009)

Причина раунда: **DEC-011** (деривация DEC-009) — убрать неиспользуемый `camunda-bpmn-js`, который тянул peer `@camunda/example-data-properties-provider` → `@bpmn-io/properties-panel@>=3.41.2`, отсутствующий во внутреннем зеркале `ppod-npm-trusted` (есть только 3.34.0) → `npm ci` падал с `ETARGET`. Решение — оставить только реально импортируемые bpmn-io-пакеты (ядровой `bpmn-js/lib/Modeler`), без свойств-панели (DEC-009, NFR-02, ADR-004).

| Файл | Изменение | Зачем | Задача |
|---|---|---|---|
| `process-ui/frontend/package.json` | В `dependencies` удалены `camunda-bpmn-js` (3.1.0), `bpmn-moddle` (8.1.0), `diagram-js` (12.8.1). Осталось: `bpmn-js` 13.2.2, `react`, `react-dom`. | `camunda-bpmn-js` не импортируется (смотри `ProcessEditorModal.tsx` — ядровой `bpmn-js/lib/Modeler`) и он — единственный источник недоступного peer `@bpmn-io/properties-panel@>=3.41.2` → `ETARGET`. `bpmn-moddle`/`diagram-js` не импортируются напрямую в `src` и приходят как транзитивные зависимости `bpmn-js` (T-05 — зависимость bpmn-io; NFR-02, ADR-004 — минимум, без свойств-панели; DEC-011) | T-05 |
| `process-ui/frontend/package-lock.json` | Пересобран через `npm install`: из tree убраны `camunda-bpmn-js`, `@camunda/example-data-properties-provider`, `@bpmn-io/properties-panel` (пеер-ссылка), `bpmn-js-element-templates`, `bpmn-js-color-picker`, `diagram-js-minimap` и прочие транзитивные зависимые `camunda-bpmn-js`. `resolved`-URLы всех пакетов — внутренний Nexus `ppod-npm-trusted` (0 посторонних). | Привести lock в соответствие с `package.json`, убрать `ETARGET`-источник; воспроизводимый `npm ci` из внутреннего зеркала (NFR-01, AC-06; DEC-011) | T-05 |

## Не затронуто

- `src/**` — импорт моделлера уже ядровой `bpmn-js/lib/Modeler` (`ProcessEditorModal.tsx`), правки не требуются.
- `process-engine/**`, `process-gateway/**`, `process-model`, `pom.xml`, `01-architecture/**`, `00-intake/**`, `03-testing/**`.
