"use client";

import { CommandStatusPill } from "@/components/audit/CommandStatusPill";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { ColumnHeaderWithInfo } from "@/components/help/ColumnHeaderWithInfo";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";
import {
  auditOriginLabel,
  describeAuditActiveFilters,
  formatCommandValueLine,
  type AuditFilterSummary,
} from "@/lib/auditUi";
import { formatTimestamp } from "@/lib/format";
import type { ResolvedEntityLabels } from "@/lib/entityLabels";
import { entityColumnHeader } from "@/lib/entityLabels";
import type { CommandAuditResponse } from "@/lib/types";

export function AuditLogTable({
  rows,
  errorCode,
  errorMessage,
  entityLabels,
  filterSummary,
  onResetFilters,
  onRowSelect,
}: {
  rows: CommandAuditResponse[];
  errorCode?: string | null;
  errorMessage?: string | null;
  entityLabels: ResolvedEntityLabels;
  filterSummary: AuditFilterSummary;
  onResetFilters: () => void;
  onRowSelect: (row: CommandAuditResponse) => void;
}) {
  const activeFilters = describeAuditActiveFilters(filterSummary);

  return (
    <Card>
      <CardHeader>
        <CardTitle>Command Audit Logbook</CardTitle>
      </CardHeader>
      <CardContent className="p-0">
        {errorCode ? (
          <div className="border-b border-rose-500/30 bg-rose-500/10 px-4 py-3 text-sm text-rose-300">
            <span className="font-mono tabular-nums">{errorCode}</span>
            {errorMessage ? ` · ${errorMessage}` : null}
          </div>
        ) : null}
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>Timestamp</TableHead>
              <TableHead>{entityColumnHeader(entityLabels)}</TableHead>
              <TableHead>Tag</TableHead>
              <TableHead>Value</TableHead>
              <TableHead>
                <ColumnHeaderWithInfo termId="audit.origin">Origin</ColumnHeaderWithInfo>
              </TableHead>
              <TableHead>Actor</TableHead>
              <TableHead>
                <ColumnHeaderWithInfo termId="audit.status-column">Status</ColumnHeaderWithInfo>
              </TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {rows.length === 0 ? (
              <TableRow>
                <TableCell colSpan={7} className="py-10 text-center">
                  <p className="text-sm text-muted-foreground">No audit entries for this filter.</p>
                  <p className="mt-2 text-sm text-muted-foreground">
                    Active: {activeFilters || "none"}
                  </p>
                  <Button
                    type="button"
                    variant="secondary"
                    size="sm"
                    className="mt-4"
                    onClick={onResetFilters}
                  >
                    Reset filters
                  </Button>
                </TableCell>
              </TableRow>
            ) : (
              rows.map((row) => (
                <TableRow
                  key={row.commandId}
                  className="cursor-pointer hover:bg-accent/50"
                  onClick={() => onRowSelect(row)}
                >
                  <TableCell className="font-mono tabular-nums text-secondary-foreground">
                    {formatTimestamp(row.createdAt)}
                  </TableCell>
                  <TableCell className="font-mono tabular-nums text-secondary-foreground">
                    {row.siteId}/{row.lineId}
                  </TableCell>
                  <TableCell className="font-mono tabular-nums text-foreground">
                    {row.tagCode}
                  </TableCell>
                  <TableCell className="font-mono tabular-nums text-cyan-300">
                    {formatCommandValueLine(
                      row.previousValue,
                      row.requestedValue,
                      row.appliedValue,
                    )}
                  </TableCell>
                  <TableCell className="text-compact text-secondary-foreground">
                    {auditOriginLabel(row.originType ?? "OPERATOR")}
                  </TableCell>
                  <TableCell className="text-secondary-foreground">{row.requestedBy}</TableCell>
                  <TableCell>
                    <CommandStatusPill status={row.status} />
                  </TableCell>
                </TableRow>
              ))
            )}
          </TableBody>
        </Table>
      </CardContent>
    </Card>
  );
}