# Questions: TASK-011 — архитектор → менеджер (шаг ARCHITECTURE, round-01)

### Q-ARCH-01
- Контекст: DEC-001 назначает «официальную свойств-панель bpmn.io —
  `bpmn-js-properties-panel` + `camunda-bpmn-js-properties-panel` (стандарт
  Camunda)» с публичного npm (DEC-003). Проверка публичного реестра
  (registry.npmjs.org, 2026-12-20): пакет **`camunda-bpmn-js-properties-panel`
  отсутствует** — нет packument (запросы по имени, в т.ч. single-version,
  не отвечают), целенаправленный поиск реестра его не возвращает (top —
  `bpmn-js-properties-panel`, `camunda-bpmn-moddle`, `camunda-bpmn-js-behaviors`).
  Официальная панель Camunda Platform 7 в текущем реестре — это
  `bpmn-js-properties-panel` (в составе пакета — provider Camunda Platform 7:
  distro-пресет «platform», devDeps `camunda-bpmn-moddle ^7.0.1`) +
  `camunda-bpmn-js-behaviors` (behaviors Camunda 7/8).
- Почему блокирует: **не блокирует** разработку (дизайн уже построен на
  эквиваленте; ADR-001). Блокирует только **фиксацию решения** (DEC) до
  ARCHITECTURE_APPROVAL — в дизайн заложена замена названия пакета из DEC-001.
- Варианты:
  - A) Принять замену: стек ADR-001 — `bpmn-js-properties-panel@5.0.0` +
    `@bpmn-io/properties-panel@3.3.2` + `camunda-bpmn-js-behaviors@1.0.0` +
    `zeebe-bpmn-moddle@0.19.0` (поколение bpmn-js 13, peer-совместимо с
    `bpmn-js@13.2.2`, строгие версии, публичный npm).
  - B) Искать `camunda-bpmn-js-properties-panel` во внутренних зеркалах/источниках
    (против DEC-003; пакет, вероятно, снят с публикации — риск тупика).
  - C) Другое (напр. кастомный provider на `@bpmn-io/properties-panel`) —
    против намерения DEC-001, больше собственного кода.
- Рекомендация: **A** — намерение DEC-001 («официальная панель bpmn.io,
  стандартный набор Camunda-атрибутов, публичный npm, без чужих UI-библиотек»)
  сохранено полностью; это официальный стек bpmn.io поколения, совместимого с
  нашим `bpmn-js@13.2.2` (ADR-002: ядро не апгрейдится).
- Влияние на артефакты/сроки: при A — ADR-001/DEC-001 уточняются сменой
  названия пакета (артефакты уже отражают A); сроки не меняются. При B/C —
  ревизия дизайна (новый раунд ARCHITECTURE).

- **Статус: закрыт** — ответ менеджера зафиксирован как DEC-005 (вариант A принят).

## ARCHITECTURE_REVIEW (round-01, 2026-12-20)

Новых вопросов нет (вердикт review — **APPROVED**, см. `review.md`).
Наблюдение D-1 (коммит шага включает всю зону `process-ui/frontend/**` с
незакоммиченными изменениями других задач) передано в отчёте менеджеру для
учёта при приёмке — ответ не требуется.
