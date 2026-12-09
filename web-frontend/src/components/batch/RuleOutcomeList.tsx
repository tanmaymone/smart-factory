"use client";

import { useEffect, useMemo, useState } from "react";
import { matchesBatchEventScope } from "@/lib/batchEventScope";
import type { BatchStreamEvent } from "@/lib/batchStreamTypes";
import type { CommandUpdateEvent } from "@/lib/types";
import { listBatchRuleExecutions } from "@/lib/recipeApi";
import {
  autoDispatchedStatusLine,
  outcomeGroup,
  outcomeGroupHeading,
  skippedOutcomeLine,
  waitingOutcomeLine,
} from "@/lib/recipePlainLanguage";
import type {
  RecipeRuleExecutionLogResponse,
  RuleExecutionOutcome,
} from "@/lib/recipeTypes";
import { subscribeTelemetryStream } from "@/lib/telemetryStreamHub";

type Row = RecipeRuleExecutionLogResponse & {
  commandStatus?: string | null;
  commandRejectionReason?: string | null;
};

export function RuleOutcomeList({
  siteId,
  lineId,
  batchId,
  generation,
}: {
  siteId: string;
  lineId: string;
  batchId: string;
  generation: number;
}) {
  const [rows, setRows] = useState<Row[]>([]);

  useEffect(() => {
    const controller = new AbortController();
    void listBatchRuleExecutions(batchId, { page: 0, size: 100 }, controller.signal)
      .then((page) => setRows(page.items))
      .catch(() => setRows([]));
    return () => controller.abort();
  }, [batchId, generation]);

  useEffect(() => {
    const patchCommand = (commandId: string, status: string, rejection: string | null) => {
      setRows((prev) =>
        prev.map((row) =>
          row.commandId === commandId
            ? { ...row, commandStatus: status, commandRejectionReason: rejection }
            : row,
        ),
      );
    };
    return subscribeTelemetryStream({
      onCommand: (event: CommandUpdateEvent) => {
        if (event.siteId !== siteId || event.lineId !== lineId) return;
        patchCommand(event.commandId, event.status, event.errorMessage);
      },
      onBatchEvent: (event: BatchStreamEvent) => {
        if (!matchesBatchEventScope(event, siteId, lineId, batchId)) return;
        if (event.eventType !== "AUTO_COMMAND_DISPATCHED") return;
        const { commandId, commandStatus } = event.autoCommand;
        if (!commandId) return;
        patchCommand(commandId, commandStatus, null);
      },
    });
  }, [siteId, lineId, batchId]);

  const grouped = useMemo(() => {
    const buckets: Record<"sent" | "waiting" | "skipped", Row[]> = {
      sent: [],
      waiting: [],
      skipped: [],
    };
    for (const row of rows) {
      buckets[outcomeGroup(row.outcome)].push(row);
    }
    return buckets;
  }, [rows]);

  if (!rows.length) {
    return (
      <section className="rounded-lg border border-border bg-card p-4" data-testid="rule-outcome-list">
        <h3 className="text-sm font-medium">Rule activity</h3>
        <p className="mt-2 text-sm text-muted-foreground">No rule executions yet.</p>
      </section>
    );
  }

  return (
    <section className="rounded-lg border border-border bg-card p-4" data-testid="rule-outcome-list">
      <h3 className="text-sm font-medium">Rule activity</h3>
      <div className="mt-3 space-y-4">
        {(["sent", "waiting", "skipped"] as const).map((key) =>
          grouped[key].length ? (
            <OutcomeGroupBlock key={key} group={key} rows={grouped[key]} />
          ) : null,
        )}
      </div>
    </section>
  );
}

function OutcomeGroupBlock({
  group,
  rows,
}: {
  group: "sent" | "waiting" | "skipped";
  rows: Row[];
}) {
  return (
    <div>
      <h4 className="text-compact font-medium text-muted-foreground">{outcomeGroupHeading(group)}</h4>
      <ul className="mt-2 space-y-2">
        {rows.map((row) => (
          <li key={row.id} className="rounded border border-border px-3 py-2 text-sm">
            <p>{lineForRow(row, group)}</p>
            <details className="mt-1 text-compact text-muted-foreground">
              <summary>Technical</summary>
              <span className="font-mono">
                {row.outcome} · {row.executionMode}
                {row.ruleKey ? ` · ${row.ruleKey}` : ""}
              </span>
            </details>
          </li>
        ))}
      </ul>
    </div>
  );
}

function lineForRow(row: Row, group: "sent" | "waiting" | "skipped"): string {
  if (group === "sent" && row.outcome === ("AUTO_DISPATCHED" as RuleExecutionOutcome)) {
    return autoDispatchedStatusLine(row.commandStatus, row.commandRejectionReason);
  }
  if (group === "waiting") return waitingOutcomeLine(row.outcome);
  return skippedOutcomeLine(row.outcome, row.detail);
}