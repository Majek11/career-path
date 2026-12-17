import { useState } from "react";
export type Data = Record<string, string | number | boolean | null>;
type Field = [string, string, string?, string[]?];
export const statuses = [
  "DISCOVERED",
  "RESEARCHING",
  "INTERESTED",
  "NOT_INTERESTED",
  "ARCHIVED",
];
export const roles = [
  "OTHER",
  "RECRUITER",
  "TALENT_ACQUISITION",
  "HUMAN_RESOURCES",
  "ENGINEERING_MANAGER",
  "TECHNICAL_LEAD",
  "HEAD_OF_ENGINEERING",
  "CTO",
];
export const fields: Record<string, Field[]> = {
  job: [
    ["title", "Job title"],
    ["externalId", "External identifier"],
    ["originalUrl", "Original URL", "url"],
    ["applicationUrl", "Application URL", "url"],
    ["location", "Location"],
    ["workplace", "Workplace", "select", ["", "REMOTE", "HYBRID", "ONSITE"]],
    ["employment", "Employment type"],
    ["seniority", "Seniority"],
    ["technologies", "Technologies"],
    ["published", "Publication date", "date"],
    ["minimum", "Annual minimum", "number"],
    ["maximum", "Annual maximum", "number"],
    ["currency", "Currency (ISO code)"],
    ["availability", "Availability", "select", ["UNKNOWN", "OPEN", "CLOSED"]],
    ["description", "Job description", "textarea"],
  ],
  login: [
    ["email", "Email", "email"],
    ["password", "Password", "password"],
  ],
  accept: [
    ["token", "Invitation code"],
    ["email", "Email", "email"],
    ["password", "Password (12–128 characters)", "password"],
  ],
  profile: [
    ["firstName", "First name"],
    ["lastName", "Last name"],
    ["headline", "Professional headline"],
    ["years", "Years of experience", "number"],
    ["country", "Country"],
    ["location", "Location"],
    ["portfolio", "Portfolio URL", "url"],
    ["github", "GitHub URL", "url"],
    ["linkedin", "LinkedIn URL", "url"],
    ["skills", "Skills"],
    ["summary", "Professional summary", "textarea"],
  ],
  role: [
    ["company", "Company"],
    ["position", "Position"],
    ["started", "Start date", "date"],
    ["ended", "End date", "date"],
    ["ongoing", "Current role", "checkbox"],
    ["description", "Description", "textarea"],
  ],
  preferences: [
    ["titles", "Target titles"],
    ["industries", "Industries"],
    ["locations", "Desired locations"],
    ["mode", "Work setting", "select", ["ANY", "REMOTE", "HYBRID", "ONSITE"]],
    ["types", "Employment types"],
    ["technologies", "Technologies"],
    ["salary", "Annual compensation", "number"],
    ["currency", "Currency (ISO code)"],
    ["relocate", "Willing to relocate", "checkbox"],
  ],
  company: [
    ["name", "Company name"],
    ["website", "Website", "url"],
    ["industry", "Industry"],
    ["location", "Location"],
    ["status", "Status", "select", statuses],
    ["reason", "Why this company?", "textarea"],
    ["notes", "Research notes", "textarea"],
  ],
  contact: [
    ["name", "Full name"],
    ["title", "Professional title"],
    ["role", "Contact role", "select", roles],
    ["relevance", "Why this contact?", "textarea"],
    ["evidence", "Evidence URL", "url"],
    ["observed", "Last observed", "date"],
    ["linkedin", "LinkedIn profile URL", "url"],
    ["email", "Work email", "email"],
    ["source", "Source"],
    ["verification", "Verification", "select", ["UNVERIFIED", "INVALID"]],
    [
      "preference",
      "Contact preference",
      "select",
      ["UNKNOWN", "EMAIL", "LINKEDIN"],
    ],
    ["blocked", "Do not contact", "checkbox"],
    ["notes", "Notes", "textarea"],
  ],
};
function controls(kind: string, value: Data, prefix = "") {
  return fields[kind].map(([key, label, type = "text", options]) => {
    const required =
      (kind === "job" && key === "title") ||
      [
        "firstName",
        "lastName",
        "years",
        "company",
        "position",
        "started",
        "titles",
        "name",
        "website",
        "source",
      ].includes(key) ||
      ["login", "accept"].includes(kind);
    const props = {
      name: prefix + key,
      required,
      defaultValue: String(value[key] ?? options?.[0] ?? ""),
    };
    return (
      <label key={key} className={type}>
        {label}
        {required ? " *" : ""}
        {type === "select" ? (
          <select {...props}>
            {options?.map((x) => (
              <option key={x} value={x}>
                {x.replaceAll("_", " ") || "Unknown"}
              </option>
            ))}
          </select>
        ) : type === "textarea" ? (
          <textarea {...props} maxLength={key === "relevance" ? 1000 : 4000} />
        ) : type === "checkbox" ? (
          <input
            type="checkbox"
            name={props.name}
            defaultChecked={!!value[key]}
          />
        ) : (
          <input
            {...props}
            type={type}
            min={key === "salary" ? 1 : 0}
            max={key === "years" ? 80 : undefined}
            minLength={type === "password" ? 12 : undefined}
            maxLength={
              type === "password"
                ? 128
                : type === "email"
                  ? 254
                  : type === "url"
                    ? 500
                    : key === "currency"
                      ? 3
                      : 150
            }
            pattern={
              key === "token"
                ? "[a-f0-9]{64}"
                : type === "url" && key !== "website"
                  ? "https://.*"
                  : undefined
            }
            placeholder={type === "url" ? "https://…" : undefined}
          />
        )}
      </label>
    );
  });
}
export function Form({
  kind,
  value = {},
  roles = [],
  submit,
  label,
}: {
  kind: string;
  value?: Data;
  roles?: Data[];
  submit: (data: Data, experience: Data[]) => Promise<void>;
  label: string;
}) {
  const [items, set] = useState(roles.map((data, id) => ({ data, id })));
  const [busy, wait] = useState(false),
    [error, fail] = useState("");
  return (
    <form
      className="panel"
      onSubmit={async (e) => {
        e.preventDefault();
        if (busy) return;
        const form = new FormData(e.currentTarget);
        function read(group: string, prefix = ""): Data {
          return Object.fromEntries(
            fields[group].map(([key, , type]) => {
              const raw = String(form.get(prefix + key) ?? "");
              const v = type === "password" ? raw : raw.trim();
              return [
                key,
                type === "checkbox"
                  ? !!v
                  : !v
                    ? null
                    : type === "number"
                      ? Number(v)
                      : key === "currency"
                        ? v.toUpperCase()
                        : v,
              ];
            }),
          );
        }
        wait(true);
        fail("");
        try {
          await submit(
            read(kind),
            items.map((i) => read("role", i.id + ".")),
          );
        } catch (err) {
          fail((err as Error).message);
        } finally {
          wait(false);
        }
      }}
    >
      <div className="grid">{controls(kind, value)}</div>
      {kind === "contact" && (
        <p>
          Work addresses are unverified. Do not contact is permanent for
          matching identifiers in this account, even after removing a contact.
        </p>
      )}
      {kind === "profile" && (
        <>
          <h2>Employment</h2>
          {items.map((i) => (
            <fieldset key={i.id}>
              <legend>Role</legend>
              <div className="grid">{controls("role", i.data, i.id + ".")}</div>
              <button
                type="button"
                className="quiet"
                onClick={() => set(items.filter((j) => j !== i))}
              >
                Remove role
              </button>
            </fieldset>
          ))}
          <button
            className="quiet"
            type="button"
            onClick={() => set([...items, { data: {}, id: Date.now() }])}
          >
            + Add role
          </button>
        </>
      )}
      {error && <p role="alert">{error}</p>}
      <footer>
        <button disabled={busy}>{busy ? "Saving…" : label}</button>
      </footer>
    </form>
  );
}
