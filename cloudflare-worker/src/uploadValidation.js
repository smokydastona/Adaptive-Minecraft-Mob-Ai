const MAX_UPLOAD_BYTES = 64 * 1024;
const MAX_ACTIONS = 64;
const MAX_COUNT = 1_000_000;
const forbiddenKeys = new Set(['__proto__', 'prototype', 'constructor']);
const isRecord = value => value !== null && typeof value === 'object' && !Array.isArray(value);
const identifier = (value, pattern) =>
  typeof value === 'string' && value.length > 0 && value.length <= 128 &&
  pattern.test(value) && !forbiddenKeys.has(value.toLowerCase());
const boundedNumber = (value, min, max) =>
  typeof value === 'number' && Number.isFinite(value) && value >= min && value <= max;

export async function readJsonBody(request) {
  const declaredLength = request.headers.get('content-length');
  if (declaredLength && /^\d+$/.test(declaredLength) && Number(declaredLength) > MAX_UPLOAD_BYTES) {
    return { status: 413, error: 'Upload exceeds 65536 bytes' };
  }
  if (!request.body) return { status: 400, error: 'Missing request body' };
  const reader = request.body.getReader();
  const chunks = [];
  let length = 0;
  try {
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      length += value.byteLength;
      if (length > MAX_UPLOAD_BYTES) {
        await reader.cancel();
        return { status: 413, error: 'Upload exceeds 65536 bytes' };
      }
      chunks.push(value);
    }
  } finally {
    reader.releaseLock();
  }
  const bytes = new Uint8Array(length);
  let offset = 0;
  for (const chunk of chunks) {
    bytes.set(chunk, offset);
    offset += chunk.byteLength;
  }
  let data;
  try {
    data = JSON.parse(new TextDecoder('utf-8', { fatal: true }).decode(bytes));
  } catch (error) {
    if (!(error instanceof SyntaxError || error instanceof TypeError)) throw error;
    return { status: 400, error: 'Invalid JSON body' };
  }
  return { data };
}

export async function readUpload(request) {
  const result = await readJsonBody(request);
  if (result.error) return result;
  const error = validateUpload(result.data);
  return error ? { status: 400, error } : result;
}

export function validateUpload(data) {
  if (!isRecord(data) ||
      !identifier(data.serverId, /^[A-Za-z0-9._-]+$/) ||
      !identifier(data.mobType, /^[A-Za-z0-9_.:/ -]+$/)) {
    return 'Invalid serverId or mobType';
  }
  if (data.version !== undefined && data.version !== 1) return 'Unsupported protocol version';
  if (data.version === 1 && !boundedNumber(data.timestamp, 0, Number.MAX_SAFE_INTEGER)) {
    return 'Protocol v1 uploads require a valid timestamp';
  }
  if (data.submissionId !== undefined &&
      (!identifier(data.submissionId, /^[A-Za-z0-9._:-]+$/))) {
    return 'Invalid submissionId';
  }
  if (data.nonce !== undefined &&
      (!identifier(data.nonce, /^[A-Za-z0-9._:-]+$/))) {
    return 'Invalid nonce';
  }
  if (data.bootstrap !== undefined && typeof data.bootstrap !== 'boolean') return 'Invalid bootstrap flag';
  if (data.aggregationMethod !== undefined && data.aggregationMethod !== 'FedAvgM') {
    return 'Unsupported aggregation method';
  }
  if (data.timestamp !== undefined && !boundedNumber(data.timestamp, 0, Number.MAX_SAFE_INTEGER)) {
    return 'Invalid timestamp';
  }
  if (!isRecord(data.tactics)) return 'Invalid tactics';
  const entries = Object.entries(data.tactics);
  if (entries.length < 1 || entries.length > MAX_ACTIONS) return 'Invalid tactic count';
  for (const [action, tactic] of entries) {
    if (!identifier(action, /^[A-Za-z0-9_.-]+$/) || !isRecord(tactic)) return 'Invalid tactic';
    const { count, avgReward, successCount, failureCount, successRate } = tactic;
    if (!Number.isSafeInteger(count) || count < 1 || count > MAX_COUNT ||
        !boundedNumber(avgReward, -100, 100)) return 'Invalid tactic count or reward';
    if (successCount !== undefined && (!Number.isSafeInteger(successCount) || successCount < 0 || successCount > count)) {
      return 'Invalid success count';
    }
    if (failureCount !== undefined && (!Number.isSafeInteger(failureCount) || failureCount < 0 || failureCount > count)) {
      return 'Invalid failure count';
    }
    if (successCount !== undefined && failureCount !== undefined && successCount + failureCount !== count) {
      return 'Inconsistent tactic counts';
    }
    if (successRate !== undefined && !boundedNumber(successRate, 0, 1)) return 'Invalid success rate';
    for (const [key, value] of Object.entries(tactic)) {
      if (!['count', 'avgReward', 'successCount', 'failureCount', 'successRate',
        'totalReward', 'weightedAvgReward', 'momentum', 'lastUpdate'].includes(key) ||
          typeof value !== 'number' || !Number.isFinite(value)) return 'Invalid tactic field';
    }
    if (tactic.totalReward !== undefined && !boundedNumber(tactic.totalReward, -100 * count, 100 * count)) {
      return 'Invalid total reward';
    }
    if (tactic.weightedAvgReward !== undefined && !boundedNumber(tactic.weightedAvgReward, -100, 100)) {
      return 'Invalid weighted reward';
    }
    if (tactic.momentum !== undefined && !boundedNumber(tactic.momentum, -100, 100)) return 'Invalid momentum';
    if (tactic.lastUpdate !== undefined && !boundedNumber(tactic.lastUpdate, 0, Number.MAX_SAFE_INTEGER)) {
      return 'Invalid last update';
    }
  }
  const allowed = new Set(['serverId', 'mobType', 'tactics', 'bootstrap', 'aggregationMethod', 'timestamp', 'version', 'submissionId', 'nonce']);
  if (Object.keys(data).some(key => !allowed.has(key))) return 'Unknown upload field';
  return null;
}
