# Changes: FRONTEND_DEVELOPMENT, rework round-02 (TASK-011)

Закрываемый пункт rework: **DEC-008** (Q-TEST-02): дефолтный
`camunda:historyTimeToLive` у новых процессов (create-поток), чтобы деплой
новой схемы не падал 400 (enforceTTL).

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `process-ui/frontend/src/utils/bpmnDiagram.ts` | (1) Новая экспортированная константа `DEFAULT_HISTORY_TIME_TO_LIVE = '30'` — серверная конвенция всех IT-ресурсов/демо BPMN (числовая форма Camunda 7, дни). (2) Новая утилита `ensureHistoryTtl(xml): Promise<string>`: парсит документ через тот же `createModdle()` (bpmn-moddle + camunda-bpmn-moddle), у каждого `bpmn:Process` без `historyTimeToLive` (undefined/пусто) ставит дефолт; если у всех процессов TTL уже задан — возвращает исходный `xml` **byte-в-byte** (без повторной сериализации). (3) Шапка файла: третий блокер (Q-TEST-02) и описание фикса | create-поток (`createDiagram` без TTL, импорт внешнего `.bpmn` без TTL) гарантированно доносит на деплой валидную модель; edit-поток «не задет» — существующий TTL не меняется и не переписывается | DEC-008 |
| `process-ui/frontend/src/components/ProcessEditorModal.tsx` | В `handleDeploy`: `ensureExecutable(xml)` → `executable`; новый шаг `ensureHistoryTtl(executable)` → `deployable`; `findUnimplementedServiceTasks`/`File` работают с `deployable`. Импорт `ensureHistoryTtl` из `utils/bpmnDiagram`. Комментарий с обоснованием (Q-TEST-02/DEC-008) | Единая точка нормализации deploy-XML перед `POST /api/v1/processes` (по паттерну `ensureExecutable`): движок с enforceTTL больше не получает процесс без TTL → 400 «Некорректный BPMN-файл» (ENGINE-12018) исключён | DEC-008 |
| `process-ui/frontend/tests/bpmnDiagram.unit.mjs` | (1) Импорт `ensureHistoryTtl`/`DEFAULT_HISTORY_TIME_TO_LIVE`. (2) 4 новых сценария (e): **create** — XML без TTL → `camunda:historyTimeToLive="30"` присутствует, прочие `camunda:*` (delegateExpression) не потеряны; **edit** — XML с TTL="45" → выход byte-в-byte равен входу, значение сохранено; **смешанный документ** — у процесса с TTL="45" значение не затёрто, у второго (без TTL) — дефолт 30, атрибут ровно 2; **idempotency** — двойное применение: выход равен первому выходу, атрибут ровно 1. (3) Обновление docstring-списка сценариев | ТЗ: unit-покрытие create/edit/idempotency для нового дефолта TTL | DEC-008 |

Файлы без изменений (по ТЗ): backend (`src/main/**`, `pom.xml`, `*IT.java`),
`01-architecture/**`, `03-testing/**`, `api/processesApi.ts`,
`types/**`, `App.tsx`, `ProcessListView.tsx`, ядро `bpmn-js@13.2.2`,
`bpmn-moddle@8.1.0`, `camunda-bpmn-moddle@7.0.1`, `package.json`/
`package-lock.json` (новых зависимостей нет, NFR-02).
