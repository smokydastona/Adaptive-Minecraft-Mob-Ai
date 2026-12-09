import assert from 'node:assert/strict';
import test from 'node:test';
import worker from '../worker.js';
import { FederationCoordinator } from '../src/FederationCoordinator.js';

function setup(envOverrides = {}) {
  const values = new Map();
  const storage = {
    async get(key) { return values.get(key); },
    async put(key, value) { values.set(key, value); }
  };
  const coordinator = new FederationCoordinator({ storage }, envOverrides);
  const env = {
    ...envOverrides,
    FEDERATION_COORDINATOR: {
      idFromName: () => 'global',
      get: () => ({ fetch: request => coordinator.fetch(request) })
    }
  };
  const send = body => worker.fetch(new Request('https://example.test/api/upload', {
    method: 'POST', headers: { 'content-type': 'application/json' }, body
  }), env, {});
  return { coordinator, send };
}

function payload(overrides = {}) {
  const submissionId = overrides.submissionId ?? `submit-${Date.now()}-${Math.random()}`;
  return {
    serverId: 'server-1',
    mobType: 'modded:hostile_mob',
    version: 1,
    aggregationMethod: 'FedAvgM',
    timestamp: Date.now(),
    submissionId,
    tactics: {
      circle_strafe: {
        count: 2, successCount: 1, failureCount: 1, successRate: 0.5,
        avgReward: 1, totalReward: 2, weightedAvgReward: 1, momentum: 0, lastUpdate: 123
      }
    },
    ...overrides
  };
}

test('real upload route accepts the current client format and rejects bootstrap replay', async () => {
  const { coordinator, send } = setup();
  const data = payload({ bootstrap: true });
  assert.equal((await send(JSON.stringify(data))).status, 200);
  assert.equal((await send(JSON.stringify(data))).status, 409);
  assert.equal((await send(JSON.stringify({ ...data, bootstrap: false }))).status, 409);
  assert.equal(coordinator.models.size, 1);
  coordinator.currentRound++;
  assert.equal((await send(JSON.stringify(data))).status, 200);
});

test('legacy single-tactic uploads without newer metadata accumulate within bounded rounds', async () => {
  const { coordinator, send } = setup();
  const legacyUpload = (action, tactic, timestamp) => ({
    serverId: 'old-client',
    mobType: 'zombie',
    ...(timestamp === undefined ? {} : { timestamp }),
    tactics: { [action]: tactic }
  });

  assert.equal((await send(JSON.stringify(legacyUpload('action', {
    count: 1, avgReward: 2
  })))).status, 200);
  assert.equal((await send(JSON.stringify(legacyUpload('retreat', {
    count: 1, avgReward: -1
  })))).status, 200);
  assert.equal((await send(JSON.stringify(legacyUpload('action', {
    count: 2, avgReward: 3
  }, 456)))).status, 200);

  const tactics = coordinator.models.get('old-client:zombie').tactics;
  assert.deepEqual(Object.keys(tactics).sort(), ['action', 'retreat']);
  assert.equal(tactics.action.count, 3);
  assert.equal(tactics.action.totalReward, 8);
  assert.equal(tactics.action.avgReward, 8 / 3);
  assert.equal(tactics.retreat.count, 1);

  for (let timestamp = 1; timestamp <= 61; timestamp++) {
    assert.equal((await send(JSON.stringify(legacyUpload('action', {
      count: 1, avgReward: 0
    }, timestamp)))).status, 200);
  }
  assert.equal(coordinator.models.get('old-client:zombie').tactics.action.count, 64);
  assert.equal((await send(JSON.stringify(legacyUpload('action', {
    count: 1, avgReward: 0
  }, 999)))).status, 409);
});

test('malformed, oversized and malicious uploads never reach stored models', async () => {
  const { coordinator, send } = setup();
  const bad = [
    '{',
    JSON.stringify(payload({ version: 2 })),
    JSON.stringify(payload({ unexpected: { nested: true } })),
    JSON.stringify(payload({ serverId: 'server:impersonator' })),
    JSON.stringify(payload({ tactics: { __proto__: null, constructor: { count: 1, avgReward: 0 } } })),
    JSON.stringify(payload({ tactics: { a: { count: 1_000_001, avgReward: 0 } } })),
    JSON.stringify(payload({ tactics: { a: { count: 1, avgReward: 1e200 } } })),
    '{"serverId":"server-1","mobType":"zombie","tactics":{"a":{"count":1,"avgReward":1e999}}}',
    JSON.stringify(payload({ tactics: { a: { count: 1, avgReward: 0, successCount: 1, failureCount: 1 } } })),
    JSON.stringify(payload({ tactics: { a: { count: 1, avgReward: 0, nested: { bad: 1 } } } })),
    JSON.stringify(payload({ tactics: Object.fromEntries(Array.from({ length: 65 }, (_, i) =>
      [`action${i}`, { count: 1, avgReward: 0 }])) }))
  ];
  for (const body of bad) assert.equal((await send(body)).status, 400, body);
  assert.equal((await send(' '.repeat(65537))).status, 413);
  assert.equal(coordinator.models.size, 0);
  assert.equal(coordinator.contributors.size, 0);
});

test('aggregation preserves namespaced mob types', async () => {
  const { coordinator, send } = setup();
  assert.equal((await send(JSON.stringify(payload()))).status, 200);
  coordinator.updateTacticalWeightsFromGlobalModel = async () => {};
  coordinator.publishGlobalModel = async () => {};
  await coordinator.aggregate();
  assert.ok(coordinator.globalModel.tactics['modded:hostile_mob']);
  assert.equal(coordinator.globalModel.tactics.modded, undefined);
});

test('optional federation API key authenticates public writes', async () => {
  const { send } = setup({ FEDERATION_API_KEY: 'test-secret-key' });
  const result = await send(JSON.stringify(payload()));
  assert.equal(result.status, 401);

  const authorized = await worker.fetch(new Request('https://example.test/api/upload', {
    method: 'POST',
    headers: {
      'content-type': 'application/json',
      'Authorization': 'Bearer test-secret-key'
    },
    body: JSON.stringify(payload())
  }), {
    FEDERATION_API_KEY: 'test-secret-key',
    FEDERATION_COORDINATOR: {
      idFromName: () => 'global',
      get: () => ({ fetch: () => new Response(JSON.stringify({ success: true }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' }
      }) })
    }
  }, {});
  assert.equal(authorized.status, 200);
});

test('protocol v1 rejects stale timestamps and repeated submissionIds', async () => {
  const { send } = setup();
  const stale = await send(JSON.stringify(payload({ timestamp: 123 })));
  assert.equal(stale.status, 409);

  const data = payload();
  assert.equal((await send(JSON.stringify(data))).status, 200);
  assert.equal((await send(JSON.stringify(data))).status, 409);
});

test('upload rate limits bound abusive server identities', async () => {
  const { send } = setup({ FEDERATION_UPLOAD_LIMIT: '12' });
  for (let i = 0; i < 12; i++) {
    const result = await send(JSON.stringify(payload({
      serverId: 'rate-server',
      submissionId: `rate-submission-${i}`
    })));
    assert.equal(result.status, 200);
  }
  const result = await send(JSON.stringify(payload({
    serverId: 'rate-server',
    submissionId: 'rate-submission-12'
  })));
  assert.equal(result.status, 429);
});

test('aggregation applies quality-adjusted server confidence', async () => {
  const { coordinator, send } = setup();
  const weak = payload({
    serverId: 'weak-server',
    tactics: { circle_strafe: { count: 1, avgReward: -50, successCount: 0, failureCount: 1, successRate: 0 } }
  });
  const strong = payload({
    serverId: 'strong-server',
    tactics: { circle_strafe: { count: 100, avgReward: 5, successCount: 80, failureCount: 20, successRate: 0.8 } }
  });
  assert.equal((await send(JSON.stringify(weak))).status, 200);
  assert.equal((await send(JSON.stringify(strong))).status, 200);
  assert.equal(coordinator.models.get('weak-server:modded:hostile_mob').quality > 0, true);
  assert.equal(coordinator.models.get('strong-server:modded:hostile_mob').quality >
    coordinator.models.get('weak-server:modded:hostile_mob').quality, true);
});
