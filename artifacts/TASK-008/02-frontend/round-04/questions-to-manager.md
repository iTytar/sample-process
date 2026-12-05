# Questions to manager: TASK-008, frontend round-04

Открытых вопросов нет. Все неоднозначности ревизии 2, затрагивающие UI, разрешены
`design.md` (ревизия 2 — §3.2/§3.3/§4.2/§4.3), `tasks.md` (T-19), `ADR-007` и `DEC-010`.

Принятые в ходе раунда решения (не являются вопросами, зафиксированы для прозрачности):

- **Размещение `associateTaskProcess` в `App.tsx`** (по design.md §3.3), но с асинхронным
  `onLaunched(taskId, processKey, processInstanceId)`, чтобы ошибка привязки отображалась в
  модале и не закрывала его без успешного refresh (AC-07, T-19 «При ошибке привязки —
  показать в модале, не закрывать без успешного refresh»).
- **`renderProcess`**: при `processKey == null`, но записанном `processInstanceId` — показываем
  `processInstanceId`, а не `-` (кейс резервной записи потребителем, ADR-007 §5.5).
