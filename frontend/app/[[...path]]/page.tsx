"use client";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { Directory, Threads, Conversation, Retire, Start } from "../outreach";
import { api } from "../api";
import { JobPage, Board, Overview, Pager } from "../jobs";
import { Form, statuses, type Data } from "../forms";

const menu: Record<string, string> = {
  "/": "Overview",
  "/companies": "Companies",
  "/contacts": "Contacts",
  "/outreach": "Outreach",
  "/discover": "Discover",
  "/applications": "Applications",
  "/profile": "Profile",
  "/preferences": "Preferences",
  "/settings": "Account",
};
type Company = {
  id: string;
  name: string;
  domain: string;
  contacts: number;
  status: string;
  location: string;
  industry: string;
};
type Model = {
  counts: { companies: number; contacts: number };
  email: string;
  companies: Company[];
  profile: Data;
  experience: Data[];
  preferences: Data;
  company?: Data;
  contacts?: Data[];
};
export default function Page() {
  const path = usePathname();
  return <Workspace key={path} path={path} />;
}
function Workspace({ path }: { path: string }) {
  const router = useRouter();
  const invite = path === "/accept",
    auth = invite || path === "/login";
  const detail = /^\/companies\/[a-f0-9-]{36}$/.test(path);
  const endpoint = path.slice(1);
  const [model, set] = useState<Model>(),
    [error, fail] = useState(""),
    [notice, say] = useState("");
  const [page, turn] = useState(0);
  const [search, find] = useState(""),
    [status, filter] = useState(""),
    [editor, edit] = useState<Data>();
  useEffect(() => {
    if (auth) return;
    let active = true;
    async function load() {
      const { email } = await api("me");
      const counts = await api("companies/counts");
      const [
        companies,
        { experience, ...profile },
        preferences,
        company,
        contacts,
      ] = await Promise.all([
        api(
          `companies?page=${page}&status=${encodeURIComponent(status)}&q=${encodeURIComponent(search)}`,
        ),
        api("profile"),
        api("preferences"),
        detail ? api(endpoint) : null,
        detail ? api(endpoint + "/contacts") : null,
      ]);
      if (active)
        set({
          counts,
          email,
          companies,
          profile,
          experience,
          preferences,
          company,
          contacts,
        });
    }
    load().catch((e) => {
      if (active) fail(e.message);
    });
    return () => {
      active = false;
    };
  }, [auth, detail, endpoint, page, search, status]);
  if (auth)
    return (
      <main className="auth">
        <strong>◩ Fieldwork</strong>
        <h1>{invite ? "Join the beta" : "Welcome back"}</h1>
        <Form
          kind={invite ? "accept" : "login"}
          label={invite ? "Create account" : "Sign in"}
          submit={async (data) => {
            if (invite) await api("accept", "POST", data);
            await api(
              "login",
              "POST",
              new URLSearchParams({
                username: String(data.email),
                password: String(data.password),
              }),
            );
            router.replace(invite ? "/onboarding" : "/");
          }}
        />
        <Link href={invite ? "/login" : "/accept"}>
          {invite ? "Sign in instead" : "Use an invitation"}
        </Link>
      </main>
    );
  if (!model)
    return (
      <main role="status">
        {error || "Loading workspace…"}{" "}
        {error && <Link href="/">Return home</Link>}
      </main>
    );
  const { profile, preferences, companies, experience, contacts, company } =
    model;
  const onboard = path === "/onboarding";
  const visible = companies;
  async function action(fn: () => Promise<void>) {
    fail("");
    try {
      await fn();
    } catch (e) {
      fail((e as Error).message);
    }
  }
  function refresh() {
    location.reload();
  }
  const title =
    menu[path] ||
    (onboard
      ? "Set up your profile"
      : detail
        ? String(company?.name)
        : path === "/companies/new"
          ? "Save a company"
          : /^\/jobs\/[a-f0-9-]{36}$/.test(path)
            ? "Opportunity"
            : /^\/outreach\/[a-f0-9-]{36}$/.test(path)
              ? "Conversation"
              : "Page unavailable");
  return (
    <div className="shell">
      <aside>
        <strong>◩ Fieldwork</strong>
        <nav>
          {Object.entries(menu).map(([url, label]) => (
            <Link
              key={url}
              aria-current={path === url ? "page" : undefined}
              href={url}
            >
              {label}
            </Link>
          ))}
        </nav>
        <button
          className="quiet"
          onClick={() =>
            action(async () => {
              await api("logout", "POST");
              location.replace("/login");
            })
          }
        >
          Sign out
        </button>
      </aside>
      <main>
        <small>PRIVATE WORKSPACE</small>
        <header>
          <h1>{title}</h1>
          {(path === "/" || path === "/companies") && (
            <Link className="button" href="/companies/new">
              + Save company
            </Link>
          )}
        </header>
        {error && <p role="alert">{error}</p>}
        <div role="status">{notice}</div>
        {path === "/contacts" && <Directory />}
        {path === "/outreach" && <Threads />}
        {/^\/outreach\/[a-f0-9-]{36}$/.test(path) && (
          <Conversation endpoint={endpoint} />
        )}

        {(/^\/jobs\/[a-f0-9-]{36}$/.test(path) ||
          path === "/discover" ||
          path === "/applications") && <JobPage path={path} />}
        {path === "/companies" && (
          <Pager page={page} turn={turn} more={companies.length === 20} />
        )}
        {detail && <Board endpoint={endpoint} />}

        {path === "/" && (
          <>
            <section className="grid">
              <article>
                Saved companies<b>{model.counts.companies}</b>
              </article>
              <article>
                Contacts<b>{model.counts.contacts}</b>
              </article>
            </section>
            {!profile.firstName ? (
              <Link href="/onboarding">Complete your profile →</Link>
            ) : !preferences.titles ? (
              <Link href="/preferences">Choose your target roles →</Link>
            ) : (
              <p>Looking for {preferences.titles}</p>
            )}
            <Threads due />
            <Overview />
            <h2>Recently updated</h2>
          </>
        )}
        {path === "/companies" && (
          <div className="grid">
            <input
              type="search"
              aria-label="Search companies"
              placeholder="Search name, industry, domain or location"
              value={search}
              onChange={(e) => {
                turn(0);
                find(e.target.value);
              }}
            />
            <select
              aria-label="Filter status"
              value={status}
              onChange={(e) => {
                turn(0);
                filter(e.target.value);
              }}
            >
              <option value="">All statuses</option>
              {statuses.map((s) => (
                <option key={s}>{s}</option>
              ))}
            </select>
          </div>
        )}
        {(path === "/" || path === "/companies") && (
          <section className="panel">
            {!visible.length
              ? "No companies here yet. Save a company or adjust your filters."
              : visible.slice(0, path === "/" ? 5 : undefined).map((c) => (
                  <Link className="row" key={c.id} href={"/companies/" + c.id}>
                    <span>
                      {c.name}
                      <em>{c.domain}</em>
                    </span>
                    <small>{c.status.replaceAll("_", " ")}</small>
                  </Link>
                ))}
          </section>
        )}
        {(onboard || path === "/profile") && (
          <>
            <p>Use HTTPS links. For current roles, leave the end date empty.</p>
            <Form
              kind="profile"
              value={profile}
              roles={experience}
              label={onboard ? "Continue to preferences" : "Save profile"}
              submit={async (data, roles) => {
                await api(
                  "profile",
                  "PUT",
                  { ...data, experience: roles },
                  profile.version ?? 0,
                );
                set({
                  ...model,
                  profile: {
                    ...data,
                    version: Number(profile.version ?? 0) + 1,
                  },
                  experience: roles,
                });
                if (onboard) router.push("/preferences");
                else say("Profile saved.");
              }}
            />
          </>
        )}
        {path === "/preferences" && (
          <>
            <p>
              Separate multiple choices with commas. Provide currency and annual
              compensation together.
            </p>
            <Form
              kind="preferences"
              value={preferences}
              label="Save preferences"
              submit={async (data) => {
                await api("preferences", "PUT", data, preferences.version ?? 0);
                set({
                  ...model,
                  preferences: {
                    ...data,
                    version: Number(preferences.version ?? 0) + 1,
                  },
                });
                say("Preferences saved.");
              }}
            />
          </>
        )}
        {path === "/settings" && (
          <section className="panel">
            <h2>Account details</h2>
            <p>{model.email}</p>
            <p>
              Private beta · Session expires after 30 minutes of inactivity.
            </p>
            <Link href="/profile">Manage professional details</Link>
            <Retire />
          </section>
        )}
        {(detail || path === "/companies/new") && (
          <>
            {company && (
              <button
                className="quiet"
                onClick={() =>
                  action(async () => {
                    const data = { ...company };
                    delete data.id;
                    delete data.version;
                    await api(
                      endpoint,
                      "PUT",
                      {
                        ...data,
                        status:
                          company.status === "ARCHIVED"
                            ? "DISCOVERED"
                            : "ARCHIVED",
                      },
                      company.version,
                    );
                    refresh();
                  })
                }
              >
                {company.status === "ARCHIVED"
                  ? "Restore company"
                  : "Archive company"}
              </button>
            )}
            <Form
              kind="company"
              value={company ?? {}}
              label={detail ? "Update company" : "Save company"}
              submit={async (data) => {
                if (detail) {
                  await api(endpoint, "PUT", data, company?.version);
                  refresh();
                } else
                  router.push(
                    "/companies/" + (await api("companies", "POST", data)),
                  );
              }}
            />
            {detail && (
              <>
                <header>
                  <h2>Contacts</h2>
                  <button onClick={() => edit({})}>+ Add contact</button>
                </header>
                {editor && (
                  <>
                    <Form
                      kind="contact"
                      value={editor}
                      key={String(editor.id)}
                      label="Save contact"
                      submit={async (data) => {
                        await api(
                          endpoint +
                            "/contacts" +
                            (editor.id ? "/" + editor.id : ""),
                          editor.id ? "PUT" : "POST",
                          data,
                          editor.version,
                        );
                        refresh();
                      }}
                    />
                    <button className="quiet" onClick={() => edit(undefined)}>
                      Cancel
                    </button>
                  </>
                )}
                {!contacts?.length && !editor && <p>No contacts saved.</p>}
                {contacts?.map((c) => (
                  <article key={String(c.id)}>
                    <h3>{c.name}</h3>
                    {c.title} · {c.email} · {c.verification}
                    <em>
                      {String(c.role).replaceAll("_", " ")} · {c.provenance} ·{" "}
                      {c.source}
                    </em>
                    {!c.blocked && (
                      <Start
                        company={endpoint.split("/")[1]}
                        contact={String(c.id)}
                        preference={String(c.preference)}
                        invalid={c.verification === "INVALID"}
                      />
                    )}
                    {c.blocked ? " · Do not contact" : ""}
                    <p>{c.notes}</p>
                    <button className="quiet" onClick={() => edit(c)}>
                      Edit contact
                    </button>
                    <button
                      className="quiet"
                      onClick={() =>
                        action(async () => {
                          if (
                            confirm(
                              "Remove this contact? Conversation history and suppression records will remain.",
                            )
                          ) {
                            await api(
                              endpoint + "/contacts/" + c.id,
                              "DELETE",
                              undefined,
                              c.version,
                            );
                            refresh();
                          }
                        })
                      }
                    >
                      Remove
                    </button>
                  </article>
                ))}
              </>
            )}
          </>
        )}
      </main>
    </div>
  );
}
