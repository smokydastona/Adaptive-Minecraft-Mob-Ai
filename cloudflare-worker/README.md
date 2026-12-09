# MCA AI Enhanced - Federated Learning Server (Cloudflare Worker)

This folder contains the single Cloudflare Worker that powers global federated learning for the mod.

## One Worker File (Canonical)

- Canonical entrypoint: `worker.js`
- Deployed by Wrangler via `wrangler.toml` (`main = "worker.js"`)

## Architecture (v3 Durable Object Coordinator)

Federation state is coordinated by a Durable Object to provide:

- Single source of truth for rounds
- Atomic aggregation (FedAvg)
- Duplicate/late submission prevention

Optional extras:

- GitHub observability logging (write-only)
- Deterministic analysis endpoint with optional Workers AI summarization

## API Endpoints

- `GET /health`
- `GET /status`
- `POST /api/upload`
- `GET /api/global`
- `POST /api/heartbeat`
- `POST /api/episodes`
- `POST /api/genetics` and `GET /api/genetics`
- `GET /api/tactical-weights`
- `GET /api/tactical-stats`
- `GET /api/analyze-tactics`
- `POST /admin/init-github`
- `POST /admin/reset-round`

## Deployment

### Prerequisites

- Cloudflare account
- Node.js and npm installed
- Wrangler CLI (this project uses Wrangler v3)

### Steps

1. `wrangler login`
2. Ensure `wrangler.toml` is configured (Durable Object + KV binding)
3. `npm run deploy`

### Mod config

If you arent using the bundled default endpoint, set this in `config/adaptivemobai-common.toml`:

```toml
[federated_learning]
enableFederatedLearning = true
cloudApiEndpoint = "https://YOUR_WORKER_SUBDOMAIN.workers.dev"
cloudApiKey = "the-same-random-secret-configured-on-the-worker"
```

Configure `FEDERATION_API_KEY` with `wrangler secret put FEDERATION_API_KEY`.
When unset, authentication remains backward-compatible; set it before exposing a
public deployment and configure the same value as `cloudApiKey` in every mod
server. The key authenticates federation writes and is never included in
download responses or GitHub observability logs.

## Local Development

- `npm run dev` (serves at `http://localhost:8787`)
- `wrangler tail` (stream logs)
- `npm test` runs Worker upload-path tests with mocked Durable Object storage.

The model upload endpoint limits bodies to 64 KiB and 64 actions, counts to
one million, and average rewards to -100 through 100. The current version 1
format and the original single-tactic format (which omits optional version and
aggregation metadata) are supported. Single-tactic uploads are accumulated for
the same server and mob during a round, with a limit of 64 uploads; identical
timestamped retries and repeated batched uploads are rejected. Unknown fields,
malformed identifiers, and out-of-bounds values are rejected. Namespaced modded
mob identifiers are retained during aggregation.
When `FEDERATION_API_KEY` is configured, public federation writes require the
matching API key in `Authorization: Bearer` or `X-AMAI-API-Key`. Both Forge and
Fabric persist a stable server identity and send replay-safe submission IDs.
The Durable Object enforces upload, heartbeat, tier, and episode throttles,
timestamp freshness for protocol v1, duplicate submission rejection, quality
scoring, IQR trimming, and bounded effective experience counts. Existing stored
data and the production Worker should still be reviewed before a public rollout.

Genetic federation is enabled when federation and learning are enabled. Servers
send bounded per-profile averages from locally evaluated genomes, not genome
IDs or player IDs. The Worker retains the latest contribution per server for
24 hours, requires at least two contributors per profile, and returns median
genes. Clients validate the response and occasionally blend 20% of the shared
values into newly created genomes. They validate all returned profiles before
replacing their previous influence, but retain at most 128 profiles. Exports
are limited to the first 32 sorted eligible profiles, so additional profiles
can currently be starved. Existing mobs are not rewritten. Uploads use
the same optional API-key authentication and include replay IDs and timestamps;
the Worker also applies per-server rate limits and input size bounds. A shared
key and self-declared server ID cannot prevent Sybil attacks or guarantee honest
contributions. Deploy the updated Worker before expecting genetic sync to work.

## Privacy

- No player identifiers are accepted or returned.
- No IP logging is performed.
- `/api/analyze-tactics` returns aggregate-only insights.
