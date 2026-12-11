import { promises as fs } from "node:fs";
import path from "node:path";

export type Script = { id: string; title: string; body: string; updatedAt: number };

const KEY = "editsprocam:scripts";
const kvUrl = process.env.KV_REST_API_URL ?? process.env.UPSTASH_REDIS_REST_URL;
const kvToken = process.env.KV_REST_API_TOKEN ?? process.env.UPSTASH_REDIS_REST_TOKEN;
const FILE = path.join(process.cwd(), ".data", "scripts.json");

async function kv(cmd: unknown[]) {
  const res = await fetch(kvUrl!, {
    method: "POST",
    headers: { Authorization: `Bearer ${kvToken}`, "Content-Type": "application/json" },
    body: JSON.stringify(cmd),
    cache: "no-store",
  });
  if (!res.ok) throw new Error(`KV ${res.status}`);
  return ((await res.json()) as { result: unknown }).result;
}

export async function loadScripts(): Promise<Script[]> {
  if (kvUrl && kvToken) {
    const raw = (await kv(["GET", KEY])) as string | null;
    return raw ? (JSON.parse(raw) as Script[]) : [];
  }
  try {
    return JSON.parse(await fs.readFile(FILE, "utf8")) as Script[];
  } catch {
    return [];
  }
}

async function saveAll(list: Script[]) {
  if (kvUrl && kvToken) {
    await kv(["SET", KEY, JSON.stringify(list)]);
    return;
  }
  // shortcut: local file only works in dev / writable disks; set KV_* on Vercel
  await fs.mkdir(path.dirname(FILE), { recursive: true });
  await fs.writeFile(FILE, JSON.stringify(list, null, 2));
}

export async function upsertScript(input: { id?: string; title: string; body: string }) {
  const list = await loadScripts();
  const now = Date.now();
  const idx = input.id ? list.findIndex((s) => s.id === input.id) : -1;
  const script: Script = {
    id: idx >= 0 ? list[idx].id : crypto.randomUUID(),
    title: input.title.slice(0, 200) || "Untitled",
    body: input.body.slice(0, 200_000),
    updatedAt: now,
  };
  if (idx >= 0) list[idx] = script;
  else list.unshift(script);
  await saveAll(list);
  return script;
}

export async function deleteScript(id: string) {
  const list = await loadScripts();
  await saveAll(list.filter((s) => s.id !== id));
}
