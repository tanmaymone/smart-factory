"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { fetchEquipmentByQr, parseLogbookError } from "@/lib/logbookApi";
import type { EquipmentByQrResponse } from "@/lib/logbookTypes";
import { extractQrTokenFromScan, hasValidQrGrant } from "@/lib/roundQrGrant";
import { InfoDisclosure } from "@/components/help/InfoDisclosure";
import { cn } from "@/lib/utils";
import { RoundEnterTab } from "@/components/field/RoundEnterTab";
import { RoundHistoryTab } from "@/components/field/RoundHistoryTab";
import { RoundTrendsTab } from "@/components/field/RoundTrendsTab";

type TabId = "enter" | "history" | "trends";

export function RoundEquipmentTabs({ qrToken: rawToken }: { qrToken: string }) {
  const qrToken = extractQrTokenFromScan(rawToken);
  const [tab, setTab] = useState<TabId>("history");
  const [equipment, setEquipment] = useState<EquipmentByQrResponse | null>(null);
  const [error, setError] = useState<string | null>(null);
  const canEnter = hasValidQrGrant(qrToken);

  useEffect(() => {
    const controller = new AbortController();
    void fetchEquipmentByQr(qrToken, controller.signal)
      .then(setEquipment)
      .catch((err) => {
        setError(err && typeof err === "object" && "code" in err ? parseLogbookError(err).message : "Load failed");
      });
    return () => controller.abort();
  }, [qrToken]);

  const activeTab: TabId = !canEnter && tab === "enter" ? "history" : tab;

  const tabs: { id: TabId; label: string; disabled?: boolean }[] = [
    { id: "enter", label: "Enter", disabled: !canEnter },
    { id: "history", label: "History" },
    { id: "trends", label: "Trends" },
  ];

  return (
    <div className="flex flex-col gap-4">
      {equipment ? (
        <div>
          <p className="text-xs uppercase tracking-wide text-zinc-500">
            {equipment.siteName} · {equipment.lineName}
          </p>
          <h1 className="font-display text-xl font-semibold text-amber-400">
            {equipment.businessId}
          </h1>
          {equipment.lineName ? (
            <p className="text-sm text-zinc-400">{equipment.lineName}</p>
          ) : null}
        </div>
      ) : null}
      {error ? (
        <div className="rounded-md border border-rose-900/50 bg-rose-950/40 p-4 text-sm text-rose-200">
          {error}
          <Link href="/round" className="mt-2 block text-amber-400 underline">
            Back to QR scanner
          </Link>
        </div>
      ) : null}

      <div className="flex items-center justify-end gap-1">
        <InfoDisclosure termId="logbook.qr-grant" variant="field" side="left" />
      </div>
      <nav className="grid grid-cols-3 gap-1 rounded-md border border-zinc-800 bg-zinc-900 p-1">
        {tabs.map((item) => (
          <button
            key={item.id}
            type="button"
            disabled={item.disabled}
            onClick={() => setTab(item.id)}
            className={cn(
              "min-h-12 rounded-sm text-sm font-medium",
              activeTab === item.id ? "bg-amber-500 text-zinc-950" : "text-zinc-300",
              item.disabled && "cursor-not-allowed opacity-40",
            )}
          >
            {item.label}
          </button>
        ))}
      </nav>

      {!canEnter ? (
        <p className="text-sm text-amber-300">
          Scan the equipment QR code to unlock entry.{" "}
          <Link href="/round" className="underline">
            Open scanner
          </Link>
        </p>
      ) : null}

      {equipment && activeTab === "enter" && canEnter ? (
        <RoundEnterTab equipment={equipment} qrToken={qrToken} />
      ) : null}
      {equipment && activeTab === "history" ? (
        <RoundHistoryTab qrToken={qrToken} />
      ) : null}
      {equipment && activeTab === "trends" ? (
        <RoundTrendsTab equipment={equipment} qrToken={qrToken} />
      ) : null}
    </div>
  );
}