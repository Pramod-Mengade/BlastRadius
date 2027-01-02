import React, { useEffect, useState, useRef } from "react";
import { createRoot } from "react-dom/client";
import {
  Radar,
  LayoutDashboard,
  History,
  Plus,
  RefreshCw,
  X,
  Package,
  Box,
  ChevronRight,
  ScanLine,
  Download,
  AlertCircle,
} from "lucide-react";
import "@fontsource-variable/inter";
import "./style.css";
import Report from "./Report";

const base = "/api/v1/scans";
const active = (s) => ["QUEUED", "RUNNING"].includes(s.status);
const date = (s) => new Date(s.createdAt).toLocaleString();
async function api(path = "", options = {}) {
  let res;
  try {
    res = await fetch(base + path, options);
  } catch {
    throw Error("Cannot connect to the scan service.");
  }
  const data = await res.json().catch(() => null);
  if (!res.ok || !data)
    throw Error(
      {
        PROJECTS_ROOT_UNCONFIGURED:
          "Set BLASTRADIUS_PROJECTS_ROOT on the server first.",
        PROJECT_NOT_FOUND:
          "Project or pom.xml not found in the configured directory.",
        QUEUE_FULL: "Scan queue full. Try again later.",
      }[data?.code] ||
        data?.code ||
        "Scan service unavailable. Check the backend and try again.",
    );
  return data;
}

function NewScan({ close, created }) {
  const ref = useRef(null),
    [busy, setBusy] = useState(false),
    [error, setError] = useState("");
  useEffect(() => {
    ref.current.showModal();
  }, []);
  async function submit(e) {
    e.preventDefault();
    const project = new FormData(e.target).get("project");
    setBusy(true);
    try {
      created(
        await api("", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ project, allowOsv: true }),
        }),
      );
    } catch (err) {
      setError(err.message);
      setBusy(false);
    }
  }
  return (
    <dialog ref={ref} onCancel={(e) => (busy ? e.preventDefault() : close())}>
      <form onSubmit={submit}>
        <div className="row">
          <h2>New scan</h2>
          <button
            type="button"
            disabled={busy}
            onClick={close}
            aria-label="Close"
          >
            <X />
          </button>
        </div>
        <p>
          Choose a Maven project from the server’s configured projects
          directory.
        </p>
        <label>
          Project name
          <input
            required
            name="project"
            pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,99}"
            placeholder="my-service"
            maxLength={100}
          />
        </label>
        <label className="consent">
          <input type="checkbox" required />I authorize sharing dependency names
          and versions with OSV for this scan.
        </label>
        {error && <p role="alert">{error}</p>}
        <button className="primary" disabled={busy}>
          <ScanLine />
          {busy ? "Submitting…" : "Start scan"}
        </button>
      </form>
    </dialog>
  );
}

function Empty({ start }) {
  return (
    <section className="empty panel">
      <div className="orbit">
        <svg viewBox="0 0 320 160" aria-hidden="true">
          {[45, 75, 110].map((r) => (
            <circle
              key={r}
              cx="160"
              cy="80"
              r={r}
              fill="none"
              stroke="#d2cefb"
              strokeDasharray={r === 75 ? "4 5" : ""}
            />
          ))}
          {[
            [50, 80],
            [230, 53],
            [120, 17],
            [201, 143],
            [263, 118],
          ].map(([x, y]) => (
            <g key={x}>
              <path d={"M160 80 L" + x + " " + y} stroke="#aba3f1" />
              <circle
                cx={x}
                cy={y}
                r="6"
                fill="#9386ed"
                stroke="white"
                strokeWidth="2"
              />
            </g>
          ))}
        </svg>
        <Box />
      </div>
      <h2>Scan your first project</h2>
      <p>
        Explore Maven dependencies, review known vulnerabilities and trace
        reachable methods.
      </p>
      <button onClick={start} className="primary">
        <Plus />
        New scan
      </button>
    </section>
  );
}

function App() {
  const [history, setHistory] = useState(false),
    [page, setPage] = useState(0),
    [list, setList] = useState(null),
    [selected, setSelected] = useState(null),
    [report, setReport] = useState(null),
    [modal, setModal] = useState(false),
    [error, setError] = useState(""),
    [tick, refresh] = useState(0);
  const reload = () => refresh((x) => x + 1);
  useEffect(() => {
    let stale = false,
      timer;
    async function load() {
      try {
        const rows = await api("?size=10&page=" + page);
        if (stale) return;
        setList(rows);
        let scan = null;
        if (!history) {
          scan = selected
            ? rows.find((x) => x.id === selected) || (await api("/" + selected))
            : rows[0];
          if (stale) return;
          let body = null;
          if (scan && ["PARTIAL", "COMPLETED"].includes(scan.status))
            body = await api("/" + scan.id + "/report");
          if (stale) return;
          setReport(scan ? { scan, body } : null);
        }
        setError("");
        if (history ? rows.some(active) : scan && active(scan))
          timer = setTimeout(load, 2000);
      } catch (e) {
        if (!stale) setError(e.message);
      }
    }
    load();
    return () => {
      stale = true;
      clearTimeout(timer);
    };
  }, [history, page, selected, tick]);
  function navigate(isHistory, id = null) {
    setHistory(isHistory);
    setSelected(id);
    setReport(null);
    setList(null);
    setPage(0);
    setError("");
    reload();
  }
  const start = () => setModal(true);
  const scan = report?.scan;
  return (
    <>
      <header>
        <div className="wrap bar">
          <div className="brand">
            <Radar />
            BlastRadius
          </div>
          <nav>
            <button
              className={!history ? "active" : ""}
              onClick={() => navigate(false)}
            >
              <LayoutDashboard />
              Overview
            </button>
            <button
              className={history ? "active" : ""}
              onClick={() => navigate(true)}
            >
              <History />
              Scan history
            </button>
          </nav>
          <button className="primary" onClick={start}>
            <Plus />
            New scan
          </button>
        </div>
      </header>
      <main className="wrap">
        <div className="row title">
          <div>
            <div className="eyebrow">MAVEN SECURITY</div>
            <h1>
              {history ? "Scan history" : scan?.project || "Project overview"}
            </h1>
            {!history && scan && (
              <div className="meta">
                <span className={scan.status}>{scan.status}</span> {date(scan)}{" "}
                · {scan.id.slice(0, 8)}
              </div>
            )}
          </div>
          <div className="tools">
            <button onClick={reload} aria-label="Refresh">
              <RefreshCw />
            </button>
            {!history && report?.body && (
              <a
                className="button"
                href={base + "/" + scan.id + "/report"}
                download={scan.project + "-" + scan.id + ".json"}
              >
                <Download />
                JSON report
              </a>
            )}
          </div>
        </div>
        {error ? (
          <div className="notice" role="alert">
            {error}
            <button onClick={reload}>Retry</button>
          </div>
        ) : !list ? (
          <p role="status">Loading scans…</p>
        ) : history ? (
          <section className="panel">
            {list.map((s) => (
              <button
                key={s.id}
                className="history"
                onClick={() => navigate(false, s.id)}
              >
                <Package />
                <strong>{s.project}</strong>
                <small>{date(s)}</small>
                <span className={s.status}>{s.status}</span>
                <ChevronRight />
              </button>
            ))}
            {!list.length && <p>No scans on this page.</p>}
            <div className="row pagination">
              <button disabled={!page} onClick={() => setPage(page - 1)}>
                Previous
              </button>
              Page {page + 1}
              <button
                disabled={list.length < 10}
                onClick={() => setPage(page + 1)}
              >
                Next
              </button>
            </div>
          </section>
        ) : !scan ? (
          list.length ? (
            <p>Loading report…</p>
          ) : (
            <Empty start={start} />
          )
        ) : active(scan) ? (
          <section role="status" className="panel empty">
            <Radar className="spin" />
            <h2>
              {scan.status === "QUEUED"
                ? "Waiting for a worker"
                : "Scanning project"}
            </h2>
            <p>This page updates automatically.</p>
          </section>
        ) : scan.status === "FAILED" ? (
          <div className="notice">
            <AlertCircle />
            Scan failed · {scan.failure}
          </div>
        ) : (
          <Report key={scan.id} data={report.body} />
        )}
      </main>
      {modal && (
        <NewScan
          close={() => setModal(false)}
          created={(s) => {
            setModal(false);
            navigate(false, s.id);
          }}
        />
      )}
    </>
  );
}
createRoot(document.getElementById("root")).render(<App />);
