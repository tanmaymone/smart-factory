"use client";

import { InfoDisclosure } from "@/components/help/InfoDisclosure";
import { HmiTagSelect, type HmiTagOption } from "@/components/hmi/HmiTagSelect";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { clampRotationDeg, clampStrokeWidth } from "@/lib/hmi/shapeStyle";
import {
  clampStaticTextFontSizePx,
  resolveStaticTextFontSizePx,
  STATIC_TEXT_FONT_SIZE_MAX,
  STATIC_TEXT_FONT_SIZE_MIN,
  stepStaticTextFontSizePx,
} from "@/lib/hmi/staticTextStyle";
import type {
  HmiAnimEffect,
  HmiAnimRule,
  HmiClick,
  HmiCompareOp,
  HmiEffectKind,
  HmiElement,
  HmiOrientation,
  HmiScreenResponse,
  HmiPipeArrows,
  HmiSymbolKey,
} from "@/lib/hmiTypes";
import { cn } from "@/lib/utils";

const SYMBOL_KEYS: HmiSymbolKey[] = ["TRIANGLE", "RECTANGLE", "CIRCLE"];
const PIPE_ARROWS: HmiPipeArrows[] = ["NONE", "ONE", "BOTH"];
const PIPE_ARROW_LABELS: Record<HmiPipeArrows, string> = {
  NONE: "No arrow",
  ONE: "One arrow",
  BOTH: "Two arrows",
};
const ORIENTATIONS: HmiOrientation[] = ["VERTICAL", "HORIZONTAL"];
const OPS: HmiCompareOp[] = ["EQ", "NEQ", "GT", "GTE", "LT", "LTE", "BETWEEN", "OUTSIDE"];
const EFFECTS: HmiEffectKind[] = ["FILL_COLOR", "STROKE_COLOR", "VISIBLE", "BLINK"];

export function HmiInspector({
  element,
  readOnly,
  screens,
  tags,
  onChange,
  className,
}: {
  element: HmiElement | null;
  readOnly: boolean;
  screens: HmiScreenResponse[];
  tags: HmiTagOption[];
  onChange: (next: HmiElement) => void;
  /** e.g. `min-h-0 flex-1` when the inspector should fill a flex column (design focus). */
  className?: string;
}) {
  if (!element) {
    return null;
  }

  const patch = (partial: Partial<HmiElement>) =>
    onChange({ ...element, ...partial } as HmiElement);

  const setClick = (click: HmiClick) => patch({ click } as Partial<HmiElement>);

  const updateRule = (index: number, rule: HmiAnimRule) => {
    const rules = [...(element.rules ?? [])];
    rules[index] = rule;
    patch({ rules } as Partial<HmiElement>);
  };

  const addRule = () => {
    if ((element.rules?.length ?? 0) >= 8) return;
    const rules = [
      ...(element.rules ?? []),
      {
        op: "GT" as const,
        tagCode: tags[0]?.tagCode ?? "TAG",
        value: 0,
        valueTo: null,
        effect: { kind: "VISIBLE" as const, visible: true, color: null },
      },
    ];
    patch({ rules } as Partial<HmiElement>);
  };

  const removeRule = (index: number) => {
    const rules = (element.rules ?? []).filter((_, i) => i !== index);
    patch({ rules } as Partial<HmiElement>);
  };

  return (
    <div
      className={cn(
        "flex flex-col gap-2 overflow-y-auto text-sm",
        className ?? "max-h-[70vh]",
      )}
    >
      <p className="font-mono text-compact text-muted-foreground">{element.type}</p>
      <div className="grid grid-cols-2 gap-2">
        {(["x", "y", "width", "height", "z"] as const).map((field) => (
          <div key={field}>
            <Label className="text-xs">{field}</Label>
            <Input
              type="number"
              disabled={readOnly}
              value={element[field]}
              onChange={(e) =>
                patch({ [field]: Number(e.target.value) } as Partial<HmiElement>)
              }
            />
          </div>
        ))}
      </div>

      <ClickSection
        click={element.click}
        readOnly={readOnly}
        screens={screens}
        tags={tags}
        onChange={setClick}
      />

      <div className="border-t border-border pt-2">
        <p className="text-xs font-medium uppercase text-muted-foreground">Dynamization</p>
        {(element.rules ?? []).map((rule, i) => (
          <div key={i} className="mt-2 space-y-1 rounded border border-border p-2">
            <div className="flex items-center justify-between gap-2">
              <span className="text-xs text-muted-foreground">Rule {i + 1}</span>
              {!readOnly ? (
                <Button
                  type="button"
                  size="sm"
                  variant="danger"
                  aria-label={`Remove dynamization rule ${i + 1}`}
                  onClick={() => removeRule(i)}
                >
                  Remove
                </Button>
              ) : null}
            </div>
            <select
              disabled={readOnly}
              className="w-full rounded border border-border bg-card px-2 py-1 text-compact"
              value={rule.op}
              onChange={(e) =>
                updateRule(i, { ...rule, op: e.target.value as HmiCompareOp })
              }
            >
              {OPS.map((o) => (
                <option key={o} value={o}>
                  {o}
                </option>
              ))}
            </select>
            <HmiTagSelect
              disabled={readOnly}
              tags={tags}
              value={rule.tagCode}
              onChange={(tagCode) => updateRule(i, { ...rule, tagCode })}
            />
            <Input
              type="number"
              disabled={readOnly}
              value={rule.value}
              onChange={(e) => updateRule(i, { ...rule, value: Number(e.target.value) })}
            />
            {(rule.op === "BETWEEN" || rule.op === "OUTSIDE") && (
              <Input
                type="number"
                disabled={readOnly}
                placeholder="valueTo"
                value={rule.valueTo ?? ""}
                onChange={(e) =>
                  updateRule(i, {
                    ...rule,
                    valueTo: e.target.value === "" ? null : Number(e.target.value),
                  })
                }
              />
            )}
            <select
              disabled={readOnly}
              className="w-full rounded border border-border bg-card px-2 py-1 text-compact"
              value={rule.effect.kind}
              onChange={(e) => {
                const kind = e.target.value as HmiEffectKind;
                const effect =
                  kind === "FILL_COLOR" || kind === "STROKE_COLOR"
                    ? { kind, color: "#22C55E", visible: null }
                    : { kind, visible: true, color: null };
                updateRule(i, { ...rule, effect });
              }}
            >
              {EFFECTS.map((k) => (
                <option key={k} value={k}>
                  {k}
                </option>
              ))}
            </select>
            {(rule.effect.kind === "FILL_COLOR" || rule.effect.kind === "STROKE_COLOR") && (
              <Input
                disabled={readOnly}
                value={rule.effect.color ?? ""}
                onChange={(e) =>
                  updateRule(i, {
                    ...rule,
                    effect: {
                      kind: rule.effect.kind,
                      color: e.target.value,
                      visible: null,
                    } as HmiAnimEffect,
                  })
                }
              />
            )}
            {(rule.effect.kind === "FILL_COLOR" || rule.effect.kind === "STROKE_COLOR") && (
              <p className="text-xs text-muted-foreground">
                {rule.effect.kind === "FILL_COLOR"
                  ? "Applies to widget background, or symbol/pipe fill when matched."
                  : "Applies to widget border, or symbol/pipe outline when matched."}
              </p>
            )}
            {(rule.effect.kind === "VISIBLE" || rule.effect.kind === "BLINK") && (
              <>
                <label className="flex items-center gap-2 text-xs">
                  <input
                    type="checkbox"
                    disabled={readOnly}
                    checked={rule.effect.visible ?? false}
                    onChange={(e) =>
                      updateRule(i, {
                        ...rule,
                        effect: {
                          kind: rule.effect.kind,
                          visible: e.target.checked,
                          color: null,
                        } as HmiAnimEffect,
                      })
                    }
                  />
                  {rule.effect.kind === "VISIBLE" ? "Show (full opacity)" : "Pulse when matched"}
                </label>
                <p className="text-xs text-muted-foreground">
                  {rule.effect.kind === "VISIBLE"
                    ? "Unchecked fades the widget to 15% opacity while the condition is true."
                    : "Unchecked disables blink while the condition is true."}
                </p>
              </>
            )}
          </div>
        ))}
        {!readOnly ? (
          <Button type="button" size="sm" variant="secondary" className="mt-2" onClick={addRule}>
            Add rule
          </Button>
        ) : null}
      </div>

      <TypeFields element={element} readOnly={readOnly} tags={tags} onPatch={patch} />
    </div>
  );
}

function ClickSection({
  click,
  readOnly,
  screens,
  tags,
  onChange,
}: {
  click: HmiClick;
  readOnly: boolean;
  screens: HmiScreenResponse[];
  tags: HmiTagOption[];
  onChange: (c: HmiClick) => void;
}) {
  const defaultTag = tags[0]?.tagCode ?? "TAG";
  return (
    <div className="border-t border-border pt-2">
      <div className="flex items-center gap-1">
        <p className="text-xs font-medium uppercase text-muted-foreground">Click</p>
        <InfoDisclosure termId="hmi.click.action" className="h-6 w-6" />
      </div>
      <select
        disabled={readOnly}
        className="mt-1 w-full rounded border border-border bg-card px-2 py-1 text-compact"
        value={click.type}
        onChange={(e) => {
          const t = e.target.value;
          if (t === "NONE") onChange({ type: "NONE" });
          else if (t === "OPEN_WRITE_MODAL")
            onChange({ type: "OPEN_WRITE_MODAL", tagCode: defaultTag, presetValue: null });
          else if (t === "NAVIGATE_SCREEN")
            onChange({ type: "NAVIGATE_SCREEN", screenCode: screens[0]?.screenCode ?? "" });
          else onChange({ type: "OPEN_TAG_TREND", tagCode: defaultTag });
        }}
      >
        <option value="NONE">NONE</option>
        <option value="OPEN_WRITE_MODAL">OPEN_WRITE_MODAL</option>
        <option value="NAVIGATE_SCREEN">NAVIGATE_SCREEN</option>
        <option value="OPEN_TAG_TREND">OPEN_TAG_TREND</option>
      </select>
      {click.type === "OPEN_WRITE_MODAL" && (
        <>
          <HmiTagSelect
            className="mt-1"
            disabled={readOnly}
            tags={tags}
            value={click.tagCode}
            onChange={(tagCode) => onChange({ ...click, tagCode })}
          />
          <Input
            type="number"
            className="mt-1"
            disabled={readOnly}
            placeholder="presetValue"
            value={click.presetValue ?? ""}
            onChange={(e) =>
              onChange({
                ...click,
                presetValue: e.target.value === "" ? null : Number(e.target.value),
              })
            }
          />
        </>
      )}
      {click.type === "NAVIGATE_SCREEN" && (
        <select
          disabled={readOnly}
          className="mt-1 w-full rounded border border-border bg-card px-2 py-1 text-compact"
          value={click.screenCode}
          onChange={(e) => onChange({ ...click, screenCode: e.target.value })}
        >
          {screens.map((s) => (
            <option key={s.id} value={s.screenCode}>
              {s.screenCode}
            </option>
          ))}
        </select>
      )}
      {click.type === "OPEN_TAG_TREND" && (
        <HmiTagSelect
          className="mt-1"
          disabled={readOnly}
          tags={tags}
          value={click.tagCode}
          onChange={(tagCode) => onChange({ ...click, tagCode })}
        />
      )}
    </div>
  );
}

function TypeFields({
  element,
  readOnly,
  tags,
  onPatch,
}: {
  element: HmiElement;
  readOnly: boolean;
  tags: HmiTagOption[];
  onPatch: (p: Partial<HmiElement>) => void;
}) {
  return (
    <div className="space-y-2 border-t border-border pt-2">
      {element.type === "STATIC_TEXT_BOX" && (
        <>
          <Field label="text" disabled={readOnly} value={element.text} onChange={(v) => onPatch({ text: v })} />
          <FontSizeStepper
            disabled={readOnly}
            valuePx={resolveStaticTextFontSizePx(element.fontSizePx)}
            onChange={(fontSizePx) => onPatch({ fontSizePx })}
          />
        </>
      )}
      {element.type === "ACTION_BUTTON" && (
        <Field label="label" disabled={readOnly} value={element.label} onChange={(v) => onPatch({ label: v })} />
      )}
      {(element.type === "IO_FIELD" || element.type === "WRITE_FIELD") && (
        <>
          <HmiTagSelect label="tagCode" disabled={readOnly} tags={tags} value={element.tagCode} onChange={(v) => onPatch({ tagCode: v })} />
          <NumField label="fractionDigits" disabled={readOnly} value={element.fractionDigits} onChange={(n) => onPatch({ fractionDigits: n })} />
          <label className="flex items-center gap-2 text-xs">
            <input type="checkbox" disabled={readOnly} checked={element.showUnit} onChange={(e) => onPatch({ showUnit: e.target.checked })} />
            showUnit
          </label>
        </>
      )}
      {element.type === "TANK_LEVEL" && (
        <>
          <HmiTagSelect label="tagCode" disabled={readOnly} tags={tags} value={element.tagCode} onChange={(v) => onPatch({ tagCode: v })} />
          <NumField label="scaleMin" disabled={readOnly} value={element.scaleMin} onChange={(n) => onPatch({ scaleMin: n })} />
          <NumField label="scaleMax" disabled={readOnly} value={element.scaleMax} onChange={(n) => onPatch({ scaleMax: n })} />
          <OrientSelect disabled={readOnly} value={element.orientation} onChange={(o) => onPatch({ orientation: o })} />
        </>
      )}
      {element.type === "SYMBOL" && (
        <>
          <Label className="text-xs">Shape</Label>
          <select
            disabled={readOnly}
            className="w-full rounded border border-border bg-card px-2 py-1 text-compact"
            value={element.symbolKey}
            onChange={(e) => {
              const symbolKey = e.target.value as HmiSymbolKey;
              onPatch({
                symbolKey,
                triangleVerts: symbolKey === "TRIANGLE" ? element.triangleVerts : null,
              });
            }}
          >
            {SYMBOL_KEYS.map((k) => (
              <option key={k} value={k}>
                {k.charAt(0) + k.slice(1).toLowerCase()}
              </option>
            ))}
          </select>
          <ShapeStyleFields
            readOnly={readOnly}
            strokeWidth={element.strokeWidth}
            rotationDeg={element.rotationDeg}
            onStrokeWidth={(n) => onPatch({ strokeWidth: clampStrokeWidth(n) })}
            onRotationDeg={(n) => onPatch({ rotationDeg: clampRotationDeg(n) })}
          />
          {element.symbolKey === "TRIANGLE" ? (
            <p className="text-xs text-muted-foreground">
              Drag corner handles on the canvas to reshape the triangle. Use width, height, and rotation
              above to scale and orient it.
            </p>
          ) : null}
          <HmiTagSelect
            label="tagCode"
            allowEmpty
            disabled={readOnly}
            tags={tags}
            value={element.tagCode ?? ""}
            onChange={(v) => onPatch({ tagCode: v || null })}
          />
        </>
      )}
      {element.type === "PIPE" && (
        <>
          <Label className="text-xs">Arrows</Label>
          <select
            disabled={readOnly}
            className="mb-2 w-full rounded border border-border bg-card px-2 py-1 text-compact"
            value={element.arrows ?? "NONE"}
            onChange={(e) => onPatch({ arrows: e.target.value as HmiPipeArrows })}
          >
            {PIPE_ARROWS.map((a) => (
              <option key={a} value={a}>
                {PIPE_ARROW_LABELS[a]}
              </option>
            ))}
          </select>
          <ShapeStyleFields
            readOnly={readOnly}
            strokeWidth={element.strokeWidth}
            rotationDeg={element.rotationDeg}
            onStrokeWidth={(n) => onPatch({ strokeWidth: clampStrokeWidth(n) })}
            onRotationDeg={(n) => onPatch({ rotationDeg: clampRotationDeg(n) })}
          />
          <div>
            <div className="mb-1 flex items-center gap-1">
              <Label className="text-xs">flowTagCode</Label>
              <InfoDisclosure termId="hmi.flow-tag" className="h-6 w-6" />
            </div>
            <HmiTagSelect
              allowEmpty
              disabled={readOnly}
              tags={tags}
              value={element.flowTagCode ?? ""}
              onChange={(v) => onPatch({ flowTagCode: v || null })}
            />
          </div>
        </>
      )}
      {element.type === "STATUS_LAMP" && (
        <>
          <HmiTagSelect label="tagCode" disabled={readOnly} tags={tags} value={element.tagCode} onChange={(v) => onPatch({ tagCode: v })} />
          <Field label="onLabel" disabled={readOnly} value={element.onLabel} onChange={(v) => onPatch({ onLabel: v })} />
          <Field label="offLabel" disabled={readOnly} value={element.offLabel} onChange={(v) => onPatch({ offLabel: v })} />
        </>
      )}
      {element.type === "MINI_SPARKLINE" && (
        <>
          <HmiTagSelect label="tagCode" disabled={readOnly} tags={tags} value={element.tagCode} onChange={(v) => onPatch({ tagCode: v })} />
          <NumField label="windowSec" disabled={readOnly} value={element.windowSec} onChange={(n) => onPatch({ windowSec: n })} />
        </>
      )}
    </div>
  );
}

function FontSizeStepper({
  valuePx,
  disabled,
  onChange,
}: {
  valuePx: number;
  disabled: boolean;
  onChange: (fontSizePx: number) => void;
}) {
  const atMin = valuePx <= STATIC_TEXT_FONT_SIZE_MIN;
  const atMax = valuePx >= STATIC_TEXT_FONT_SIZE_MAX;
  return (
    <div>
      <Label className="text-xs">fontSizePx</Label>
      <div className="mt-1 flex items-center gap-1">
        <Button
          type="button"
          variant="secondary"
          size="sm"
          className="h-8 w-8 shrink-0 px-0 font-mono"
          disabled={disabled || atMin}
          title="Decrease font size"
          onClick={() => onChange(stepStaticTextFontSizePx(valuePx, -1))}
        >
          −
        </Button>
        <Input
          type="number"
          disabled={disabled}
          className="h-8 text-center font-mono tabular-nums"
          min={STATIC_TEXT_FONT_SIZE_MIN}
          max={STATIC_TEXT_FONT_SIZE_MAX}
          value={valuePx}
          onChange={(e) => onChange(clampStaticTextFontSizePx(Number(e.target.value)))}
        />
        <Button
          type="button"
          variant="secondary"
          size="sm"
          className="h-8 w-8 shrink-0 px-0 font-mono"
          disabled={disabled || atMax}
          title="Increase font size"
          onClick={() => onChange(stepStaticTextFontSizePx(valuePx, 1))}
        >
          +
        </Button>
      </div>
    </div>
  );
}

function ShapeStyleFields({
  readOnly,
  strokeWidth,
  rotationDeg,
  onStrokeWidth,
  onRotationDeg,
}: {
  readOnly: boolean;
  strokeWidth: number;
  rotationDeg: number;
  onStrokeWidth: (n: number) => void;
  onRotationDeg: (n: number) => void;
}) {
  return (
  <div className="grid grid-cols-2 gap-2">
      <NumField
        label="strokeWidth"
        disabled={readOnly}
        value={strokeWidth}
        onChange={onStrokeWidth}
      />
      <NumField
        label="rotationDeg"
        disabled={readOnly}
        value={rotationDeg}
        onChange={onRotationDeg}
      />
    </div>
  );
}

function Field({
  label,
  value,
  disabled,
  onChange,
}: {
  label: string;
  value: string;
  disabled: boolean;
  onChange: (v: string) => void;
}) {
  return (
    <div>
      <Label className="text-xs">{label}</Label>
      <Input disabled={disabled} value={value} onChange={(e) => onChange(e.target.value)} />
    </div>
  );
}

function NumField({
  label,
  value,
  disabled,
  onChange,
}: {
  label: string;
  value: number;
  disabled: boolean;
  onChange: (n: number) => void;
}) {
  return (
    <div>
      <Label className="text-xs">{label}</Label>
      <Input type="number" disabled={disabled} value={value} onChange={(e) => onChange(Number(e.target.value))} />
    </div>
  );
}

function OrientSelect({
  value,
  disabled,
  onChange,
}: {
  value: HmiOrientation;
  disabled: boolean;
  onChange: (v: HmiOrientation) => void;
}) {
  return (
    <select
      disabled={disabled}
      className="w-full rounded border border-border bg-card px-2 py-1 text-compact"
      value={value}
      onChange={(e) => onChange(e.target.value as HmiOrientation)}
    >
      {ORIENTATIONS.map((o) => (
        <option key={o} value={o}>
          {o}
        </option>
      ))}
    </select>
  );
}