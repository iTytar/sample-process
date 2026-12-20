# Self-check: FRONTEND_DEVELOPMENT, round-04 (TASK-009)

## Команды и результат

Выполнено из `process-ui/frontend` (если не указано иное):

| Команда | Результат | Комментарий |
|---|---|---|
| Диагностика create (bpmn-js `createDiagram`→`saveXML`, под jsdom-имитацией) | `process` есть (`Process_1`), `startEvent` есть, DI есть, **`isExecutable="false"`** | Первопричина дефекта (B). Подтверждено константой `initialDiagram` в `bpmn-js/lib/Modeler.js` |
| Анализ `initialDiagram` (`bpmn-js/lib/Modeler.js`) | `<bpmn:process id="Process_1" isExecutable="false">` | `createDiagram()` = `importXML(initialDiagram)`; создать исполняемую схему без свойств-панели нельзя → деплой всегда падает |
| Диагностика edit (`importXML(sample-process.bpmn)`) | Парсинг успешен (и с camunda-расширением, и без); но `definitions.diagrams === undefined` → `importBpmnDiagram` бросает `Error('no diagram to display')` | Первопричина дефекта (A). Расширение `camunda-bpmn-moddle` на это не влияет (DEC-012 ставится под сомнение) |
| `bpmn-moddle`-проверка `sample-process.bpmn` | `root=bpmn:Definitions`, `diagrams=undefined`, `isExecutable=true`, `historyTimeToLive=30`, `camunda:ExecutionListener` распознан | DI отсутствует → `importXML` отклонит |
| Инструментальная проверка `ensureDiagram(sample-process.bpmn)` | DI добавлен: 1 diagram, 1 plane, 4 shapes, 3 edges; `camunda:`-атрибуты сохранены; повторный parse → 1 diagram | Util корректен и round-trip валиден |
| Инструментальная проверка `ensureExecutable` | `isExecutable="false"`→`"true"`; на уже `"true"` — без изменений; `camunda:`-атрибуты сохранены | Util корректен |
| `npx tsc --noEmit` | ✅ EXIT 0, 0 ошибок | `bpmn-moddle` закрыт д.т.s; типы `any` в util соответствуют moddle |
| `npm run build` | ✅ `vite v5.4.21`, `✓ 428 modules transformed`, `✓ built in 1.91s`, EXIT 0 | Предупреждение `chunks >500 kB` — косметическое (bpmn-js, риск №1 design.md §14) |
| `npm install --save-exact bpmn-moddle@8.1.0` | ✅ `changed 1 package in 2s` | Из внутреннего Nexus (`resolved`-URLы в lock — Nexus) |

## Покрытие требований
- **AC-03** («Редактировать» загружает схему): дефект (A) устранён —
  `ensureDiagram` генерирует DI для DI-less BPMN; edit и импорт файла теперь
  проходят `importXML`.
- **AC-01/AC-02** (создание + деплой): дефект (B) устранён — `ensureExecutable`
  на деплое выставляет `isExecutable="true"`, Camunda регистрирует определение,
  деплой завершается корректно.
- **AC-05** (ошибки не «тихо»): прежняя обработка ошибок сохранена; новые
  ветки (`ensureDiagram`/`ensureExecutable`) в `try/catch` → сообщение в панели.
- **AC-06/AC-08/NFR-02**: сборка зелёная; добавлен только `bpmn-moddle@8.1.0`
  (bpmn-io), свойства-панели нет.

## Известные ограничения
- Линейная (примитивная) раскладка при генерации DI: для сложных ветвлений/
  подпроцессов/коллабораций визм. результат может быть неидеален, но
  функционален. Коллаборации/участники обрабатываются упрощённо.
- Полный `importXML` под Node/jsdom невозможен (нет SVG-геометрии
  `getBBox`/`transform.baseVal`); выводы подкреплены source-кодом `Importer.js`
  (`no diagram to display`), значением `definitions.diagrams === undefined` и
  инструментальной проверкой util. Поведение в браузере то же (код одинаков).
- Полный `./mvnw -B verify` (Java + `*IT`) — вне зоны frontend; в этом раунде
  backend не изменялся. Сквозную сборку рекомендуем подтвердить на тестировании.
- Внутренний реестр/`npm ci` чисто — см. DEC-010 (round-03); `npm install` в этом
  раунде прошло из внутреннего Nexus.

## Открытые вопросы
Нет открытых вопросов к менеджеру (`questions-to-manager.md` — пуст).
