# Изменения: FRONTEND_DEVELOPMENT, round-03 (TASK-009)

Причина раунда: **DEC-012** (DELIVERY_REWORK) — деплоенный `sample-process.bpmn` использует namespace `camunda:` (`camunda:historyTimeToLive`, `camunda:executionListener`, `camunda:delegateExpression`), а ядровой `bpmn-js/lib/Modeler` без Camunda moddle-расширения отклоняет `importXML` → «Не удалось загрузить схему процесса» при «Редактировать».

| Файл | Изменение | Зачем | Задача |
|---|---|---|---|
| `process-ui/frontend/package.json` | В `dependencies` добавлен **`camunda-bpmn-moddle`: `7.0.1`** (явная версия, без `^` — в стиле уже зафиксированного `bpmn-js 13.2.2`). Пакет — lightweight descriptor-only (`resources/camunda.json`, 4 kB), **не** тянет `@bpmn-io/properties-panel`/`properties-panel` и **не** тянет `camunda-bpmn-js`. | Дать ядровому `bpmn-js/lib/Modeler` понимание namespace `camunda:` → `importXML` деплоенного BPMN на «Редактировать» проходит (DEC-012). В рамках bpmn-io (NFR-02, ADR-004 — единственная допустимая внешняя UI-зависимость), без свойств-панели (DEC-009/011) | T-07 (T-05) |
| `process-ui/frontend/package-lock.json` | Добавлен узел `node_modules/camunda-bpmn-moddle@7.0.1` (resolved → `https://nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/camunda-bpmn-moddle/-/camunda-bpmn-moddle-7.0.1.tgz`, integrity sha1-...). `resolved` остальных пакетов — внутренний Nexus; посторонних реестров — 0. | Привести lock в соответствие с `package.json`; воспроизводимый `npm ci` из внутреннего зеркала (NFR-01, AC-06; DEC-012) | T-07 (T-05) |
| `process-ui/frontend/src/components/ProcessEditorModal.tsx` | Добавлен импорт Camunda moddle-дескриптора и передача его в `BpmnModeler`: `import camundaModdle from 'camunda-bpmn-moddle/resources/camunda.json'` и `new BpmnModeler({ container, moddleExtensions: { camunda: camundaModdle } })`. Обновлён JSDoc-комментарий инициализации. | Зарегистрировать Camunda-расширение в моделлере → `importXML(initialBpmn)` (edit) и `importXML` файла распознают `camunda:`-атрибуты; `createDiagram`/`saveXML` (create) — без изменений. Точный путь модуля отличается от указанного в бриф-подсказке (`lib/camunda-bpmn-moddle` для v7.0.1 не существует — см. plan.md) | T-07 |

## Не затронуто

- `src/**` (прочие), `process-engine/**`, `process-gateway/**`, `process-model`, `pom.xml`, `01-architecture/**`, `00-intake/**`, `03-testing/**`.
- Свойства-панель не добавлена — `@bpmn-io/properties-panel`, `camunda-bpmn-js`, `properties-panel` в `package-lock.json` **отсутствуют** (grep = 0 совпадений).

## Замечание по git diff `package.json`

Относительно закоммиченного базового состояния **этого round-а diff показывает и `bpmn-js: 13.2.2`** (добавлен в round-02, DEC-009/011 — ещё не закоммичен в этом рабочем дереве), и **`camunda-bpmn-moddle: 7.0.1`** (добавлен в этом round-03). Относительно состояния round-02 добавлен только `camunda-bpmn-moddle 7.0.1`; свойства-панели нет, `camunda-bpmn-js` отсутствует. Оба пакета — в рамках bpmn-io (NFR-02, ADR-004).
