# Self-check: FRONTEND_DEVELOPMENT, round-02 (TASK-009)

## Команды и результат

Выполнено из `process-ui/frontend` (если не указано иное):

| Команда | Результат | Комментарий |
|---|---|---|
| `npm ci` (до правки, для подтверждения проблемы) | ❌ `ETARGET notarget No matching version found for @bpmn-io/properties-panel@>=3.41.2` | Воспроизведён исходный дефект из DEC-011: peer-зависимость `@camunda/example-data-properties-provider` (тянется через `camunda-bpmn-js`) не удовлетворена во внутреннем зеркале `ppod-npm-trusted` и недоступна (дополнительно `ERESOLVE overriding peer dependency`, `Found: @bpmn-io/properties-panel@undefined`) |
| `npm install` (пересборка lock) | ✅ success (`added 138, removed 55`, ~21s) | Удалён `camunda-bpmn-js` и транзитивные; `@bpmn-io/properties-panel` и `camunda-bpmn-js` в lock **больше нет** (grep = 0 совпадений) |
| `npm ci` (после правки) | ✅ success (`added 279 packages in 5s`) | **`ETARGET`/`E401` отсутствуют** — сборка из внутреннего Nexus `ppod-npm-trusted` проходит |
| `npm run build` | ✅ `vite v5.4.21 built in 2.37s`, 426 модулей, 0 ошибок | В бандл корректно попадает ядровой `bpmn-js` (и его CSS/шрифты: `dist/assets/bpmn-*.eot/svg`, `index-*.css`) |
| `npx tsc --noEmit` | ✅ EXIT 0, 0 ошибок | Типы без ошибок |
| `./mvnw -B -pl process-ui verify` (из корня) | ✅ `BUILD SUCCESS` (Total time 10s) | Внутри Maven-билда шаги `frontend:npm (npm-ci)` → `frontend:npm (npm-build)` → `vite build` → `BUILD SUCCESS`. Подтверждено, что `npm ci` проходит и в Maven-контексте (NFR-01/AC-06 для `process-ui`) |

Прим.: полный `./mvnw -B verify` всех модулей (Java + `*IT` тесты `process-engine`) уже подтверждался на TESTING (round-01: BUILD SUCCESS, 66 unit + 26 *IT) и его backend-часть вне зоны frontend; трудозатратно повторять целиком, но для `process-ui` (единственного затронутого модуля) `verify` зелёный.

## Покрытие требований

- **DEC-009**: ядровой `bpmn-js/lib/Modeler` — подтверждено импортом `ProcessEditorModal.tsx`; свойств-панель в бандл не входит (`@bpmn-io/properties-panel` отсутствует в lock).
- **DEC-011**: `camunda-bpmn-js` удалён из `dependencies`; `npm ci` из внутреннего зеркала проходит без `ETARGET`.
- **NFR-02 / ADR-004**: в `dependencies` только `bpmn-js` (13.2.2) + `react`/`react-dom`; никаких внешних UI-библиотек и иконочных наборов не добавлено.
- **AC-08**: `npm run build` и `npx tsc --noEmit` — без ошибок; git diff `package.json` — только удаление неиспользуемых bpmn-io-пакетов.
- **AC-06 / NFR-01 (process-ui)**: `./mvnw -B -pl process-ui verify` → BUILD SUCCESS (npm ci → npm run build).

## Проверки целостности

- Прямые импорты `bpmn-moddle`/`diagram-js` в `src/**` отсутствуют (grep) — они остаются транзитивными от `bpmn-js` (13.2.2 → `bpmn-moddle@^8.0.0`, `diagram-js@^12.2.0`), поэтому сборка/типизация не ломаются. В `node_modules` оба присутствуют (подтверждено `ls`).
- Все `resolved`-URLы в `package-lock.json` — `https://nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/...`; посторонних реестров (registry.npmjs.org) — **0**.
- Секреты не выводятся; `.npmrc` не изменялся; в коммит не идут `node_modules/`, `dist/`, `target/`.

## Известные ограничения

- Предупреждение Vite `Some chunks are larger than 500 kB` — косметическое (712 kB js, 214 kB gzip), не ошибка; вызвано размером ядрового `bpmn-js`, ожидаемо (риск №1 в design.md §14). Не блокирует.
- Полный `./mvnw -B verify` всех модулей не перезапускался в этом раунде (backend-часть вне зоны frontend, подтверждена на TESTING). Для затронутого модуля `process-ui` verify зелёный; финальную сквозную сборку рекомендую подтвердить на DEV_OPS/TESTING.

## Открытые вопросы

Нет открытых вопросов к менеджеру (`questions-to-manager.md` — пуст).
