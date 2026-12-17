import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { api } from "./api";
import { roles } from "./forms";
import { useRecord, Pending } from "./jobs";

type Contact = {
  id: string;
  company: string;
  employer: string;
  name: string;
  role: string;
  preference: string;
  verification: string;
  blocked: boolean;
  source: string;
  observed: string;
  provenance: string;
  email: string;
  linkedin: string;
  evidence: string;
  relevance: string;
  title: string;
};
type Row = {
  id: string;
  employer: string;
  person: string;
  subject: string;
  status: string;
  channel: string;
  review: string;
  archived: boolean;
  due: string;
};
type Snapshot = Row & {
  version: number;
  event: string;
  updated_at: string;
  body: string;
  context: string;
  recipient: string;
  next_follow_up: string;
  response: string;
};
type Detail = Snapshot & {
  company: string;
  job: string;
  opening: string;
  stage: string;
  blocked: boolean;
  verification: string;
  role: string;
  preference: string;
  history: Snapshot[];
};

const friendly = (value: string) => value?.replaceAll("_", " ");
const today = () =>
  new Date(Date.now() - new Date().getTimezoneOffset() * 60000)
    .toISOString()
    .slice(0, 10);
export function Directory() {
  const { data, error } = useRecord<Contact[]>("outreach/contacts");
  const [role, filter] = useState(""),
    [query, search] = useState("");
  if (!data) return <Pending error={error} />;
  const contacts = data.filter(
    (c) =>
      (!role || c.role === role) &&
      [c.name, c.employer, c.title]
        .join(" ")
        .toLowerCase()
        .includes(query.toLowerCase()),
  );
  return (
    <>
      <p>
        Manage contacts from <Link href="/companies">their saved company</Link>.
        All entries are manual. No mailbox verification service is connected.
      </p>
      <p>
        Marking a contact “Do not contact” keeps a protected suppression record
        for their work email and profile so removing and re-adding the record
        cannot bypass the block. A contact name alone is never used to match a
        suppression. Removing a contact removes its details and archives linked
        conversations; deleting your account removes its suppression records.
      </p>
      <div className="grid">
        <label>
          Search contacts
          <input
            type="search"
            value={query}
            onChange={(e) => search(e.target.value)}
          />
        </label>
        <label>
          Filter role
          <select value={role} onChange={(e) => filter(e.target.value)}>
            <option value="">All roles</option>
            {roles.map((r) => (
              <option key={r} value={r}>
                {friendly(r)}
              </option>
            ))}
          </select>
        </label>
      </div>
      {!contacts.length && <p>No matching contacts.</p>}
      {contacts.map((c) => (
        <article key={c.id}>
          <header>
            <h2>{c.name}</h2>
            <Link href={"/companies/" + c.company}>{c.employer} →</Link>
          </header>
          <small>
            {friendly(c.role)} · {c.title}
          </small>
          <p>
            {c.email || "No email"} · {c.verification} · Preference{" "}
            {c.preference}
          </p>
          <p>{c.linkedin}</p>
          <p>{c.relevance}</p>
          <em>
            {c.provenance} · {c.source} ·{" "}
            {c.observed || "Observation date unknown"}
          </em>
          <p>{c.evidence}</p>
          {c.blocked ? (
            <strong>Do not contact</strong>
          ) : (
            <Start
              contact={c.id}
              company={c.company}
              preference={c.preference}
              invalid={c.verification === "INVALID"}
            />
          )}
        </article>
      ))}
    </>
  );
}

type Target = {
  contact: string;
  company: string;
  preference: string;
  invalid: boolean;
};
export function Start(props: Target) {
  const [open, toggle] = useState(false);
  return (
    <div>
      <button
        className="quiet"
        aria-expanded={open}
        onClick={() => toggle(!open)}
      >
        {open ? "Cancel draft" : "New outreach"}
      </button>
      {open && <Setup {...props} />}
    </div>
  );
}
function Setup({ company, contact, preference, invalid }: Target) {
  const router = useRouter();
  const { data, error } = useRecord<
    { id: string; title: string; stage: string }[]
  >("outreach/options/" + company);
  const [message, fail] = useState(""),
    [busy, wait] = useState(false);
  const channels = ["EMAIL", "LINKEDIN"].filter(
    (c) =>
      (preference === "UNKNOWN" || preference === c) &&
      !(invalid && c === "EMAIL"),
  );
  if (!channels.length)
    return (
      <p>Review this contact’s preferences and address before drafting.</p>
    );
  if (!data) return <Pending error={error} />;
  return (
    <form
      onSubmit={async (e) => {
        e.preventDefault();
        const f = new FormData(e.currentTarget);
        wait(true);
        try {
          const id = await api("outreach", "POST", {
            company,
            contact,
            channel: f.get("channel"),
            job: f.get("job") || null,
            template: f.get("template"),
            context: f.get("context"),
          });
          router.push("/outreach/" + id);
        } catch (e) {
          fail((e as Error).message);
          wait(false);
        }
      }}
    >
      <div className="grid">
        <label>
          Channel
          <select name="channel">
            {channels.map((c) => (
              <option key={c}>{c}</option>
            ))}
          </select>
        </label>
        <label>
          Opportunity or application
          <select name="job">
            <option value="">No opportunity</option>
            {data.map((j) => (
              <option key={j.id} value={j.id}>
                {j.title}
                {j.stage ? " · " + j.stage : ""}
              </option>
            ))}
          </select>
        </label>
      </div>
      <label>
        Template
        <select name="template">
          <option value="MANAGER">Engineering manager introduction</option>
          <option value="RECRUITER">Recruiter introduction</option>
          <option value="OPPORTUNITY">Specific job opportunity</option>
          <option value="INQUIRY">Company inquiry</option>
        </select>
      </label>
      <label>
        Personalization to include
        <textarea name="context" maxLength={2000} />
      </label>
      {message && <p role="alert">{message}</p>}
      <button disabled={busy}>Generate draft</button>
    </form>
  );
}

export function Threads({ due = false }: { due?: boolean }) {
  const { data, error } = useRecord<Row[]>("outreach");
  const [archive, toggle] = useState(false);
  if (!data) return <Pending error={error} />;
  const rows = data.filter((r) => r.archived === archive && (!due || r.due));
  return (
    <section className="panel">
      {due ? (
        <h2>Outreach follow-ups</h2>
      ) : (
        <>
          <Link href="/contacts">Choose a contact →</Link>
          <label className="checkbox">
            <input
              type="checkbox"
              checked={archive}
              onChange={(e) => toggle(e.target.checked)}
            />
            Archived only
          </label>
        </>
      )}
      {!rows.length && (
        <p>{due ? "No follow-ups scheduled." : "No conversations here yet."}</p>
      )}
      {rows.map((r) => (
        <Link key={r.id} href={"/outreach/" + r.id} className="row">
          <span>
            {r.person || "Removed contact"} · {r.employer}
            <em>{r.subject}</em>
          </span>
          <span>
            {friendly(r.status)} · {r.review}
            {r.due && (
              <em className={r.due < today() ? "late" : ""}>
                {r.due < today()
                  ? "Overdue"
                  : r.due === today()
                    ? "Due today"
                    : "Follow up"}{" "}
                · {r.due}
              </em>
            )}
          </span>
        </Link>
      ))}
    </section>
  );
}

export function Conversation({ endpoint }: { endpoint: string }) {
  const { data, error } = useRecord<Detail>(endpoint);
  return data ? (
    <Thread initial={data} endpoint={endpoint} />
  ) : (
    <Pending error={error} />
  );
}

function Thread({ initial, endpoint }: { initial: Detail; endpoint: string }) {
  const [d, set] = useState(initial);
  const [subject, title] = useState(d.subject),
    [body, write] = useState(d.body),
    [context, note] = useState(d.context || "");
  const [response, reply] = useState(""),
    [next, schedule] = useState(d.next_follow_up || "");
  const [error, fail] = useState(""),
    [busy, wait] = useState(false),
    [notice, say] = useState("");
  const dirty =
    subject !== d.subject || body !== d.body || context !== (d.context || "");
  const ended = d.archived || ["DECLINED", "CLOSED"].includes(d.status);
  const contacted = d.status !== "NOT_CONTACTED";
  const restricted =
    d.blocked ||
    (d.preference !== "UNKNOWN" && d.preference !== d.channel) ||
    (d.channel === "EMAIL" && d.verification === "INVALID");
  const editable =
    !ended && !restricted && ["APPROVED", "DRAFT"].includes(d.review);
  const recorded =
    d.history.find((h) => ["CONTACTED", "EXPORT"].includes(h.event))?.event ===
    "CONTACTED";
  async function act(
    action: string,
    values: object = {},
    copy?: "subject" | "body",
  ) {
    if (busy) return;
    wait(true);
    fail("");
    say("");
    try {
      const result = await api(
        endpoint,
        "POST",
        { action, ...values },
        d.version,
      );
      if (action === "ARCHIVE") {
        location.replace("/outreach");
        return;
      }
      let copied = false;
      if (action === "EXPORT" && !copy) download(result.subject, result.body);
      if (copy) {
        try {
          await navigator.clipboard.writeText(result[copy]);
          copied = true;
        } catch {
          copied = false;
        }
      }
      const updated: Detail = await api(endpoint);
      set(updated);
      title(updated.subject);
      write(updated.body);
      note(updated.context || "");
      schedule(updated.next_follow_up || "");
      reply("");
      say(
        copy
          ? copied
            ? "Copied. No communication recorded."
            : "Clipboard unavailable. Use Download text."
          : "Saved.",
      );
    } catch (e) {
      fail((e as Error).message);
    } finally {
      wait(false);
    }
  }
  function download(exportSubject: string, exportBody: string) {
    const link = document.createElement("a");
    link.href = URL.createObjectURL(
      new Blob([exportSubject + "\n\n" + exportBody], { type: "text/plain" }),
    );
    link.download = "outreach.txt";
    link.click();
    setTimeout(() => URL.revokeObjectURL(link.href), 1000);
  }
  return (
    <>
      <section className="panel">
        <small>
          {friendly(d.status)} · {dirty ? "UNSAVED" : d.review}
        </small>
        <h2>{d.person || "Removed contact"}</h2>
        <Link href={"/companies/" + d.company}>{d.employer}</Link> ·{" "}
        {friendly(d.role)}{" "}
        {d.job && (
          <p>
            <Link href={"/jobs/" + d.job}>
              {d.opening} · {d.stage || "Opportunity"}
            </Link>
          </p>
        )}
        <p>
          {d.channel} ·{" "}
          {d.recipient ||
            "Add a recipient on the company page before approval."}{" "}
          {d.channel === "EMAIL" && d.verification}
        </p>
        {restricted && (
          <p role="alert">
            Contact blocked, removed or unavailable on this channel.
          </p>
        )}
        <p>
          This workspace never sends messages. Check the recipient, facts and
          signature yourself.
        </p>
      </section>
      <div role="status">{notice}</div>
      {error && <p role="alert">{error}</p>}
      <fieldset disabled={busy} className="panel">
        <legend>Message review</legend>
        {editable && (
          <>
            <label>
              Personalization notes
              <textarea
                value={context}
                maxLength={2000}
                onChange={(e) => note(e.target.value)}
              />
            </label>
            <em>Editing notes does not rewrite the message.</em>
            <label>
              Subject
              <input
                maxLength={200}
                value={subject}
                onChange={(e) => title(e.target.value)}
              />
            </label>
            <label>
              Message
              <textarea
                className="composer"
                maxLength={8000}
                value={body}
                onChange={(e) => write(e.target.value)}
              />
            </label>
            <button
              disabled={!dirty || !subject.trim() || !body.trim()}
              onClick={() => act("EDIT", { subject, body, context })}
            >
              Save draft
            </button>
          </>
        )}
        <h3>Preview</h3>
        <strong>{subject}</strong>
        <p className="letter">{body}</p>
        {!ended && !restricted && !dirty && (
          <>
            {d.review === "DRAFT" && (
              <button disabled={!d.recipient} onClick={() => act("APPROVE")}>
                Approve draft
              </button>
            )}
            {editable && (
              <button className="quiet" onClick={() => act("DISCARD")}>
                Discard draft
              </button>
            )}
            {["APPROVED", "EXPORTED"].includes(d.review) && (
              <>
                <button
                  className="quiet"
                  onClick={() => act("EXPORT", {}, "subject")}
                >
                  Copy subject
                </button>
                <button
                  className="quiet"
                  onClick={() => act("EXPORT", {}, "body")}
                >
                  Copy message
                </button>
                {d.review === "APPROVED" ? (
                  <button onClick={() => act("EXPORT")}>Export text</button>
                ) : (
                  <button onClick={() => act("EXPORT")}>Download text</button>
                )}
              </>
            )}
          </>
        )}
      </fieldset>
      {!ended && (
        <fieldset disabled={busy || dirty} className="panel">
          <legend>Activity outside Fieldwork</legend>
          {!restricted && (
            <>
              <label>
                Next follow-up date
                <input
                  type="date"
                  value={next}
                  onChange={(e) => schedule(e.target.value)}
                />
              </label>
              {d.review === "EXPORTED" && !recorded && (
                <button
                  onClick={() => act("CONTACTED", { next: next || null })}
                >
                  Record external contact
                </button>
              )}
              {contacted && (
                <button
                  className="quiet"
                  onClick={() => act("SCHEDULE", { next: next || null })}
                >
                  Save follow-up date
                </button>
              )}
            </>
          )}
          {contacted && (
            <>
              <label>
                Response notes
                <textarea
                  maxLength={4000}
                  value={response}
                  onChange={(e) => reply(e.target.value)}
                />
              </label>
              <button onClick={() => act("REPLIED", { response })}>
                Record reply
              </button>
              {!restricted && (
                <button
                  className="quiet"
                  onClick={() => act("INTERESTED", { response })}
                >
                  Record interest
                </button>
              )}
              <button
                className="quiet"
                onClick={() => {
                  if (
                    confirm("Permanently block this contact in your workspace?")
                  )
                    act("DECLINED", { response });
                }}
              >
                Record decline
              </button>
              {!restricted && ["EXPORTED", "DISCARDED"].includes(d.review) && (
                <button
                  onClick={() =>
                    act("FOLLOW_UP", {
                      template:
                        d.status === "CONTACTED"
                          ? "NO_RESPONSE"
                          : "CONVERSATION",
                    })
                  }
                >
                  {d.status === "CONTACTED"
                    ? "Draft follow-up after no response"
                    : "Draft follow-up after conversation"}
                </button>
              )}
            </>
          )}
          <button className="quiet" onClick={() => act("CLOSE")}>
            Close conversation
          </button>
        </fieldset>
      )}
      {!d.archived && (
        <button
          className="quiet"
          disabled={busy || dirty}
          onClick={() => act("ARCHIVE")}
        >
          Archive conversation
        </button>
      )}
      <h2>Activity and draft history</h2>
      {d.history.map((h) => (
        <details className="panel" key={h.version}>
          <summary>
            {friendly(h.event)} · {new Date(h.updated_at).toLocaleString()}
          </summary>
          <p>
            {friendly(h.status)} · {h.review} · {h.recipient}
          </p>
          <p>{h.subject}</p>
          <p className="letter">{h.body}</p>
          <p>{h.context}</p>
          <p>{h.response}</p>
          {h.next_follow_up && <p>Follow up {h.next_follow_up}</p>}
        </details>
      ))}
    </>
  );
}

export function Retire() {
  const [error, fail] = useState("");
  return (
    <details>
      <summary>Deactivate or delete account</summary>
      <p>
        Deactivation stops sign-in and keeps your data. Deletion permanently
        removes your workspace, including contact suppression records. Neither
        action can be undone here.
      </p>
      <form
        onSubmit={async (e) => {
          e.preventDefault();
          const fields = new FormData(e.currentTarget);
          if (
            !confirm(
              "Confirm " + fields.get("confirmation") + " for this account?",
            )
          )
            return;
          try {
            await api("account/retire", "POST", Object.fromEntries(fields));
            location.replace("/login");
          } catch (e) {
            fail((e as Error).message);
          }
        }}
      >
        <label>
          Current password
          <input
            type="password"
            autoComplete="current-password"
            name="password"
            required
          />
        </label>
        <label>
          Type DEACTIVATE or DELETE
          <input required pattern="DEACTIVATE|DELETE" name="confirmation" />
        </label>
        {error && <p role="alert">{error}</p>}
        <button>Confirm account action</button>
      </form>
    </details>
  );
}
