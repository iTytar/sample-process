/**
 * Декларация типа для пакета `bpmn-moddle`.
 *
 * `bpmn-moddle` (bpmn-io) не поставляет собственных типов; пакет используется
 * в `src/utils/bpmnDiagram.ts` для работы с моделью BPMN-N-XML (parse → DI →
 * serialize). Типизация сознательно упрощена до `any`: элементы moddle не имеют
 * строгой типизации в рамках bpmn-js/bpmn-moddle (см. комментарий в utils).
 */
declare module 'bpmn-moddle' {
  const BpmnModdle: any;
  export default BpmnModdle;
}

// Camunda moddle-дескриптор (JSON) импортируется как и в моделлере.
declare module 'camunda-bpmn-moddle/resources/camunda.json' {
  const descriptor: any;
  export default descriptor;
}
