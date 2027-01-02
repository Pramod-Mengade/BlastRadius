// Run against a local packaged application with a stored jdbc-demo scan.
import { chromium } from "playwright";
import { readFile } from "node:fs/promises";
import assert from "node:assert/strict";

const browser = await chromium.launch({
  executablePath: process.env.CHROMIUM_PATH || undefined,
});
try {
  const page = await browser.newPage();
  const port = Number(process.env.BLASTRADIUS_PORT || 8090);
  await page.goto("http://127.0.0.1:" + port);
  await page.getByText("Scan history").click();
  await page
    .getByRole("button", { name: /jdbc-demo/ })
    .first()
    .click();
  const download = page.waitForEvent("download");
  await page.getByText("JSON report").click();
  const file = await download;
  const report = JSON.parse(await readFile(await file.path(), "utf8"));
  assert.equal(report.project, "jdbc-demo");
  assert.equal(
    file.suggestedFilename(),
    report.project + "-" + report.scanId + ".json",
  );
  assert.equal(report.dependencies.nodes.length, 3);
  await page.getByText("Dependency graph").click();
  await page.locator(".network button").first().click();
  await page
    .locator(".focus")
    .getByText("postgresql", { exact: true })
    .waitFor();
  console.log(
    "Verified history, report download and JDBC dependency navigation",
  );
} finally {
  await browser.close();
}
