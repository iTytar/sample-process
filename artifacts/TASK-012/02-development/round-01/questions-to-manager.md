# Вопросы менеджеру: TASK-012, 02-development (backend), round-01

### Q-DEV-01
- **Контекст:** design.md §4.1 (T-03/T-05) предписывает для DTO `ProcessStep` /
  `CompleteStepRequest` / `CompleteStepCommand` аннотацию
  `@JsonIgnoreProperties(ignoreUnknown = true)`. Проект собирается на Boot 4.0.x /
  **Jackson 3.1.x** (`tools.jackson`), где аннотация `@JsonIgnoreProperties` **удалена**
  (проверено по jackson-databind 3.1.5 — класса нет ни в одном tools.jackson-артефакте).
  Поведение «неизвестные поля JSON игнорируются» в Jackson 3 реализовано фичей
  `StreamReadFeature.IGNORE_UNDEFINED`, которая **включена по умолчанию**
  (проверено по байт-коду jackson-core 3.1.5). Конвенция проекта уже такова:
  `process-model/CloudEvent` / `TaskEventPayload` — без аннотаций, неизвестные поля
  игнорируются дефолтным поведением.
- **Почему блокирует:** НЕ блокирует (поведение замысла design реализовано и зафиксировано
  тестами: `unknownJsonFieldsAreIgnored`, `completeStepReturns204WhenNameAbsentAndUnknownFieldsIgnored`).
  Вопрос — для протокола: просим подтвердить, что отклонение от **буквы** design (отсутствие
  аннотации при сохранении **замысла**) принимается, либо приказать иначе (вариантов
  «поставить именно эту аннотацию» в Jackson 3 не существует).
- **Варианты:** A) принять дефолт Jackson 3 (реализовано; javadoc DTO-классов зафиксирован);
  B) (недоступно) — явная аннотация; C) явная настройка ObjectMapper-фичи в коде
    (избыточно — дефолт уже соответствует).
- **Рекомендация:** **A** — оставить как есть; при согласовании — пометить в review
  «согласовано отклонение по Q-DEV-01».

Вопросов больше нет.
