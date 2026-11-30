import { Laya } from "@receptron/laya";
import { layaLoadOnProgress } from "./common/utils.mts";
import { getIssue, updateIssue, transitionTo, addIssueComment } from "./common/jira.mts";
import { TICKET_QUESTIONS } from "./common/questions.mts";
import { markdownToAdf } from 'marklassian';

const keys = process.argv.slice(2).filter((a) => /^[A-Z][A-Z0-9]+-\d+$/.test(a));

export const PRIORITY: Record<string, string> = { critical: "Highest", alta: "High", media: "Medium", baja: "Low" };
export const JIRA_STATE: Record<string, string> = { started: "IN TRIAGE", triaged: "READY FOR DEVELOP", gate_fail: "HUMAN QUESTION" };

if (!keys.length) { 
    console.error("Uso: npm run triage -- KAN-130 [KAN-131 ...]"); process.exit(1); 
}

export async function classifyTicket(laya: Laya, key: string, title: string, description: string, reporter = "unknown"): Promise<string> {
    const r = await laya.systemOne({ title, description, reporter }, TICKET_QUESTIONS);
    console.log("Result: ", JSON.stringify(r, null, 2));
    const { category, priority, needs_human } = r.answers;
    let fields: Record<string, unknown> = {};
    let labels: string[] = [];
    if (category.probabilities[category.choice] > 0.5 && category.answer_confidence > 0.7) {
        labels = [...labels, category.choice]
    }
    if (priority.probabilities[priority.choice] > 0.4 && priority.answer_confidence > 0.7) {
        fields.priority = { name: PRIORITY[priority.choice] ?? "Medium" };
    }
    fields.labels = labels
    console.log("fields: ", fields)
    const u = await updateIssue(key, fields)
    let nextIssueState = JIRA_STATE.gate_fail;
    if (needs_human.answer_confidence > 0.7 && needs_human.noul < 0.1) {
        nextIssueState = JIRA_STATE.triaged;
    }
    const comment = `## Laya triage \n\n` +
                  `| answer | choice | probability | confidence | \n` +
                  `|---|---|---|---| \n` +
                  `| category | ${category.choice} | ${category.probabilities[category.choice]} | ${category.answer_confidence} | \n` +
                  `| priority | ${priority.choice} | ${priority.probabilities[priority.choice]} | ${priority.answer_confidence} | \n` +
                  `| needs_human |  | ${needs_human.noul} | ${needs_human.answer_confidence} | \n`
    const adfComment = markdownToAdf(comment)
    await addIssueComment(key, adfComment)
    return nextIssueState;
}

console.log("Starting ...")
const laya = await Laya.load();
// const laya = await Laya.load({
//   onProgress: layaLoadOnProgress,
// });

console.log("Asking Laya ...                                   ");
const results = await Promise.all(keys.map(async (key: string) => {
    const issue = await getIssue(key);
    await transitionTo(key, JIRA_STATE.started)
    const c = await classifyTicket(laya, issue.key, issue.title, issue.description, issue.reporter);
    await transitionTo(key, c)
    return { key, title: issue.title };
}));

console.log("Stopping ...");
await laya.close();
