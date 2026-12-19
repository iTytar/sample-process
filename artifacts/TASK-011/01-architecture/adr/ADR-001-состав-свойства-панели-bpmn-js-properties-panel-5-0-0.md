# ADR-001 (TASK-011): Состав свойств-панели — `bpmn-js-properties-panel@5.0.0` (официальный bpmn.io-стек Camunda Platform 7)

- Статус: принято
- Дата: 2026-12-20
- Связь: DEC-001/DEC-002/DEC-003, Q-ARCH-01

## Контекст

DEC-001 выбирает «официальную свойств-панель bpmn.io — `bpmn-js-properties-panel` +
`camunda-bpmn-js-properties-panel` (стандарт Camunda)» с публичного npm (DEC-003).
Проверка публичного реестра npm (registry.npmjs.org, 2026-12-20):

- `camunda-bpmn-js-properties-panel` **отсутствует** в реестре: запросы packument
  (в т.ч. single-version 4.0.0/5.19.0) не отвечают, пакет не возвращается
  целенаправленным поиском реестра (top — `bpmn-js-properties-panel`,
  `camunda-bpmn-moddle`, `camunda-bpmn-js-behaviors`).
- `bpmn-js-properties-panel@5.0.0` (2023-08-23) — официальная панель bpmn.io
  **поколения bpmn-js 13**: devDeps `bpmn-js ^13.2.0`, `diagram-js ^12.2.0`,
  `bpmn-moddle ^8.0.0`, `camunda-bpmn-moddle ^7.0.1`,
  `@bpmn-io/properties-panel ^3.3.2`, `camunda-bpmn-js-behaviors ^0.6.0`;
  peer: `bpmn-js >= 11.5`, `diagram-js >= 11.9`,
  `@bpmn-io/properties-panel >= 3.2`, `camunda-bpmn-js-behaviors >= 0.4`.
  В составе пакета — distro-пресеты `bpmn` / `platform` (Camunda Platform 7) /
  `cloud` (Camunda 8) → Camunda-7 provider входит в пакет.
- `camunda-bpmn-js-behaviors@1.0.0` (2023-08-23): peer `bpmn-js >= 9`,
  `camunda-bpmn-moddle >= 7`, `zeebe-bpmn-moddle >= 0.18`; devDeps `bpmn-js ^13.0.0`.
- `zeebe-bpmn-moddle@0.19.0` — descriptor-only (12 KB), закрывает peer behaviors.

## Варианты

- **A** — `bpmn-js-properties-panel@5.0.0` + `@bpmn-io/properties-panel@3.3.2` +
  `camunda-bpmn-js-behaviors@1.0.0` + `zeebe-bpmn-moddle@0.19.0` (официальный стек
  поколения bpmn-js 13; `camunda-bpmn-moddle@7.0.1` и `bpmn-js@13.2.2` — без
  изменений).
- **B** — последние версии (bpmn-js-properties-panel 5.65.x,
  @bpmn-io/properties-panel 3.62.x) + апгрейд ядра bpmn-js до 18.x (совместимое
  поколение 2026). Отклонено: ядро — 5 мажоров вперёд, риск регрессий работающего
  моделлера (NFR-06, FR-06), против ADR-002.
- **C** — кастомная панель на `@bpmn-io/properties-panel` (собственные provider'ы
  под FR-02/03). Отклонено: против намерения DEC-001 («официальная панель,
  стандарт Camunda»), ручной round-trip/валидация, больше собственного кода.
- **D** — искать `camunda-bpmn-js-properties-panel` во внутренних зеркалах/ветках
  реестра. Отклонено: DEC-003 фиксирует публичный реестр; пакет в нём отсутствует.

## Решение

**A.** Прямые зависимости `process-ui/frontend/package.json` (строгие версии):

| Пакет | Версия |
|---|---|
| `bpmn-js-properties-panel` | `5.0.0` |
| `@bpmn-io/properties-panel` | `3.3.2` |
| `camunda-bpmn-js-behaviors` | `1.0.0` |
| `zeebe-bpmn-moddle` | `0.19.0` (только для peer-зависимости; в `moddleExtensions` не регистрируется) |

Установка — публичный `registry.npmjs.org` (DEC-003); `--legacy-peer-deps` не
используется (все peer закрыты явно). Замена `camunda-bpmn-js-properties-panel` →
`bpmn-js-properties-panel` (Camunda-7 provider внутри) оформлена как Q-ARCH-01
(подтверждение менеджера; намерение DEC-001 сохранено).

## Последствия

- +4 прямые зависимости (все семейство bpmn.io/Camunda) — NFR-02 соблюдён.
- Peer-дерево замкнуто: `npm ci` (Node 22.11/npm 10.9 в Maven-билде) репродуктивен
  по обновлённому `package-lock.json` (обязателен к коммиту).
- R1: точный экспорт Camunda-7 provider определяется T-01 (см. design.md §14);
  фолбэк — более новая 5.x (peer `bpmn-js >= 11.5`) или вопрос менеджеру.
- Транзитные codemirror/feelers/preact входят в бандл (рост dist — R2).
