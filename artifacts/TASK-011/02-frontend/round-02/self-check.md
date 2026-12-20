# Self-check: FRONTEND_DEVELOPMENT, rework round-02 (TASK-011)

## Команды и результат (из `process-ui/frontend`)

| Команда | Результат |
|---|---|
| `node tests/bpmnDiagram.unit.mjs` | **EXIT 0, 16/16** (12 существующих + 4 новых по DEC-008: create без TTL → `camunda:historyTimeToLive="30"`; edit с TTL="45" → byte-в-byte без изменений; смешанный документ → дефолт только у отсутствующего, 45 не затёрт; idempotency → двойное применение не дублирует) |
| `npx tsc --noEmit` | **EXIT 0** (ошибок типов нет) |
| `npm run build` | **EXIT 0** (483 modules; `dist/assets/index-3xjF48mm.js` 1,699.36 kB + CSS 148.19 kB; chunk-size warning >500 kB — ожидаемо, R2, не новый: round-01 — 1,700.29 kB) |
| `./mvnw -B verify` | **не выполнялся** — по ТЗ раунда прогонит тестировщик в TESTING round-02 вместе с фиксом DEF-001 (DEC-007) |

## До-реализационная эмпирическая проверка (node, в рабочей директории)

- Round-trip `camunda:historyTimeToLive` через `bpmn-moddle@8.1.0` +
  `camunda-bpmn-moddle@7.0.1` подтверждён дописыванием кода: парсинг
  `<process … camunda:historyTimeToLive="30">` → свойство
  `historyTimeToLive` ("30") доступно на элементе, `$type` остаётся
  `bpmn:Process` (фильтр в стиле `ensureExecutable` работает без изменений),
  `toXML` возвращает атрибут с префиксом `camunda:`; namespace
  `xmlns:camunda` сохраняется.
- Серверная конвенция значения подтверждена чтением (backend не менялся):
  `camunda:historyTimeToLive="30"` — во всех
  `process-engine/src/test/resources/it/*.bpmn`, в
  `sample-process.bpmn` и в строковых конструкторах моделей
  `ProcessTaskAttributesIT.java`/`ProcessBpmnAndDeleteApiIT.java`
  («конвенция всех IT-ресурсов», движок с enforceTTL отклоняет модель без TTL —
  ENGINE-12018). Значение `"30"` выбрано как то, что принимают IT/движок;
  ISO `"P30D"` в конвенции проекта не используется.

## Git-статус зоны

- `git status` (зона `process-ui/frontend/**`): изменены ровно 3 файла —
  `src/utils/bpmnDiagram.ts`, `src/components/ProcessEditorModal.tsx`,
  `tests/bpmnDiagram.unit.mjs`; новых файлов/зависимостей нет.
- `git diff --stat -- process-ui/frontend`: 3 files changed, +133/−2.
- В рабочем дереве есть незакоммиченные изменения **других задач**
  (process-engine/**, .opencode/**, docker-compose.yml и т.п.) — не мои,
  в коммит шага не включены (коммит — только файлы зон
  `process-ui/frontend/**` по TASK-011 и `artifacts/TASK-011/02-frontend/round-02/**`).

## Покрытие

- Unit: create/edit/idempotency + смешанный документ (4 новых сценария, ТЗ
  закрыто); существующие 12 сценариев (round-trip `camunda:*` через
  `ensureExecutable`/`ensureDiagram`, `findUnimplementedServiceTasks`) — без
  регрессии, 16/16.
- Ручной браузерный сценарий «создать процесс → деплой» в headless-среде
  суб-агента не выполняется — подтверждение «деплой новой схемы проходит»
  ложится на TESTING round-02 (IT/живой стенд) — зафиксировано как ограничение.

## Известные ограничения

1. Браузерная часть (создание → «Загрузить в систему» → 201) — только unit +
   будущий IT round-02; DELIVERY-чек-лист по-прежнему актуален.
2. Если пользователь в режиме **create** импортирует файл и затем **сознательно
   удаляет** TTL — при деплое дефолт снова подставится (функция ставит TTL
   только при отсутствии). Это согласуется с намерением DEC-008 (деплой без TTL
   должен быть невозможен) и не затрагивает edit-поток с существующим TTL.
3. `dist/` пересобран локально; в git не попадает (.gitignore), процесс-ui
   пересоберётся `./mvnw -B verify` в TESTING round-02.

## Запущено/остановлено

- Запущено: `node tests/bpmnDiagram.unit.mjs`, `npx tsc --noEmit`,
  `npm run build` (все завершены), короткие node-проверки moddle-round-trip
  (завершены, без записи на диск, без фоновых процессов).
- Остановлено/очищено: ничего не запущено в фоне, Docker-контейнеров/сетей/томов
  создано не было, временных файлов/каталогов не осталось.
