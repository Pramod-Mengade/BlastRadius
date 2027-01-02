# React dashboard

Run the Phase 6 service as described in [Scan API](scan-api.md). Set BLASTRADIUS_PROJECTS_ROOT to a directory of approved Maven snapshots. From the frontend directory use Node 24 and npm.

```sh
npm ci
npm run dev
```

Open http://127.0.0.1:5173. Vite proxies /api to http://127.0.0.1:8080. Keep both services private. The API has no authentication. For a production build run `npm run build` and serve frontend/dist from a trusted origin that routes /api to Spring. Static files alone cannot submit scans or retrieve reports.

## Workflow

- Choose New scan, enter the server-side project directory name and approve sending dependency coordinates to OSV. There is no upload or repository cloning.
- Overview shows the latest scan. Scan history lists ten scans per page. Select a row to inspect a saved report. Queued and running jobs refresh every two seconds.
- Expand partial coverage to inspect missing evidence and failed lookups. Unknown reachability and an empty report cannot establish safety.
- Search by advisory, CVE or package and filter by severity. Expand a finding to inspect the score components, ordered method path when available, evidence and recommendations.
- Dependency graph shows the focused artifact with its incoming and outgoing edges. Select a neighbor or use the selector to jump to any node. Reset returns to the project root. The view shows one neighborhood at a time to keep large graphs readable.
- JSON report downloads the complete server snapshot regardless of active filters. Treat reports as confidential.

## Tests

Run `npx playwright install chromium` followed by `npm test`. Alternatively set CHROMIUM_PATH to a local Chromium executable. Browser tests use intercepted API fixtures in desktop and phone-sized Chromium viewports. The application has no bundled example reports.
