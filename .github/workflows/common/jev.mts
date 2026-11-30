import type { Question, SystemOneResult } from "@receptron/laya";

const TYPESAFE_BASE = process.env.TYPESAFE_BASE ?? "https://api.typesafe.ai";
const JEV_MODEL = process.env.JEV_MODEL ?? "jev-1.13.0";
const TYPESAFE_API_KEY = process.env.TYPESAFE_API_KEY;

export async function askJev<Q extends Record<string, Question>>(state: unknown, questions: Q): Promise<SystemOneResult<Q>> {
    const apiKey = TYPESAFE_API_KEY;
    if (!apiKey) throw new Error("Falta TYPESAFE_API_KEY en .env");

    const t0 = performance.now();
    const res = await fetch(`${TYPESAFE_BASE}/v1/systemone`, {
        method: "POST",
        headers: { Authorization: `Bearer ${apiKey}`, "Content-Type": "application/json" },
        body: JSON.stringify({ model: JEV_MODEL, state, questions }),
    });
    if (!res.ok) throw new Error(`Jev ${res.status}: ${await res.text()}`);
    const data = await res.json();
    return data;
}