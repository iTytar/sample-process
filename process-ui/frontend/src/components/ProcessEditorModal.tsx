import { useEffect, useRef, useState, type ChangeEvent } from 'react';
import BpmnModeler from 'bpmn-js/lib/Modeler';
import camundaModdle from 'camunda-bpmn-moddle/resources/camunda.json';
import {
  BpmnPropertiesPanelModule,
  BpmnPropertiesProviderModule,
  CamundaPlatformPropertiesProviderModule,
} from 'bpmn-js-properties-panel';
import camundaPlatformBehaviors from 'camunda-bpmn-js-behaviors/lib/camunda-platform';
import '@bpmn-io/properties-panel/assets/properties-panel.css';
import Modal from './Modal';
import { uploadProcess } from '../api/processesApi';
import {
  ensureDiagram,
  ensureExecutable,
  ensureHistoryTtl,
  findUnimplementedServiceTasks,
} from '../utils/bpmnDiagram';
import 'bpmn-js/dist/assets/bpmn-js.css';
import 'bpmn-js/dist/assets/diagram-js.css';
import 'bpmn-js/dist/assets/bpmn-font/css/bpmn-embedded.css';

interface Props {
  /** 'create' — пустая/стартовая диаграмма; 'edit' — предзагрузка `initialBpmn`. */
  mode: 'create' | 'edit';
  /** BPMN-XML последней версии (для 'edit'), получен по GET .../{key}/bpmn. */
  initialBpmn?: string;
  /** Имя ресурса редактируемого определения — используется как имя файла при
   *  обратном деплое (ADR-001). */
  resourceName?: string;
  /** Ключ определения — для имени файла-фолбэка на создании (ADR-001). */
  processKey?: string;
  onCancel: () => void;
  /** Вызывается после 201 — закрыть панель и обновить список (AC-02). */
  onSaved: () => void;
}

/** Единая модальная панель с встроенным Camunda-моделлером bpmn-js (design.md
 *  §9.2, ADR-005, DEC-001/002/003): обслуживает и создание ('create'), и
 *  редактирование ('edit') схемы. Кнопка «Загрузить в систему» конвертирует
 *  содержимое моделлера в `File` (XML → `.bpmn`) и деплоит существующим
 *  `POST /api/v1/processes` (ADR-001). Доп. загрузка `.bpmn`-файла импортирует
 *  его в моделлер (DEC-002); деплой идёт той же кнопкой. Ошибки (400/404/500,
 *  невалидная схема) — внутри панели, панель не закрывается (AC-05).
 *
 *  Свойств-панель (TASK-011, ADR-001/003): официальный bpmn.io-стек
 *  `bpmn-js-properties-panel@5.0.0` (BpmnPropertiesPanelModule + стандартный
 *  BPMN-провайдер + провайдер Camunda Platform 7) + behaviors
 *  `camunda-bpmn-js-behaviors`. Панель — внутренний сервис моделлера: монтируется
 *  в контейнер `.process-editor-props` через конфиг `propertiesPanel: { parent }`
 *  и разрушается вместе с моделлером (`diagram.destroy` → `detach`);
 *  React-состояния для контента панели нет (панель сама подписана на события
 *  modeler: selection/change). */
export default function ProcessEditorModal({
  mode,
  initialBpmn,
  resourceName,
  processKey,
  onCancel,
  onSaved,
}: Props) {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const panelRef = useRef<HTMLDivElement | null>(null);
  const modelerRef = useRef<BpmnModeler | null>(null);
  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  // Инициализация моделлера (bpmn-js core Modeler + Camunda moddle-расширение
  // camunda-bpmn-moddle + свойств-панель bpmn.io) один раз при монтировании
  // панели. Расширение `camunda:` (moddleExtensions) необходимо, чтобы ядровой
  // `bpmn-js/lib/Modeler` корректно импортировал/сохранял деплоенный BPMN с
  // Camunda-атрибутами (`camunda:historyTimeToLive`, `camunda:executionListener`,
  // `camunda:delegateExpression`) — иначе `importXML(initialBpmn)` на
  // «Редактировать» отклоняет схему (DEC-012). Модули свойств-панели
  // (TASK-011, ADR-001): BpmnPropertiesPanelModule (сам сервис панели),
  // BpmnPropertiesProviderModule (стандартные BPMN-атрибуты: id/name/
  // documentation) и CamundaPlatformPropertiesProviderModule (camunda:-поля
  // serviceTask/userTask, DEC-002); camundaPlatformBehaviors — behaviors
  // Camunda Platform 7 (peer панели, §7.1). Контейнер панели —
  // `.process-editor-props` (конфиг `propertiesPanel: { parent }`, design §9.2;
  // панель разрушается вместе с моделлером: `diagram.destroy` → `detach`).
  // Панель монтируется заново при каждом открытии (App рендерит редактор только
  // когда `editor !== null`), поэтому props `mode`/`initialBpmn` в момент
  // монтирования стабильны.
  useEffect(() => {
    const container = containerRef.current;
    const panelContainer = panelRef.current;
    if (!container || !panelContainer) {
      setError('Не удалось инициализировать редактор процесса');
      return;
    }
    let modeler: BpmnModeler;
    try {
      modeler = new BpmnModeler({
        container,
        propertiesPanel: { parent: panelContainer },
        additionalModules: [
          BpmnPropertiesPanelModule,
          BpmnPropertiesProviderModule,
          CamundaPlatformPropertiesProviderModule,
          camundaPlatformBehaviors,
        ],
        moddleExtensions: { camunda: camundaModdle },
      });
    } catch (err) {
      // Ошибка инициализации не «проглатывается» (design §8/§9.5, FR-05):
      // показываем сообщение, canvas/панель остаются пустыми.
      setError(
        err instanceof Error && err.message
          ? `Не удалось инициализировать редактор процесса: ${err.message}`
          : 'Не удалось инициализировать редактор процесса',
      );
      return;
    }
    modelerRef.current = modeler;

    if (mode === 'edit' && initialBpmn) {
      // ядровой bpmn-js/lib/Modeler не импортирует BPMN без графического блока
      // bpmndi:BPMNDiagram (бросает 'no diagram to display') — поэтому для
      // "модельных"/загруженных файлом схем предварительно генерируем DI
      // (round-04, дефект A, utils/bpmnDiagram.ensureDiagram).
      ensureDiagram(initialBpmn)
        .then((withDi) => modeler.importXML(withDi))
        .catch(() => setError('Не удалось загрузить схему процесса'));
    } else {
      // create: пустая стартовая диаграмма (design.md §9.2); панель сразу
      // показывает свойства диаграммы/выбранного узла (R6)
      void modeler.createDiagram();
    }

    return () => {
      // Фиксированный порядок (design §9.2): свойств-панель — сервис моделлера
      // и разрушается в `modeler.destroy()` (`diagram.destroy` → `detach`);
      // отдельного экземпляра панели с `destroy()` в API 5.0.0 нет (гейт T-01).
      modeler.destroy();
      modelerRef.current = null;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  /** Имя файла для обратного деплоя: `resourceName` (edit) либо фолбэк
   *  `<processKey>.bpmn` / `'process.bpmn'` (create); обязательно с расширением
   *  `.bpmn`/`.bpmn20.xml` (серверная валидация, ADR-001). */
  function resolveFileName(): string {
    const explicit =
      mode === 'edit' && resourceName && resourceName.trim() !== ''
        ? resourceName.trim()
        : '';
    const base =
      explicit || (processKey ? `${processKey}.bpmn` : 'process.bpmn');
    return /\.(bpmn|bpmn20\.xml)$/i.test(base)
      ? base
      : `${base.replace(/\.(bpmn|bpmn20\.xml)$/i, '')}.bpmn`;
  }

  /** «Загрузить в систему» (FR-02, ADR-001): saveXML → File → uploadProcess. */
  async function handleDeploy() {
    const modeler = modelerRef.current;
    if (!modeler) {
      return;
    }
    setError(null);
    setBusy(true);
    try {
      const { xml } = await modeler.saveXML({ format: true });
      if (!xml) {
        throw new Error('Не удалось получить XML схемы');
      }
      // Гарантируем isExecutable="true" — иначе Camunda не регистрирует
      // определение и деплой падает «Определение не найдено для деплоя N»
      // (round-04, дефект B, utils/bpmnDiagram.ensureExecutable).
      const executable = await ensureExecutable(xml);
      // Гарантируем дефолтный camunda:historyTimeToLive — иначе движок с
      // enforceTTL отклоняет деплой нового процесса (createDiagram не несёт
      // TTL) с 400 «Некорректный BPMN-файл» (Q-TEST-02, DEC-008,
      // utils/bpmnDiagram.ensureHistoryTtl). Ставится только если TTL
      // отсутствует: edit-поток (существующий TTL) не затрагивается.
      const deployable = await ensureHistoryTtl(executable);
      // Движок Camunda бросает ParseException ENGINE-09005, если у serviceTask
      // нет реализации (class/delegateExpression/type/expression/connector).
      // Реализация задаётся в свойства-панели (TASK-011), но узел, перетащенный
      // из палитры, по-прежнему может уходить на деплой без атрибутов
      // реализации. Отсекаем такие узлы ДО отправки с точным сообщением
      // (не «маскируем», ADR-005 TASK-003): деплой не выполняется, пользователь
      // видит, какой узел нужно реализовать и где (round-05, DEC-014).
      const missingImpl = await findUnimplementedServiceTasks(deployable);
      if (missingImpl.length > 0) {
        throw new Error(
          `Укажите реализацию для узл(а/ов): ${missingImpl.join(', ')} ` +
            '(задайте реализацию в свойства-панели: camunda:delegateExpression / ' +
            'camunda:class / camunda:type / camunda:expression / camunda:connector)',
        );
      }
      const file = new File([deployable], resolveFileName(), {
        type: 'application/xml',
      });
      await uploadProcess(file);
      onSaved();
    } catch (err) {
      setError(
        err instanceof Error ? err.message : 'Ошибка загрузки процесса',
      );
    } finally {
      setBusy(false);
    }
  }

  /** Доп. загрузка `.bpmn`-файла в моделлер (DEC-002): импорт содержимого файла;
   *  деплой идёт той же кнопкой «Загрузить в систему». */
  async function handleFileChange(event: ChangeEvent<HTMLInputElement>) {
    const selected = event.target.files?.[0];
    const modeler = modelerRef.current;
    if (!selected || !modeler) {
      return;
    }
    setError(null);
    setBusy(true);
    try {
      const text = await selected.text();
      // та же защита от отсутствия DI при загрузке произвольного .bpmn-файла
      await ensureDiagram(text).then((withDi) => modeler.importXML(withDi));
    } catch (err) {
      setError(
        err instanceof Error ? err.message : 'Не удалось импортировать файл',
      );
    } finally {
      setBusy(false);
      // разрешить повторный выбор того же файла
      if (fileInputRef.current) {
        fileInputRef.current.value = '';
      }
    }
  }

  const title = mode === 'edit' ? 'Редактировать процесс' : 'Новый процесс';

  return (
    <Modal open onClose={onCancel} title={title}>
      <div className="process-editor">
        <h2>{title}</h2>
        {/* Раскладка canvas + свойств-панель справа (design §9.1, ADR-003):
            панель видна в обоих режимах (DEC-004). */}
        <div className="process-editor-body">
          <div className="process-editor-canvas" ref={containerRef} />
          <div className="process-editor-props" ref={panelRef} />
        </div>

        <div className="process-editor-actions">
          <input
            ref={fileInputRef}
            type="file"
            accept=".bpmn,.bpmn20.xml"
            onChange={handleFileChange}
            disabled={busy}
          />
        </div>

        {error && (
          <div className="error" role="alert">
            {error}
          </div>
        )}

        <div className="form-actions">
          <button type="button" onClick={handleDeploy} disabled={busy}>
            {busy ? 'Загрузка…' : 'Загрузить в систему'}
          </button>
          <button type="button" onClick={onCancel} disabled={busy}>
            Отмена
          </button>
        </div>
      </div>
    </Modal>
  );
}
