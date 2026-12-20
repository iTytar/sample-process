# Изменения: TASK-012, FRONTEND_DEVELOPMENT, round-01 (T-06)

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `process-ui/frontend/src/components/ProcessEditorModal.tsx` | 1) Из импорта `../utils/bpmnDiagram` удалён `findUnimplementedServiceTasks` (остались `ensureDiagram`, `ensureExecutable`, `ensureHistoryTtl`); 2) в `handleDeploy` удалён вызов `findUnimplementedServiceTasks(deployable)`, блок `throw new Error('Укажите реализацию для узл(а/ов)…')` и поясняющий комментарий (ENGINE-09005/DEC-014). Конвейер деплоя: `saveXML` → `ensureExecutable` → `ensureHistoryTtl` → `File` → `uploadProcess` → `onSaved` | Отмена клиентской блокировки деплоя схем с serviceTask без реализации: стандартную реализацию подставляет движок при деплое (T-01/T-02, процесс-нормализация); клиентская проверка «реализация задана» (введена в TASK-009/DEC-014) неактуальна | T-06 (FR-01, DEC-001) |
| `process-ui/frontend/src/utils/bpmnDiagram.ts` | Удалена функция `findUnimplementedServiceTasks` с doc-комментарием (48 строк). `ensureDiagram`, `ensureExecutable`, `ensureHistoryTtl`, `DEFAULT_HISTORY_TIME_TO_LIVE`, `createModdle`, `SHAPE_TYPE` — без изменений | Мёртвый код: после T-06 функция не импортируется нигде (проверено grep по `src/` и `tests/`) | T-06 (FR-01, DEC-001) |
| `process-ui/frontend/tests/bpmnDiagram.unit.mjs` | 1) Удалены 8 тестов сценариев (a)/(b) (`findUnimplementedServiceTasks`: 5 видов реализации → `[]`; нереализованный → `[id]`; смешанная схема; без serviceTask → `[]`) и константа `CONNECTOR` (использовалась только в удалённых тестах); 2) удалён `findUnimplementedServiceTasks` из импорта бандла; 3) шапка файла: сценарии перенумерованы ((c)→(a), (d)→(b), (e)→(c)), комментарии тестов — аналогично. Сценарии `ensureExecutable`, `ensureDiagram`, `ensureHistoryTtl` — **без изменений** | Тесты проверяли удалённую функцию (неактуальны); остальные сценарии (TASK-011: round-trip `camunda:*`, DI, TTL) сохраняют покрытие утилиты | T-06 (FR-01, DEC-001) |

## Вне скоупа (проверено: без изменений)

- Свойств-панель (`bpmn-js-properties-panel`, `CamundaPlatformPropertiesProviderModule`), стили (`styles.css`), `ensureHistoryTtl` (TASK-011) — не тронуты.
- `package.json`/`package-lock.json` — без изменений (NFR-02: новых зависимостей нет).
- `process-ui/frontend/src/api/processesApi.ts` и прочие компоненты — без изменений.
- Ссылки на `findUnimplementedServiceTasks` вне трёх изменённых файлов — отсутствуют (grep: `NO_REFS_LEFT`).
