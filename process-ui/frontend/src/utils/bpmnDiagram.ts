/**
 * Вспомогательные операции над BPMN-XML для моделлера bpmn-js
 * (design.md §9.2, ADR-005, DEC-001/002/009/012).
 *
 * Два блокера, выявленных на runtime (round-04):
 *  1. **Дефект (A) «Редактировать не загружает схему».** Ядровой
 *     `bpmn-js/lib/Modeler` при `importXML` требует, чтобы в документе был блок
 *     `bpmndi:BPMNDiagram`/`BPMNPlane` (графическая информация DI). Если его нет
 *     (например, `process-engine/.../bpmn/sample-process.bpmn` — чистая модель
 *     без DI, или любой "модельный"/загруженный файлом BPMN без диаграммы),
 *     `importBpmnDiagram` бросает `Error('no diagram to display')` →
 *     `importXML` отклоняется → «Не удалось загрузить схему процесса».
 *     DEC-012 (расширение `camunda-bpmn-moddle`) на это не влияет: парсинг
 *     чужих `camunda:`-атрибутов и так проходит (moddle не отвергает
 *     foreign-namespace-атрибуты), но без DI отобразить схему нельзя.
 *     Исправление: если DI отсутствует — сгенерировать его (`ensureDiagram`).
 *  2. **Дефект (B) «Создать → деплой падает: Определение не найдено для
 *     деплоя NN».** `bpmn-js` `createDiagram()` создаёт стартовую схему с
 *     `<bpmn:process isExecutable="false">`. Camunda регистрирует как definition
 *     только процесс с `isExecutable="true"`; при `false` деплой проходит, но
 *     определение не создаётся → `findDeployed` (ProcessService) бросает
 *     `ProcessEngineException("Определение не найдено для деплоя N")`.
 *     Исправление: на деплое гарантировать `isExecutable="true"` (`ensureExecutable`).
 *  3. **Q-TEST-02 (rework round-02, DEC-008) «Создать → деплой
 *     падает: 400 «Некорректный BPMN-файл» (ENGINE-12018)».** Дефолтная схема
 *     `Modeler.createDiagram()` не несёт `camunda:historyTimeToLive`; движок с
 *     enforceTTL отклоняет деплой процесса без TTL. Исправление: на деплое
 *     гарантировать дефолтный TTL у процессов, где его нет
 *     (`ensureHistoryTtl`, `DEFAULT_HISTORY_TIME_TO_LIVE` — серверная
 *     конвенция `"30"`); существующий TTL (edit-поток) не меняется.
 *
 * Примечание по типам: элементы moddle не имеют строгой типизации в рамках
 * bpmn-js/bpmn-moddle, поэтому в util используются `any`-касты (согласуется со
 * стилем «Moddle-элементы»), а само `bpmn-moddle` закрыто декларацией
 * `src/types/bpmn-moddle.d.ts`.
 */

import BpmnModdle from 'bpmn-moddle';
import camundaModdle from 'camunda-bpmn-moddle/resources/camunda.json';

// Элементы-фигуры (нуждаются в BPMNShape), а не потоки (BPMNEdge).
const SHAPE_TYPE = /(Task|Event|Gateway|SubProcess|Participant)/;

/** Фабрика moddle c Camunda-расширением (тот же состав, что и в моделлере). */
function createModdle(): any {
  // camunda-дескриптор необходим, чтобы при round-trip (parse → serialize)
  // `camunda:`-атрибуты (`historyTimeToLive`, `executionListener`,
  // `delegateExpression`) не потерялись, а читались/писались в модель.
  return new BpmnModdle({ camunda: camundaModdle });
}

/**
 * Гарантирует наличие графической информации (DI) в BPMN-XML.
 *
 * Если в документе уже есть `bpmndi:BPMNDiagram` — возвращает исходный `xml`
 * без изменений. Если DI отсутствует — строит `BPMNDiagram`/`BPMNPlane` и
 * раскладывает элементы процесса линейно (startEvent → ... → endEvent),
 * добавляя `BPMNShape` для узлов и `BPMNEdge` для потоков. Это позволяет
 * ядровому `bpmn-js` импортировать "модельные" схемы без диаграммы.
 */
export function ensureDiagram(xml: string): Promise<string> {
  const moddle = createModdle();

  return moddle
    .fromXML(xml, 'bpmn:Definitions')
    .then((parsed: any) => {
      const definitions = parsed.rootElement;

      // DI уже есть — ничего не делаем.
      if (definitions.diagrams && definitions.diagrams.length > 0) {
        return xml;
      }

      const rootElements = definitions.rootElements || [];
      const processes = rootElements.filter((e: any) => e.$type === 'bpmn:Process');
      const collaboration = rootElements.find(
        (e: any) => e.$type === 'bpmn:Collaboration',
      );
      const process = processes[0] ?? collaboration;

      if (!process) {
        // Ни процесса, ни коллаборации — документ недееспособен; оставляем как
        // есть (importXML всё равно честно отклонит, это ошибка схемы).
        return xml;
      }

      const diagram = moddle.create('bpmndi:BPMNDiagram', { id: 'BPMNDiagram_1' });
      const plane = moddle.create('bpmndi:BPMNPlane', {
        id: 'BPMNPlane_1',
        bpmnElement: process,
      });
      diagram.plane = plane;

      const shapes: Record<string, any> = {};
      let x = 120;
      const y = 120;

      const flowElements: any[] =
        (processes[0] && (processes[0].flowElements || [])) || [];

      // Узлы → BPMNShape с линейной раскладкой.
      for (const el of flowElements) {
        if (!SHAPE_TYPE.test(el.$type)) {
          continue;
        }
        const isEvent = /Event/.test(el.$type);
        const width = isEvent ? 36 : 100;
        const height = isEvent ? 36 : 80;
        const shape = moddle.create('bpmndi:BPMNShape', {
          id: `Shape_${el.id}`,
          bpmnElement: el,
          isHorizontal: true,
          bounds: moddle.create('dc:Bounds', { x, y, width, height }),
        });
        (plane.planeElement ||= []).push(shape);
        shapes[el.id] = shape;
        el.bounds = { x, y, width, height };
        x += width + 40;
      }

      // Потоки → BPMNEdge с waypoint-ами по центрам фигур.
      for (const el of flowElements) {
        if (el.$type !== 'bpmn:SequenceFlow') {
          continue;
        }
        const src = shapes[el.sourceRef && el.sourceRef.id];
        const tgt = shapes[el.targetRef && el.targetRef.id];
        const sx = ((src && src.bounds.x) || 0) + ((src && src.bounds.width) || 100);
        const sy = ((src && src.bounds.y) || 0) + ((src && src.bounds.height) || 80) / 2;
        const tx = (tgt && tgt.bounds.x) || 0;
        const ty = ((tgt && tgt.bounds.y) || 0) + ((tgt && tgt.bounds.height) || 80) / 2;
        const edge = moddle.create('bpmndi:BPMNEdge', {
          id: `Edge_${el.id}`,
          bpmnElement: el,
        });
        edge.waypoint = [
          moddle.create('dc:Point', { x: sx, y: sy }),
          moddle.create('dc:Point', { x: tx, y: ty }),
        ];
        (plane.planeElement ||= []).push(edge);
      }

      (definitions.diagrams ||= []).push(diagram);

      return moddle
        .toXML(definitions, { format: true })
        .then((out: any) => out.xml);
    });
}

/**
 * Проверяет, что у всех `bpmn:ServiceTask` документа задана реализация
 * (один из `class`/`delegateExpression`/`type`/`expression` либо
 * `camunda:Connector`). Возвращает список id узлов без реализации — пуст, если
 * все узлы реализованы.
 *
 * Причина (DELIVERY_REWORK round-3, DEC-014, ENGINE-09005): в ядровом
 * `bpmn-js/lib/Modeler` нет свойств-панели (DEC-009), поэтому пользователь,
 * перетащив `serviceTask` из палитры, физически не может задать ему
 * реализацию. Такой узел не имеет ни одного из обязательных атрибутов →
 * движок на деплое бросает `ParseException ENGINE-09005`. Проверка выполняется
 * на клиенте ДО отправки, чтобы не «маскировать» проблему (ADR-005 TASK-003),
 * а дать пользователю точное сообщение.
 */
export async function findUnimplementedServiceTasks(
  xml: string,
): Promise<string[]> {
  const moddle = createModdle();
  const parsed: any = await moddle.fromXML(xml, 'bpmn:Definitions');
  const definitions = parsed.rootElement;
  const rootElements: any[] = definitions.rootElements || [];
  const missing: string[] = [];

  for (const root of rootElements) {
    const flowElements: any[] =
      (root.$type === 'bpmn:Process' && (root.flowElements || [])) || [];
    for (const el of flowElements) {
      if (el.$type !== 'bpmn:ServiceTask') {
        continue;
      }
      const hasConnector = (el.extensionElements &&
        el.extensionElements.values &&
        el.extensionElements.values.some(
          (v: any) => v.$type === 'camunda:Connector',
        )) as boolean;

      const implemented =
        !!(el.class || el.delegateExpression || el.type || el.expression) ||
        hasConnector;

      if (!implemented) {
        missing.push(el.id || el.$attrs?.id || '<без id>');
      }
    }
  }
  return missing;
}

/**
 * Дефолтное `camunda:historyTimeToLive` для нового процесса (rework round-02,
 * DEC-008, Q-TEST-02). Значение — серверная конвенция: все IT-ресурсы
 * (`process-engine/src/test/resources/it/*.bpmn`), демо `sample-process.bpmn`
 * и конструктор моделей в IT используют `camunda:historyTimeToLive="30"`
 * (30 дней, числовая форма Camunda 7 — так парсит и движок, и camunda-bpmn-moddle).
 */
export const DEFAULT_HISTORY_TIME_TO_LIVE = '30';

/**
 * Гарантирует, что все процессы документа несут `camunda:historyTimeToLive`.
 *
 * Движок с enforceTTL отклоняет деплой процесса без TTL (ENGINE-12018 →
 * ParseException → 400 «Некорректный BPMN-файл»); дефолтная схема
 * `Modeler.createDiagram()` TTL не несёт (Q-TEST-02). Функция ставит дефолт
 * (`DEFAULT_HISTORY_TIME_TO_LIVE`) **только у процессов, где TTL отсутствует**:
 *  - create-поток (createDiagram / импортированный .bpmn без TTL) — дефолт
 *    дописывается → деплой проходит;
 *  - edit-поток (уже задеплоенные процессы TTL имеют) — не трогает вообще:
 *    если у всех процессов TTL задан, возвращает исходный `xml` без изменений
 *    (идемпотентна, не дублирует и не затирает существующее значение).
 *
 * Вызывается в конвейере деплоя (`ProcessEditorModal.handleDeploy`) сразу
 * после `ensureExecutable` — единая точка нормализации XML перед POST.
 */
export async function ensureHistoryTtl(xml: string): Promise<string> {
  const moddle = createModdle();
  const parsed: any = await moddle.fromXML(xml, 'bpmn:Definitions');
  const definitions = parsed.rootElement;
  const processes = (definitions.rootElements || []).filter(
    (e: any) => e.$type === 'bpmn:Process',
  );
  if (processes.length === 0) {
    return xml;
  }
  let changed = false;
  for (const el of processes) {
    if (el.historyTimeToLive === undefined || el.historyTimeToLive === '') {
      el.historyTimeToLive = DEFAULT_HISTORY_TIME_TO_LIVE;
      changed = true;
    }
  }
  if (!changed) {
    // Edit-поток: TTL уже задан у всех процессов — не сериализуем заново,
    // возвращаем исходный XML без изменений (идемпотентность).
    return xml;
  }
  const out: any = await moddle.toXML(definitions, { format: true });
  return out.xml;
}

/**
 * Гарантирует, что все процессы документа являются исполняемыми
 * (`isExecutable="true"`) — иначе Camunda не регистрирует определение и деплой
 * завершается «Определение не найдено для деплоя N» (дефект B).
 */
export async function ensureExecutable(xml: string): Promise<string> {
  const moddle = createModdle();
  const parsed: any = await moddle.fromXML(xml, 'bpmn:Definitions');
  const definitions = parsed.rootElement;
  const processes = (definitions.rootElements || []).filter(
    (e: any) => e.$type === 'bpmn:Process',
  );
  if (processes.length === 0) {
    return xml;
  }
  for (const el of processes) {
    el.isExecutable = true;
  }
  const out: any = await moddle.toXML(definitions, { format: true });
  return out.xml;
}
