export type HmiVersionStatus = "DRAFT" | "PUBLISHED" | "ARCHIVED";
import type { HmiTriangleVerts } from "@/lib/hmi/shapeStyle";

export type HmiSymbolKey = "TRIANGLE" | "RECTANGLE" | "CIRCLE";
export type HmiPipeArrows = "NONE" | "ONE" | "BOTH";
export type HmiOrientation = "VERTICAL" | "HORIZONTAL";
export type HmiCompareOp =
  | "EQ"
  | "NEQ"
  | "GT"
  | "GTE"
  | "LT"
  | "LTE"
  | "BETWEEN"
  | "OUTSIDE";
export type HmiEffectKind = "FILL_COLOR" | "STROKE_COLOR" | "VISIBLE" | "BLINK";

export type HmiAnimEffect =
  | { kind: "FILL_COLOR" | "STROKE_COLOR"; color: string; visible?: null }
  | { kind: "VISIBLE" | "BLINK"; visible: boolean; color?: null };

export type HmiAnimRule = {
  op: HmiCompareOp;
  tagCode: string;
  value: number;
  valueTo?: number | null;
  effect: HmiAnimEffect;
};

export type HmiClick =
  | { type: "NONE" }
  | { type: "OPEN_WRITE_MODAL"; tagCode: string; presetValue?: number | null }
  | { type: "NAVIGATE_SCREEN"; screenCode: string }
  | { type: "OPEN_TAG_TREND"; tagCode: string };

export type HmiBox = {
  id: string;
  x: number;
  y: number;
  width: number;
  height: number;
  z: number;
  click: HmiClick;
  rules: HmiAnimRule[];
  /** When set, studio treats members as one draggable unit. */
  groupId?: string | null;
};

export type HmiElement =
  | (HmiBox & {
      type: "IO_FIELD";
      tagCode: string;
      fractionDigits: number;
      showUnit: boolean;
    })
  | (HmiBox & {
      type: "TANK_LEVEL";
      tagCode: string;
      scaleMin: number;
      scaleMax: number;
      orientation: HmiOrientation;
    })
  | (HmiBox & {
      type: "SYMBOL";
      symbolKey: HmiSymbolKey;
      tagCode?: string | null;
      strokeWidth: number;
      rotationDeg: number;
      triangleVerts?: HmiTriangleVerts | null;
    })
  | (HmiBox & {
      type: "PIPE";
      orientation: HmiOrientation;
      arrows: HmiPipeArrows;
      flowTagCode?: string | null;
      strokeWidth: number;
      rotationDeg: number;
    })
  | (HmiBox & {
      type: "STATUS_LAMP";
      tagCode: string;
      onLabel: string;
      offLabel: string;
    })
  | (HmiBox & { type: "ACTION_BUTTON"; label: string })
  | (HmiBox & { type: "MINI_SPARKLINE"; tagCode: string; windowSec: number })
  | (HmiBox & { type: "STATIC_TEXT_BOX"; text: string; fontSizePx?: number | null })
  | (HmiBox & {
      type: "WRITE_FIELD";
      tagCode: string;
      fractionDigits: number;
      showUnit: boolean;
    });

export type HmiScreenCreateRequest = {
  siteId: string;
  lineId: string;
  screenCode: string;
  name: string;
  isDefault: boolean;
};
export type HmiScreenPatchRequest = { name?: string | null; isDefault?: boolean | null };
export type HmiScreenResponse = {
  id: string;
  siteId: string;
  lineId: string;
  screenCode: string;
  name: string;
  isDefault: boolean;
  ownerActorId: string;
  createdAt: string;
  updatedAt: string;
  publishedVersionNumber: number | null;
};
export type HmiDraftCreateRequest = {
  canvasWidth: number;
  canvasHeight: number;
  elements: HmiElement[] | null;
};
export type HmiDraftUpdateRequest = {
  expectedRevision: number;
  canvasWidth: number;
  canvasHeight: number;
  elements: HmiElement[] | null;
};
export type HmiPublishRequest = { expectedRevision: number };
export type HmiVersionResponse = {
  id: string;
  screenId: string;
  versionNumber: number;
  status: HmiVersionStatus;
  revision: number;
  canvasWidth: number;
  canvasHeight: number;
  hasBackground: boolean;
  backgroundContentType: string | null;
  elements: HmiElement[];
  referencedTagCodes: string[];
  configHash: string | null;
  ownerActorId: string;
  createdBy: string;
  publishedBy: string | null;
  createdAt: string;
  publishedAt: string | null;
};
export type HmiTagLifecycle = "DRAFT" | "VERIFIED" | "ACTIVE" | "ARCHIVED";

export type HmiTagMeta = {
  tagCode: string;
  description: string | null;
  unit: string | null;
  dataType: "FLOAT" | "INT" | "BOOLEAN" | "STRING";
  writable: boolean;
  minValue: number | null;
  maxValue: number | null;
  lifecycle: HmiTagLifecycle;
};
export type HmiRuntimeScreen = {
  id: string;
  screenCode: string;
  name: string;
  isDefault: boolean;
  siteId: string;
  lineId: string;
};
export type HmiRuntimeResponse = {
  screen: HmiRuntimeScreen;
  version: HmiVersionResponse;
  tags: HmiTagMeta[];
};
export type HmiBackgroundResponse = {
  contentType: string;
  byteSize: number;
  revision: number;
};
export type HmiBackgroundRemoveResponse = { revision: number };
export type HmiFieldError = { field: string; message: string };
export type HmiErrorResponse = {
  code: string;
  message: string;
  fieldErrors: HmiFieldError[];
};

export class HmiApiError extends Error {
  readonly status: number;
  readonly body: HmiErrorResponse;
  constructor(status: number, body: HmiErrorResponse) {
    super(body.message);
    this.name = "HmiApiError";
    this.status = status;
    this.body = body;
  }
}

export const HMI_MAX_BACKGROUND_BYTES = 10_485_760;
export const HMI_DEFAULT_CANVAS = { width: 1280, height: 720 } as const;