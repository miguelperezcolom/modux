# Integration Hub preproduction rehearsal

This is an isolated, destructive test of **disposable resources only**. Never connect it to an existing installation. Run it on a trusted host with Docker, Node 22.23.4, npm, OpenSSL and Chrome. Use a local Docker daemon that can bind the system temporary directory. The script creates a private directory and ephemeral credentials. It exposes temporary endpoints on loopback and removes its containers and files on exit.

From the repository root:

```sh
npm ci --prefix editor --ignore-scripts
npm ci --prefix integration-hub/identity --ignore-scripts
npm ci --prefix integration-hub/postgres --ignore-scripts
sh integration-hub/preproduction/start.sh
# Extend the original four stages to 14,100 requests
HUB_LAB_EXTENDED=1 sh integration-hub/preproduction/start.sh
# Three minutes of failures, replays and successful retries
HUB_LAB_MIX_SECONDS=180 sh integration-hub/preproduction/start.sh
```

The standard run is part of the Integration Hub preproduction workflow. A failed assertion or an unsuccessful child process must fail the job. Expect transient connection failures during the database switch and one assignment rejection during login.

## What the assertions cover

1. A real Keycloak 26.4.7 container imports a throwaway realm with synthetic accounts. Chrome uses the Hub login, password and TOTP forms. Two separate browser contexts obtain different Hub roles. A third valid account has no Hub assignment and receives no Hub session. The test drives both factors. Human enrollment and physical devices are outside this exercise.
2. A loopback HTTPS reverse proxy routes requests to two separate Hub processes. Browser requests use short sessions across replicas. Agents and workers use separate credentials. Four tenants share the PostgreSQL 17 writer with a synchronous physical standby. Each tenant has its own integration with the same local ID.
3. Each concurrent publisher waits for its previous HTTPS response. The standard run sends 100 requests sequentially, then 600 to one tenant and 600 across four tenants at concurrency 12, then 1,600 across four at concurrency 24. Extended mode multiplies the last three counts by five. JSON lines report acknowledged requests per second and nearest-rank p50, p95 and p99 in milliseconds. Each stage checks tenant visibility and volume in the console API.
4. An operator proposes a pause and cannot approve it. A different user approves it. A synthetic worker confirms the pause. The test terminates a Hub process, reloads the console on the survivor, starts a replacement and retries the original proposal with its original key.
5. The proxy replaces one successful event response with a 503. During a separate stream of writes the script kills the database primary, promotes its standby and changes the local route. Transient 503s retry the same event. The previously committed event must be recognized as a duplicate. Replaying the separate pause receipt must leave the approval history unchanged. SQL verifies the exact set of event IDs, tenant assignments, one action and its four audit transitions.
6. The route switches only after the stream sees an interruption. The 30-second local recovery check measures from the promotion request through the replay and console check. It includes local fencing and routing. The stream may still be completing a retry. The run fails separately if the stream cannot recover or if the final reconciliation differs.

## Warm sequential writes and sustained failures

Before the approval drill, three sequential rounds each send 200 distinct successful events on the first tenant. Compare these warm measurements separately from the opening 100 requests. The mixed phase then holds 12 publishers on that same tenant for five seconds by default. Set HUB_LAB_MIX_SECONDS to an integer from 1 through 300. Active cycles finish before the measurement ends.

Every cycle sends four fresh deliveries, a simulated TIMEOUT failure, an exact replay of the failed attempt, a successful second attempt and its exact replay. The mix represents application failures reported as metadata. All timed ingestion stages retry HTTP 503 up to three times with the identical body and exponential backoff. The final summary reports these transport retries separately, including acknowledgements recovered as duplicates. Proxy failures and Hub responses are counted separately. Timings include backoff. The lab rejects retry counts above 1% of submissions in any initial load stage or across the warm and mixed stages together. This regression threshold is not a production SLO. Other errors and exhausted retries fail the run. The later lost-response and writer promotion stages exercise transport errors separately. These are synthetic messages, with no business side effects.

The mixed rate counts all eight HTTP submissions per cycle. Six distinct attempts for five logical messages should persist. Both replays must return duplicate. After writer promotion, SQL checks every expected tenant, ID, attempt and status. At least one resolved TIMEOUT incident is required. Remaining active faults or unresolved incidents fail the run. The report separates logical messages from persisted attempts. An extended run and the mixed duration setting can be combined.

## Interpreting results

The load is closed-loop. It measures the complete test path including the local proxy, Docker, the client and synchronous replication. The TLS proxy reuses upstream HTTP connections to avoid consuming a new local port per request. The loopback proxies and Keycloak development mode are test fixtures. Chrome trusts a temporary certificate in its isolated test contexts and the Hub trusts it through NODE_EXTRA_CA_CERTS. The test includes no production users, external API calls or financial effects.

Do not use these figures as a throughput commitment. Record the deployment's peak mix, latency objectives, maximum acceptable loss and recovery time before sizing. Repeat under sustained traffic with the actual issuer policy, production proxy, certificate chain, volume size, backup restoration and managed writer routing. Test an overloaded tenant alongside latency-sensitive tenants. The exercise switches the writer explicitly and uses a small recovery stream after the timed stages. It does not measure autonomous failover at peak load.
