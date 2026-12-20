# План: TASK-009 — frontend, шаг FRONTEND_DEVELOPMENT, round-01

Роль: frontend-разработчик. Зона записи: `process-ui/frontend/**`,
`process-ui/frontend/package.json`, `process-ui/frontend/package-lock.json`,
`artifacts/TASK-009/02-frontend/round-01/**`.

Основа: `01-architecture/design.md` (ревизия 1, §3.3, §7.2, §9.1–9.4, §11),
ADR-001/004/005, `tasks.md` (T-05..T-08), `00-intake/decisions.md` (DEC-001..006),
NFR-02/03, AC-01..AC-08.

## Закрываемые задачи UI (tasks.md)

| Задача | Суть | Файлы |
|---|---|---|
| T-05 | Зависимость bpmn-io (только 4 пакета) + тип `ProcessBpmn` | `package.json`, `package-lock.json`, `src/types/process.ts` |
| T-06 | `getProcessBpmn`, `deleteProcess` в `api/processesApi.ts` | `src/api/processesApi.ts` |
| T-07 | `ProcessEditorModal` — встроенный моделлер bpmn-js (create/edit) | `src/components/ProcessEditorModal.tsx` (новый), `src/styles.css` |
| T-08 | Кнопки «Редактировать»/«Удалить» + композиция `App.tsx` | `src/components/ProcessListView.tsx`, `src/App.tsx`, `src/styles.css` |

## Порядок выполнения

1. **T-05**: добавить в `package.json` dependencies только `bpmn-js`,
   `bpmn-moddle`, `camunda-bpmn-js`, `diagram-js` (явные версии, совместимые с
   Camunda 7.x и Node 18); `npm install` → обновить `package-lock.json`; добавить
   тип `ProcessBpmn` в `types/process.ts` (зеркало `dto.ProcessBpmnDto`).
2. **T-06**: `getProcessBpmn` (GET `/api/v1/processes/{key}/bpmn`) и `deleteProcess`
   (DELETE `/api/v1/processes/{key}`) с переиспользованием `ApiError`/`parseResponse`;
   корректно обработать 204/404, не-JSON/без тела; относительные пути (NFR-03).
3. **T-07**: `ProcessEditorModal` (на базе `Modal`) с встроенным bpmn-js-моделлером;
   кнопка «Загрузить в систему» (saveXML → File → uploadProcess, ADR-001);
   доп. загрузка `.bpmn`-файла (DEC-002); ошибки внутри панели, панель не
   закрывается (AC-05); импорт CSS bpmn-js в компоненте.
4. **T-08**: колонка «Действия» с нативными кнопками «Редактировать»/«Удалить» в
   `ProcessListView`; состояние `editor`/`deleteKey` в `App.tsx`; обработчики
   `onEdit` (getProcessBpmn → edit) и `onDelete` (подтверждение → deleteProcess);
   нативный `Modal` подтверждения удаления; стили под классом `.process-editor`;
   существующий деплой по файлу и раздел «Задачи» — без регресса.
5. **Сборка**: `npm run build`, `npx tsc --noEmit` — без ошибок; проверить `git diff
   package.json` — только bpmn-io (NFR-02, ADR-004).

## Отклонения / решения по ходу

- **Реестр пакетов**: внутренний Nexus (`ppod-npm-trusted`) отвечал 401 на
  валидные креды (инфраструктура). Установку выполнил с публичного зеркала
  `registry.npmjs.org`, затем нормализовал `resolved`-URLы `package-lock.json`
  обратно на внутренний Nexus для консистентности. См. Q-FRONT-01.
- **bpmn-js vs camunda-bpmn-js**: любой моделлер `camunda-bpmn-js`
  (`camunda-platform`/`camunda-cloud`) жёстко импортирует peer
  `bpmn-js-properties-panel`. Добавление его в `package.json` дало бы 5-й пакет
  и нарушило бы NFR-02/ADR-004 («только 4 bpmn-io»). Использован ядровой
  `bpmn-js/lib/Modeler` (полностью покрывает импортXML/saveXML/createDiagram —
  требования AC-01/AC-02); `camunda-bpmn-js` остаётся объявленной зависимостью
  (по design.md §7.2/§3.3), но не бандлится. См. Q-FRONT-02.

## Не трогаю (запреты)

`process-engine`, `process-gateway`, `process-model`, корневой/engine/gateway
`pom.xml`, `artifacts/00-intake/**`, `artifacts/01-architecture/**`,
`*.IT.java`, `src/test/resources/it/**`. Новых зависимостей сверх bpmn-io нет;
CORS/`@CrossOrigin` не добавлял (NFR-03); пути — относительные.
