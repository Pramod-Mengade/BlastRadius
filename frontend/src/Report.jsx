import React, { useState } from "react";
import {
  Package,
  ShieldAlert,
  Route,
  CircleHelp,
  ChevronDown,
  Network,
  ArrowRight,
  TriangleAlert,
  Search,
} from "lucide-react";
const levels = ["Critical", "High", "Medium", "Low", "Unknown"];
function severity(r) {
  let s = r.advisory.severity.trim().toLowerCase();
  return s === "moderate"
    ? "Medium"
    : levels.find((l) => l.toLowerCase() === s) || "Unknown";
}
const label = (c) =>
  ({
    REACHABLE: "Reachable",
    UNKNOWN: "Unknown",
    UNREACHABLE_WITHIN_ANALYZED_GRAPH: "Unreachable in graph",
  })[c];
const artifact = (a) =>
  [a.groupId, a.artifactId, a.version, a.extension, a.classifier]
    .filter(Boolean)
    .join(":");
function Graph({ graph }) {
  const [node, select] = useState(graph.root);
  const key = artifact(node);
  function neighbors(direction) {
    const incoming = direction === "to";
    const links = graph.edges.filter((e) => artifact(e[direction]) === key);
    return (
      <div>
        <h3>
          {incoming ? "Required by" : "Depends on"} · {links.length}
        </h3>
        {!links.length && <p>No {incoming ? "incoming" : "outgoing"} edges</p>}
        {links.map((e, i) => {
          const n = incoming ? e.from : e.to;
          return (
            <button key={i} onClick={() => select(n)} title={artifact(n)}>
              <Package />
              <div>
                {n.artifactId}
                <small>
                  {n.groupId} · {n.version} · {e.scope}
                </small>
              </div>
            </button>
          );
        })}
      </div>
    );
  }
  return (
    <div className="graph">
      <div className="row">
        <select
          aria-label="Focus dependency"
          value={key}
          onChange={(e) =>
            select(graph.nodes.find((n) => artifact(n) === e.target.value))
          }
        >
          {graph.nodes.map((n) => (
            <option key={artifact(n)}>{artifact(n)}</option>
          ))}
        </select>
        <button onClick={() => select(graph.root)}>Reset to root</button>
      </div>
      <div className="network">
        {neighbors("to")}
        <ArrowRight />
        <div className="focus">
          <Network />
          <h3>{node.artifactId}</h3>
          <small>{key}</small>
        </div>
        <ArrowRight />
        {neighbors("from")}
      </div>
    </div>
  );
}
function Finding({ risk: r }) {
  const a = r.advisory,
    f = r.finding,
    t = f.key.target;
  return (
    <details className="finding">
      <summary>
        <div>
          <b>{a.id}</b>
          <small>
            {t.name} · {t.version}
          </small>
        </div>
        <span className={severity(r)}>{severity(r)}</span>
        <div>{label(f.classification)}</div>
        <strong>{r.score}</strong>
        <ChevronDown />
      </summary>
      <div className="detail">
        <h3>{a.summary || a.id}</h3>
        <small>{a.cves.join(" · ")}</small>
        <p>
          Risk {r.score}/100 = {r.severityPoints} severity +{" "}
          {r.reachabilityPoints} reachability
        </p>
        <h3>Shortest observed path</h3>
        {f.shortestPath.length ? (
          <ol className="path">
            {f.shortestPath.map((m, i) => (
              <li key={i}>
                <code>
                  {m.owner}.{m.name}({m.parameters.join(", ")})
                </code>
              </li>
            ))}
          </ol>
        ) : (
          <p>No path recorded. This does not establish safety.</p>
        )}
        {f.evidence && <p>Evidence · {f.evidence}</p>}
        {f.gaps.length > 0 && (
          <p>Coverage gaps · {f.gaps.join(", ").replaceAll("_", " ")}</p>
        )}
        <h3>Remediation</h3>
        <ul>
          {r.recommendations.map((s, i) => (
            <li key={i}>{s}</li>
          ))}
        </ul>
        <a
          href={"https://osv.dev/vulnerability/" + encodeURIComponent(a.id)}
          target="_blank"
          rel="noreferrer"
        >
          View advisory on OSV ↗
        </a>
      </div>
    </details>
  );
}
export default function Report({ data }) {
  const [tab, setTab] = useState("Findings"),
    [level, setLevel] = useState("All severities"),
    [query, setQuery] = useState("");
  const {
    assessment: { ranked, diagnostics, incompleteLookups },
    dependencies,
  } = data;
  const count = (c) =>
    ranked.filter((r) => r.finding.classification === c).length;
  const filtered = ranked.filter(
    (r) =>
      (level === "All severities" || level === severity(r)) &&
      [
        r.advisory.id,
        r.advisory.summary,
        ...r.advisory.cves,
        r.finding.key.target.name,
      ]
        .join(" ")
        .toLowerCase()
        .includes(query.trim().toLowerCase()),
  );
  return (
    <>
      {data.partial && (
        <details className="notice">
          <summary>
            <TriangleAlert />
            Partial coverage · Review analysis gaps
            <ChevronDown />
          </summary>
          {incompleteLookups.map((l, i) => (
            <p key={i}>
              {l.target.name} {l.target.version} · {l.status}
            </p>
          ))}
          {diagnostics.map((s, i) => (
            <p key={i}>{s}</p>
          ))}
          {ranked
            .filter((r) => r.finding.gaps.length)
            .map((r, i) => (
              <p key={i}>
                {r.advisory.id} · {r.finding.gaps.join(", ")}
              </p>
            ))}
        </details>
      )}
      <div className="stats">
        {[
          [Package, "Dependencies", dependencies.nodes.length - 1],
          [ShieldAlert, "Findings", ranked.length],
          [Route, "Reachable", count("REACHABLE")],
          [CircleHelp, "Unknown reachability", count("UNKNOWN")],
        ].map(([Icon, name, value]) => (
          <div className="panel" key={name}>
            <Icon />
            {name}
            <b>{value}</b>
          </div>
        ))}
      </div>
      {data.policy && (
        <details className="panel policy">
          <summary>
            <span className={data.policy.passed ? "COMPLETED" : "FAILED"}>
              {data.policy.passed ? "Policy passed" : "Policy failed"}
            </span>
            {data.comparison
              ? data.comparison.changes.length + " dependency changes"
              : "First scan"}
            <ChevronDown />
          </summary>
          <p>
            Fail at risk {data.policy.rules.failAtScore} or above
            {data.policy.rules.failReachable && " · Fail on reachable findings"}
            {data.policy.rules.failPartial && " · Fail on partial coverage"}
          </p>
          {data.policy.violations.map((reason, i) => (
            <p key={i}>{reason}</p>
          ))}
          <p>
            {data.reusedSources
              ? "Reused unchanged source graph"
              : "Source graph not reused"}
          </p>
          {data.comparison && (
            <>
              <a
                href={"/api/v1/scans/" + data.comparison.baseline + "/report"}
                download
              >
                Baseline report · {data.comparison.baseline.slice(0, 8)}
              </a>
              {data.comparison.changes.map((change) => (
                <p key={change.artifact}>
                  <b>{change.artifact}</b> · {change.before ?? "Added"} →{" "}
                  {change.after ?? "Removed"}
                </p>
              ))}
            </>
          )}
        </details>
      )}
      <section className="panel">
        <nav>
          {["Findings", "Dependency graph"].map((n) => (
            <button
              key={n}
              className={tab === n ? "active" : ""}
              onClick={() => setTab(n)}
            >
              {n === "Findings" ? <ShieldAlert /> : <Network />}
              {n}
            </button>
          ))}
        </nav>
        {tab === "Dependency graph" ? (
          <Graph graph={dependencies} />
        ) : (
          <>
            <div className="filters">
              <label>
                <Search />
                <input
                  type="search"
                  aria-label="Search findings"
                  value={query}
                  onChange={(e) => setQuery(e.target.value)}
                  placeholder="Search advisory, CVE or package"
                />
              </label>
              <select
                aria-label="Severity"
                value={level}
                onChange={(e) => setLevel(e.target.value)}
              >
                <option>All severities</option>
                {levels.map((l) => (
                  <option key={l} value={l}>
                    {l} ({ranked.filter((r) => severity(r) === l).length})
                  </option>
                ))}
              </select>
            </div>
            {filtered.length ? (
              <>
                <div className="head">
                  <div>Advisory / package</div>
                  <div>Severity</div>
                  <div>Reachability</div>
                  <div>Risk</div>
                </div>
                {filtered.map((r) => (
                  <Finding key={JSON.stringify(r.finding.key)} risk={r} />
                ))}
              </>
            ) : (
              <div className="blank">
                <ShieldAlert />
                <h3>
                  {ranked.length
                    ? "No matching findings"
                    : "No findings returned"}
                </h3>
                <p>
                  {ranked.length
                    ? "Try another severity or search term."
                    : "Review scan coverage before drawing conclusions."}
                </p>
              </div>
            )}
          </>
        )}
      </section>
    </>
  );
}
