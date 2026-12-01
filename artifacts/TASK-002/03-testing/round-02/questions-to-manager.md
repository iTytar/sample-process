# Вопросы менеджеру: TASK-002, 03-testing, round-02

**Вопросов нет.**

Блокирующих для вердикта вопросов не возникло. Все неоднозначности закрыты
входными артефактами (design §14.2 оставляет выбор механизма IT и клиента на
усмотрение тестировщика; DEC-007 определяет файловый H2 в `@TempDir`).

## Информационные замечания (не блокируют, без запроса действий)

1. **Клиент IT в Boot 4.2.0.** `TestRestTemplate`/`@AutoConfigureTestRestTemplate`
   удалены из `spring-boot-test` 4.2.0 (проверено составом jar),
   `@AutoConfigureMockMvc` отсутствует в `spring-boot-test-autoconfigure`
   4.2.0, `WebTestClient` недоступен (MVC-модуль, нет webflux). IT выполнены
   на `@SpringBootTest(RANDOM_PORT)` + JDK `HttpClient` (реальный HTTP через
   Tomcat) — в пределах design §14.2. Для будущих задач на Boot 4.x в
   `references/stacks/java-spring.md` можно обновить перечень инструментов IT
   (сейчас указаны MockMvc/WebTestClient/TestRestTemplate).
2. **NB-03 (review)** — WARN-лог `ex.getMessage()` при нечитаемом теле
   воспроизводится в тесте `createTaskWithInvalidUrgencyReturns400`
   (в лог попадает фрагмент тела: `"SUPER"` — в данном кейсе не PII).
   Уже вынесено в отдельную задачу ревью, новых действий не требуется.
