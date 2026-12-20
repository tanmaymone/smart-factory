"use client";

import { equipmentQrPngUrl } from "@/lib/logbookApi";
import type { LogbookEquipmentResponse } from "@/lib/logbookTypes";

type Props = {
  items: LogbookEquipmentResponse[];
  areaLabel: string;
};

export function LogbookQrPrintSheet({ items, areaLabel }: Props) {
  if (items.length === 0) return null;
  return (
    <div className="logbook-qr-print-root hidden print:block">
      <style>{`
        @media print {
          body * { visibility: hidden; }
          .logbook-qr-print-root, .logbook-qr-print-root * { visibility: visible; }
          .logbook-qr-print-root {
            position: absolute;
            left: 0;
            top: 0;
            width: 100%;
          }
        }
      `}</style>
      <ul className="grid grid-cols-3 gap-4 p-4">
        {items.map((eq) => (
          <li key={eq.id} className="break-inside-avoid rounded border border-black p-3 text-center">
            {/* eslint-disable-next-line @next/next/no-img-element */}
            <img
              src={equipmentQrPngUrl(eq.id)}
              alt=""
              className="mx-auto h-32 w-32 bg-white p-1"
            />
            <p className="mt-2 font-mono text-sm font-semibold">{eq.businessId}</p>
            <p className="text-xs">
              {eq.areaName?.trim() ? eq.areaName : "—"} ({areaLabel})
            </p>
          </li>
        ))}
      </ul>
    </div>
  );
}