# Test Plan: TASK-013, TESTING round-02 (DELIVERY_REWORK: DEC-009 + DEC-010)

- Роль: tester
- Дата: 2026-12-20
- Основание: decisions.md (DEC-009/DEC-010), design.md **рев. 4** (§5.3 guard, §14 AC-06, §15 R14–R16), ADR-007, round-02/review.md (APPROVED), 02-development/round-02 (plan/changes/self-check).

## Матрица AC / решений → тесты

| Критерий | Тест(ы) | Тип |
|---|---|---|
| DEC-009: ретрансляция node-`COMPLETED` (новый eventId) после {completed, «ЗАВЕРШЕНО»} → no-op (состояние и история не меняются) | `TaskEventConsumerIT.completedRedeliveryWithNewEventIdAfterProcessCompletedIsNoOp` | IT (process-model) |
| DEC-009: повторный `PROCESS_COMPLETED` (новый eventId) → no-op, «ЗАВЕРШЕНО» не дублируется | `TaskEventConsumerIT.processCompletedRedeliveryWithNewEventIdIsNoOp` | IT (process-model) |
| DEC-009 (негативная граница, round-01): незавершённый процесс, `COMPLETED` без остаточного → {undefined, «НЕ ОПРЕДЕЛЕНО»} | `TaskEventConsumerIT` (round-01 кейсы, без изменений) | IT |
| DEC-010: REST-деплой модели БЕЗ listener'ов → в хранимой модели ровно 1 process-level `camunda:executionListener event="end" ${processCompletionListener}` + шаги нормализованы | `ProcessCompletionListenerGuaranteeIT` (кейс 1) | IT (process-engine) |
| DEC-010 (R16): редеплой того же XML → без инкремента версии (детерминизм байтов) | `ProcessCompletionListenerGuaranteeIT` (кейс 2) | IT |
| DEC-010: модель с вшитым listener'ом → без дубля | `ProcessCompletionListenerGuaranteeIT` (кейс 3) | IT |
| DEC-010: classpath-автодеплой `sampleProcess` → ровно 1 listener (демо не продублировано) | `ProcessCompletionListenerGuaranteeIT` (кейс 4) | IT |
| DEC-010 сквозной: старт → шаги ждут → `steps/complete` → ровно 1 `PROCESS_COMPLETED` в task-events + STARTED/COMPLETED на шаг, активных инстансов 0 | `ProcessCompletionListenerGuaranteeIT` (кейс 5) | IT |
| AC-01..AC-06 round-01 (кликабельность, контракт endpoint, state-машина, нерегрессия) | IT round-01 без изменений (`ProcessStepStateIT`, `TaskCompleteStepApiIT`, ①..⑤) + IT process-engine TASK-012 (15 классов) | IT (нерегрессия) |
| AC-05: сборки | `./mvnw -B verify` (все модули) + `npx tsc --noEmit` | сборка |
| DEC-009/010 ручной (сценарий пользователя DELIVERY round-01) | Ручной сценарий (а)/(б)/(в) на docker-стенде | ручной |

## Новые IT-ресурсы

- `process-engine/src/test/resources/it/process-completion-listener-nolistener.bpmn` — модель без listener'ов (2 шага).
- `process-engine/src/test/resources/it/process-completion-listener-existing.bpmn` — модель с вшитым listener'ом.

## Итоговые критерии PASS

DEC-009/DEC-010 покрыты IT; нерегрессия IT process-engine (TASK-012) зелёная; `./mvnw -B verify` — BUILD SUCCESS; ручной сценарий пройден (ключевое: финал «ЗАВЕРШЕНО»); дефектов blocker/major нет.
