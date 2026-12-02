import { getIssue, updateIssue, transitionTo, addIssueComment } from "./common/jira.mts";

interface UsoTokens {
    cost: number;
    tokens_input: number;
    tokens_output: number;
    tokens_reasoning: number;
    tokens_cache_read: number;
    tokens_cache_write: number;
}

interface CliArgs {
    jira_ticket: string;
}

function parseArgs(argv: string[]): CliArgs {
    const args = argv.slice(2);
    const params = args[0]?.trim();
    if (!params) {
        throw new Error("Argument required: <params>");
    }
    return { jira_ticket: params };
}

function isNumber(value: unknown): value is number {
    return typeof value === "number" && Number.isFinite(value);
}

function isIntegerPositive(value: unknown): value is number {
    return typeof value === "number" && Number.isInteger(value) && value >= 0;
}

function isCost(value: unknown): value is UsoTokens {
    if (typeof value !== "object" || value === null || Array.isArray(value)) {
        return false;
    }
    const obj = value as Record<string, unknown>;
    return (
        isNumber(obj.cost) &&
        obj.cost >= 0 &&
        isIntegerPositive(obj.tokens_input) &&
        isIntegerPositive(obj.tokens_output) &&
        isIntegerPositive(obj.tokens_reasoning) &&
        isIntegerPositive(obj.tokens_cache_read) &&
        isIntegerPositive(obj.tokens_cache_write)
    );    
}

function parseCost(raw: string): UsoTokens[] {
    const trimmed = raw.trim();
    if (!trimmed) {
        throw new Error("No data in stdin.");
    } 
    const parsed: unknown = JSON.parse(trimmed);
      if (!Array.isArray(parsed) || parsed.length === 0) {
        throw new Error("Invalid json in stdin");
    }
    for (let i = 0; i < parsed.length; i++) {
        if (!isCost(parsed[i])) {
        throw new Error(`Elemento inválido en el índice ${i}.`);
        }
    }
    return parsed;
}

async function readStdin(): Promise<string> {
    const chunks: Buffer[] = [];
    for await (const chunk of process.stdin) {
        chunks.push(Buffer.isBuffer(chunk) ? chunk : Buffer.from(chunk));
    }
    return Buffer.concat(chunks).toString("utf8");
}

async function main(): Promise<void> {
      const { jira_ticket } = parseArgs(process.argv);
    const raw = await readStdin();
    const registros = parseCost(raw);
    const cost = registros.reduce((acc, item) => acc + item.cost, 0);
    const input = registros.reduce((acc, item) => acc + item.tokens_input, 0);
    const output = registros.reduce((acc, item) => acc + item.tokens_output, 0);
    const issue = await getIssue(jira_ticket);
    let fields: Record<string, unknown> = {};
    fields.customfield_10205 = issue.customfield_10205 + cost;
    const u = await updateIssue(jira_ticket, fields)
    console.log({
        jira_ticket,
        cost: cost,
        input: input,
        output: output,
    });
}

main().catch((err) => {
    console.error(err instanceof Error ? err.message : err);
    process.exitCode = 1;
});
