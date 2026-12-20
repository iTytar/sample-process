# Изменения: FRONTEND_DEVELOPMENT, round-04 (TASK-009)

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `src/utils/bpmnDiagram.ts` (новый) | `ensureDiagram(xml)` — генерирует `bpmndi:BPMNDiagram` (`BPMNPlane`+`BPMNShape`/`BPMNEdge`) для BPMN без DI; `ensureExecutable(xml)` — проставляет `isExecutable="true"` всем `bpmn:Process` | Дефект (A): `bpmn-js` отклоняет DI-less BPMN (`no diagram to display`); дефект (B): `createDiagram` даёт `isExecutable="false"`, Camunda не регистрирует определение | AC-03 «Редактировать» загружает схему; AC-01/AC-02 создание и деплой схемы |
| `src/components/ProcessEditorModal.tsx` | edit → `ensureDiagram(initialBpmn)` перед `importXML`; файл → `ensureDiagram(text)` перед `importXML`; `handleDeploy` → `ensureExecutable(xml)` перед `uploadProcess` | Обеспечить загрузку схемы без DI и гарантировать `isExecutable="true"` при деплое (иначе «Определение не найдено для деплоя N») | AC-01, AC-03, AC-05 |
| `src/types/bpmn-moddle.d.ts` (новый) | Декларация модулей `bpmn-moddle` и `camunda.../camunda.json` | У `bpmn-moddle` нет собственных типов; нужен для `tsc` | AC-06/AC-08 (сборка без ошибок) |
| `package.json` / `package-lock.json` | Добавлен `"bpmn-moddle": "8.1.0"` (был транзитивным у bpmn-js) | Объявлен явно, т.к. импортируется в util; остаётся в рамках bpmn-io | NFR-02, AC-08 |

Не изменялись: backend (`process-engine`, `process-gateway`, `src/main/**`),
`pom.xml`, `*IT.java`, `01-architecture/**`, `03-testing/**`.
