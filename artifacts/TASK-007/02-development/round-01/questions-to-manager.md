# Вопросы менеджеру — TASK-007, 02-development, round-01

> Статус раунда: Q-DEV-01 и Q-DEV-02 **закрыты** (менеджер ответил DEC-007/DEC-008, см. `00-intake/decisions.md`). Новых открытых вопросов нет.

### Q-DEV-01 — ✅ ЗАКРЫТ (DEC-007)
- **Ответ менеджера:** **вариант B** — точечно переводить невалидный BPMN-файл (причина `org.xml.sax.SAXParseException`) в 400 (`InvalidBpmnException`), т.к. это заведомо ошибка клиента. Прочие ошибки движка (не с `SAXParseException`-причиной, например конфигурация/DI) — не перехватывать, уходят в 500 (ADR-002). Посты-проверить, что валидный `ParseException` (ENGINE-09005) по-прежнему → 400.
- **Реализация:** `ProcessService.isBpmnParseError` теперь возвращает `true` для `ParseException` **или** для `ProcessEngineException`, у которого в цепочке `getCause()` есть `org.xml.sax.SAXParseException`. Оба случая → `InvalidBpmnException` (400). Прочие `ProcessEngineException` (причина без `SAXParseException`) пробрасываются → 500. `ParseException`-перевод сохранён.
- **Тест:** `deployProcessTranslatesSaxParseExceptionCauseToInvalidBpmn` (файл-не-XML с `.bpmn` → `InvalidBpmnException`/400); существующий `deployProcessDoesNotMaskOtherEngineException` («DB down», без `SAXParseException`) подтверждает, что прочий сбой движка не маскируется → 500.

### Q-DEV-02 — ✅ ЗАКРЫТ (DEC-008)
- **Ответ менеджера:** оставить обход — время деплоя через `Deployment.createDeploymentQuery().deploymentId(...)`; контракт DTO (`deploymentTime: Instant`, ISO-8601 UTC) сохранён. Дополнительной переделки не требуется (подтверждение).
- **Реализация:** подтверждено, код не менялся; обход `deploymentTime(deploymentId)` через `Deployment` уже в `ProcessService`.
