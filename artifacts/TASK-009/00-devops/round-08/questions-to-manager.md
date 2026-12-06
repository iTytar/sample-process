# Questions to manager: TASK-009 (devops, round-08)

Открытых вопросов к менеджеру **нет**.

- Вопрос пользователя («выполнялся ли `mvn clean install` перед приёмкой») закрыт фактически:
  `./mvnw -B clean install` → **BUILD SUCCESS** (exit 0), установка в `~/.m2` подтверждена.
- Раннее закрытые вопросы (Q-DEVOPS-01..05) не требуют повторного рассмотрения.

Наблюдение (не вопрос, уже отмечено в round-07/03): `POST /api/v1/processes` с
`Content-Type: application/json` возвращает 500 (`HttpMediaTypeNotSupported`) — это контракт API движка
(эндпоинт не принимает JSON); корректный контракт создания подтверждён `*IT` тестами
(ProcessStartApiIT / ProcessBpmnAndDeleteApiIT), прошедшими в сборке. Ручной сценарий UI/моделлера —
зона пользователя при delivery.
