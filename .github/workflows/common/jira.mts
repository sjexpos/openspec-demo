/**
 * Minimal Jira Cloud (REST v3) client.
 */
const JIRA_BASE = process.env.JIRA_BASE?.replace(/\/$/, "");
const JIRA_USERNAME = process.env.JIRA_USERNAME;
const JIRA_API_TOKEN = process.env.JIRA_API_TOKEN;

/**
 * Read an issue 
 */
export async function getIssue(key: string) {
    const d = await jira(`/issue/${key}?fields=summary,description,reporter,labels,customfield_10205`);
    return {
        key: d.key as string,
        title: (d.fields?.summary ?? "") as string,
        description: adfToText(d.fields?.description).trim(),
        reporter: (d.fields?.reporter?.displayName ?? "unknown") as string,
        labels: (d.fields?.labels ?? []) as string[],
        customfield_10205: (d.fields?.customfield_10205 ?? 0) as number,
    };
}

export async function addIssueComment(key: string, text: any) {
    return jira(`/issue/${key}/comment`, { method: "POST", body: JSON.stringify({ body: text }) });
}

export async function updateIssue(key: string, fields: Record<string, unknown> = {}) {
    const d = await jira(`/issue/${key}`, { method: "PUT", body: JSON.stringify({ fields }) });
    return { key, fields };
}

export async function transitionTo(key: string, status: string) {
  const data = await jira(`/issue/${key}/transitions`);
  const t = (data.transitions ?? []).find((x: any) => status == x.to?.name);
  if (!t) throw new Error(`There isn't a transition for ${status}. Availables: ${(data.transitions ?? []).map((x: any) => x.to?.name).join(", ")}`);
  await jira(`/issue/${key}/transitions`, { method: "POST", body: JSON.stringify({ transition: { id: t.id } }) });
  return { key, to: t.to?.name ?? t.name };
}

/**
 * Remove Jira format from a text
 */
export function adfToText(node: any): string {
    if (!node) return "";
    if (typeof node === "string") return node;
    if (node.type === "text") return node.text ?? "";
    if (node.type === "hardBreak") return "\n";
    const inner = (node.content ?? []).map(adfToText).join("");
    return node.type === "paragraph" ? inner + "\n" : inner;
}

async function jira(path: string, init: RequestInit = {}) {
    const res = await fetch(`${JIRA_BASE}/rest/api/3${path}`, {
        ...init,
        headers: { Authorization: auth(), Accept: "application/json", "Content-Type": "application/json", ...(init.headers ?? {}) },
    });
    if (!res.ok) throw new Error(`Jira ${res.status} ${path}: ${await res.text()}`);
    return res.status === 204 ? null : res.json();
}

function auth() {
    const email = JIRA_USERNAME, token = JIRA_API_TOKEN;
    if (!JIRA_BASE || !email || !token) throw new Error("Faltan JIRA_BASE, JIRA_USERNAME o JIRA_API_TOKEN en .env");
    return "Basic " + Buffer.from(`${email}:${token}`).toString("base64");
}
