# Architecture Approval: TASK-011

- Роль: manager (шаг ARCHITECTURE_APPROVAL)
- Итерация: 1/3
- Входы: `design.md` (ревизия 1), `adr/ADR-001..004`, `tasks.md` (T-01..T-07), `00-intake/requirements.md` (FR-01..06, NFR-01..05, AC-01..06), `00-intake/decisions.md` (DEC-001..DEC-005)

## Сводка (менеджеру-пользователю)

- **Цель**: панель свойств в окне создания/редактирования бизнес-процесса — просмотр и изменение атрибутов задач (userTask: assignee/candidateUsers/candidateGroups/formKey; serviceTask: type/class/delegateExpression/expression/connector; id/name/documentation).
- **Ключевые решения**:
  - ADR-001 — официальная свойств-панель bpmn.io (`bpmn-js-properties-panel@5.0.0` + стек по DEC-005);
  - ADR-002 — без апгрейда ядра `bpmn-js@13.2.2`;
  - ADR-003 — раскладка canvas + панель справа, оба режима;
  - ADR-004 — конвейер деплоя/защит без изменений; валидация serviceTask остаётся защитой.
- **Модель данных / API**: без изменений; атрибуты — в BPMN-XML (`camunda:`); backend не изменяется.
- **Риски**: R1 (гейт T-01: Camunda-7 provider в установленном пакете, фолбэк — 5.x), R2 (рост бандла ~+300..800 KB), R3/R4 (peer-зависимости явными версиями; установка с публичного npm, ограничение зеркала — DEC-010 TASK-009).
- **Альтернативы** (отклонены): кастомная панель задач; поиск `camunda-bpmn-js-properties-panel` во внутренних зеркалах; кастомный provider.

## Ответ пользователя

**Согласовать** (рекомендованный вариант).

## Вердикт

**APPROVED_BY_USER** — итерация 1/3, основание `DEC-006`. Переход: DEVELOPMENT (frontend, `tasks.md` T-01..T-07).
