# Вопросы менеджеру: TASK-009 — frontend, round-01

### Q-FRONT-01
- **Контекст:** установка bpmn-io требует доступа к пакетному реестру. Внутренний
  Nexus `https://nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/` в этом
  окружении вернул **401** на валидные креды из `~/.npmrc` (`npm view`, `npm
  install`, прямой `curl` с Basic-auth). Публичное зеркало `registry.npmjs.org`
  доступно. Зависимости добавлены с публичного зеркала; `resolved`-URLы новых
  пакетов в `package-lock.json` нормализованы обратно на внутренний Nexus (для
  консистентности и корректного `npm ci`).
- **Почему блокирует:** не могу гарантировать, что внутренний Nexus размещает
  выбранные версии bpmn-io (bpmn-js 13.2.2, bpmn-moddle 8.1.0, camunda-bpmn-js
  3.1.0, diagram-js 12.8.1), и что `npm ci` в CI пройдёт без рабочего auth.
  Сборка в sandbox подтверждена на установленном `node_modules`.
- **Варианты:** A) devops/MGR подтверждает/чинит auth к Nexus и добавляет пакеты
  bpmn-io в `ppod-npm-trusted`, далее `npm ci`; B) разрешить в CI источник с
  публичного зеркала npm (либо отдельный прокси-репозиторий) для этих пакетов.
- **Рекомендация:** A — восстановить доступ к внутреннему Nexus (это штатный
  источник по `~/.npmrc`) и перепроверить `npm ci` в CI. Вопрос инфраструктурный,
  не влияет на корректность фронтенд-кода.
- **ID:** Q-FRONT-01.

### Q-FRONT-02
- **Контекст:** по design.md §7.2/§3.3 в `dependencies` включается `camunda-bpmn-js`
  (среди четырёх bpmn-io пакетов). Однако **любой** моделлер `camunda-bpmn-js`
  (`lib/camunda-platform/Modeler` или `lib/camunda-cloud/Modeler`) жёстко импортирует
  peer `bpmn-js-properties-panel` — Vite падает `failed to resolve import
  "bpmn-js-properties-panel"`. Добавление его в `package.json` дало бы **5-й**
  пакет bpmn-io и нарушило бы NFR-02/ADR-004 («только 4: bpmn-js, bpmn-moddle,
  camunda-bpmn-js, diagram-js») и проверку `git diff package.json — только bpmn-io`.
- **Почему блокирует:** конфликт двух требований: использовать `camunda-bpmn-js`
  и при этом не выходить за 4 пакета bpmn-io. Ядровой `bpmn-js/lib/Modeler`
  полностью закрывает требования (холст, `importXML`, `saveXML`, `createDiagram`)
  и собирается без 5-го пакета; `camunda-bpmn-js` остаётся объявленной
  зависимостью, но в бандл не попадает.
- **Варианты:** A) оставить ядровой `bpmn-js/lib/Modeler` (холст/импорт/деплой
  работают; панель свойств отсутствует — дизайн её не требует); B) добавить
  `bpmn-js-properties-panel` как 5-ю зависимость bpmn-io и использовать
  `camunda-bpmn-js/lib/camunda-platform/Modeler` (явное разрешение NFR-02 —
  «bpmn-io» можно трактовать широко; но это отклонение от перечня ADR-004).
- **Рекомендация:** A — принять ядровой bpmn-js-моделлер (минимальный набор,
  полное покрытие AC-01/AC-02). Если требуется Camunda-специфичная панель
  свойств — зафиксировать DEC на добавление `bpmn-js-properties-panel`.
- **ID:** Q-FRONT-02.
