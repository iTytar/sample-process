/**
 * Unit-проверки `src/utils/bpmnDiagram.ts` (TASK-011, T-06; AC-02/AC-04/AC-05,
 * FR-05/FR-06).
 *
 * Запуск: `node tests/bpmnDiagram.unit.mjs` (из `process-ui/frontend`).
 * Тест-раннера в проекте нет (состав package.json ограничен NFR-02: новые
 * зависимости — только bpmn.io-семейство), поэтому проверки выполняются
 * нативным `node:assert`; TS-утилита предварительно бандлится `esbuild`
 * (уже в node_modules как зависимость vite — новые пакеты не добавляются).
 *
 * Сценарии:
 *  (a) `findUnimplementedServiceTasks`: serviceTask с каждым из 5 видов
 *      реализации (class / delegateExpression / type / expression / connector)
 *      → `[]`;
 *  (b) нереализованный serviceTask → его id в списке; смешанная схема →
 *      только нереализованные (поведение DEC-014 не изменилось);
 *  (c) `ensureExecutable`: `isExecutable="false"` → `"true"`,
 *      `camunda:`-атрибуты не теряются;
 *  (d) `ensureDiagram`: модельная схема без DI → генерируется
 *      `bpmndi:BPMNDiagram`, `camunda:`-атрибуты (assignee, candidateUsers,
 *      delegateExpression, historyTimeToLive) целы в выходном XML; схема с DI
 *      возвращается без изменений;
 *  (e) `ensureHistoryTtl` (rework round-02, DEC-008, Q-TEST-02):
 *      create-сценарий — XML нового процесса без TTL → дефолт
 *      `camunda:historyTimeToLive="30"` присутствует; edit-сценарий — XML с
 *      существующим TTL → возвращается без изменений (значение сохранено);
 *      смешанный документ (один процесс с TTL, другой без) → дефолт только
 *      у отсутствующего, существующий не затёрт; idempotency — двойное
 *      применение не дублирует атрибут.
 */
import assert from 'node:assert/strict';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { build } from 'esbuild';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');

// Бандл утилиты (ESM, node) без записи на диск.
const result = await build({
  entryPoints: [path.join(root, 'src/utils/bpmnDiagram.ts')],
  bundle: true,
  format: 'esm',
  platform: 'node',
  write: false,
});
const dataUrl =
  'data:text/javascript;base64,' +
  Buffer.from(result.outputFiles[0].contents).toString('base64');
const {
  ensureDiagram,
  ensureExecutable,
  ensureHistoryTtl,
  DEFAULT_HISTORY_TIME_TO_LIVE,
  findUnimplementedServiceTasks,
} = await import(dataUrl);

const NS =
  'xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL" ' +
  'xmlns:camunda="http://camunda.org/schema/1.0/bpmn" ' +
  'xmlns:bpmndi="http://www.omg.org/spec/BPMN/20100524/DI" ' +
  'xmlns:dc="http://www.omg.org/spec/DD/20100524/DC"';

function definitions(processXml, { isExecutable = 'false' } = {}) {
  return `<?xml version="1.0" encoding="UTF-8"?>
<bpmn:definitions ${NS} id="Definitions_1" targetNamespace="http://bpmn.io/schema/bpmn">
  <bpmn:process id="proc1" isExecutable="${isExecutable}">
    ${processXml}
  </bpmn:process>
</bpmn:definitions>`;
}

const CONNECTOR = `
<bpmn:serviceTask id="st1" name="Shell">
  <bpmn:extensionElements>
    <camunda:connector id="Connector_1" name="shell">
      <camunda:entry key="command">echo hi</camunda:entry>
    </camunda:connector>
  </bpmn:extensionElements>
</bpmn:serviceTask>`;

let passed = 0;
async function test(name, fn) {
  await fn();
  passed += 1;
  console.log(`ok - ${name}`);
}

// (a) 5 видов реализации → [] (AC-02).
await test('serviceTask с camunda:class → []', async () => {
  const xml = definitions(
    '<bpmn:serviceTask id="st1" camunda:class="net.example.MyDelegate"/>',
  );
  await assert.deepEqual(await findUnimplementedServiceTasks(xml), []);
});

await test('serviceTask с camunda:delegateExpression → []', async () => {
  const xml = definitions(
    '<bpmn:serviceTask id="st1" camunda:delegateExpression="${myDelegate}"/>',
  );
  await assert.deepEqual(await findUnimplementedServiceTasks(xml), []);
});

await test('serviceTask с camunda:type → []', async () => {
  const xml = definitions('<bpmn:serviceTask id="st1" camunda:type="shell"/>');
  await assert.deepEqual(await findUnimplementedServiceTasks(xml), []);
});

await test('serviceTask с camunda:expression → []', async () => {
  const xml = definitions(
    '<bpmn:serviceTask id="st1" camunda:expression="${bean.method()}"/>',
  );
  await assert.deepEqual(await findUnimplementedServiceTasks(xml), []);
});

await test('serviceTask с camunda:connector → []', async () => {
  const xml = definitions(CONNECTOR);
  await assert.deepEqual(await findUnimplementedServiceTasks(xml), []);
});

// (b) нереализованный → id в списке (AC-05, DEC-014).
await test('serviceTask без реализации → [id]', async () => {
  const xml = definitions('<bpmn:serviceTask id="st1" name="Нет импли"/>');
  await assert.deepEqual(await findUnimplementedServiceTasks(xml), ['st1']);
});

await test('несколько serviceTask → только нереализованные', async () => {
  const xml = definitions(
    '<bpmn:serviceTask id="st1"/>' +
      '<bpmn:serviceTask id="st2" camunda:delegateExpression="${d}"/>' +
      '<bpmn:serviceTask id="st3"/>',
  );
  await assert.deepEqual(await findUnimplementedServiceTasks(xml), [
    'st1',
    'st3',
  ]);
});

await test('нет serviceTask → []', async () => {
  const xml = definitions(
    '<bpmn:userTask id="ut1" camunda:assignee="user1"/>' +
      '<bpmn:endEvent id="end1"/>',
  );
  await assert.deepEqual(await findUnimplementedServiceTasks(xml), []);
});

// (c) ensureExecutable: isExecutable + round-trip camunda:* (AC-04).
await test('ensureExecutable: isExecutable="true", camunda: цел', async () => {
  const xml = definitions(
    '<bpmn:serviceTask id="st1" camunda:delegateExpression="${myDelegate}"/>',
  );
  const out = await ensureExecutable(xml);
  assert.match(out, /isExecutable="true"/);
  assert.match(out, /camunda:delegateExpression="\$\{myDelegate\}"/);
});

await test('ensureExecutable: уже true → без лишнего изменения', async () => {
  const xml = definitions('<bpmn:endEvent id="end1"/>', {
    isExecutable: 'true',
  });
  const out = await ensureExecutable(xml);
  assert.match(out, /isExecutable="true"/);
});

// (d) ensureDiagram: генерация DI + round-trip camunda:* (AC-04).
const MODEL_NO_DI = definitions(
  '<bpmn:startEvent id="start1"/>' +
    '<bpmn:userTask id="ut1" name="UT" camunda:assignee="user1" camunda:candidateUsers="user1,user2"/>' +
    '<bpmn:sequenceFlow id="f1" sourceRef="start1" targetRef="ut1"/>' +
    '<bpmn:serviceTask id="st1" camunda:class="net.example.MyDelegate"/>' +
    '<bpmn:sequenceFlow id="f2" sourceRef="ut1" targetRef="st1"/>' +
    '<bpmn:endEvent id="end1"/>',
  { isExecutable: 'true' },
);

await test('ensureDiagram: без DI → bpmndi:BPMNDiagram, camunda: целы', async () => {
  const out = await ensureDiagram(MODEL_NO_DI);
  assert.match(out, /<bpmndi:BPMNDiagram /);
  assert.match(out, /<bpmndi:BPMNPlane /);
  assert.match(out, /camunda:assignee="user1"/);
  assert.match(out, /camunda:candidateUsers="user1,user2"/);
  assert.match(out, /camunda:class="net\.example\.MyDelegate"/);
});

await test('ensureDiagram: DI уже есть → XML без изменений', async () => {
  const withDi = definitions(
    '<bpmn:userTask id="ut1" camunda:assignee="user1"/>',
    { isExecutable: 'true' },
  ).replace(
    '</bpmn:definitions>',
    `<bpmndi:BPMNDiagram id="BPMNDiagram_1">
  <bpmndi:BPMNPlane id="BPMNPlane_1" bpmnElement="proc1">
    <bpmndi:BPMNShape id="Shape_ut1" bpmnElement="ut1">
      <dc:Bounds x="10" y="10" width="100" height="80"/>
    </bpmndi:BPMNShape>
  </bpmndi:BPMNPlane>
</bpmndi:BPMNDiagram>
</bpmn:definitions>`,
  );
  const out = await ensureDiagram(withDi);
  assert.equal(out, withDi);
});

// (e) ensureHistoryTtl: дефолтный camunda:historyTimeToLive (DEC-008).
await test(
  'ensureHistoryTtl: create — без TTL → дефолт "30" присутствует',
  async () => {
    const xml = definitions(
      '<bpmn:serviceTask id="st1" camunda:delegateExpression="${myDelegate}"/>',
      { isExecutable: 'true' },
    );
    assert.doesNotMatch(xml, /historyTimeToLive/);
    const out = await ensureHistoryTtl(xml);
    assert.equal(DEFAULT_HISTORY_TIME_TO_LIVE, '30');
    assert.match(out, /camunda:historyTimeToLive="30"/);
    // остальные camunda:-атрибуты не потеряны (round-trip цел)
    assert.match(out, /camunda:delegateExpression="\$\{myDelegate\}"/);
  },
);

await test('ensureHistoryTtl: edit — существующий TTL НЕ изменён', async () => {
  const base = definitions(
    '<bpmn:serviceTask id="st1" camunda:delegateExpression="${myDelegate}"/>',
    { isExecutable: 'true' },
  );
  const withTtl = base.replace(
    '<bpmn:process id="proc1"',
    '<bpmn:process id="proc1" camunda:historyTimeToLive="45"',
  );
  const out = await ensureHistoryTtl(withTtl);
  // byte-в-byte: edit-поток «не задет» логикой
  assert.equal(out, withTtl);
  assert.match(out, /camunda:historyTimeToLive="45"/);
});

await test('ensureHistoryTtl: смешанный документ — дефолт только у отсутствующего', async () => {
  const xml = `<?xml version="1.0" encoding="UTF-8"?>
<bpmn:definitions ${NS} id="Definitions_1" targetNamespace="http://bpmn.io/schema/bpmn">
  <bpmn:process id="p1" isExecutable="true" camunda:historyTimeToLive="45">
    <bpmn:endEvent id="e1"/>
  </bpmn:process>
  <bpmn:process id="p2" isExecutable="true">
    <bpmn:endEvent id="e2"/>
  </bpmn:process>
</bpmn:definitions>`;
  const out = await ensureHistoryTtl(xml);
  // у p1 существующий 45 сохранён, у p2 — дефолт 30
  assert.match(out, /<bpmn:process id="p1"[^>]*camunda:historyTimeToLive="45"/);
  assert.match(out, /<bpmn:process id="p2"[^>]*camunda:historyTimeToLive="30"/);
  assert.equal((out.match(/historyTimeToLive/g) || []).length, 2);
});

await test('ensureHistoryTtl: idempotency — двойное применение не дублирует', async () => {
  const xml = definitions('<bpmn:endEvent id="end1"/>', { isExecutable: 'true' });
  const once = await ensureHistoryTtl(xml);
  const twice = await ensureHistoryTtl(once);
  assert.equal(twice, once);
  assert.equal((twice.match(/historyTimeToLive/g) || []).length, 1);
});

console.log(`\n${passed} тест(ов) пройдено`);
