# OPC UA external address (real PLC)

How to fill **External address** on a tag when the plant speaks **OPC UA** (e.g. Siemens S7-1200, TIA Portal V20, UaExpert). For Prosys simulator examples see [DEMO_AND_CONFIG_PLAYBOOK.md](DEMO_AND_CONFIG_PLAYBOOK.md).

## Fields are not interchangeable

| Field | Meaning | Example |
|-------|---------|---------|
| **Endpoint URL** | OPC UA server on the network | `opc.tcp://192.168.0.1:4840` |
| **Tag code** | Logical name in Smart Factory only | `TEMPERATURE` |
| **External address** | OPC UA **NodeId** of one variable | `nsu=http://MyTags;i=19` |
| **PLC address** (TIA / watch table) | Memory/symbol — **not** external address | `DB1.DBD0` |

The client tree label `SIMATIC.S7-1200.OPC-UA.Application:PLC_1@192.168.0.1` is the **application instance**, not external address.

## Get external address in UaExpert (Unified Automation)

Prerequisite: tag is exposed on the PLC OPC UA server and readable in UaExpert (value + NodeId on the variable).

1. **Connect** — Server URL `opc.tcp://<plc-ip>:4840` (or the endpoint from Discovery). Match **Endpoint URL** in the registry to this URL.

2. **Open the tag** — In **Address Space**, browse to the **Variable** (leaf) for your point (same symbol you use in TIA, e.g. under PLC / MyTags).

3. **Copy NodeId** — Select the variable → **Attributes** → **NodeId**. Examples:
   - `ns=4;i=19`
   - `ns=4;s="DB1".Temperature`

4. **Get namespace URI** — Select **Server** → **Attributes** → **NamespaceArray** (read the array). Each line is one index:
   - Line `[0]` → `ns=0`
   - Line `[4]` → `ns=4`
   - Copy the string at the index that matches your NodeId’s `ns=` number.

   Example (S7-1200 with custom tag namespace):

   | Index | URI |
   |-------|-----|
   | `[3]` | `http://www.siemens.com/simatic-s7-opcua` |
   | `[4]` | `http://MyTags` |

5. **Build external address** — Replace `ns=<n>` with `nsu=<URI from step 4>`; keep `;i=…` or `;s=…` **exactly** as in NodeId:

   ```
   ns=4;i=19     →  nsu=http://MyTags;i=19
   ns=4;s="DB1".X →  nsu=http://MyTags;s="DB1".X
   ```

6. **Paste in registry** — Protocol `OPC_UA`, **Endpoint URL** = UaExpert connection URL, **External address** = string from step 5. Use **FLOAT** for PLC **REAL**. **Writable** only if the variable is writable in TIA’s OPC UA interface.

Store addresses as **`nsu=<uri>;(i|s)=…`** in batch CSV/JSON — avoid non-zero `ns=` in production registry rows (edge resolves URI → index on connect).

## Sanity checks

| Check | Pass |
|-------|------|
| UaExpert read on the variable | Value **Good**, type matches **Data type** in registry |
| NodeId index vs URI | `ns=4` must use NamespaceArray **`[4]`**, not another line |
| Not valid external address | Bare `DB1.DBD0`, `nsu=DB1.DBD0;i=19`, guessed `i=` without NodeId |

**Onboarding:** `/onboarding` Step 3 — run probe with the same endpoint and external address (requires `APP_ONBOARDING_PROBE_ENABLED` and `ONBOARDING_PROBE` role).

**After activate + edge sync:** `http://127.0.0.1:8081/` — tag quality **GOOD**. Errors such as `unknown namespace uri` or `invalid node id syntax` mean the `nsu=` string is wrong.

## Quick checklist (next PLC)

- [ ] Endpoint URL = UaExpert connection URL
- [ ] Variable NodeId copied from Attributes
- [ ] URI from NamespaceArray at same index as `ns=`
- [ ] External address = `nsu=<URI>;<same i or s as NodeId>`
- [ ] Probe or edge status **GOOD**