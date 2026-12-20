# Questions to manager: TASK-009 (devops, round-07)

Открытых вопросов к менеджеру **нет**.

Q-DEVOPS-05 (round-06, содержимое внутреннего npm-реестра) — **закрыт**: неиспользуемая
`camunda-bpmn-js` удалена в frontend round-02 (DEC-011), из-за чего исчез peer
`@bpmn-io/properties-panel@>=3.41.2`; `npm ci` из внутреннего Nexus проходит без `ETARGET`,
и `./mvnw -B verify` даёт BUILD SUCCESS.

Примечание (не вопрос): смоук `POST /api/v1/processes` с `Content-Type: application/json` возвращает 500
(`HttpMediaTypeNotSupported`) — это контракт API движка (endpoint не принимает JSON), корректный контракт
создания подтверждён `*IT` тестами (ProcessStartApiIT / ProcessBpmnAndDeleteApiIT), которые прошли в сборке.
Ручной сценарий UI/моделлера вынесен пользователю при delivery.
