# Диагностика дефекта ENGINE-09005 (FRONTEND_DEVELOPMENT, round-05)

Задача (DEC-014, DELIVERY_REWORK round-3): при сохранении отредактированного
процесса движок возвращает `ParseException ENGINE-09005`: "One of the
attributes 'class', 'delegateExpression', 'type', or 'expression' is mandatory
on serviceTask". Падение на **деплое** схемы. Гипотеза DEC-014 — два варианта:
(А) при round-trip (moddle parse→serialize либо моделлерный `importXML`→`saveXML`)
`camunda:*`-атрибуты реализации теряются; (Б) пользователь добавляет в моделлер
`serviceTask` без реализации (свойств-панели нет — задать нельзя).

Диагностика выполнялась инструментально на **том же** составе, что использует
фронтенд: `bpmn-moddle@8.1.0` + `camunda-bpmn-moddle@7.0.1`
(`resources/camunda.json`), `bpmn-js@13.2.2` (`lib/Modeler`). Исходник —
`process-engine/src/main/resources/bpmn/sample-process.bpmn`. Скрипты — в
`/tmp/opencode` (вне репо): `probe1.cjs`, `probe2.cjs`, `probe3.cjs`.

## 1. Сохраняются ли `camunda:*` при round-trip parse→serialize?

**Да, все `camunda:*`-атрибуты сохраняются.** Прогонил `sample-process.bpmn`
через `new BpmnModdle({ camunda: camundaModdle }).fromXML(...)` затем
`.toXML(...)` (это ровно то, что делает `ensureExecutable`/`createModdle`):

| Атрибут | после parse (moddle-свойство) | после toXML |
|---|---|---|
| `process camunda:historyTimeToLive="30"` | `historyTimeToLive=30` | сохраняется |
| `process <camunda:executionListener .../>` (end, `processCompletionListener`) | 1×`camunda:ExecutionListener` | сохраняется |
| `serviceTask setTaskStatus camunda:delegateExpression` | `${setTaskStatusDelegate}` | сохраняется |
| `serviceTask sampleTask camunda:delegateExpression` | `${sampleAutoCompleteDelegate}` | сохраняется |
| `serviceTask sampleTask <camunda:executionListener start/end .../>` | 2×`camunda:ExecutionListener` | сохраняется |

Итоговый XML содержит `xmlns:camunda` и все `camunda:delegateExpression` /
`camunda:executionListener` / `camunda:historyTimeToLive`. **Гипотеза (А)
опровергнута**: при moddle round-trip потеря `camunda:*` НЕ происходит.

## 2. Сохраняются ли `camunda:*` при моделлерном `importXML`→`saveXML`?

Код `ProcessEditorModal` создаёт `BpmnModeler` с `moddleExtensions:
{ camunda: camundaModdle }`. В `node_modules/bpmn-js/lib/BaseViewer.js`
(`_createModdle`, строки 763–766):

```js
BaseViewer.prototype._createModdle = function(options) {
  const moddleOptions = assign({}, this._moddleExtensions, options.moddleExtensions);
  return new BpmnModdle(moddleOptions);
};
```

а в `Viewer.js`: `Viewer.prototype._moddleExtensions = {}`. Значит при
`moddleExtensions: { camunda: camundaModdle }` моделлер строит **ровно**
`new BpmnModdle({ camunda: camundaModdle })` — тот же moddle, что использует
`createModdle()` из `bpmnDiagram.ts`. Следовательно round-trip через моделлер
(включая `saveXML`) теряет `camunda:*` **так же никак**, как показано в п.1.
Полный `importXML` в Node/jsdom не воспроизводится (нет SVG-геометрии
`getBBox`/`transform.baseVal`) — то же ограничение, что и в round-04; поведение
подтверждено на moddle-уровне (код одинаков, JS-ветки идентичны).

**Вывод: `camunda:*` при round-trip НЕ теряются — ни в `ensureExecutable`,
ни в моделлерном `saveXML`.** Первопричина ENGINE-09005 НЕ в потере `camunda:*`.

## 3. Что реально вызывает ENGINE-09005?

`bpmn-moddle` при отсутствии у `serviceTask` реализации оставляет все
impl-свойства пустыми (проверено `probe2.cjs`):

| Узел / атрибут | `class` | `delegateExpression` | `type` | `expression` | `camunda:Connector` |
|---|---|---|---|---|---|
| `withClass` (`camunda:class`) | `com.x.Y` | – | – | – | нет |
| `withDelegate` (`camunda:delegateExpression`) | – | `${x}` | – | – | нет |
| `withType` (`camunda:type=external`) | – | – | `external` | – | нет |
| `withExpr` (`camunda:expression`) | – | – | – | `${y}` | нет |
| `withConnector` (`<camunda:connector>`) | – | – | – | – | **есть** |
| `noImpl` | – | – | – | – | нет |

`noImpl` (и любой перетащенный из палитры `serviceTask`) имеет **все** impl-
свойства пустыми → движок бросает `ParseException ENGINE-09005` при парсинге
деплоя. Именно это и происходит: пользователь добавляет в моделлер `serviceTask`
из палитры; свойств-панели в ядровом `bpmn-js/lib/Modeler` нет (DEC-009),
поэтому задать реализацию он **не может** → узел уходит на деплой без
реализации. **Гипотеза (Б) подтверждена** — это и есть первопричина.

## Root cause

| Гипотеза DEC-014 | Вердикт |
|---|---|
| (А) потеря `camunda:*` при round-trip | **Опровергнута** — все `camunda:*` сохраняются (moddle построен с camunda-расширением; и в `createModdle`, и в моделлере через `_createModdle`) |
| (Б) `serviceTask` без реализации (нет свойств-панели) | **Подтверждена** — новый `serviceTask` из палитры неможет получить `class`/`delegateExpression`/`type`/`expression`/`connector` → ENGINE-09005 на деплое |

**Root cause (истинный):** `serviceTask` без атрибутов реализации в
отправляемой схеме. Источник — отсутствие свойств-панели (DEC-009): пользователь
не может реализовать перетащенный `serviceTask`. Не потеря `camunda:*` при
round-trip.

## Исправление

Реализовано как **клиентская валидация с точным сообщением до отправки**
(не «маскировать», ADR-005 TASK-003), НЕ молчаливый дефолт (см. `changes.md`,
обоснование). Добавлена `findUnimplementedServiceTasks(xml)` в
`src/utils/bpmnDiagram.ts`; вызывается в `ProcessEditorModal.handleDeploy()` после
`ensureExecutable` и до `uploadProcess`. Если найдены узлы без реализации — деплой
не выполняется, в панели показывается список узлов с предложением указать
реализацию.

Проверка (probe3.cjs): `sample-process.bpmn` → `[]` (нет проблемных узлов);
документ с `serviceTask` без реализации → `['stNoImpl']`; узлы с
`delegateExpression` и с `camunda:connector` — не флагуются (корректно реализованы).

## Ограничения диагностики

- Полный браузерный `importXML` в Node/jsdom не запускается (нет SVG-геометрии) —
  поведение подтверждено на moddle-уровне и по источнику `BaseViewer.js`
  (идентичный `BpmnModdle`). То же ограничение зафиксировано в round-04.
- Валидация проверяет узлы в рамках каждого `bpmn:Process`; коллаборации/
  участники с `serviceTask` внутри обрабатываются как вложенные элементы процесса
  (в пределах `flowElements`). Ограничение: `serviceTask` в
  подпроцессе/`BusinessRuleTask`/`ScriptTask`/`Task` (не `ServiceTask`) вне охвата
  ошибки движка (ENGINE-09005 специфичен для `serviceTask`).
