# Attribute AI usage to an approved operation

Run this offline check with Python 3.10+ from this directory. The fixtures are synthetic.
Replace the example contract with the generated baton/governance/contract.json for the
exact deployment and use the applicable model prices in USD per million tokens.

```sh
python3 -B -m unittest
python3 usage.py contract.example.json rates.example.json <call.example.jsonl
```

Use a trusted workflow or trace exporter to produce one JSON line per billable model call.
Baton usage alone lacks the operation binding. Join only when the runtime explicitly ties
the invocation to one approved agent, API, operation and version. Keep ambiguous and
multi-operation calls separate. Never infer attribution from session, time or user.
Do not pass raw Baton events, payloads, prompts, role lists, identities or approval headers.
Use opaque 32-character lowercase hexadecimal correlation IDs. Retain reports as restricted
operational data, with tenant-specific files and access controls.

The example shows the complete accepted envelope. A repeated delivery uses the same invocation
ID. A new billed model request gets a new ID even when the business command is idempotent.
Run one bounded batch per tenant, deployment and rate period. Deduplication is in memory within
that batch. Reject conflicting receipts and withheld offers. Missing rates make the total null
and leave the priced subtotal visible. These estimates cover plain input and output tokens.
Baton continues to own budgets and enforcement. Reconcile against provider billing for discounts,
cached tokens, tool costs and any unattributed calls.
