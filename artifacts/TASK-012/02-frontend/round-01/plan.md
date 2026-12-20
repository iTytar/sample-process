# План: TASK-012, FRONTEND_DEVELOPMENT, round-01

- Роль: frontend
- Задача: **T-06** (tasks.md, рев. 2) — отмена клиентской блокировки
  `findUnimplementedServiceTasks` (FR-01, DEC-001).
- Основание: `design.md` рев. 2 §2/§4.3 (process-ui/frontend),
  `requirements.md` FR-01, `decisions.md` DEC-001.

## Что делаем

Деплой любой схемы с serviceTask **не блокируется на клиенте**: стандартную
реализацию подставляет движок (`process-engine`, T-01/T-02), клиентская
проверка «реализация задана» из TASK-009 (DEC-014) / TASK-011 больше не
нужна.

## Порядок изменений

1. `src/components/ProcessEditorModal.tsx` — `handleDeploy`:
   - удалить из импорта `findUnimplementedServiceTasks` (остаются
     `ensureDiagram`, `ensureExecutable`, `ensureHistoryTtl`);
   - удалить вызов функции, `throw` с сообщением «Укажите реализацию
     для узл(а/ов)…» и поясняющий комментарий (строки «Движок Camunda
     бросает ParseException ENGINE-09005…»);
   - конвейер деплоя становится: `saveXML` → `ensureExecutable` →
     `ensureHistoryTtl` → `File` → `uploadProcess` → `onSaved`.
   Остальное (свойств-панель, `resolveFileName`, `handleFileChange`,
   JSX/стили) — **без изменений**.
2. `src/utils/bpmnDiagram.ts` — удалить функцию
   `findUnimplementedServiceTasks` с doc-комментарием (мёртвый код:
   больше нигде не импортируется). `ensureDiagram`, `ensureExecutable`,
   `ensureHistoryTtl`, `DEFAULT_HISTORY_TIME_TO_LIVE`, `createModdle`,
   `SHAPE_TYPE` — без изменений.
3. `tests/bpmnDiagram.unit.mjs` — удалить 8 тестов сценариев (a)/(b),
   проверявших `findUnimplementedServiceTasks`, константу `CONNECTOR`
   (использовалась только в удалённых тестах), упоминание в импорте и в
   шапке файла (сценарии перенумерованы: (c)→(a), (d)→(b), (e)→(c)).
   Остальные сценарии (round-trip `camunda:*`, `ensureExecutable`,
   `ensureDiagram`, `ensureHistoryTtl` — TASK-011) — без изменений.

## Проверки (npm/tsc/node; **без** `./mvnw`)

```bash
cd process-ui/frontend
npx tsc --noEmit            # типы
npm run build               # vite build → dist/
node tests/bpmnDiagram.unit.mjs   # unit-проверки утилиты
```

`./mvnw -B verify` **не запускаю** — Maven-сборку делает разработчик
параллельно (избегаем конфликта); UI-сборка входит в Maven только как
модуль `process-ui` (T-08 — регрессия).

## Вне скоупа раунда

- Свойств-панель (TASK-011), стили (`styles.css`), `ensureHistoryTtl` —
  не трогаем.
- Новые UI-элементы (кнопка «закончить шаг») — вне scope (design §2).
- Зависимости (`package.json`/lock) — без изменений (NFR-02).

## Риски

- Минимальные: изменения — только удаление; конвейер деплоя остаётся
  рабочим (`ensureExecutable`/`ensureHistoryTtl` не затронуты).
  Поведенческое следствие (serviceTask без реализации → 201) подтверждается
  IT (AC-01) в TESTING, UI-часть — ручным сценарием в delivery.
