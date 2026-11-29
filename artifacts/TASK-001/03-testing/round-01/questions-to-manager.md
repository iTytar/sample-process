# Вопросы менеджеру: TASK-001, 03-testing, round-01

- Роль: tester
- Дата: 2026-11-29

**Открытых вопросов нет.**

Информация для осведомлённости (вопросом не является):

- В Spring Boot 4.2.0 аннотация `@AutoConfigureWebTestClient` удалена;
  по design.md §19.2 («тестировщик использует эквивалентный механизм, но
  контракт остаётся как в разделе 13») интеграционный тест
  `GatewayWebIT.java` использует ручную привязку `WebTestClient` к
  `@LocalServerPort`. Контракт §13 (GET / → 200 text/html + «process-ui»;
  GET /actuator/health → 200 `{"status":"UP"}`) подтверждён тестами без
  изменений.
