import { redirect } from "next/navigation";

export const instant = false;

type PageProps = {
  searchParams: Promise<Record<string, string | string[] | undefined>>;
};

export default async function LogbookAuditRedirectPage({ searchParams }: PageProps) {
  const raw = await searchParams;
  const params = new URLSearchParams();
  params.set("tab", "logbook");
  for (const [key, value] of Object.entries(raw)) {
    if (key === "tab" || value == null) continue;
    if (Array.isArray(value)) {
      value.forEach((v) => params.append(key, v));
    } else {
      params.set(key, value);
    }
  }
  redirect(`/audit?${params.toString()}`);
}