# Performance test (SRS Report 3, IV.2.2)

`perf-test.ps1` measures the response time of a running VietMate application for the three performance
requirements. It needs only Windows PowerShell 5.1 (no k6 or JMeter).

| Requirement | Profile | Load | Limit | PASS when |
|---|---|---|---|---|
| NFR-PER-01 Page response time | `pages` | 20 users at the same time, 25 requests each (10 ordinary pages in turn) | 3,000 ms | p95 ≤ 3,000 ms and no failed request |
| NFR-PER-02 Search response time | `search` | 20 users, 25 searches each (8 destinations, budget / style filters, 4 sort orders, pages 1 – 3) on 1,000 published trips | 3,000 ms | p95 ≤ 3,000 ms and no failed request |
| NFR-PER-03 AI itinerary generation | `ai` | 5 requests one after another (2 days 1 night) | 180,000 ms | p95 ≤ 180,000 ms and no failed request (a clear fallback itinerary counts as an answer) |

The time of one request is measured from sending it to receiving the last byte of the answer (redirects
included). Signing in is not counted. p95 = the time that 95 % of the requests do not exceed.

## Steps

1. Create the database: `database/vietmate.sql`, `database/seed.sql`, then `Demo/demo_setup.sql`
   (accounts `vietmate.contact+an@gmail.com` … `+hai@gmail.com`, password `Vietmate@123`).
2. Start the application with mail off on port 8091 (launch configuration `vietmate-nomail`).
3. Pages: `powershell -ExecutionPolicy Bypass -File tools\perf\perf-test.ps1 -Profile pages`
4. Search: run `tools/perf/perf-seed-1000-trips.sql` in MySQL Workbench (1,000 published trips titled `PERF …`), then
   `powershell -ExecutionPolicy Bypass -File tools\perf\perf-test.ps1 -Profile search`, then run `tools/perf/perf-cleanup.sql`.
5. AI (spends 10 AI coins per request; the AI service must be configured in `.env`):
   `powershell -ExecutionPolicy Bypass -File tools\perf\perf-test.ps1 -Profile ai -Requests 5`

Each run prints the summary and writes `tools/perf/results/perf-<profile>-<time>.csv` (one row per request:
user, method, path, final page, HTTP status, milliseconds, error) and a `-summary.json` file. Copy the summary
into the NFR test file (Report-5.4, sheet Performance): p95, the share within the limit, errors, PASS / FAIL.

Options: `-BaseUrl` (default `http://localhost:8091`), `-Users`, `-RequestsPerUser`, `-Requests` (ai), `-Accounts`
(demo aliases), `-Password`.

Run the test on the same machine as the application or on the deployed site; write the machine and the
network in the test record, because the numbers depend on them.
