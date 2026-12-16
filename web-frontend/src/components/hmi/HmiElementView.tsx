"use client";

import type { CSSProperties } from "react";
import { compareRule, numericSampleValue } from "@/lib/hmiAst";
import { deriveTelemetryFeedState, feedStateLabel } from "@/lib/telemetryDisplay";
import {
  filterSparklineWindow,
  sparklinePolylinePoints,
} from "@/lib/hmi/sparklineSamples";
import { resolveStaticTextFontSizePx } from "@/lib/hmi/staticTextStyle";
import type { HmiAnimEffect, HmiElement, HmiTagMeta } from "@/lib/hmiTypes";
import type { SparklineSample } from "@/lib/telemetryHistoryApi";
import type { EdgeHealthState, TelemetryRow } from "@/lib/types";
import { Pencil } from "lucide-react";
import { cn } from "@/lib/utils";
import { HmiCanvasLabelInput } from "@/components/hmi/HmiCanvasLabelInput";
import { HmiRuntimeWriteField } from "@/components/hmi/HmiRuntimeWriteField";
import { HmiPipeGraphic, HmiSymbolGraphic } from "@/components/hmi/hmiSymbols";
import type { TargetDraft } from "@/lib/targetValue";

function resolveRuleEffect(
  el: HmiElement,
  rowByTag: Map<string, TelemetryRow>,
): HmiAnimEffect | null {
  let match: HmiAnimEffect | null = null;
  for (const rule of el.rules ?? []) {
    const row = rowByTag.get(rule.tagCode);
    const num = row ? numericSampleValue(row.value) : null;
    if (num == null) continue;
    if (compareRule(rule.op, num, rule.value, rule.valueTo)) {
      match = rule.effect;
    }
  }
  return match;
}

function effectStyle(effect: HmiAnimEffect | null, graphicPrimitive = false): CSSProperties {
  if (!effect) return {};
  if (effect.kind === "FILL_COLOR" || effect.kind === "STROKE_COLOR") {
    if (graphicPrimitive) return {};
    return effect.kind === "FILL_COLOR"
      ? { backgroundColor: effect.color }
      : { borderColor: effect.color, borderWidth: 2 };
  }
  if (effect.kind === "VISIBLE") {
    return { opacity: effect.visible ? 1 : 0.15 };
  }
  return {};
}

function graphicColors(effect: HmiAnimEffect | null): { fill?: string; stroke?: string } {
  if (!effect) return {};
  if (effect.kind === "FILL_COLOR") return { fill: effect.color };
  if (effect.kind === "STROKE_COLOR") return { stroke: effect.color };
  return {};
}

function resolveTagUnit(
  tagCode: string,
  row: TelemetryRow | undefined,
  tagMeta: Map<string, HmiTagMeta>,
): string {
  const raw = tagMeta.get(tagCode)?.unit ?? row?.unit ?? "";
  return typeof raw === "string" ? raw.trim() : "";
}

function IoStyleReadout({
  tagCode,
  fractionDigits,
  showUnit,
  rowByTag,
  tagMeta,
  feedFor,
}: {
  tagCode: string;
  fractionDigits: number;
  showUnit: boolean;
  rowByTag: Map<string, TelemetryRow>;
  tagMeta: Map<string, HmiTagMeta>;
  feedFor: (tagCode: string, row: TelemetryRow | undefined) => ReturnType<
    typeof deriveTelemetryFeedState
  >;
}) {
  const row = rowByTag.get(tagCode);
  const unit = resolveTagUnit(tagCode, row, tagMeta);
  const feed = feedFor(tagCode, row);
  const num = row ? numericSampleValue(row.value) : null;
  const text =
    num == null
      ? feedStateLabel(feed)
      : `${num.toFixed(fractionDigits)}${showUnit && unit ? ` ${unit}` : ""}`;
  return (
    <span
      className={cn(
        "mono font-mono text-sm tabular-nums slashed-zero",
        feed === "live" ? "text-cyan-400" : "text-muted-foreground",
      )}
    >
      {text}
    </span>
  );
}

function HmiWritableFieldMark() {
  return (
    <Pencil
      data-testid="hmi-writable-field-mark"
      aria-hidden
      className="pointer-events-none absolute top-px right-px size-2.5 text-muted-foreground/75"
      strokeWidth={2}
    />
  );
}

function MiniSparkline({
  tagCode,
  windowSec,
  samples,
}: {
  tagCode: string;
  windowSec: number;
  samples: SparklineSample[];
}) {
  const w = 100;
  const h = 24;
  const filtered = filterSparklineWindow(samples, windowSec);
  const points = sparklinePolylinePoints(filtered, w, h);
  if (points == null) {
    return (
      <span className="text-xs text-muted-foreground" data-tag={tagCode}>
        —
      </span>
    );
  }
  return (
    <svg viewBox={`0 0 ${w} ${h}`} className="size-full text-cyan-400" aria-hidden>
      <polyline fill="none" stroke="currentColor" strokeWidth="0.75" points={points} />
    </svg>
  );
}

export function HmiElementView({
  el,
  mode,
  rowByTag,
  tagMeta,
  edgeHealth,
  siteLifecycle,
  lineLifecycle,
  sparklineSamples,
  onElementClick,
  writeClicksEnabled = true,
  selected,
  labelEditing = false,
  onCommitLabel,
  onCancelLabelEdit,
  writeFieldEditable = false,
  writeFieldCommitBlocked = false,
  onWriteFieldRequestConfirm,
}: {
  el: HmiElement;
  mode: "runtime" | "studio";
  rowByTag: Map<string, TelemetryRow>;
  tagMeta: Map<string, HmiTagMeta>;
  edgeHealth: EdgeHealthState | null;
  siteLifecycle?: "DRAFT" | "VERIFIED" | "ACTIVE" | "ARCHIVED";
  lineLifecycle?: "DRAFT" | "VERIFIED" | "ACTIVE" | "ARCHIVED";
  sparklineSamples?: Map<string, SparklineSample[]>;
  onElementClick?: (el: HmiElement) => void;
  writeClicksEnabled?: boolean;
  selected?: boolean;
  labelEditing?: boolean;
  onCommitLabel?: (value: string) => void;
  onCancelLabelEdit?: () => void;
  writeFieldEditable?: boolean;
  writeFieldCommitBlocked?: boolean;
  onWriteFieldRequestConfirm?: (payload: {
    elementId: string;
    row: TelemetryRow;
    draft: TargetDraft;
    previousValue: unknown;
    revert: () => void;
  }) => void;
}) {
  const effect = resolveRuleEffect(el, rowByTag);
  const graphicPrimitive = el.type === "SYMBOL" || el.type === "PIPE";
  const colors = graphicPrimitive ? graphicColors(effect) : {};
  const blink =
    effect?.kind === "BLINK" && effect.visible !== false
      ? "animate-pulse"
      : undefined;

  const plotSurface =
    el.type === "TANK_LEVEL" || el.type === "MINI_SPARKLINE";

  const baseClass = cn(
    "flex size-full items-center justify-center rounded-sm text-sm",
    graphicPrimitive ? "overflow-visible border-0 bg-transparent" : "overflow-hidden",
    graphicPrimitive
      ? null
      : cn(
          "border border-border/60",
          plotSurface
            ? "bg-muted shadow-[inset_0_1px_0_0_rgba(255,255,255,0.05)]"
            : "bg-card/80",
        ),
    mode === "studio" && selected && "ring-2 ring-border-emphasis",
    blink,
  );

  const style = effectStyle(effect, graphicPrimitive);

  const feedFor = (tagCode: string, row: TelemetryRow | undefined) =>
    deriveTelemetryFeedState({
      siteLifecycle,
      lineLifecycle,
      tagLifecycle: row?.lifecycle ?? tagMeta.get(tagCode)?.lifecycle,
      hasSample: Boolean(row?.hasSample),
      quality: row?.quality,
      stale: row?.stale,
      staleReason: row?.staleReason,
      edgeHealth,
    });

  const renderInner = () => {
    switch (el.type) {
      case "IO_FIELD":
        return (
          <IoStyleReadout
            tagCode={el.tagCode}
            fractionDigits={el.fractionDigits}
            showUnit={el.showUnit}
            rowByTag={rowByTag}
            tagMeta={tagMeta}
            feedFor={feedFor}
          />
        );
      case "WRITE_FIELD": {
        const row = rowByTag.get(el.tagCode);
        if (mode === "runtime" && row && writeFieldEditable && onWriteFieldRequestConfirm) {
          const unit = resolveTagUnit(el.tagCode, row, tagMeta);
          return (
            <div className="flex h-full w-full min-w-0 items-center justify-center gap-0.5 px-0.5">
              <HmiRuntimeWriteField
                el={el}
                row={row}
                editable
                commitBlocked={writeFieldCommitBlocked}
                onRequestConfirm={({ row: writeRow, draft, previousValue, revert }) =>
                  onWriteFieldRequestConfirm({
                    elementId: el.id,
                    row: writeRow,
                    draft,
                    previousValue,
                    revert,
                  })
                }
              />
              {el.showUnit && unit ? (
                <span className="mono shrink-0 font-mono text-sm text-muted-foreground tabular-nums">
                  {unit}
                </span>
              ) : null}
            </div>
          );
        }
        return (
          <IoStyleReadout
            tagCode={el.tagCode}
            fractionDigits={el.fractionDigits}
            showUnit={el.showUnit}
            rowByTag={rowByTag}
            tagMeta={tagMeta}
            feedFor={feedFor}
          />
        );
      }
      case "TANK_LEVEL": {
        const row = rowByTag.get(el.tagCode);
        const num = row ? numericSampleValue(row.value) : null;
        const pct =
          num == null
            ? 0
            : Math.min(
                1,
                Math.max(0, (num - el.scaleMin) / (el.scaleMax - el.scaleMin)),
              );
        const vertical = el.orientation === "VERTICAL";
        return (
          <div className="relative size-full bg-muted p-0.5 shadow-[inset_0_1px_0_0_rgba(255,255,255,0.04)]">
            <div
              className="absolute bg-cyan-500/50"
              style={
                vertical
                  ? { bottom: 0, left: 0, right: 0, height: `${pct * 100}%` }
                  : { left: 0, top: 0, bottom: 0, width: `${pct * 100}%` }
              }
            />
          </div>
        );
      }
      case "SYMBOL":
        return (
          <HmiSymbolGraphic
            symbolKey={el.symbolKey}
            className="text-foreground"
            fill={colors.fill}
            stroke={colors.stroke}
            strokeWidth={el.strokeWidth}
            triangleVerts={el.triangleVerts}
          />
        );
      case "PIPE": {
        const flow = el.flowTagCode ? rowByTag.get(el.flowTagCode) : undefined;
        const n = flow ? numericSampleValue(flow.value) : null;
        const active =
          n != null &&
          n > 0 &&
          feedFor(el.flowTagCode ?? "", flow) === "live";
        return (
          <HmiPipeGraphic
            boxWidth={el.width}
            boxHeight={el.height}
            arrows={el.arrows ?? "NONE"}
            flowActive={active}
            className="text-foreground"
            stroke={colors.stroke}
            strokeWidth={el.strokeWidth}
          />
        );
      }
      case "STATUS_LAMP": {
        const row = rowByTag.get(el.tagCode);
        const num = row ? numericSampleValue(row.value) : null;
        const on = num != null && num !== 0;
        return (
          <span className="px-1 text-compact text-foreground">
            {on ? el.onLabel : el.offLabel}
          </span>
        );
      }
      case "ACTION_BUTTON":
        if (labelEditing && onCommitLabel && onCancelLabelEdit) {
          return (
            <HmiCanvasLabelInput
              value={el.label}
              className="font-display text-compact uppercase tracking-wide"
              onCommit={onCommitLabel}
              onCancel={onCancelLabelEdit}
            />
          );
        }
        return (
          <span className="font-display text-compact uppercase tracking-wide text-foreground">
            {el.label}
          </span>
        );
      case "MINI_SPARKLINE":
        return (
          <MiniSparkline
            tagCode={el.tagCode}
            windowSec={el.windowSec}
            samples={sparklineSamples?.get(el.tagCode) ?? []}
          />
        );
      case "STATIC_TEXT_BOX": {
        const fontSizePx = resolveStaticTextFontSizePx(el.fontSizePx);
        const textStyle = { fontSize: fontSizePx, lineHeight: 1.25 } satisfies CSSProperties;
        if (labelEditing && onCommitLabel && onCancelLabelEdit) {
          return (
            <HmiCanvasLabelInput
              value={el.text}
              className="text-foreground"
              style={textStyle}
              onCommit={onCommitLabel}
              onCancel={onCancelLabelEdit}
            />
          );
        }
        return (
          <span className="px-1 text-foreground" style={textStyle}>
            {el.text}
          </span>
        );
      }
    }
  };

  const clickable =
    mode === "runtime" &&
    el.click.type !== "NONE" &&
    onElementClick != null &&
    (el.click.type !== "OPEN_WRITE_MODAL" || writeClicksEnabled);

  const shellClass = cn(baseClass, clickable && "cursor-pointer hover:border-border-emphasis");
  const labelHint =
    mode === "studio" &&
    !labelEditing &&
    (el.type === "ACTION_BUTTON" || el.type === "STATIC_TEXT_BOX")
      ? "Double-click to edit label"
      : el.type === "WRITE_FIELD"
        ? "Writable tag field"
        : undefined;

  const writeFieldShell =
    mode === "runtime" && el.type === "WRITE_FIELD";

  const isWriteField = el.type === "WRITE_FIELD";

  if (mode === "studio") {
    return (
      <div
        className={cn(
          shellClass,
          isWriteField && "relative border-dashed",
        )}
        style={style}
        title={labelHint}
        onClick={(e) => e.stopPropagation()}
      >
        {renderInner()}
        {isWriteField ? <HmiWritableFieldMark /> : null}
      </div>
    );
  }

  if (writeFieldShell) {
    return (
      <div
        className={cn(
          shellClass,
          writeFieldEditable && "relative border-border-emphasis",
        )}
        style={style}
        onClick={(e) => e.stopPropagation()}
      >
        {renderInner()}
        {writeFieldEditable ? <HmiWritableFieldMark /> : null}
      </div>
    );
  }

  return (
    <button
      type="button"
      disabled={!clickable}
      onClick={(e) => {
        e.stopPropagation();
        if (clickable) onElementClick?.(el);
      }}
      className={shellClass}
      style={style}
    >
      {renderInner()}
    </button>
  );
}