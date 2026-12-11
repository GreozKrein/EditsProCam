"use client";

import { useState } from "react";
import { Clock, LogOut, Plus, Save, Trash2 } from "lucide-react";

type Script = { id: string; title: string; body: string; updatedAt: number };
const WPM = 150;
const readTime = (t: string) => {
  const words = t.trim() ? t.trim().split(/\s+/).length : 0;
  const sec = Math.round((words / WPM) * 60);
  return `${words} words · ${Math.floor(sec / 60)}m ${sec % 60}s @ ${WPM} wpm`;
};

export default function ScriptsClient({ authed, initial }: { authed: boolean; initial: Script[] }) {
  const [ok, setOk] = useState(authed);
  const [pin, setPin] = useState("");
  const [err, setErr] = useState("");
  const [list, setList] = useState<Script[]>(initial);
  const [cur, setCur] = useState<{ id?: string; title: string; body: string }>({ title: "", body: "" });
  const [busy, setBusy] = useState(false);

  async function login() {
    const r = await fetch("/api/auth", { method: "POST", body: JSON.stringify({ pin }) });
    if (!r.ok) return setErr("Wrong PIN");
    const g = await fetch("/api/scripts");
    setList(((await g.json()) as { scripts: Script[] }).scripts ?? []);
    setOk(true);
    setErr("");
  }

  async function logout() {
    await fetch("/api/auth", { method: "DELETE" });
    setOk(false);
    setPin("");
  }

  async function save() {
    setBusy(true);
    const r = await fetch("/api/scripts", { method: "POST", body: JSON.stringify(cur) });
    setBusy(false);
    if (!r.ok) return setErr(((await r.json()) as { error: string }).error);
    const { script } = (await r.json()) as { script: Script };
    setList((l) => [script, ...l.filter((s) => s.id !== script.id)]);
    setCur({ id: script.id, title: script.title, body: script.body });
    setErr("");
  }

  async function remove(id: string) {
    await fetch(`/api/scripts/${id}`, { method: "DELETE" });
    setList((l) => l.filter((s) => s.id !== id));
    if (cur.id === id) setCur({ title: "", body: "" });
  }

  if (!ok) {
    return (
      <main className="mx-auto flex max-w-sm flex-col gap-4 px-4 py-24">
        <h1 className="text-xl font-bold">Script Hub</h1>
        <input
          type="password"
          inputMode="numeric"
          value={pin}
          onChange={(e) => setPin(e.target.value)}
          onKeyDown={(e) => e.key === "Enter" && login()}
          placeholder="PIN"
          className="glass px-4 py-3 outline-none"
        />
        {err && <p className="text-sm text-accent">{err}</p>}
        <button onClick={login} className="rounded-full bg-accent py-3 font-semibold">
          Unlock
        </button>
      </main>
    );
  }

  return (
    <main className="mx-auto grid max-w-5xl gap-4 px-4 py-8 md:grid-cols-[260px_1fr]">
      <aside className="glass flex flex-col gap-2 p-3">
        <button
          onClick={() => setCur({ title: "", body: "" })}
          className="flex items-center justify-center gap-2 rounded-full bg-accent py-2 text-sm font-semibold"
        >
          <Plus size={16} /> New script
        </button>
        {list.map((s) => (
          <div
            key={s.id}
            className={`flex items-center justify-between rounded-xl px-3 py-2 text-sm ${
              cur.id === s.id ? "bg-white/10" : "hover:bg-white/5"
            }`}
          >
            <button className="flex-1 truncate text-left" onClick={() => setCur(s)}>
              {s.title || "Untitled"}
            </button>
            <button onClick={() => remove(s.id)} aria-label="Delete" className="text-white/50 hover:text-accent">
              <Trash2 size={14} />
            </button>
          </div>
        ))}
        <button onClick={logout} className="mt-auto flex items-center gap-2 p-2 text-xs text-white/50">
          <LogOut size={12} /> Lock
        </button>
      </aside>
      <section className="glass flex flex-col gap-3 p-4">
        <input
          value={cur.title}
          onChange={(e) => setCur({ ...cur, title: e.target.value })}
          placeholder="Title"
          className="bg-transparent text-xl font-bold outline-none"
        />
        <textarea
          value={cur.body}
          onChange={(e) => setCur({ ...cur, body: e.target.value })}
          placeholder="Write your script…"
          className="min-h-[50vh] resize-y bg-transparent text-lg leading-relaxed outline-none"
        />
        <div className="flex items-center justify-between text-sm text-white/60">
          <span className="flex items-center gap-2">
            <Clock size={14} /> {readTime(cur.body)}
          </span>
          <button
            onClick={save}
            disabled={busy || !cur.body.trim()}
            className="flex items-center gap-2 rounded-full bg-accent px-5 py-2 font-semibold text-white disabled:opacity-40"
          >
            <Save size={14} /> Save
          </button>
        </div>
        {err && <p className="text-sm text-accent">{err}</p>}
      </section>
    </main>
  );
}
