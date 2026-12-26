"use client";

import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";
import { TagAgeCell } from "@/components/TagAgeCell";
import { TelemetryQualityBadge } from "@/components/TelemetryQualityBadge";
import { TelemetryValueCell } from "@/components/TelemetryValueCell";
import { formatDeadband } from "@/lib/format";
import type { EdgeHealthState, RegistryLifecycle, TelemetryRow } from "@/lib/types";
import {
  resolveEntityLabels,
  telemetryScopeEmptyMessage,
  type ResolvedEntityLabels,
} from "@/lib/entityLabels";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { ColumnHeaderWithInfo } from "@/components/help/ColumnHeaderWithInfo";
import { cn } from "@/lib/utils";

function severityVariant(severity: string): "emerald" | "amber" | "rose" | "slate" {
  if (severity === "CRITICAL") return "rose";
  if (severity === "WARNING") return "amber";
  if (severity === "NONE") return "slate";
  return "slate";
}

export function telemetryRowDomId(tagCode: string): string {
  return `telemetry-row-${tagCode}`;
}

export function TelemetryTable({
  rows,
  onWrite,
  onRowOpenTrend,
  siteLifecycle,
  lineLifecycle,
  edgeHealth,
  isWriteEnabled,
  showWriteColumn = true,
  highlightTagCode,
  entityLabels = resolveEntityLabels(null),
}: {
  rows: TelemetryRow[];
  onWrite?: (row: TelemetryRow) => void;
  onRowOpenTrend?: (row: TelemetryRow) => void;
  siteLifecycle?: RegistryLifecycle;
  lineLifecycle?: RegistryLifecycle;
  edgeHealth?: EdgeHealthState | null;
  isWriteEnabled?: (row: TelemetryRow) => boolean;
  showWriteColumn?: boolean;
  highlightTagCode?: string | null;
  entityLabels?: ResolvedEntityLabels;
}) {
  const colSpan = showWriteColumn ? 7 : 6;

  return (
    <Card>
      <CardHeader>
        <CardTitle>Live Telemetry</CardTitle>
      </CardHeader>
      <CardContent className="p-0">
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>Tag</TableHead>
              <TableHead>Value</TableHead>
              <TableHead>Timestamp</TableHead>
              <TableHead>
                <ColumnHeaderWithInfo
                  termId="live.column.opc-freshness"
                  labels={{ siteLabel: entityLabels.siteLabel, lineLabel: entityLabels.lineLabel }}
                >
                  OPC / Freshness
                </ColumnHeaderWithInfo>
              </TableHead>
              <TableHead>
                <ColumnHeaderWithInfo termId="live.column.deadband">Deadband</ColumnHeaderWithInfo>
              </TableHead>
              <TableHead>
                <ColumnHeaderWithInfo termId="live.column.severity">Severity</ColumnHeaderWithInfo>
              </TableHead>
              {showWriteColumn ? (
                <TableHead className="w-[5.5rem]">
                  <ColumnHeaderWithInfo termId="live.column.write">Write</ColumnHeaderWithInfo>
                </TableHead>
              ) : null}
            </TableRow>
          </TableHeader>
          <TableBody>
            {rows.length === 0 ? (
              <TableRow>
                <TableCell colSpan={colSpan} className="py-8 text-center text-muted-foreground">
                  {telemetryScopeEmptyMessage(entityLabels)}
                </TableCell>
              </TableRow>
            ) : (
              rows.map((row) => (
                <TableRow
                  key={row.tagCode}
                  id={telemetryRowDomId(row.tagCode)}
                  className={cn(
                    row.hasSample && onRowOpenTrend
                      ? "cursor-pointer hover:bg-card/80"
                      : undefined,
                    highlightTagCode === row.tagCode
                      ? "ring-1 ring-inset ring-cyan-500/50"
                      : undefined,
                  )}
                  onClick={() => {
                    if (row.hasSample && onRowOpenTrend) {
                      onRowOpenTrend(row);
                    }
                  }}
                >
                  <TableCell>
                    <div className="flex flex-col gap-0.5">
                      <span className="mono font-mono text-sm tabular-nums text-foreground">
                        {row.tagCode}
                      </span>
                      <span className="text-sm text-muted-foreground">
                        {row.description || (row.registered ? "" : "Unregistered")}
                      </span>
                    </div>
                  </TableCell>
                  <TableCell>
                    <TelemetryValueCell
                      value={row.value}
                      unit={row.unit}
                      hasSample={row.hasSample}
                      minValue={row.minValue}
                      maxValue={row.maxValue}
                      warningLow={row.warningLow}
                      warningHigh={row.warningHigh}
                      criticalLow={row.criticalLow}
                      criticalHigh={row.criticalHigh}
                    />
                  </TableCell>
                  <TableCell>
                    <TagAgeCell timestamp={row.timestamp} ageMs={row.ageMs} />
                  </TableCell>
                  <TableCell>
                    <TelemetryQualityBadge
                      row={row}
                      siteLifecycle={siteLifecycle}
                      lineLifecycle={lineLifecycle}
                      edgeHealth={edgeHealth}
                    />
                  </TableCell>
                  <TableCell className="mono font-mono tabular-nums text-secondary-foreground">
                    {formatDeadband(row.deadband)}
                  </TableCell>
                  <TableCell>
                    <Badge variant={severityVariant(row.severity)}>{row.severity}</Badge>
                  </TableCell>
                  {showWriteColumn ? (
                    <TableCell
                      onClick={(event) => event.stopPropagation()}
                    >
                      {row.registered && row.writable && (isWriteEnabled?.(row) ?? true) ? (
                        <CommandButtonWithInfo
                          termId="live.column.write"
                          showDisclosure={false}
                        >
                          <Button
                            size="sm"
                            variant="secondary"
                            onClick={() => onWrite?.(row)}
                          >
                            Write
                          </Button>
                        </CommandButtonWithInfo>
                      ) : (
                        <span className="text-muted-foreground">—</span>
                      )}
                    </TableCell>
                  ) : null}
                </TableRow>
              ))
            )}
          </TableBody>
        </Table>
      </CardContent>
    </Card>
  );
}