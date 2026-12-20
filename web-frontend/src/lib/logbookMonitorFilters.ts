import type {
  LogbookMonitorOverviewResponse,
  MonitorEquipmentItem,
  MonitorParameterLatest,
} from "@/lib/logbookTypes";

export type MonitorAttentionPill =
  | null
  | "out_of_range"
  | "discrepancy"
  | "evidence_not_ok"
  | "no_reading"
  | "unregistered";

export function countMonitorPillMetrics(overview: LogbookMonitorOverviewResponse | null): {
  evidenceNotOk: number;
  unregistered: number;
} {
  let evidenceNotOk = 0;
  let unregistered = 0;
  if (!overview) return { evidenceNotOk, unregistered };
  for (const eq of overview.equipment) {
    for (const p of eq.parameters) {
      if (p.unregistered) unregistered += 1;
      if (p.evidenceReview?.verdict === "NOT_OK") evidenceNotOk += 1;
    }
  }
  return { evidenceNotOk, unregistered };
}

export function parameterMatchesPill(
  param: MonitorParameterLatest,
  pill: MonitorAttentionPill,
): boolean {
  if (!pill) return true;
  switch (pill) {
    case "out_of_range":
      return param.status === "out_of_range";
    case "discrepancy":
      return !param.unregistered && param.liveTelemetry?.discrepancyFlag === true;
    case "evidence_not_ok":
      return param.evidenceReview?.verdict === "NOT_OK";
    case "no_reading":
      return param.status === "no_reading";
    case "unregistered":
      return param.unregistered === true;
    default:
      return true;
  }
}

export function equipmentMatchesPill(eq: MonitorEquipmentItem, pill: MonitorAttentionPill): boolean {
  if (!pill) return true;
  return eq.parameters.some((p) => parameterMatchesPill(p, pill));
}

export function filterEquipmentParameters(
  eq: MonitorEquipmentItem,
  pill: MonitorAttentionPill,
): MonitorEquipmentItem {
  if (!pill) return eq;
  return {
    ...eq,
    parameters: eq.parameters.filter((p) => parameterMatchesPill(p, pill)),
  };
}