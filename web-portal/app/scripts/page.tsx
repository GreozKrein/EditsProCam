import { hasSession, pinConfigured } from "@/lib/auth";
import { loadScripts } from "@/lib/store";
import ScriptsClient from "./ScriptsClient";

export const dynamic = "force-dynamic";

export default async function ScriptsPage() {
  if (!pinConfigured()) {
    return <main className="p-10 text-center">Set PORTAL_PIN in the environment to enable the Script Hub.</main>;
  }
  const authed = await hasSession();
  const scripts = authed ? await loadScripts().catch(() => []) : [];
  return <ScriptsClient authed={authed} initial={scripts} />;
}
