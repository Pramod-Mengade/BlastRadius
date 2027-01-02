import { test, expect } from "@playwright/test";
const scan = {
  id: "aabbccdd",
  project: "fixture",
  status: "PARTIAL",
  createdAt: "2026-01-02T00:00:00Z",
};
const root = {
  groupId: "demo",
  artifactId: "app",
  version: "1",
  extension: "jar",
};
const lib = { ...root, artifactId: "lib" };
const risk = (id, severity) => ({
  advisory: { id, severity, cves: [], summary: "Test advisory" },
  finding: {
    key: { advisoryId: id, target: { name: "demo:lib", version: "1" } },
    classification: "REACHABLE",
    shortestPath: ["start", "run"].map((name) => ({
      owner: "Test",
      name,
      parameters: [],
    })),
    gaps: [],
  },
  score: severity === "HIGH" ? 85 : 45,
  severityPoints: severity === "HIGH" ? 55 : 15,
  reachabilityPoints: 30,
  recommendations: ["Check compatibility"],
});
const report = {
  partial: true,
  dependencies: {
    root,
    nodes: [root, lib],
    edges: [{ from: root, to: lib, scope: "compile" }],
  },
  assessment: {
    ranked: [risk("TEST-A", "HIGH"), risk("TEST-B", "LOW")],
    diagnostics: ["Missing symbol"],
    incompleteLookups: [],
  },
};
test("filters findings, exposes gaps, paths and dependency edges", async ({
  page,
}) => {
  await page.route("**/api/v1/scans**", (r) =>
    r.fulfill({
      json: r.request().url().endsWith("/report") ? report : [scan],
    }),
  );
  await page.goto("/");
  await page.getByText(/Partial coverage/).click();
  await expect(page.getByText("Missing symbol")).toBeVisible();
  await page.getByLabel("Severity").selectOption("High");
  await expect(page.getByText("TEST-B")).toHaveCount(0);
  await page.getByText("TEST-A").click();
  await expect(page.getByText("Test.run()")).toBeVisible();
  await expect(page.getByText("Check compatibility")).toBeVisible();
  await page.getByLabel("Search findings").fill("missing");
  await expect(page.getByText("No matching findings")).toBeVisible();
  await page.getByText("Dependency graph").click();
  await page.getByRole("button", { name: /lib demo/ }).click();
  await expect(page.getByText(/Required by · 1/)).toBeVisible();
  await expect(page.locator(".focus h3")).toHaveText("lib");
  expect(
    await page.evaluate(() => document.documentElement.scrollWidth),
  ).toBeLessThanOrEqual(page.viewportSize().width);
  await page.getByText("Scan history").click();
  await page.getByRole("button", { name: /fixture/ }).click();
  await expect(page.getByText("TEST-B")).toBeVisible();
  const download = page.getByText("JSON report");
  await expect(download).toHaveAttribute(
    "href",
    "/api/v1/scans/aabbccdd/report",
  );
  await expect(download).toHaveAttribute("download", "fixture-aabbccdd.json");
});
test("requires consent, submits and polls", async ({ page }) => {
  let polls = 0,
    body;
  await page.route("**/api/v1/scans**", (r) => {
    const req = r.request();
    if (req.method() === "POST") {
      body = req.postDataJSON();
      return r.fulfill({ status: 202, json: scan });
    }
    if (!body) return r.fulfill({ json: [] });
    if (req.url().endsWith("/report")) return r.fulfill({ json: report });
    return r.fulfill({
      json: [polls++ ? scan : { ...scan, status: "RUNNING" }],
    });
  });
  await page.goto("/");
  await page.getByText("Scan your first project").waitFor();
  await page.getByText("New scan").first().click();
  await page.getByPlaceholder("my-service").fill("fixture");
  await page.getByText("Start scan").click();
  expect(body).toBeUndefined();
  await page.getByRole("checkbox").check();
  await page.getByText("Start scan").click();
  await expect(page.getByText("Scanning project")).toBeVisible();
  await expect(page.getByText("TEST-A")).toBeVisible();
  expect(body).toEqual({ project: "fixture", allowOsv: true });
});
test("recovers from unavailable API and displays failure", async ({ page }) => {
  let failed = false;
  await page.route("**/api/v1/scans**", (r) => {
    if (failed)
      return r.fulfill({
        json: [{ ...scan, status: "FAILED", failure: "SCAN_FAILED" }],
      });
    failed = true;
    return r.fulfill({ status: 503, json: { code: "STORAGE_UNAVAILABLE" } });
  });
  await page.goto("/");
  await page.getByText("Retry").click();
  await expect(page.getByText(/Scan failed/)).toBeVisible();
});

test("shows policy violations and version changes", async ({ page }) => {
  const updated = {
    ...report,
    reusedSources: true,
    policy: {
      passed: false,
      rules: { failAtScore: 85, failReachable: true, failPartial: true },
      violations: ["Incomplete analysis"],
    },
    comparison: {
      baseline: "prev1234",
      changes: [{ artifact: "demo:lib:jar", before: "1", after: "2" }],
    },
  };
  await page.route("**/api/v1/scans**", (r) =>
    r.fulfill({
      json: r.request().url().endsWith("/report") ? updated : [scan],
    }),
  );
  await page.goto("/");
  await page.getByText("Policy failed").click();
  await expect(page.getByText("Incomplete analysis")).toBeVisible();
  await expect(page.getByText(/1 → 2/)).toBeVisible();
  await expect(page.getByText("Reused unchanged source graph")).toBeVisible();
});
