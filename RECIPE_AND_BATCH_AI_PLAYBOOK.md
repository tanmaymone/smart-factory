# Recipe Rules & Batch AI Playbook (M6.7)

Commissioning guide for versioned recipe rules ($d_1$ / $d_2$ signals), human-in-the-loop proposals, opt-in `AUTO_COMMAND`, shadow historical backtests, and advisory Batch AI. For the seeded Docker demo stack see [DEMO_AND_CONFIG_PLAYBOOK.md](DEMO_AND_CONFIG_PLAYBOOK.md). For console URLs and login see [USING_THE_APP.md](USING_THE_APP.md).

---

## 1. Architecture & safety guardrails

- **Single write path:** All actuator/valve/setpoint writes go through `CommandService` with immutable `command_audit_logs` provenance (`RECIPE_PROPOSED`, `RECIPE_AUTO`, `AI_ASSISTED`).
- **Edge unchanged for M6.7:** Plant-edge collectors and MQTT topics are unchanged; central recipe + batch AI only.
- **Deterministic rules:** $d_1$ / $d_2$ / dwell / cooldown / interlocks run on central JVM telemetry—WAN or LLM outages do not stop rule evaluation or proposals.
- **Advisory AI only:** LLM output is pre-filtered; blocked actions never reach `CommandService`. LLMs never bypass interlocks or auto-write setpoints.
- **No derivative noise in TimescaleDB:** Signal windows and logbook readings are not mirrored into `telemetry_history` as synthetic tags.

---

## 2. Four-layer process context (prerequisite)

| Layer | Store / API | Purpose |
|-------|-------------|---------|
| 1 — Line profile | `PUT /api/recipes/context/{siteId}/{lineId}/profile` | Equipment narrative, batch naming |
| 2 — Tag semantics | `tag_process_semantics` (PV/MV/SP, `control_effects_jsonb`) | Causal hints for AI + guardrails |
| 3 — Versioned recipe | `recipe` / `recipe_phase` / `recipe_rule` | Phases, setpoints, `allowed_manipulated_tags`, rules |
| 4 — Runtime batch context | `batch_context_jsonb` at batch start | Golden-batch alignment; must cover every `allowed_manipulated_tags` entry |

**Fail-closed AI:** `POST /api/batch-ai/batches/{id}/suggestions` returns `503 CONTEXT_INCOMPLETE` when any allowed MV lacks `control_effects` metadata.

---

## 3. Deadband calibration for $dx/dt$ and $d^2x/dt^2$

Rolling window $W$ defaults to **60 s**; quadratic fit needs at least **5** good samples ($N_{\min}$).

Approximate resolvable rates (see `DeadbandCompatibilityEvaluator`):

- $d_1 \approx (N_{\min} \cdot \text{deadband}) / W$
- $d_2 \approx (8 \cdot \text{deadband}) / W^2$

Warnings:

| Code | Meaning |
|------|---------|
| `DEADBAND_COARSE_FOR_SPAN` | Deadband large vs tag span |
| `DEADBAND_EXCEEDS_TOLERANCE_RATIO` | Deadband vs phase tolerance |
| `DEADBAND_COARSE_FOR_WINDOW` | Deadband too coarse for chosen $W$ |

**Tuning:** Tighten per-tag deadband on critical PVs before widening `app.recipe.signal.window-sec`. Step-hold deadband artefacts reduce $R^2$ and cause false derivative triggers.

---

## 4. Staged commissioning (`SHADOW` → `PROPOSE_COMMAND` → `AUTO_COMMAND`)

### Stage 1 — Shadow backtest before approval

```
POST /api/recipes/versions/{draftVersionId}/backtest?batchRunId={completedBatchUuid}
```

Requires `RECIPE_WRITE` (supervisor / onboarding admin). Replay is **read-only**: forced `SHADOW`, no MQTT/SSE/commands/execution logs/metrics counters.

Inspect:

- `phaseAlignment` (`MATCH_BY_CODE` when phase UUIDs differ but codes align)
- `deadbandWarnings`
- `triggers[].effectiveExecutionMode` (always `SHADOW`)
- `simulatedGateNotes` (`WOULD_EXCEED_STEP_LIMIT`, `WOULD_EXCEED_HOURLY_RATE_CAP`)

### Stage 2 — Two-person approval & live `SHADOW` / `ALERT`

- Author creates draft rules; **different** approver (`ONBOARDING_ADMIN`) posts approve. `SELF_APPROVAL_FORBIDDEN` on same actor.
- Observe `GET /api/batches/{id}/signals/live` and `recipe_rule_execution_log` while live batch runs.

### Stage 3 — `PROPOSE_COMMAND` (human in the loop)

- Review proposals in console batch view; apply via write modal with `proposalId` (`origin_type=RECIPE_PROPOSED`).
- Monitor proposal TTL; expired proposals reject duplicate commands.

### Stage 4 — Opt-in `AUTO_COMMAND` & circuit breaker

All three must be true:

1. `app.recipe.auto-command-enabled=true`
2. Line policy `PUT /api/recipes/automation-policy/{siteId}/{lineId}` allows auto
3. Batch armed `PUT /api/batches/{id}/automation`

Configure `max_delta_per_command` and rate caps. Any kill-switch off → `DOWNGRADED_TO_PROPOSAL`.

After **K=3** consecutive auto failures: SSE `INTERVENTION_REQUIRED` + execution log (recipe **stays live**; retries continue on cooldown / default 30s). Fix root cause (writable node, bounds, interlocks); toast repeats each time the failure streak hits K again.

---

## 5. Batch AI configuration, failover & model tiers

100% env-driven—no hardcoded model enums in application code.

**Local OpenAI-compatible (Ollama/vLLM):**

```env
BATCHAI_ENABLED=true
BATCHAI_LLM_PROVIDER=LOCAL_OPENAI
BATCHAI_LLM_BASE_URL=http://127.0.0.1:11434/v1
BATCHAI_LLM_MODEL_ID=qwen2.5:7b-instruct
BATCHAI_LLM_TIMEOUT_MS=15000
```

**DeepInfra:**

```env
BATCHAI_LLM_PROVIDER=DEEPINFRA
BATCHAI_LLM_BASE_URL=https://api.deepinfra.com/v1/openai
BATCHAI_LLM_API_KEY=<secret>
BATCHAI_LLM_MODEL_ID=Qwen/Qwen2.5-32B-Instruct
BATCHAI_LLM_TIMEOUT_MS=15000
```

| Tier | Example models | Cost | JSON reliability | Typical p95 | Use |
|------|----------------|------|------------------|-------------|-----|
| Economy | `Qwen2.5-7B`, `Llama-3.1-8B` | Lowest | Good for simple JSON | &lt; 5 s | Dev / smoke |
| Balanced | `Qwen2.5-32B`, `Llama-3.3-70B` | Medium | Strong | 5–12 s | Production default |
| High reasoning | `Qwen2.5-72B`, DeepSeek-R1 | Higher | Variable | Tail &gt; 15 s risk | Complex diagnostics only |

**Failover:** On `AI_PROVIDER_TIMEOUT`, `AI_CIRCUIT_OPEN`, or `BATCHAI_ENABLED=false`, deterministic recipes, signals, proposals, and manual commands continue. Re-enable checklist: provider healthy → circuit closed → soak test → restore `BATCHAI_ENABLED`.

---

## 6. Live validation & Prometheus (M6.7)

Host loopback (dev / local JVM):

```powershell
curl.exe http://127.0.0.1:8080/actuator/prometheus
```

Docker Compose stack (Caddy must **not** expose `/actuator/prometheus` externally—scrape from inside the backend container):

```bash
docker compose exec central-backend curl -sf http://127.0.0.1:8080/actuator/prometheus
```

The six M6.7 series register **lazily** on first live recipe/batch-ai event (derivative reset, rule trigger, circuit trip, suggestion, disposition, inference timing). Do not pre-seed dummy Micrometer tags on cold start.

**Six M6.7 metrics:**

| Prometheus name | Micrometer id |
|-----------------|---------------|
| `recipe_derivative_window_resets_total` | `recipe.derivative.window.resets` |
| `recipe_rule_triggers_total` | `recipe.rule.triggers` |
| `recipe_auto_circuit_trips_total` | `recipe.auto.circuit.trips` |
| `batchai_suggestions_total` | `batchai.suggestions` |
| `batchai_suggestion_disposition_total` | `batchai.suggestion.disposition` |
| `batchai_inference_duration_seconds_*` | `batchai.inference.duration` |

Alert rules live in `infra/monitoring/alerts.yml` group `smart-factory-m67`.

Soak before promoting a new `BATCHAI_LLM_MODEL_ID`:

- `histogram_quantile(0.95, rate(batchai_inference_duration_seconds_bucket[5m]))` ≤ **12 s**
- `batchai_suggestions_total{outcome="MALFORMED_OUTPUT"}` == 0 over ~20 calls

---

## 7. SF-M67 sign-off checklist

| Matrix | Command | Pass criteria |
|--------|---------|---------------|
| `SF-M67-01` | `cd central-backend && mvn verify -Dgroups=SF-M67-01` | Backtest parity, zero side-effects |
| `SF-M67-02` | `cd central-backend && mvn verify -Dgroups=SF-M67-02` | Guardrails, RBAC, truncation |
| `SF-M67-03` | `cd central-backend && mvn verify -Dgroups=SF-M67-03` | Metrics + alerts YAML |
| `SF-M67-04` | `cd central-backend && mvn verify -Dgroups=SF-M67-04` | Deterministic E2E smoke |
| **`SF-M67-PROSYS`** | `cd central-backend && mvn verify -Dgroups=SF-M67-PROSYS` | **Mandatory** live Prosys ramp → ingest → shadow rules → backtest parity on `localhost:53530` |

> CI may `Assumptions`-skip `SF-M67-PROSYS` when port 53530 is down. **That skip does not close M6.7.** Record a passing Prosys run before production sign-off.

**SQL spot checks after a golden run:**

```sql
-- No derivative/logbook pollution in telemetry_history
SELECT COUNT(*) FROM telemetry_history WHERE tag_code LIKE '%_D1' OR tag_code LIKE 'logbook_%';

-- Provenance immutability (UPDATE should fail via trigger)
-- SELECT origin_type FROM command_audit_logs WHERE command_id = :id;
```

```powershell
cd central-backend
mvn verify "-Dgroups=SF-M67"
```

Integration matrices (`SF-M67`, `SF-M67-PROSYS`, `SF-M63`, …) run under **Failsafe** (`*IT`); use `mvn verify` from `central-backend/`, not `mvn test`, so tagged ITs execute.