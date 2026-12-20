# Self-check: TASK-013, FRONTEND_DEVELOPMENT, round-01

## Команды и результаты (из `process-ui/frontend/`, 2026-12-20)

| # | Команда | Результат |
|---|---|---|
| 1 | `npx tsc --noEmit` | **0 ошибок** (exit 0) |
| 2 | `npm run build` (vite build) | **SUCCESS**: 484 модуля; `dist/index.html`, `dist/assets/index-*.css` (148.45 kB), `dist/assets/index-*.js` (1 699.91 kB, gzip 475.32 kB), exit 0. Предупреждение rollup «chunk > 500 kB» — существующее (bpmn.js), не ошибка |
| 3 | `node tests/bpmnDiagram.unit.mjs` (существующая ручная unit-проверка TASK-011) | **8/8 ok** (нерегрессия каркаса; не затронута изменением) |

`npm ci`/`npm install` не переустанавливались: `node_modules` уже установлен
по актуальному lock-файлу, `package.json`/`package-lock.json` — **без
изменений** (git diff пустой — NFR-02: 0 новых зависимостей).

## Покрытие (тест-раннера нет — vitest не добавляется, NFR-02)

- **T-06 / design §10 (таблица UI-состояний)**:
  - «Не кликабельно» (`pi == null` ∨ `state.id == null` ∨ системный id) →
    `<span class="state-text">` + иконка «Запуск» по `acknoledged` —
    реализовано (условие `isProcessStep` в `LaunchControl`).
  - «Кликабельно» (`pi != null && state.id != null && !SYSTEM_STATE_IDS.includes`)
    → `<button class="state-action">` (курсор/hover, `title=…`, `aria-label=…`)
    — реализовано.
  - «В полёте» (`completingTaskId === task.id`) → та же кнопка `disabled`
    (+ приглушение через глобальное `button:disabled { opacity: 0.6 }`);
    заблокирована **только** кликнувшая строка — реализовано (per-задача busy).
  - «Ожидание событий» → опрос текущей страницы ≤ 10 × 1 s, пока `state.id`
    **и** `state.name` совпадают с записанными до клика → `setPage` —
    реализовано (`onCompleteStep`, App.tsx).
  - «Ошибка» (409/502/503/сеть) → `setError(ApiError.message)` в
    существующем error-блоке; страница не сбрасывается; строка остаётся
    кликабельной (FR-05) — реализовано (catch/finally).
  - «Обновлено» — по данным (компонентный рендер без кэша).
- **Контракт design §5.1/§5.2/§5.4**: `completeStep` — `POST
  /api/v1/tasks/{id}/complete-step` без тела → 200 `Task` (parseResponse —
  ошибки маппятся в `ApiError` с `message`); форма `TaskState.state = {id, name}`
  отражена в типах; тело `PUT /state` — тип `StateChangeRequest` с
  `state: ProcessStep` (функция не вызывается — проверено grep'ом).
- **DEC-006**: `Task.acknoledged` (чистое переименование из `launchable`);
  проп `LaunchControl` `acknoledged`; передача `acknoledged={entry.task.acknoledged}`;
  `App.tsx` — использования флага нет (проверено по коду — как в design);
  кнопка «Запуск» и её поведение — без изменений.
- **Границы зон**: `git status -- process-ui/frontend/` — изменены только
  6 файлов зоны frontend; `process-model/**`, `process-engine/**`,
  `process-gateway/**`, `pom.xml*` — не тронуты; `./mvnw` не запускался.

## Известные ограничения

1. **Ручной сценарий на стенде не выполнялся** (backend T-01..T-04
   разрабатывается параллельно; вызов прямо разрешил пропуск). Сценарий
   для ручного/T-08 прогона: клик → состояние обновилось (≤10 s);
   «СОЗДАНА»/«ЗАВЕРШЕНО»/«НЕ ОПРЕДЕЛЕНО»/`state.id == null` — не
   кликабельны; 409/502/503 → баннер ошибки, повторный клик возможен.
2. **Окно до событий (R1 design)**: если за 10 s состояние не сменилось
   (события задержаны), UI всё равно применяет последний ответ
   `listTasks` (данные актуальны); если состояние осталось шаговым —
   ячейка снова кликабельна, повторный клик → 409 + видимая ошибка +
   самоисцеление на стороне модели (зафиксировано design §8).
3. **Конкурентная пагинация во время опроса** (крайний случай): если
   пользователь переключил страницу в окне опроса, `setPage`/
   `setCurrentPage` вернут данные кликнутой страницы (индекс фиксируется
   на момент клика — «опрос текущей страницы» по design §10). В типовом
   случае no-op.
4. `dist/` — артефакт сборки (в git не попадает, `.gitignore`).

## Запущено/остановлено

- Запущено: только одноразовые команды (`npx tsc --noEmit`,
  `npm run build`, `node tests/bpmnDiagram.unit.mjs`, `git …`).
- Фоновые процессы/серверы/Docker-контейнеры/временные файлы — **не
  создавались**; остановлено — нечего (окружение не запущено).
- `./mvnw` не запускался (по указанию: Maven-сборку делает developer).
