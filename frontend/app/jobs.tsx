import { useEffect, useState } from "react";
import Link from "next/link";
import { api } from "./api";
import { Form, type Data } from "./forms";
import { useRouter } from "next/navigation";

const stages = [
  "SAVED",
  "PREPARING",
  "APPLIED",
  "SCREENING",
  "INTERVIEWING",
  "OFFER",
  "REJECTED",
  "WITHDRAWN",
];
type Match = {
  score: number;
  known: number;
  criteria: { label: string; weight: number; matched: boolean | null }[];
};
type Row = {
  id: string;
  title: string;
  company: string;
  stage: string;
  availability: string;
  archived: boolean;
  match: Match;
  action: string;
  followUp: string;
};
type Detail = {
  id: string;
  name: string;
  company: string;
  version: number;
  source: string;
  posting: Data;
  archived: boolean;
  availability: string;
  first_seen: string;
  last_seen: string;
  synced: string;
  match: Match;
  contacts: string[];
  history: {
    stage: string;
    previous: string;
    recorded: string;
    version: number;
  }[];
  application: null | {
    stage: string;
    version: number;
    applied: string;
    method: string;
    notes: string;
    action: string;
    follow_up: string;
  };
};
export function useRecord<T>(path: string): { data?: T; error?: string } {
  const [state, set] = useState<{ key: string; data?: T; error?: string }>();
  useEffect(() => {
    let active = true;
    api(path)
      .then((data) => {
        if (active) set({ key: path, data });
      })
      .catch((e) => {
        if (active) set({ key: path, error: e.message });
      });
    return () => {
      active = false;
    };
  }, [path]);
  return state?.key === path ? state : {};
}
export function Pending({ error }: { error?: string }) {
  return <p role={error ? "alert" : "status"}>{error || "Loading…"}</p>;
}
export function Pager({
  page,
  turn,
  more,
}: {
  page: number;
  turn: (n: number) => void;
  more: boolean;
}) {
  return (
    <div className="pager">
      <button className="quiet" disabled={!page} onClick={() => turn(page - 1)}>
        Previous
      </button>{" "}
      Page {page + 1}{" "}
      <button className="quiet" disabled={!more} onClick={() => turn(page + 1)}>
        Next
      </button>
    </div>
  );
}
export function Overview() {
  const summary = useRecord<{ jobs: number; tracked: number }>("jobs/summary");
  const actions = useRecord<Row[]>("jobs?pipeline=true&size=5");
  if (!summary.data || !actions.data)
    return <Pending error={summary.error || actions.error} />;
  const due = actions.data.filter((j) => j.followUp);
  return (
    <section className="panel">
      <Link href="/discover">{summary.data.jobs} active opportunities</Link> ·{" "}
      <Link href="/applications">
        {summary.data.tracked} tracked applications
      </Link>
      <h2>Upcoming actions</h2>
      {due.length
        ? due.map((j) => (
            <Link className="row" key={j.id} href={"/jobs/" + j.id}>
              {j.followUp} · {j.title} · {j.action || "Follow up"}
            </Link>
          ))
        : "No follow-ups scheduled."}
    </section>
  );
}
export function Board({ endpoint }: { endpoint: string }) {
  const { data, error } = useRecord<{
    state?: string;
    token: string;
    attempted: string;
  }>(endpoint + "/board");
  const [creating, toggle] = useState(false),
    [failure, fail] = useState("");
  const router = useRouter();
  async function save(token?: string) {
    try {
      if (token)
        await api(endpoint + "/board", "PUT", { source: "GREENHOUSE", token });
      else await api(endpoint + "/board/refresh", "POST");
      location.reload();
    } catch (e) {
      fail((e as Error).message);
    }
  }
  return (
    <section>
      <button onClick={() => toggle(!creating)}>
        {creating ? "Cancel opportunity" : "+ Add opportunity"}
      </button>
      {creating && (
        <Form
          kind="job"
          label="Save opportunity"
          submit={async (d) =>
            router.push(
              "/jobs/" +
                (await api(
                  "jobs?company=" + endpoint.split("/")[1],
                  "POST",
                  d,
                )),
            )
          }
        />
      )}
      <details className="panel">
        <summary>Career board · Greenhouse</summary>
        <p>
          Live discovery is disabled pending usage approval. Refresh checks
          availability only. No provider request is sent.
        </p>
        {!data ? (
          <Pending error={error} />
        ) : data.state ? (
          <>
            <p>
              {data.token} · {data.state} ·{" "}
              {data.attempted
                ? new Date(data.attempted).toLocaleString()
                : "Never checked"}
            </p>
            <button onClick={() => save()}>Refresh board</button>
          </>
        ) : (
          <form
            onSubmit={(e) => {
              e.preventDefault();
              save(String(new FormData(e.currentTarget).get("board")));
            }}
          >
            <label>
              Greenhouse board identifier
              <input name="board" required pattern="[A-Za-z0-9_\\-]{1,80}" />
            </label>
            <p>One board per company. Check the identifier before saving.</p>
            <button>Associate board</button>
          </form>
        )}
        {failure && <p role="alert">{failure}</p>}
      </details>
    </section>
  );
}
export function JobPage({ path }: { path: string }) {
  return path.startsWith("/jobs/") ? (
    <Job id={path.slice(6)} />
  ) : (
    <List pipeline={path === "/applications"} />
  );
}
function List({ pipeline }: { pipeline: boolean }) {
  const [page, turn] = useState(0),
    [filters, change] = useState("");
  const { data, error } = useRecord<Row[]>(
    "jobs?page=" + page + "&pipeline=" + pipeline + "&" + filters,
  );
  return (
    <>
      {!pipeline && (
        <p>
          Live board discovery is disabled.{" "}
          <Link href="/companies">Open a saved company</Link> to add an
          opportunity manually.
        </p>
      )}
      <form
        className="panel"
        onSubmit={(e) => {
          e.preventDefault();
          const f = new FormData(e.currentTarget);
          turn(0);
          change(
            new URLSearchParams({
              q: String(f.get("q")),
              stage: String(f.get("stage")),
              availability: String(f.get("availability")),
              archived: String(f.has("archived")),
            }).toString(),
          );
        }}
      >
        <label>
          Search opportunities
          <input
            name="q"
            maxLength={150}
            placeholder="Title, company, technology or location"
          />
        </label>
        <div className="grid">
          <label>
            Application stage
            <select name="stage">
              <option value="">All stages</option>
              {stages.map((s) => (
                <option key={s}>{s}</option>
              ))}
            </select>
          </label>
          <label>
            Availability
            <select name="availability">
              <option value="">All postings</option>
              {["UNKNOWN", "OPEN", "CLOSED"].map((s) => (
                <option key={s}>{s}</option>
              ))}
            </select>
          </label>
        </div>
        {!pipeline && (
          <label className="checkbox">
            <input type="checkbox" name="archived" />
            Archived only
          </label>
        )}
        <button>Apply filters</button>
      </form>
      {data ? (
        <>
          <section className="panel">
            {!data.length
              ? "No matching opportunities."
              : data.map((j) => (
                  <Link className="row" href={"/jobs/" + j.id} key={j.id}>
                    <span>
                      {j.title} · {j.company}
                      <em>
                        {j.stage || "Untracked"} · {j.availability}
                        {j.archived ? " · Archived" : ""} {j.followUp}{" "}
                        {j.action}
                      </em>
                    </span>
                    <small>
                      {j.match.score} points · {j.match.known} assessed
                    </small>
                  </Link>
                ))}
          </section>
          <Pager page={page} turn={turn} more={data.length === 20} />
        </>
      ) : (
        <Pending error={error} />
      )}
    </>
  );
}
function Job({ id }: { id: string }) {
  const { data, error } = useRecord<Detail>("jobs/" + id);
  return data ? <Details job={data} /> : <Pending error={error} />;
}
function Details({ job: j }: { job: Detail }) {
  const contacts = useRecord<{ id: string; name: string; blocked: boolean }[]>(
    "companies/" + j.company + "/contacts",
  );
  const [error, fail] = useState(""),
    [busy, wait] = useState(false);
  const url = "jobs/" + j.id,
    a = j.application;
  async function write(route: string, data: object, version: number) {
    wait(true);
    try {
      await api(route, "PUT", data, version);
      location.reload();
    } catch (e) {
      fail((e as Error).message);
      wait(false);
    }
  }
  return (
    <>
      <h2>{j.posting.title}</h2>
      <Link href={"/companies/" + j.company}>
        {j.name} · Company and contacts
      </Link>
      <p>
        {j.source} · {j.availability} {j.archived ? "· Archived" : ""}
      </p>
      <button
        className="quiet"
        disabled={busy}
        onClick={() =>
          write(url + "/archive?archived=" + !j.archived, {}, j.version)
        }
      >
        {j.archived ? "Restore" : "Archive"} opportunity
      </button>
      <section className="panel">
        <h2>Preference alignment · {j.match.score}/100</h2>
        <p>
          {j.match.known} points assessed. Unknowns earn no points. Remote work
          does not establish geographic eligibility. This measures stated
          preferences only.
        </p>
        {j.match.criteria.map((c) => (
          <div className="row" key={c.label}>
            {c.label} ({c.weight})
            <span>
              {c.matched === null
                ? "Unknown"
                : c.matched
                  ? "Match"
                  : "Mismatch"}
            </span>
          </div>
        ))}
      </section>
      <details className="panel">
        <summary>Posting details and source</summary>
        {Object.entries(j.posting)
          .filter(([k, v]) => v != null && k !== "availability")
          .map(([k, v]) => (
            <p key={k}>
              {k} · {String(v)}
            </p>
          ))}
        <p>
          First seen {j.first_seen} · Last seen {j.last_seen} · Last sync{" "}
          {j.synced || "Never"}
        </p>
        {j.source === "MANUAL" && (
          <Form
            kind="job"
            value={j.posting}
            label="Update opportunity"
            submit={async (d) => {
              await api(url, "PUT", d, j.version);
              location.reload();
            }}
          />
        )}
      </details>
      <h2>Application</h2>
      {error && <p role="alert">{error}</p>}
      {!a ? (
        <button
          disabled={busy}
          onClick={() =>
            write(url + "/application", { stage: "SAVED", contacts: [] }, 0)
          }
        >
          Save to pipeline
        </button>
      ) : (
        <form
          className="panel"
          onSubmit={(e) => {
            e.preventDefault();
            const f = new FormData(e.currentTarget);
            write(
              url + "/application",
              {
                ...Object.fromEntries([...f].map(([k, v]) => [k, v || null])),
                contacts: f.getAll("contacts"),
              },
              a.version,
            );
          }}
        >
          <label>
            Stage
            <select name="stage" defaultValue={a.stage}>
              {stages.map((s) => (
                <option key={s}>{s}</option>
              ))}
            </select>
          </label>
          <div className="grid">
            <label>
              Application date
              <input
                type="date"
                name="applied"
                defaultValue={a.applied || ""}
              />
            </label>
            <label>
              Method
              <input
                name="method"
                maxLength={150}
                defaultValue={a.method || ""}
              />
            </label>
            <label>
              Next action
              <input
                name="action"
                maxLength={500}
                defaultValue={a.action || ""}
              />
            </label>
            <label>
              Follow-up date
              <input
                type="date"
                name="followUp"
                defaultValue={a.follow_up || ""}
              />
            </label>
          </div>
          <label>
            Application notes
            <textarea
              name="notes"
              maxLength={4000}
              defaultValue={a.notes || ""}
            />
          </label>
          <fieldset>
            <legend>Related contacts</legend>
            {!contacts.data ? (
              <Pending error={contacts.error} />
            ) : contacts.data.length ? (
              contacts.data.map((c) => (
                <label className="checkbox" key={c.id}>
                  <input
                    type="checkbox"
                    name="contacts"
                    value={c.id}
                    defaultChecked={j.contacts.includes(c.id)}
                  />
                  {c.name}
                  {c.blocked ? " · Do not contact" : ""}
                </label>
              ))
            ) : (
              "No contacts saved."
            )}
          </fieldset>
          <footer>
            <button disabled={busy || !contacts.data}>
              Update application
            </button>
          </footer>
        </form>
      )}
      <h2>Stage history</h2>
      {j.history.length
        ? j.history.map((h) => (
            <p key={h.version}>
              {h.previous || "Started"} → {h.stage} ·{" "}
              {new Date(h.recorded).toLocaleString()}
            </p>
          ))
        : "No stage changes yet."}
    </>
  );
}
