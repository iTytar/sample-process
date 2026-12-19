# Design: TASK-011 — панель атрибутов задач (бизнес-процессы, `process-ui`)

- Роль: architect
- Раунд: 01
- Ревизия: 1 (2026-12-20)
- Входы: `00-intake/requirements.md` (FR-01..06, NFR-01..05, AC-01..06),
  `00-intake/decisions.md` (DEC-001..DEC-004), `00-intake/questions.md` (Q-MGR-01..04),
  `artifacts/TASK-009/00-intake/decisions.md` (DEC-009..DEC-014),
  `artifacts/TASK-009/01-architecture/design.md` + ADR-001..005,
  код `process-ui/frontend/src/components/ProcessEditorModal.tsx`,
  `process-ui/frontend/src/utils/bpmnDiagram.ts`, `process-ui/frontend/src/api/processesApi.ts`,
  `process-ui/frontend/src/components/Modal.tsx`, `process-ui/frontend/src/styles.css`,
  `process-ui/frontend/src/types/bpmn-moddle.d.ts`, `process-ui/frontend/package.json`,
  `process-ui/frontend/package-lock.json`, `process-ui/pom.xml`, `process-ui/frontend/tsconfig.json`;
  `references/stacks/frontend-react.md`, `references/stacks/java-spring.md` (контекст backend);
  проверки публичного реестра npm (registry.npmjs.org) 2026-12-20 (см. §7.1)
- Статус: READY_FOR_DEVELOPMENT (см. `step.json`)

## История ревизий

- **Ревизия 1** (2026-12-20): исходный дизайн. Реализует DEC-001..DEC-004.
  Новые ADR-001..004 (нумерация ADR — per-task, как в TASK-009/007).
  Изменения локализованы в `process-ui/frontend`; **backend не изменяется** (NFR-03,
  подтверждено — §4). Ключевое находка: пакет `camunda-bpmn-js-properties-panel`,
  названный в DEC-001, **отсутствует** в публичном реестре npm (проверено 2026-12-20) —
  использован официальный эквивалент `bpmn-js-properties-panel` (preset Camunda
  Platform 7) + `camunda-bpmn-js-behaviors`; оформлено Q-ARCH-01 (подтверждение
  замены, не блокирует — намерение DEC-001/002/003/004 сохранено полностью).

---

## 1. Контекст и цели

TASK-009 дал раздел «Процессы» со встроенным моделлером: единый
`ProcessEditorModal` (create/edit) на `bpmn-js/lib/Modeler` + `camunda-bpmn-moddle`
(DEC-012), защиты `ensureDiagram`/`ensureExecutable` (DEC-013),
`findUnimplementedServiceTasks` (DEC-014). **Свойств-панели нет** (DEC-009/DEC-011):
единственное, что можно задать на узле, — label. Следствие: `serviceTask`,
перетащенный из палитры, нельзя «реализовать» в UI — деплой блокируется валидацией
(DEC-014), а атрибуты `camunda:*` существующих узлов (напр. `delegateExpression` в
`sample-process.bpmn`) редактировать нельзя.

Цель (FR-01..06, DEC-001..004): в `ProcessEditorModal` (в **обоих** режимах,
DEC-004) дать **официальную свойств-панель bpmn.io со стандартным набором
Camunda-атрибутов** (DEC-001/DEC-002):

- userTask: `camunda:assignee`, `camunda:candidateUsers`, `camunda:candidateGroups`,
  `camunda:formKey`;
- serviceTask: `camunda:type`, `camunda:class`, `camunda:delegateExpression`,
  `camunda:expression`, `camunda:connector`;
- стандартные BPMN-атрибуты узла: `id`, `name`, `documentation` (и остальные —
  состав определяет стандартная панель, DEC-002: кастомных полей не добавлять).

Пользователь задаёт атрибуты → «Загрузить в систему» → `saveXML` →
`ensureExecutable` → `findUnimplementedServiceTasks` → `File` → `POST /api/v1/processes`
(multipart, контракт без изменений, ADR-001 TASK-009). Старая версия сохраняется,
версия инкрементируется (поведение Camunda, DEC-003 TASK-009 — не менять).

### Архитектурные соображения

- **Официальная панель bpmn.io, не кастомная (DEC-001, ADR-001).** Панель —
  DOM-библиотека (`@bpmn-io/properties-panel`, preact внутри), рендерится в
  контейнер React-компонента; React-состояние для контента панели не ведётся
  (панель сама подписана на события modeler: selection, change).
- **Без апгрейда ядра (ADR-002).** `bpmn-js` остаётся **13.2.2** (TASK-009): панели
  берутся в версии того же поколения (2023, peer-совместимые с bpmn-js 13),
  чтобы не ломать работающий моделлер (NFR-06, FR-06).
- **Раскладка: canvas + панель справа (ADR-003).** `ProcessEditorModal` получает
  горизонтальную зону: canvas слева (как сейчас, 60vh), панель справа (фикс. ширина);
  модал расширяется. Стилизация нативная, под `.process-editor` (NFR-04).
- **Конвейер деплоя и защиты не меняется (ADR-004).** Атрибуты панели пишутся в
  moddle-модель modeler (дескриптор `camunda` зарегистрирован, DEC-012) →
  автоматически попадают в `saveXML`. `ensureDiagram`/`ensureExecutable`/
  `findUnimplementedServiceTasks` — без изменения логики; `findUnimplemented...`
  остаётся защитой (FR-05, AC-05), но теперь реализацию serviceTask можно задать
  в панели (AC-02).
- **Backend не изменяется (NFR-03):** Camunda 7.24 уже парсит `camunda:*` при
  деплое; контракты `POST /api/v1/processes`, `GET .../{key}/bpmn`,
  `POST .../start`, `DELETE .../{key}` — без изменений (ADR-001..003 TASK-009).

---

## 2. Границы решения и что вне scope

Входит (все изменения — `process-ui/frontend`, NFR-05):

- `package.json`/`package-lock.json`: +4 bpmn-io-зависимости (§7.1, ADR-001).
- `src/components/ProcessEditorModal.tsx`: инициализация свойств-панели и
  Camunda-behaviors, раскладка canvas+панель, `destroy` панели, обновление
  сообщения ошибки реализации serviceTask (упоминание панели).
- `src/types/bpmn-js-properties-panel.d.ts`, `src/types/camunda-bpmn-js-behaviors.d.ts`
  (declarations — пакеты без типов; конвенция `bpmn-moddle.d.ts`).
- `src/styles.css`: раскладка редактора (row), ширина модала, стили панели
  (локализованы под `.process-editor`).

Вне scope (requirements.md + решения):

- изменения `process-engine`, `process-gateway`, `process-model` (NFR-03) —
  **дизайном подтверждено, что без backend не обойтись не требуется**;
- изменение логики деплоя/запуска/каскадного удаления (TASK-007/009);
- кастомные атрибуты/поля панели сверх стандартного набора (DEC-002);
- авторизация/многопользовательство; редактирование отдельных версий, откат;
- апгрейд `bpmn-js` ядра до 18.x и/или последней панели 5.65.x (ADR-002);
- `camunda-bpmn-js` (распределение Camunda 8 / desktop) — не используется.

---

## 3. Компоненты и их ответственность

### 3.1 process-ui/frontend

| Компонент | Ответственность | Изменения |
|---|---|---|
| `package.json` | зависимости фронтенда (NFR-02: только bpmn-io-семейство) | **добавить 4** (ADR-001): `bpmn-js-properties-panel@5.0.0`, `@bpmn-io/properties-panel@3.3.2`, `camunda-bpmn-js-behaviors@1.0.0`, `zeebe-bpmn-moddle@0.19.0` — строгие версии (§7.1) |
| `package-lock.json` | репродуктивная установка (`npm ci` в Maven-билде, `process-ui/pom.xml`) | обновить `npm install` (публичный реестр, DEC-003); `resolved` новых пакетов → `registry.npmjs.org` (см. §7.2) |
| `components/ProcessEditorModal.tsx` | единый редактор create/edit (ADR-005 TASK-009) | инициализация: `PropertiesPanel` + `PropertiesPanelModule` + Camunda-7 behaviors в `additionalModules`; контейнер `.process-editor-props` (ref); cleanup: `panel.destroy()` → `modeler.destroy()`; импорт CSS панели; уточнение текста ошибки `findUnimplementedServiceTasks` (FR-05). Логика `ensureDiagram`/`ensureExecutable`/`findUnimplementedServiceTasks`/`resolveFileName`/`handleFileChange` — **без изменений** |
| `types/bpmn-js-properties-panel.d.ts` | declaration `declare module` (без типов в пакете) | **новый** |
| `types/camunda-bpmn-js-behaviors.d.ts` | declaration (без типов в пакете) | **новый** |
| `styles.css` | стили UI (нативные, NFR-04) | `.process-editor-body` (row: canvas + панель), расширение `.modal-panel:has(.process-editor)`, стили `.process-editor-props` (ширина, скролл, рамка) |
| `utils/bpmnDiagram.ts` | `ensureDiagram`/`ensureExecutable`/`findUnimplementedServiceTasks` | **без изменений** (ADR-004) |
| `api/processesApi.ts`, `types/process.ts`, `App.tsx`, `ProcessListView.tsx` | контракты/список/композиция | **без изменений** |

### 3.2 Backend — без изменений (NFR-03)

`process-engine`/`process-gateway`/`process-model` не затрагиваются: деплой уже
принимает BPMN с `camunda:*` (Camunda 7.24 standalone), получение BPMN последней
версии для «Редактировать» — `GET /api/v1/processes/{key}/bpmn` (ADR-002 TASK-009),
маршрут gateway `/api/v1/processes/**` → 8082 без изменений. **Дизайн не требует
никаких backend-изменений.**

---

## 4. API-контракт

**Новых/изменённых API нет.** Переиспользуются (контракты — design.md TASK-009):

| Метод | Путь | Использование в TASK-011 |
|---|---|---|
| POST | `/api/v1/processes` (multipart: `file`, опц. `name`) | деплой XML из моделлера (`saveXML` → `File`), атрибуты панели уже в XML |
| GET | `/api/v1/processes/{key}/bpmn` | предзагрузка текущей схемы (edit): `initialBpmn` → `importXML` → панель отображает текущие атрибуты (AC-04) |

Ошибки деплоя (400/404/500) — через `ApiError` как в TASK-009; панель не закрывается
молча (FR-05). Валидация на клиенте (перед отправкой): `findUnimplementedServiceTasks`
— без изменений (ADR-004).

---

## 5. Модель данных, миграции, транзакционные границы

- Схемы БД приложения нет (H2-персистентность Camunda, `ACT_*`, TASK-009 §5).
  **Миграций нет.**
- Атрибуты задач живут в BPMN-XML (namespace `camunda:`, дескриптор
  `camunda-bpmn-moddle@7.0.1`): serviceTask — `type/class/delegateExpression/
  expression/connector`; userTask — `assignee/candidateUsers/candidateGroups/
  formKey`. Round-trip (importXML → модель → saveXML) — через moddle modeler
  с зарегистрированным `camunda`-дескриптором (механизм DEC-012, не меняется).
- Версионирование определений — поведение Camunda при повторном деплое: новая
  версия, старая сохраняется (DEC-003 TASK-009; FR-04, AC-04).

---

## 6. Безопасность и разграничение доступа

- Аутентификация — вне scope (requirements.md).
- Секретов нет: панели — клиентские UI-библиотеки; новых `@Value`/токенов не вводится.
- Браузер обращается только к gateway (same-origin, относительные пути — без
  изменений, NFR-04); новые пакеты — только `npm`-зависимости (MIT/bpmn-io),
  наружных HTTP-вызовов из панели нет.
- Ошибки пользователю — на русском, без стектрейсов (конвенция TASK-003/009).

---

## 7. Конфигурация и зависимости

### 7.1 Новый состав `package.json` (строго, ADR-001/002)

| Пакет | Версия | Роль | Проверка в реестре (2026-12-20) |
|---|---|---|---|
| `bpmn-js` | **13.2.2 (не меняется)** | ядро Modeler | TASK-009 |
| `bpmn-moddle` | **8.1.0 (не меняется)** | moddle | TASK-009 |
| `camunda-bpmn-moddle` | **7.0.1 (не меняется)** | `camunda:`-дескриптор (round-trip, DEC-012) | TASK-009; devDep `bpmn-js-properties-panel@5.0.0` = `^7.0.1` — совпадает |
| `bpmn-js-properties-panel` | **5.0.0** (2023-08-23) | свойств-панель с provider'ами BPMN/Camunda 7 («platform»)/Camunda 8 («cloud») | существует; peer: `bpmn-js >= 11.5` ✓ (13.2.2), `diagram-js >= 11.9` ✓ (12.x из bpmn-js 13.2.2), `@bpmn-io/properties-panel >= 3.2` ✓, `camunda-bpmn-js-behaviors >= 0.4` ✓; devDeps поколения: `bpmn-js ^13.2.0`, `camunda-bpmn-moddle ^7.0.1` |
| `@bpmn-io/properties-panel` | **3.3.2** (2023-08-21) | библиотека панели (preact-DOM, codemirror/feelers) | существует; без peer на bpmn-js; devDeps `diagram-js ^12.2.0` — поколение bpmn-js 13 |
| `camunda-bpmn-js-behaviors` | **1.0.0** (2023-08-23) | behaviors Camunda 7/8 (peer панели) | существует; peer: `bpmn-js >= 9` ✓, `camunda-bpmn-moddle >= 7` ✓ (7.0.1), `zeebe-bpmn-moddle >= 0.18` → см. ниже; devDeps `bpmn-js ^13.0.0` |
| `zeebe-bpmn-moddle` | **0.19.0** (2023-04-27) | `zeebe:`-дескриптор; **только** для удовлетворения peer `camunda-bpmn-js-behaviors`; в `moddleExtensions` не регистрируется, `zeebe:`-атрибутов в схемах нет | существует (12 KB, descriptor-only) |

Прямые зависимости — только семейство bpmn.io/Camunda (NFR-02). Транзитные
(`codemirror/*`, `feelers`, `preact` (внутри dist), `focus-trap`, `classnames`, `ids`,
`uuid`, `min-dash`/`min-dom` ^4.x — совместимы с bpmn-js 13.2.2, дедупликация),
`@bpmn-io/extract-process-variables`, `@bpmn-io/element-templates-validator`) —
внутренние зависимости панелей, в `package.json` не вносятся; NFR-02 соблюдён по
**прямым** зависимостям.

### 7.2 Установка и реестр (DEC-003, пред. DEC-010)

- Внутреннее зеркало `ppod-npm-trusted` **не содержит** новые пакеты (по аналогии
  с ETARGET `@bpmn-io/properties-panel` в TASK-009) → установка из
  **публичного** `registry.npmjs.org` (DEC-003):
  `npm install --registry https://registry.npmjs.org bpmn-js-properties-panel@5.0.0 @bpmn-io/properties-panel@3.3.2 camunda-bpmn-js-behaviors@1.0.0 zeebe-bpmn-moddle@0.19.0`
  (затем `npm run build` + `npx tsc --noEmit`).
- `package-lock.json` (lockfileVersion 3) обновляется и **коммитится**: Maven-билд
  (`process-ui/pom.xml`, frontend-maven-plugin: Node 22.11/npm 10.9, `npm ci`)
  репродуктивен только по актуальному lock. `resolved` новых пакетов →
  `registry.npmjs.org` (как в TASK-009, DEC-010); инфраструктурное ограничение
  зеркала остаётся зафиксированным известным риском (DEC-010), не блокирует.
- `--legacy-peer-deps` **не использовать**: peer `zeebe-bpmn-moddle` закрыт
  явной зависимостью (§7.1) — установка чистая.

---

## 8. Наблюдаемость

- Backend — без изменений (health/логи TASK-007/009).
- Фронтенд: ошибки загрузки/деплоя/импорта — в error-блоке панели (без изменений);
  новая поверхность ошибок: **инициализация панели** — при `Error` в
  `useEffect`-инициализации (modeler+panel) показать `setError('Не удалось
  инициализировать редактор…')` и не рендерить canvas/панель (ошибка не
  «проглатывается», FR-05). Метрики фронтенда — вне scope.

---

## 9. Поведение UI

### 9.1 Раскладка (ADR-003, FR-01)

```text
.process-editor (column, как сейчас)
├── h2 (заголовок)
├── .process-editor-body (row, gap 0.75rem)
│   ├── .process-editor-canvas   flex: 1 1 auto; height: 60vh (как сейчас)
│   └── .process-editor-props    flex: 0 0 22rem; height: 60vh; overflow: auto; border
├── .process-editor-actions (импорт .bpmn — как сейчас)
├── error-блок (как сейчас)
└── .form-actions («Загрузить в систему», «Отмена» — как сейчас)
```

- Модал расширяется: `.modal-panel:has(.process-editor)` — `max-width: 64rem` →
  `max-width: 88rem`, `width: 95vw` (canvas + панель на широких экранах; на узких
  панель сжимается мин. 18rem).
- Панель видна в **обоих** режимах (DEC-004): в create — свойства диаграммы/
  выбранного узла с самого начала; в edit — после `importXML`.
- Стили: только `.process-editor*`-классы в `styles.css` (локализация, как в
  TASK-009 §14), без иконочных библиотек (NFR-04).

### 9.2 Инициализация (ProcessEditorModal, один `useEffect`, как сейчас)

```ts
// псевдокод (точные имена экспортов подтверждает T-01 по документации пакета)
import { PropertiesPanel, PropertiesPanelModule } from 'bpmn-js-properties-panel';
import { CamundaPlatform7Module } from 'camunda-bpmn-js-behaviors';
import '@bpmn-io/properties-panel/dist/assets/properties-panel.css';

const panel = new PropertiesPanel({ root: panelRef.current });
const modeler = new BpmnModeler({
  container: containerRef.current,
  additionalModules: [PropertiesPanelModule, CamundaPlatform7Module],
  moddleExtensions: { camunda: camundaModdle },   // как сейчас (DEC-012)
  panel,
});
```

- **Provider Camunda 7** (camunda: поля задач) — из официального пакета
  `bpmn-js-properties-panel@5.0.0` (в пакете есть «platform»/Camunda 7 preset —
  подтверждено devDeps `camunda-bpmn-moddle ^7.0.1` и distro-пресетом;
  `camunda-bpmn-js-properties-panel` в реестре отсутствует, Q-ARCH-01).
  **Точный путь импорта** (default-`PropertiesPanelModule` vs platform-экспорт)
  определяет T-01 по README/exports установленного пакета; фолбэк-цепочка —
  в T-01 (риски §14, R1).
- `CamundaPlatform7Module` (`camunda-bpmn-js-behaviors`) — behaviors Camunda 7
  (условные потоки и т.п.), часть официального состава; обязателен как peer
  панели (§7.1).
- Cleanup (размонтирование панели): `panel.destroy()` → `modeler.destroy()` →
  refs = null (порядок фиксирован; модель разрушается после панели).
- `importXML`/`createDiagram` — как сейчас (через `ensureDiagram` для edit/импорта
  файла). Панель реагирует на selection сама (внутренние события modeler) —
  React-состояния для контента панели нет.
- TS: пакеты без `.d.ts` → declarations в `src/types/**` (конвенция
  `bpmn-moddle.d.ts`, `any`-уровень типизации moddle-объекков, `strict` соблюдён).

### 9.3 «Загрузить в систему» (FR-04, FR-05, ADR-004)

Порядок — **без изменений** (`handleDeploy`):

1. `modeler.saveXML({ format: true })` — атрибуты панели уже в moddle-модели
   (camunda-дескриптор) → в XML.
2. `ensureExecutable(xml)` — `isExecutable="true"` (без изменений).
3. `findUnimplementedServiceTasks(deployable)` — **защита сохранена** (FR-05,
   AC-05): serviceTask без `class`/`delegateExpression`/`type`/`expression`/
   `camunda:connector` → деплой **не выполняется**, ошибка в панели, панель
   открыта. Текст сообщения уточняется (T-05): «…задайте реализацию в
   свойства-панели (camunda:delegateExpression / camunda:class / camunda:type /
   camunda:expression / camunda:connector)» — без изменения API функции.
4. `new File([deployable], resolveFileName(), …)` → `uploadProcess` (ADR-001
   TASK-009) → `201` → `onSaved()` (закрыть + refresh) / ошибка → error-блок.

Поведение версий: повторный деплой → **новая версия** определения, старая
сохраняется (поведение Camunda, не меняется — FR-04/AC-04).

### 9.4 Round-trip и предзагрузка (AC-04)

- «Редактировать»: `getProcessBpmn(key)` → `ensureDiagram(bpmnXml)` →
  `importXML` → атрибуты `camunda:*` читаются в модель (дескриптор, DEC-012) →
  выбор узла → панель показывает **текущие** значения (assignee/class и т.д.).
- Обратный деплой: панель → модель → `saveXML` → `camunda:*` в XML. Потерь нет
  (механизм DEC-012 подтверждён review round-05 TASK-009: round-trip
  `camunda:delegateExpression`/`executionListener`/`historyTimeToLive` цел).

### 9.5 Ошибки (FR-05)

- Ошибки API/валидации — в error-блоке панели, панель не закрывается (как
  сейчас, §9.4 TASK-009).
- Ошибка инициализации modeler/panel — единое сообщение (см. §8).
- Ни одно `catch` не «проглатывает» ошибку (конвенция TASK-003/009).

---

## 10. Нефункциональные требования — как достигаются

| NFR | Механизм | Проверка |
|---|---|---|
| NFR-01 (`./mvnw -B verify`; `npm run build`; `npx tsc --noEmit`) | Maven-модуль `process-ui` (frontend-maven-plugin: `npm ci` по актуальному lock → `npm run build`); declarations закрывают TS | TESTING: `./mvnw -B verify`; локально `npm run build`, `npx tsc --noEmit` |
| NFR-02 (новые зависимости — только bpmn.io; прочие UI-библиотеки — не добавлять) | +4 **прямые** зависимости — все семейство bpmn.io/Camunda (§7.1); UI нативный | git diff `package.json` — только 4 пакета; review imports |
| NFR-03 (backend не изменяется) | §3.2/§4: правки только `process-ui/frontend`; контракты без изменений | git diff: `process-engine/**`, `process-gateway/**`, `process-model/**` — 0 изменений |
| NFR-04 (конвенции фронтенда: нативный UI, относительные API-пути) | панели — DOM-библиотеки bpmn.io в нативном модале; `processesApi.ts` без изменений (относительные пути через gateway) | review кода; `npx tsc --noEmit` (strict) |
| NFR-05 (зоны записи) | frontend — `process-ui/frontend/**`; артефакты — `artifacts/TASK-011/**` | git diff по зонам |

---

## 11. Критерии приёмки — способ проверки

| AC | Способ проверки |
|---|---|
| AC-01 (атрибут задачи меняется в панели; после «Загрузить в систему» атрибут в BPMN-XML новой версии) | Ручной (frontend/DELIVERY): edit → выбрать задачу → изменить атрибут (напр. `name`/`camunda:class`) → деплой. IT (тестировщик): `POST /api/v1/processes` (XML с атрибутами, как отдаёт UI) → `GET /api/v1/processes/{key}/bpmn` → атрибут в XML; либо проверка через движок (ProcessEngine API) |
| AC-02 (реализация serviceTask задаётся в панели; деплой успешен; `findUnimplementedServiceTasks` не блокирует реализованный узел) | Ручной: serviceTask из палитры → панель: `camunda:delegateExpression`/`camunda:class`/… → «Загрузить в систему» → 201, определение в списке; `findUnimplementedServiceTasks` (утилита, unit-сценарий/ручной) возвращает `[]` для такой схемы. Unit-тест утилиты (T-06) |
| AC-03 (userTask: assignee/candidateUsers/candidateGroups через панель; в XML; Camunda применяет при запуске) | Ручной: userTask → панель → assignee/candidates → деплой → `GET .../bpmn` (атрибуты в XML). IT (тестировщик): запуск процесса с таким userTask → созданная задача в движке имеет assignee/candidates (`taskService`/API «Задачи») |
| AC-04 (edit предзагружает атрибуты; round-trip без потери `camunda:*`; версия инкрементируется, старая сохраняется) | Ручной: edit существующего (напр. `sampleProcess` с `camunda:delegateExpression`) → выбрать узел → значения видны в панели; деплой → версия +1, старая в реестре (GET список/движок). Unit-сценарий round-trip (T-06): parse→serialize с camunda-дескриптором — атрибуты целы |
| AC-05 (деплой serviceTask без реализации блокируется с понятным сообщением; панель открыта) | Ручной: новый serviceTask без реализации → «Загрузить в систему» → ошибка «Укажите реализацию для узл(а/ов): …», панель не закрывается. Unit-тест `findUnimplementedServiceTasks` (T-06) — поведение DEC-014 не регрессирует |
| AC-06 (`./mvnw -B verify` BUILD SUCCESS; `npm run build`/`npx tsc --noEmit` без ошибок; нет регрессий) | TESTING: `./mvnw -B verify` (все модули + frontend `npm ci`/build); `npx tsc --noEmit`; ручная регрессия: создание/редактирование/удаление процессов, импорт `.bpmn`, запуск, раздел «Задачи» (FR-06) |

---

## 12. Трассировка требований

| Требование | Где | Задачи |
|---|---|---|
| FR-01 (панель свойств при выборе узла, create+edit) | §9.1/§9.2, ADR-001/003 | T-01, T-02, T-03 |
| FR-02 (camunda-атрибуты serviceTask/userTask) | §7.1 (Camunda-7 provider), ADR-001 | T-01 (проверка provider), T-03 |
| FR-03 (id/name/documentation и стандартные атрибуты) | §9.2 (стандартный набор панели) | T-01, T-03 |
| FR-04 (атрибуты в XML деплоя; новая версия; round-trip) | §9.3/§9.4, ADR-004 | T-03, T-05, T-06 |
| FR-05 (защиты сохраняются; ошибки видны; панель не закрывается) | §9.3/§9.5, ADR-004 | T-05, T-06 |
| FR-06 (нет регрессий) | §2, §11 (AC-06) | T-06, T-07 |
| NFR-01..05 | §10 | T-01..T-07 |
| AC-01..06 | §11 | T-01..T-07 (+IT тестировщика) |

---

## 13. ADR

| ADR | Тема |
|---|---|
| ADR-001 | Состав свойств-панели: `bpmn-js-properties-panel@5.0.0` + `@bpmn-io/properties-panel@3.3.2` + `camunda-bpmn-js-behaviors@1.0.0` + `zeebe-bpmn-moddle@0.19.0` (официальный bpmn.io-стек поколения bpmn-js 13; `camunda-bpmn-js-properties-panel` отсутствует в реестре — Q-ARCH-01) |
| ADR-002 | Ядро `bpmn-js@13.2.2` **не апгрейдится** (панель берётся в совместимом поколении 2023; минимум регрессий, NFR-06) |
| ADR-003 | Раскладка редактора: canvas + панель справа (row) внутри `ProcessEditorModal`; панель — DOM-библиотека в React-контейнере, без React-состояния контента; оба режима (DEC-004) |
| ADR-004 | Конвейер деплоя и защиты не меняется: `saveXML` → `ensureExecutable` → `findUnimplementedServiceTasks` → `File` → `POST /api/v1/processes`; атрибуты попадают в XML через moddle-модель; валидация serviceTask — защита, а не барьер |

---

## 14. Риски и снижение

| # | Риск | Влияние | Снижение |
|---|---|---|---|
| R1 | Точный export Camunda-7 provider в `bpmn-js-properties-panel@5.0.0` (default vs platform-путь импорта) определяется только после установки | Задержка T-01; если provider в этой версии отсутствует — FR-02/03 не закрываются | T-01 — гейт: проверка экспортов/README установленного пакета; фолбэк: более новая 5.x с peer `bpmn-js >= 11.5` (формально совместима) с camunda-7 provider; если ни в одной 5.x нет provider'а Camunda 7 → **вопрос менеджеру** (вариант: кастомный provider на `@bpmn-io/properties-panel` — всё ещё bpmn.io-семейство) |
| R2 | Рост бандла: панель + codemirror + feelers + preact (unpacked ~10-12 MB на пакет) | `dist/` вырастает (~+300..800 KB), время `npm ci`/сборки в Maven увеличивается | Vite tree-shaking + minify; контроль — `npm run build` (AC-06); бюджет размера в NFR нет; фиксация в self-check (размер dist до/после) |
| R3 | Версии/peer: npm 10 (Maven-билд) авто-устанавливает peer; сюрпризы ERESOLVE | Провал `npm ci` в `./mvnw -B verify` (NFR-01) | Все peer закрыты явными точными версиями (§7.1), `zeebe-bpmn-moddle` добавлен явно; установка без `--legacy-peer-deps`; lock закоммичен |
| R4 | Публичный реестр: новые пакеты не в `ppod-npm-trusted`; `resolved` в lock — `registry.npmjs.org` | `npm ci` в CI/Maven-билде требует доступа к публичному реестру (инфраструктурное ограничение DEC-010) | DEC-003 (публичный реестр); зафиксировано как известное ограничение (как в TASK-009); при недоступности — вопрос менеджеру (отдельный devops-шаг, не блокирует кодовую задачу) |
| R5 | CSS панели глобальные (`.bpmn-properties-panel*`), возможна конфликтная стилизация с `styles.css` | Визуальные артефакты | Стили панели не переопределять глобально; при необходимости — точечные переопределения под `.process-editor-props`; визуальная проверка в ручном сценарии (T-06) |
| R6 | Панель в режиме create (пустая диаграмма) показывает свойства диаграммы, а не «ничего» | Косметическое | Принято (DEC-004: панель в обоих режимах); документация в self-check |
| R7 | Две moddle-инстанции (modeler и standalone `BpmnModdle` в utils) — уже существуют (TASK-009, DEC-012/013) | Дублирование дескриптора в памяти | Не меняется; round-trip подтверждён review TASK-009 round-05 |
| R8 | TS strict + пакеты без типов | `npx tsc --noEmit` — ошибки | Declarations `src/types/*.d.ts` (конвенция `bpmn-moddle.d.ts`), T-02 |
| R9 | Поведение `PropertiesPanel` при `destroy` до/после `modeler.destroy()` | Утечки/ошибки в консоли при закрытии модала | Фиксированный порядок `panel.destroy()` → `modeler.destroy()` (§9.2); проверка в ручном сценарии (открыть/закрыть N раз) |

---

## 15. Открытые вопросы

- **Q-ARCH-01** (`questions-to-manager.md`): DEC-001 называет `camunda-bpmn-js-properties-panel`,
  который отсутствует в публичном реестре npm (проверено 2026-12-20: нет packument,
  не в результатах поиска реестра). В дизайн принят официальный эквивалент —
  `bpmn-js-properties-panel` с provider'ом Camunda Platform 7 (+`camunda-bpmn-js-behaviors`).
  Запрос к менеджеру — **подтверждение замены** (не блокирует разработку: намерение
  DEC-001..004 — «официальная панель bpmn.io, стандартный набор Camunda, публичный
  npm» — сохранено; при отказе — ревизия дизайна).
