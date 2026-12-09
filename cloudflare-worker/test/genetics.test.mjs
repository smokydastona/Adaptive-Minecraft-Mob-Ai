import assert from 'node:assert/strict';
import test from 'node:test';
import worker from '../worker.js';
import { FederationCoordinator } from '../src/FederationCoordinator.js';
import { GENES } from '../src/geneticValidation.js';

function setup() {
  const values = new Map();
  const storage = {
    async get(key) { return values.get(key); },
    async put(key, value) { values.set(key, value); }
  };
  const coordinator = new FederationCoordinator({ storage }, { FEDERATION_API_KEY: 'secret' });
  const env = {
    FEDERATION_COORDINATOR: {
      idFromName: () => 'global',
      get: () => ({ fetch: request => coordinator.fetch(request) })
    }
  };
  const post = (body, key = 'secret') => worker.fetch(new Request('https://example.test/api/genetics', {
    method: 'POST',
    headers: { 'content-type': 'application/json', authorization: `Bearer ${key}` },
    body: typeof body === 'string' ? body : JSON.stringify(body)
  }), env, {});
  const get = () => worker.fetch(new Request('https://example.test/api/genetics'), env, {});
  return { post, get, values, storage };
}

function upload(server, value, id = `${server}-submission`) {
  return {
    version: 1, serverId: server, submissionId: id, timestamp: Date.now(),
    profiles: { zombie: { samples: 3, genes: Object.fromEntries(GENES.map(gene => [gene, value])) } }
  };
}

test('genetic summaries are authenticated, replay protected, and aggregated without identities', async () => {
  const { post, get } = setup();
  assert.equal((await post(upload('server-a', 0), 'wrong')).status, 401);
  const first = upload('server-a', 0);
  assert.equal((await post(first)).status, 200);
  assert.equal((await post(first)).status, 409);
  assert.deepEqual((await (await get()).json()).profiles, {});
  assert.equal((await post(upload('server-b', 2))).status, 200);
  const response = await (await get()).json();
  assert.equal(response.profiles.zombie.genes.aggression, 1);
  assert.equal(response.profiles.zombie.contributors, 2);
  assert.equal(JSON.stringify(response).includes('server-'), false);
});

test('rejects invalid data, private identifiers, stale and oversized bodies', async () => {
  const { post, values } = setup();
  const malformed = upload('server-a', 1);
  malformed.profiles.zombie.genes.retreat = 2.1;
  assert.equal((await post(malformed)).status, 400);
  const privateData = upload('server-a', 1);
  privateData.profiles.zombie.genomeId = 'individual';
  assert.equal((await post(privateData)).status, 400);
  const stale = upload('server-a', 1);
  stale.timestamp = 1;
  assert.equal((await post(stale)).status, 409);
  assert.equal((await post(' '.repeat(65537))).status, 413);
  assert.equal(values.has('geneticState'), false);
});
