# Вопросы менеджеру: FRONTEND_DEVELOPMENT, round-01 (TASK-011)

**Вопросов нет.**

Гейт T-01 (R1) пройден без фолбэка: provider Camunda Platform 7
(`CamundaPlatformPropertiesProviderModule`) присутствует в установленном
`bpmn-js-properties-panel@5.0.0` → BLOCKED по R1 не требуется.
Точные имена/пути экспортов, отличные от псевдокода design §9.2
(панель — внутренний модуль моделлера с конфигом `propertiesPanel: { parent }`,
behaviors — default-экспорт субпути `lib/camunda-platform`, CSS
`assets/properties-panel.css`), зафиксированы в `plan.md` (раздел «Результат
гейта T-01») как уточнение, предусмотренное самим design (§9.2: «точные имена
экспортов подтверждает T-01», §14 R1) — намерения ADR-001..004/DEC-001..005
не меняются.

## Наблюдение (не вопрос)

- В рабочем дереве git до начала раунда присутствовали незакоммиченные
  изменения **других задач** (process-engine, process-model, process-gateway,
  docker-compose, часть `process-ui/frontend` из TASK-009/010). Они не
  затрагивались и не включались в коммит шага: коммит содержит только файлы
  зон `process-ui/frontend/**` (изменения по TASK-011) и
  `artifacts/TASK-011/02-frontend/**` (NFR-03/05). Напоминаю менеджеру о
  необходимости учесть чужие незакоммиченные правки при приёмке.
