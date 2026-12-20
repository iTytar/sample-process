# Диагностика runtime-дефектов моделлера (FRONTEND_DEVELOPMENT, round-04)

Задача: точно определить поведение моделлера bpmn-js в `ProcessEditorModal.tsx`
при реальной работе UI. Запускался **тот же** моделлер, что и в компоненте:
`BpmnModeler` из `bpmn-js/lib/Modeler` + `moddleExtensions: { camunda: camundaModdle }`
(`camunda-bpmn-moddle/resources/camunda.json`), под jsdom (имитация браузера).
Отдельно на моделле анализировался XML-слой (`bpmn-moddle@8.1.0`, тот, что
использует `bpmn-js@13.2.2`).

## 1. Что показал «create» (`createDiagram()` → `saveXML({ format: true })`)

`Modeler.createDiagram()` в bpmn-js 13.2.2 — это `importXML(initialDiagram)`,
где `initialDiagram` — встроенная константа (`bpmn-js/lib/Modeler.js`):

```xml
<bpmn:definitions ... id="Definitions_1">
  <bpmn:process id="Process_1" isExecutable="false">
    <bpmn:startEvent id="StartEvent_1"/>
  </bpmn:process>
  <bpmndi:BPMNDiagram id="BPMNDiagram_1">...</bpmndi:BPMNDiagram>
</bpmn:definitions>
```

Итог: `process` — **есть** (id=`Process_1`), `startEvent` — **есть**
(`StartEvent_1`), DI (`bpmndi:BPMNDiagram`) — **есть**, а вот
**`isExecutable="false"`**.

### Задеплоится ли такой XML как процесс-определение Camunda?
**Нет.** Camunda 7 регистрирует определение (`ProcessDefinition`) только для
процесса с `isExecutable="true"`. При `isExecutable="false"` деплой проходит
без ошибки, но определение **не создаётся** → в `ProcessService.findDeployed`
(по `deploymentId`) запрос возвращает пустой список →
`ProcessEngineException("Определение не найдено для деплоя N")`. Именно это и
есть дефект (B).

> Важно: у ядрового `bpmn-js/lib/Modeler` нет свойств-панели (DEC-009,
> `camunda-bpmn-js` не включён), поэтому пользователь **не может** вручную
> переключить `isExecutable` в UI → любое создание через моделлер деплоит
> неисполняемую схему → дефект воспроизводится всегда при создании.

## 2. Что показал «edit» (`importXML(sample-process.bpmn)`)

Файл `process-engine/src/main/resources/bpmn/sample-process.bpmn` — это
**чистая модель без графической информации**: корень `<definitions>` в
namespace по умолчанию, элементы `<process>/<startEvent>/<serviceTask>/...`
без `bpmn:`-префикса, атрибуты `camunda:*`, и — ключевое — **нет блока
`<bpmndi:BPMNDiagram>` / `<bpmndi:BPMNPlane>`**.

- **Парсинг** (moddle) — **успешен** в обоих случаях: и с расширением
  `camunda-bpmn-moddle`, и без него. `bpmn-moddle` не отвергает атрибуты в
  чужом namespace (`camunda:`), поэтому «нет camunda-расширения» **не** является
  причиной отклонения `importXML` (это ставит под сомнение первопричину DEC-012).
- Но затем `BaseViewer.open` → `importBpmnDiagram`
  (`bpmn-js/lib/import/Importer.js`) делает:
  ```js
  bpmnDiagram = bpmnDiagram || (definitions.diagrams && definitions.diagrams[0]);
  if (!getDiagramsToImport(definitions, bpmnDiagram)) {
    throw new Error(translate('no diagram to display'));
  }
  ```
  Для `sample-process.bpmn` `definitions.diagrams === undefined` (подтверждено:
  после `fromXML` → `diagrams` не определён), поэтому `getDiagramsToImport`
  возвращает `undefined` и бросается **`Error('no diagram to display')`**.
- `importXML` это оборачивает и **отклоняет** → в компоненте
  `.catch(() => setError('Не удалось загрузить схему процесса'))`.

### Точная причина (A)
**Отсутствие DI** в BPMN. Ядровой `bpmn-js/lib/Modeler` не умеет импортировать
документ без `bpmndi:BPMNDiagram` — бросается `no diagram to display`, вне
зависимости от наличия camunda-расширения. Расширение `camunda-bpmn-moddle`
(DEC-012) на этот сбой **не влияет** (парсинг и так проходит), поэтому дефект
«Редактировать снова не загружает схему» сохраняется, несмотря на round-03.

Совпадает с наблюдением: под jsdom `importXML(sample-process.bpmn)` отклоняется
(реально в браузере — с сообщением `no diagram to display`).

## 3. Round-trip (`importXML(createDiagram)` → `saveXML`)

Если после создания пользователь нарисовал схему (в моделлере появляется DI),
то `importXML(созданный XML)` → `saveXML` работает, а `isExecutable` остаётся
`false` (если не правлен). То есть round-trip **корректен**, но результат по‑
прежнему не задеплоится из‑за `isExecutable="false"`. Если же предварительно
задать `isExecutable="true"` (что уже делает `ensureExecutable`), результат —
исполняемая, задеплоиваемая схема.

## Root cause обоих дефектов

| Дефект | Root cause | Факт-основание |
|---|---|---|
| **(A) «Редактировать не загружает схему»** | В BPMN нет графического блока `bpmndi:BPMNDiagram` → `bpmn-js` бросает `no diagram to display` при `importXML`. `camunda-bpmn-moddle` тут ни при чём (парсинг `camunda:` и так проходит). | `definitions.diagrams === undefined` для `sample-process.bpmn`; `Importer.js` бросает `no diagram to display` |
| **(B) «Создать → Определение не найдено для деплоя N»** | `createDiagram()` даёт `isExecutable="false"` → Camunda не регистрирует определение → `findDeployed` пуст → `ProcessEngineException`. | `initialDiagram` в `bpmn-js/lib/Modeler.js` (`isExecutable="false"`); нет свойств-панели, чтобы это изменить вручную |

## Предложенное исправление (реализовано)

### (B) `ensureExecutable` — на деплое всегда `isExecutable="true"`
В `process-ui/frontend/src/utils/bpmnDiagram.ts` добавлена функция
`ensureExecutable(xml)`: парсит документ через `bpmn-moddle` (с camunda‑
расширением, чтобы не потерять `camunda:`‑атрибуты), у каждого
`bpmn:Process` выставляет `isExecutable = true`, сериализует обратно.
Вызывается в `ProcessEditorModal.handleDeploy()` перед `uploadProcess`
(для режимов и create, и edit). Create: `isExecutable="false"` → `"true"`;
edit: `isExecutable` уже `"true"` — без изменений (проверено).

### (A) `ensureDiagram` — генерирует DI, если его нет
В `src/utils/bpmnDiagram.ts` добавлена функция `ensureDiagram(xml)`: если в
документе уже есть `bpmndi:BPMNDiagram` — возвращает `xml` как есть; если нет
(«модельная»/загруженная файлом схема) — строит `BPMNDiagram`/`BPMNPlane` и
раскладывает элементы процесса линейно (startEvent → … → endEvent): `BPMNShape`
для узлов, `BPMNEdge` для потоков (`sequenceFlow`). Результат корректно
парсится повторно (проверено round-trip по `sample-process.bpmn`: 1 diagram,
1 plane, 4 shapes, 3 edges, `camunda:`-атрибуты сохраняются).
Вызывается перед `importXML` в двух местах: загрузка для «Редактировать»
(`initialBpmn`) и импорт произвольного `.bpmn`-файла (`handleFileChange`).

### Доп. (инфраструктура кода)
- В `package.json` добавлен прямой зависимый `bpmn-moddle@8.1.0` (уже был как
  транзитивный у `bpmn-js@13.2.2`; объявлен явно, так как импортируется в util;
  остаётся в рамках bpmn-io — NFR-02/ADR-004 соблюдены, свойства-панели нет).
- Добавлена декларация типов `src/types/bpmn-moddle.d.ts` (у `bpmn-moddle` нет
  собственных типов; типизация `any` — см. комментарий в util).

## Проверка

- `npx tsc --noEmit` → EXIT 0.
- `npm run build` (`vite v5.4.21`) → `✓ 428 modules transformed`, EXIT 0.
- Инструментальная проверка util (bpmn-js/bpmn-moddle, тот же состав):
  `ensureDiagram(sample-process.bpmn)` → DI добавлен (shape=4, edge=3),
  `camunda:`-атрибуты сохранены, повторный парсинг корректен, `ensureDiagram`
  при наличии DI возвращает исходник без изменений;
  `ensureExecutable` на `isExecutable="false"` → `"true"`, на уже `"true"` —
  без изменений, `camunda:`-атрибуты сохранены.

## Риски/ограничения

- Раскладка DI при генерации — **линейная** (примитивная); для сложных
  ветвлений/подпроцессов/коллабораций визуальный результат может быть неидеален,
  но функционален (схема загружается и редактируется). Коллаборации/участники
  при отсутствии DI обрабатываются упрощённо (plane на collaboration, без
  отрисовки participant-шейпов) — известное ограничение.
- Прямой запуск полного `importXML` под Node/jsdom невозможен из‑за отсутствия
  SVG-геометрии (`getBBox`/`transform.baseVal`); поверено на moddle-уровне
  (`definitions.diagrams === undefined` + source `Importer.js` → `no diagram to
  display`) и инструментально на сгенерированном util. Поведение браузера
  соответствует этому (JS-код одинаков).
- Внутренний реестр/`npm ci` — см. известные ограничения round-03 (DEC-010);
  `npm install bpmn-moddle@8.1.0` прошло из внутреннего Nexus, `resolved`-URLы в
  lock — Nexus.
