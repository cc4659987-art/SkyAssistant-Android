import assert from 'node:assert/strict';
import worker, { extractAction } from './worker.js';

const store = new Map();
const env = {
  PROVIDER: 'anthropic', MODEL: 'test-model', API_KEY: 'secret-key', DEVICE_TOKENS: 'phone1,phone2', DAILY_LIMIT: '3',
  USAGE: { get: async k => store.get(k), put: async (k, v) => { store.set(k, v); } },
};
const call = (token, body = '{"command":"open youtube"}', e = env, path = '/v1/next') => worker.fetch(
  new Request('https://x.example' + path, { method: 'POST', headers: { authorization: `Bearer ${token}` }, body }), e);

let sent;
const model = (data, status = 200) => {
  globalThis.fetch = async (url, init) => { sent = { url, init }; return new Response(JSON.stringify(data), { status }); };
};

// Rejected requests must never reach the paid model.
let reached = 0;
globalThis.fetch = async () => { reached++; return new Response('{}'); };
for (const [token, body] of [['wrong', undefined], ['phone1', 'null'], ['phone1', '{"command":5}'], ['phone1', 'x'.repeat(60001)]])
  assert.ok((await call(token, body)).status >= 400);
assert.equal(reached, 0);
assert.equal((await call('phone1', undefined, { ...env, API_KEY: '' })).status, 500);

model({ content: [{ type: 'text', text: '```json\n{"type":"launch_app","app":"YouTube"}\n```' }] });
assert.equal((await call('wrong')).status, 401);
assert.equal((await call('')).status, 401);
assert.equal((await call('phone1', '{}', env, '/other')).status, 404);
assert.equal((await call('phone1', 'nonsense')).status, 400);
assert.equal((await call('phone1', 'x'.repeat(60001))).status, 413);
assert.equal((await call('phone1', undefined, { ...env, USAGE: undefined })).status, 500);

const ok = await call('phone1');
assert.deepEqual(await ok.json(), { action: { type: 'launch_app', app: 'YouTube' } });
assert.equal(sent.init.headers['x-api-key'], 'secret-key');

model({ choices: [{ message: { content: '{"type":"done","summary":"ok","verified":true}' } }] });
assert.equal((await call('phone1', undefined, { ...env, PROVIDER: 'openai' })).status, 200);
assert.match(sent.url, /chat\/completions$/);

model({ content: [{ type: 'text', text: '{"type":"shell","cmd":"rm"}' }] });
assert.equal((await call('phone1')).status, 502);
assert.equal((await call('phone1')).status, 429); // 4th counted call for phone1
model({}, 429);
assert.equal((await call('phone2')).status, 429);
model({}, 500);
assert.equal((await call('phone2')).status, 502);
assert.equal(extractAction('no json'), null);
assert.ok(![...store.keys()].some(k => k.includes('phone1')), 'tokens are not stored');
console.log('backend tests passed');
