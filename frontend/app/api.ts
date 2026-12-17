export async function api(
  path: string,
  method = "GET",
  data?: object,
  version?: unknown,
) {
  const headers = new Headers();
  if (version != null) headers.set("X-Version", String(version));
  if (method !== "GET") {
    const r = await fetch("/api/csrf", { cache: "no-store" });
    if (!r.ok) throw Error("Refresh the page and try again.");
    headers.set("X-CSRF-TOKEN", (await r.json()).token);
    if (data && !(data instanceof URLSearchParams))
      headers.set("Content-Type", "application/json");
  }
  const r = await fetch("/api/" + path, {
    method,
    headers,
    body: data instanceof URLSearchParams ? data : JSON.stringify(data),
    cache: "no-store",
  });
  if (r.status === 401 && path !== "login") {
    location.replace("/login");
    throw Error("Session ended");
  }
  if (!r.ok)
    throw Error(
      (
        {
          400:
            path === "accept"
              ? "Check invitation, email and password. Invitations expire after 24 hours."
              : path.includes("outreach")
                ? "Check the channel, recipient, draft and associated opportunity."
                : path.includes("retire")
                  ? "Check your password and confirmation."
                  : "Check your entries, dates, links and currency.",
          401: "Invalid email or password.",
          403: "Action blocked. Check contact preferences or refresh your session.",
          404: "Record unavailable.",
          409: "Already saved or conflicting details. Check archived records.",
          412: "This record changed. Reload before editing.",
          413: "Request too large. Shorten the form.",
          429: "Too many attempts. Wait before retrying.",
        } as Record<number, string>
      )[r.status] || "Unable to complete the request. Try again.",
    );
  const text = await r.text();
  return text ? JSON.parse(text) : null;
}
