# План: FRONTEND_DEVELOPMENT, round-04 (TASK-009)

## Цель
Диагностика двух runtime-дефектов при реальной работе UI моделлера и точное
определение поведения `bpmn-js` (create/edit), с точечным исправлением на
фронтенде (без изменения backend).

## Задачи (из TASK-009 UI-скоупа) и порядок
1. Воспроизвести/диагностировать create: `createDiagram()` → `saveXML`.
   Определить `isExecutable`/наличие `process`/`startEvent`/DI. → **дефект (B)**.
2. Диагностировать edit: `importXML(sample-process.bpmn)`. Определить
   отклоняется ли, по какой причине. → **дефект (A)**.
3. Проверить round-trip и корректность сгенерированного DI.
4. Исправить на фронтенде: `ensureExecutable` (create: `isExecutable="true"`) +
   `ensureDiagram` (edit/файл: генерация отсутствующего DI).
5. Проверить сборку (`npx tsc --noEmit`, `npm run build`).

## Затрагиваемые файлы (фронтенд)
- `process-ui/frontend/src/components/ProcessEditorModal.tsx` — вызовы
  `ensureDiagram` (edit/импорт файла) и `ensureExecutable` (деплой).
- `process-ui/frontend/src/utils/bpmnDiagram.ts` — **новый**: `ensureDiagram`,
  `ensureExecutable`.
- `process-ui/frontend/src/types/bpmn-moddle.d.ts` — **новый**: декларация типов.
- `process-ui/frontend/package.json` / `package-lock.json` — прямой dep
  `bpmn-moddle@8.1.0`.
- `artifacts/TASK-009/02-frontend/round-04/**` — артефакты.

Backend (`src/main/**`, `process-engine`, `pom.xml`, `*IT.java`) — **не изменялся**.
