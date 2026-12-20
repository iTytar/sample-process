# Вопросы менеджеру: TASK-013, DEVELOPMENT round-03

Вопросов нет (блокирующих и неблокирующих).

Уточнение для контекста (не вопрос): moddle-специфика `getIncoming()`/
`getOutgoing()` (child-based view, см. self-check.md §2) учтена в новых
unit-кейсах — контрактом нормализации признаны атрибуты `sourceRef`/
`targetRef` (их читает Camunda при деплое). На усмотрение тестировщика (T-11):
при IT-проверках wait-state лучше ориентироваться на REST-состояние
(`GET /processes/{pi}/steps`/tasklist) и XML-атрибуты, а не на moddle-взгляды.
