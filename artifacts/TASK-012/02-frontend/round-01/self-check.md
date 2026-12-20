# Self-check: TASK-012, FRONTEND_DEVELOPMENT, round-01 (T-06)

## Команды и результаты

Все команды — из каталога `process-ui/frontend` (зона записи: `process-ui/**`).

| # | Команда | Результат |
|---|---|---|
| 1 | `npx tsc --noEmit` | **0 ошибок** (типы чисты: после удаления экспорта и импорта ссылки отсутствуют) |
| 2 | `npm run build` | **BUILD SUCCESS** (vite v5.4.21: 483 modules transformed, ✓ built in 3.25s, `dist/` собран). Предупреждение о размере chunk >500 kB — существующее (bpmn-стек), не вызвано T-06 |
| 3 | `node tests/bpmnDiagram.unit.mjs` | **8/8 тестов пройдено** (до T-06 — 16: удалены 8 сценариев `findUnimplementedServiceTasks`, оставшиеся — ensureExecutable ×2, ensureDiagram ×2, ensureHistoryTtl ×4 — без изменений и зелёные) |
| 4 | `grep -rn findUnimplementedServiceTasks src tests` | **NO_REFS_LEFT** — мёртвых ссылок нет |

`npm ci` не запускал: зависимости не менялись (`package.json`/`package-lock.json` —
0 изменений), `node_modules` на месте и актуален (NFR-02: новых пакетов нет).

## `./mvnw -B verify`

**Не запускался намеренно** (по указанию менеджера): Maven-сборку выполняет
разработчик параллельно — избегаем конфликта в общем дереве. UI-часть
NFR-01/AC-06 (`npm run build`, `tsc`) покрыта проверками 1–2 выше; Maven-модуль
`process-ui` в `verify` перепроверит `npm ci`/`npm run build` в TESTING (T-08).

## Покрытие

- Конвейер деплоя `handleDeploy` = `saveXML` → `ensureExecutable` →
  `ensureHistoryTtl` → `File` → `uploadProcess` (design §4.3, T-06).
- Свойств-панель, стили, `ensureHistoryTtl` (TASK-011) — не тронуты
  (проверено по diff: только три файла из зоны T-06).
- Ручной сценарий AC-01 (serviceTask без реализации → 201 без клиентской
  ошибки) подтверждается в TESTING/DELIVERY в связке с backend-нормализацией
  (T-01/T-02/T-07); на стороне UI блокировка снята полностью (grep: ссылок нет).

## Известные ограничения

- Поведение «serviceTask без реализации успешно деплоится» зависит от
  backend-нормализации (T-01/T-02) — её green подтверждается разработчиком;
  UI-часть (клиентская блокировка отменена) — завершена.
- Предупреждение vite о размере chunk — предсуществующее, не в скоупе T-06.

## Запущено/остановлено

- Запущено: только короткие проверки (`npx tsc --noEmit`, `npm run build`,
  `node tests/bpmnDiagram.unit.mjs`) — все завершились сами, фоновых
  процессов/серверов/Docker не запускалось.
- Остановлено/очищено: не требуется (нет запущенных ресурсов).
