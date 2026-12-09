import { readJsonBody } from './uploadValidation.js';

export const GENES = [
  'aggression', 'caution', 'teamwork', 'straight_charge', 'circle_strafe',
  'kite_backward', 'retreat', 'ambush', 'group_rush', 'find_cover',
  'strafe_shoot', 'leap_attack', 'fake_retreat'
];

const isRecord = value => value !== null && typeof value === 'object' && !Array.isArray(value);
const identifier = value => typeof value === 'string' && value.length > 0 && value.length <= 128 &&
  /^[a-z0-9_.:-]+$/.test(value) && !['__proto__', 'prototype', 'constructor'].includes(value);

export async function readGeneticUpload(request) {
  const result = await readJsonBody(request);
  if (result.error) return result;
  const data = result.data;
  if (!isRecord(data) || Object.keys(data).sort().join(',') !== 'profiles,serverId,submissionId,timestamp,version' ||
      data.version !== 1 || typeof data.serverId !== 'string' || !/^[A-Za-z0-9._-]{1,128}$/.test(data.serverId) ||
      !identifier(data.submissionId) ||
      !Number.isSafeInteger(data.timestamp) || !isRecord(data.profiles)) {
    return { status: 400, error: 'Invalid genetic upload envelope' };
  }
  const entries = Object.entries(data.profiles);
  if (entries.length < 1 || entries.length > 32) return { status: 400, error: 'Invalid profile count' };
  for (const [profile, value] of entries) {
    if (!identifier(profile) || !isRecord(value) ||
        Object.keys(value).sort().join(',') !== 'genes,samples' ||
        !Number.isSafeInteger(value.samples) || value.samples < 3 || value.samples > 1000 ||
        !isRecord(value.genes) ||
        Object.keys(value.genes).length !== GENES.length ||
        GENES.some(gene => typeof value.genes[gene] !== 'number' ||
          !Number.isFinite(value.genes[gene]) || value.genes[gene] < 0 || value.genes[gene] > 2)) {
      return { status: 400, error: 'Invalid genetic profile' };
    }
  }
  return result;
}
