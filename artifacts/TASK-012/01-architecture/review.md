# Review: TASK-012, ARCHITECTURE_REVIEW, round-01

- Роль: architect
- Шаг: ARCHITECTURE_REVIEW (после DEVELOPMENT + FRONTEND_DEVELOPMENT round-01)
- Дата: 2026-12-20
- База сверки: `01-architecture/design.md` (**рев. 2**, основание DEC-008, согласовано DEC-009),
  `adr/ADR-001..005` (рев. 2), `01-architecture/tasks.md` (T-01..T-06),
  `00-intake/requirements.md` (FR-01..07, NFR-01..05, AC-01..07),
  `00-intake/decisions.md` (DEC-001..DEC-010)
- Проверяемые артефакты: `02-development/round-01/{plan,changes,self-check,step}.md`,
  `02-frontend/round-01/{plan,changes,self-check,step}.md`
- Проверенный код (прочитан построчно):
  - main: `service/StepNormalizationService`, `service/ProcessService`,
    `service/StepCompletionService`, `kafka/StepCompletionConsumer`,
    `controller/ProcessController`, `config/EngineDeployer`,
    `exception/GlobalExceptionHandler`, `exception/ProcessInstanceNotFoundException`,
    `exception/ActiveStepNotFoundException`, `dto/ProcessStep`,
    `dto/CompleteStepRequest`, `dto/CompleteStepCommand`, `EngineProperties`,
    `resources/application.yml`, `resources/bpmn/sample-process.bpmn`,
    `config/GlobalActivityNodeEventPublishingBpmnParseListener` (покрытие parseUserTask — без изменений),
    `pom.xml`
  - test (зона разработчика): `service/StepNormalizationServiceTest`,
    `service/StepCompletionServiceTest`, `kafka/StepCompletionConsumerTest`,
    `config/EngineDeployerTest`, `service/ProcessServiceTest` (новые 3 теста),
    `controller/ProcessControllerTest` (новые 7 тестов), `delegate/NoOpTestDelegate`
  - frontend: `ProcessEditorModal.tsx`, `utils/bpmnDiagram.ts`,
    `tests/bpmnDiagram.unit.mjs`

## Вердикт: **APPROVED**

Реализация соответствует design.md рев. 2 и ADR-001..005 (рев. 2) по всем пунктам,
проверенным на уровне кода. Отклонений, требующих REWORK, не обнаружено.
Один зафиксированное и согласованное отклонение от **буквы** дизайна — DEC-010
(см. §5) — замысел сохранён, поведение покрыто тестами.

Дефекты: **нет**.

---

## 1. T-01 / T-02 — нормализация и оба пути деплоя

| Критерий (design §4.1/§7.1, ADR-002 рев. 2, tasks T-01/T-02) | Статус | Где проверено |
|---|---|---|
| `serviceTask` → `userTask` с тем же `id`; копирование `name`/`documentation` | ✅ | `StepNormalizationService.java` L94–127 (`replaceWithUserTask`) |
| in/out `SequenceFlow` переключены (явно, по id) | ✅ | там же L113–120 (`setSource`/`setTarget`) |
| boundary-события `attachedToRef` переключены | ✅ | там же L122–126 (`setAttachedTo`) |
| camunda-атрибуты реализации и extension-элементы **не переносятся** | ✅ | новый экземпляр `UserTask` (L97–105) — атрибуты/extension не копируются; подтверждено тестом `removesCamundaImplementationAttributesAndExtensionElements` (class/delegateExpression/type/expression — отсутствуют в выводе) |
| Любая вложенность (process/subprocess), несколько процессов | ✅ | тесты `normalizesServiceTaskInSubProcess`, `normalizesServiceTasksInMultipleProcesses` |
| Модель без serviceTask → исходные байты **без** пересериализации | ✅ | `StepNormalizationService.java` L58–61 (`return bpmnXml`); тест `returnsOriginalBytesWithoutReserializationWhenNoServiceTask` (`isSameAs`) |
| Parse-ошибка → `InvalidBpmnException` (→ 400) | ✅ | L54–56; тест `invalidXmlThrowsInvalidBpmnException` |
| Детерминизм сериализации (основа duplicateFiltering) | ✅ | тест `serializationIsDeterministic` (2-й и 3-й прогоны — идентичные байты) |
| REST-путь: normalize **после** `validateFile`, **до** `createDeployment()`; имя ресурса без изменений | ✅ | `ProcessService.deployProcess` L279–302: `validateFile` → `normalize(file.getBytes())` → `createDeployment().addInputStream(resourceName, ...)`; `enableDuplicateFiltering` сохранён (L301) |
| Classpath-путь: ресурс → bytes → normalize → `addInputStream("sample-process.bpmn", ...)`; имя ресурса/деплоя и `enableDuplicateFiltering` без изменений | ✅ | `EngineDeployer.java` L51–63 |
| `SampleAutoCompleteDelegate` **удалён** из main, 0 ссылок | ✅ | файла нет; `grep -r "SampleAutoCompleteDelegate\|sampleAutoCompleteDelegate" process-engine/src/main/` → **0 вхождений** |
| `sample-process.bpmn`: `delegateExpression` удалён, узел остаётся `serviceTask`, process-level `${processCompletionListener}` сохранён | ✅ | `sample-process.bpmn` L23 (`<serviceTask id="sampleTask" .../>` без camunda-атрибутов), L10 (listener сохранён), комментарий обновлён |
| test-scope `NoOpTestDelegate` (`@Component("noOpTestDelegate")`) для IT (R11) | ✅ | `src/test/.../delegate/NoOpTestDelegate.java` — no-op `JavaDelegate`, test scope, bean-имя корректно |
| Unit: `ProcessServiceTest` обновлён (+3 теста нормализации), `EngineDeployerTest` (2) | ✅ | `ProcessServiceTest` L381–450 (нормализованные байты в деплое / исходные без serviceTask / `InvalidBpmnException` до `createDeployment` с `never()`); `EngineDeployerTest` — mock-контракт (normalize на реальных байтах classpath-ресурса, имя ресурса, `enableDuplicateFiltering`) + сквозной (реальный нормализатор: `sampleTask` → userTask, `delegateExpression` отсутствует, `processCompletionListener` сохранён) |

## 2. T-03 / T-04 / T-05 — «закончить шаг»: сервис, REST, Kafka

| Критерий (design §4.1/§5/§6, ADR-003..005 рев. 2) | Статус | Где проверено |
|---|---|---|
| Корреляция по `taskDefinitionKey = step.id` (DEC-008 п.2) | ✅ | `StepCompletionService.java` L86–91: `createTaskQuery().processInstanceId(pi).taskDefinitionKey(step.id)` |
| «Первый активный» — детерминированная сортировка по id задачи | ✅ | L89–90 `orderByTaskId().asc()`, L95 `tasks.get(0)`; тест `completesFirstByTaskIdWhenSeveralTasksWithSameId` |
| Активный инстанс → `RuntimeService` count → `ProcessInstanceNotFoundException` | ✅ | L77–82; сообщение «Активный инстанс процесса не найден: {id}» точно по §5.1 |
| Пустой результат → `ActiveStepNotFoundException` | ✅ | L92–94; сообщение «Активный шаг с id «{id}» не найден в инстансе {pi}» точно по §5.1 |
| Мягкая сверка `name`: mismatch → **WARN, не блокирует**; blank `name`/`task.getName()==null` — не сверяется | ✅ | L99–102; тесты `nameMismatchWarnsButCompletes`, `noNameProvidedCompletes`, `taskWithoutNameCompletesWhenNameProvided` |
| Валидация: blank `pi` / `step==null` / blank `step.id` → `IllegalArgumentException` | ✅ | L67–75; тесты `throwsIllegalArgumentException*` (3) |
| `taskService.complete(taskId)`; INFO «Шаг завершён: …stepId=…, stepName=…»; `comment` — DEBUG | ✅ | L104–109 |
| `ProcessStep`: `id` — `@NotBlank @Size(max=255)`, `name` — опц. `@Size(max=512)` | ✅ | `dto/ProcessStep.java` L24–27 |
| `CompleteStepRequest`: `step` — `@NotNull @Valid`, `comment` — опц. `@Size(max=1000)` | ✅ | `dto/CompleteStepRequest.java` L26–29 |
| `CompleteStepCommand`: `processInstanceId` — `@NotBlank`, `step` — `@NotNull @Valid`, `comment` опц. | ✅ | `dto/CompleteStepCommand.java` L29–33 |
| REST `POST /{processInstanceId}/steps/complete` → 204; тонкий контроллер; `@Valid @RequestBody` | ✅ | `ProcessController.java` L122–128 |
| Таблица §5.1: 204 / 400 (step отсутствует, step.id blank — `ApiError.fields`; не-JSON — «Некорректное тело запроса») / 404 (оба новых) / 500 generic | ✅ | `GlobalExceptionHandler` L51–75 (+2×404, `MethodArgumentNotValidException` → 400 c `fields`); 7 контроллер-тестов покрывают ровно строки таблицы (204×2, 400×3, 404×2, рус. сообщения верbatim) |
| Kafka: `@KafkaListener(topics="${process-engine.kafka.input-topic}", groupId="${spring.kafka.consumer.group-id}")` + `Acknowledgment` | ✅ | `StepCompletionConsumer.java` L60–62 |
| Ack-семантика ADR-003 рев. 2: успех → INFO + **ack**; not-found (инстанс/шаг) → WARN + **ack**; невалидное (parse-ошибка ИЛИ blank pi/step/step.id) → WARN + **не ack** | ✅ | L67–99: `JacksonException` → WARN + return (без ack); `invalidReason` → WARN + return (без ack); catch `ProcessInstanceNotFoundException | ActiveStepNotFoundException` → WARN + ack; успех → INFO + ack |
| Входной топик `step-completions`, `consumer-group`, `manual_immediate`, String-десериалайзеры, `earliest`, `enable-auto-commit: false`, group-id из env c default | ✅ | `application.yml` L15–22, L34; `EngineProperties.Kafka.inputTopic` default `step-completions` (L34) |
| Старт без брокера (DoD T-05) | ✅ | `EngineApplicationTests` 1/1 — полный контекст стартует с consumer-блоком и `@KafkaListener` (self-check) |
| Unit: `StepCompletionServiceTest` (11), `StepCompletionConsumerTest` (11), контроллер (7) | ✅ | перечислены построчно; ack-семантика покрыта: валидное→ack; not-found×2→ack; невалидный JSON→не ack; blank pi / step отсутствует / blank step.id / pi отсутствует→не ack; unknown-поля→игнор; `name` отсутствует→`null` |
| `pom.xml` — 0 новых зависимостей (NFR-02) | ✅ | прочитан: состав зависимостей неизменен (starter-kafka уже присутствовал; consumer-автоконфигурация — часть starter) |

## 3. T-06 (frontend)

| Критерий (design §4.3, tasks T-06) | Статус | Где проверено |
|---|---|---|
| `findUnimplementedServiceTasks` удалён из `ProcessEditorModal.tsx` (вызов + импорт) | ✅ | `grep -r findUnimplementedServiceTasks process-ui/` → **0 ссылок** (src + tests) |
| Конвейер деплоя `saveXML → ensureExecutable → ensureHistoryTtl → File → uploadProcess` | ✅ | `ProcessEditorModal.tsx` L165–182 — ровно этот порядок; `throw` «Укажите реализацию…» отсутствует |
| `findUnimplementedServiceTasks` удалён из `utils/bpmnDiagram.ts` (мёртвый код); `ensureDiagram`/`ensureExecutable`/`ensureHistoryTtl`/`DEFAULT_HISTORY_TIME_TO_LIVE`/`createModdle` — без изменений | ✅ | экспорты утилиты: `ensureDiagram`, `DEFAULT_HISTORY_TIME_TO_LIVE`, `ensureHistoryTtl`, `ensureExecutable` — в исходном наборе |
| Панель свойств/стили/прочее — без изменений; `package.json` — без изменений (NFR-02) | ✅ | в changes.md — только 3 файла T-06; lock-файлы не тронуты |
| `tsc --noEmit` / `npm run build` / unit 8/8 | ✅ | self-check: 0 ошибок / BUILD SUCCESS / 8/8 (удалены ровно 8 сценариев удалённой функции, остальные 8 — ensureExecutable/ensureDiagram/ensureHistoryTtl — без изменений) |

## 4. NFR / зоны

| NFR | Статус | Основание |
|---|---|---|
| NFR-01 (verify) | отложено до TESTING | unit 136/136 (backend) + 8/8 (frontend); полный `verify` намеренно не запускался — IT (T-07/T-08) — зона тестировщика; ожидаемо, что failsafe будет красным до T-07 (см. наблюдение №1) |
| NFR-02 (0 новых зависимостей) | ✅ | `process-engine/pom.xml` без изменений; `package.json`/lock — без изменений |
| NFR-03 (process-model / process-gateway — 0 изменений) | ✅ | `grep "step-completions"` по репозиторию: вхождения только в `process-engine` и артефактах; gateway-маршрут `Path=/api/v1/processes/**` (order −1) покрывает новый путь — изменения не нужны |
| NFR-04 (без PII/секретов в логах) | ✅ | логи: pi/stepId/stepName/topic/partition/offset; `comment` — DEBUG; секретов нет; `group-id` — env c default |
| NFR-05 (зоны записи) | ✅ | developer — только `process-engine/src/**` + `pom.xml` (не тронут) + `02-development/**`; frontend — только 3 файла T-06 + `02-frontend/**`; `*IT.java`/`src/test/resources/it/**` не тронуты; артефакты в своих зонах |

## 5. Отклонения от дизайна

| # | Отклонение | Основание | Оценка |
|---|---|---|---|
| D-01 | Аннотация `@JsonIgnoreProperties(ignoreUnknown=true)` на DTO (design §4.1, ADR-004) — **не поставлена**: в Jackson 3 (Boot 4.0.x) аннотация удалена; поведение «ignore unknown» реализовано **дефолтным** `StreamReadFeature.IGNORE_UNDEFINED` | **DEC-010** (закрыт менеджером, вариант A) | **Принято.** Замысел design (терпимость входного контракта к неизвестным полям) сохранён и **покрыт тестами**: `StepCompletionConsumerTest.unknownJsonFieldsAreIgnored`, `ProcessControllerTest.completeStepReturns204WhenNameAbsentAndUnknownFieldsIgnored`; конвенция совпадает с `process-model/CloudEvent`; зафиксировано в javadoc DTO |
| D-02 (наблюдение, не отклонение) | Имя импорта `MethodArgumentNotValidException` — `org.springframework.web.bind` (Spring 7 / Boot 4), а не `web.method.annotation` (Spring 6) | зафиксировано разработчиком (self-check п.2) | Корректно для актуального Spring 7; компиляция и 7 контроллер-тестов зелёные |

Дизайн задним числом **не переписывался**; рев. 2 осталась базой сверки.

## 6. Покрытие FR / AC (статус на момент review; финальное подтверждение — TESTING, T-07/T-08)

| Требование | Реализация (review-статус) | Финальная проверка |
|---|---|---|
| FR-01 (единая реализация любым путём; ручная не используется; клиентская блокировка отменена) | ✅ T-01/T-02 (оба пути) + T-06 (UI) | AC-01 (IT + ручной UI-сценарий в delivery) |
| FR-02 (`STARTED` в `task-events` с `taskDefinitionKey`/`taskName`) | ✅ механизм без изменений (TASK-010): parse-listener покрывает `parseUserTask` (проверено); нормализация не ломает события — node-level listener остаётся | AC-02 (IT) |
| FR-03 (входной топик; завершение **по id**; процесс продолжается) | ✅ T-03/T-05 | AC-03 (IT, вкл. негатив «чужой id» и дубль) |
| FR-04 (шаг активен во время ожидания) | ✅ ожидающий шаг = userTask (`ACT_RU_TASK`) по построению ADR-001 | AC-04 (IT) |
| FR-05 (безопасность перезапуска) | ✅ wait-state в H2 + at-least-once + manual ack (идемпотентный пропуск not-found) | AC-05 (IT-рестарт) |
| FR-06 (нет регрессий) | ✅ в зоне разработчика: 0 изменений вне зон; `task-events`-контракт не тронут; **ожидаемое следствие DEC-008** — обновление 4 демо-IT + IT-ресурсов — работа тестировщика (T-07), не регрессия | AC-06 (IT/verify) |
| FR-07 (REST с `ProcessStep`; та же обработка; gateway) | ✅ T-04 (единый `StepCompletionService`); gateway-маршрут без изменений | AC-07 (IT + ручной через gateway) |
| AC-01..07 | способы проверки — design §12; реализация создаёт для каждого AC проверяемую точку (201+bpmn-userTask; STARTED; топик по id; taskQuery; restart; verify; REST 204/400/404) | TESTING |

## 7. Наблюдения для менеджера (не блокирующие)

1. **`./mvnw -B verify` будет красным на failsafe до выполнения T-07** — ожидаемое, задокументированное следствие DEC-008/DEC-001/DEC-007: 4 демо-IT ждут само-завершения, а IT-ресурсы `it/global-node-events-process.bpmn` / `it/manual-node-listener-process.bpmn` ещё ссылаются на `${sampleAutoCompleteDelegate}` (бин удалён из main). Тестировщик обязан закрыть это в T-07 (замена на `${noOpTestDelegate}`/FQCN `NoOpTestDelegate` — создан; завершение демо-шага через новый механизм). Рекомендация: в TESTING потребовать у тестировщика именно этот список (design §14 R3/R11, tasks.md T-07 ①..⑦).
2. **Демо `sampleProcess` больше не само-завершается** (intended, DEC-008 п.1): «Запуск» демо в UI оставляет инстанс на шаге `sampleTask` до «закончить шаг». Зафиксировать в `04-delivery/delivery-report.md` (R9, risk UX-ожидание).
3. **Git-механика коммита раунда**: pre-existing незакоммиченные изменения прошлых задач (TASK-008/009/010) в общих с разработчиком файлах попали в коммит раунда (зафиксировано разработчиком в self-check п.4, унаследовано ещё с TASK-009 DEC-008). На соответствие дизайну не влияет; рекомендовано держать в контексте при дальнейшем аудите git-истории.
4. **Ожидаемое ограничение ack-семантики (информационное)**: при *runtime*-ошибке движка внутри `completeStep` (не not-found, не parse-ошибка) исключение пробрасывается из listener без ack → контейнерные retry Spring Kafka → редоставка. Поведение fail-safe (сообщение не теряется, не «проглочено»); дизайн/ADR покрывают только три случая (успех/not-found/невалидное) — рассогласования нет, дефекта нет.
5. **Косметика**: в `02-development/round-01/plan.md` «Изменённые (main, 6)», хотя перечислено 7 файлов — опечатка счёта, содержательных расхождений нет.
6. Методика проверки NFR-02/03: в окружении архитектора git-команды недоступны; использованы построчное чтение `pom.xml`/`package.json`-зоны, grep по репозиторию (`step-completions` отсутствует в process-model/process-gateway; `findUnimplementedServiceTasks` отсутствует в process-ui), git-log (`4ab46f5`, `075bb2b`, `d4f8323`) и self-checks обеих ролей. Для полного `git diff`-подтверждения зон — в TESTING (T-08).

## 8. Открытые вопросы менеджеру

**Нет.** Q-ARCH-01 (закрыт DEC-008), Q-ARCH-02 (закрыт DEC-007); Q-DEV-01 (закрыт DEC-010 —
отклонение принято, см. §5 D-01). `01-architecture/questions-to-manager.md` — без изменений
(«Вопросов нет» остаётся верным; новых вопросов review не порождён).

## 9. Итог

- **Вердикт: APPROVED** → переход к TESTING (T-07/T-08).
- Точек для REWORK не обнаружено; дизайн рев. 2 не изменяется.
- Условие к TESTING: список T-07 (①..⑦) — обязательный чек-лист (наблюдение №1).
