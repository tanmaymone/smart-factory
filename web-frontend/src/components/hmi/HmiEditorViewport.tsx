"use client";

import {
  useCallback,
  useEffect,
  useRef,
  useState,
  type ReactNode,
  type PointerEvent as ReactPointerEvent,
} from "react";
import { HmiCanvasStage } from "@/components/hmi/HmiCanvasStage";
import {
  HmiSelectionHandles,
  HmiTriangleVertexHandles,
  type ResizeHandle,
} from "@/components/hmi/HmiSelectionFrame";
import { clampNorm, triangleVertsOrDefault, type HmiTriangleVerts } from "@/lib/hmi/shapeStyle";
import { placeElementAt } from "@/lib/hmi/bounds";
import {
  alignElements,
  distributeElements,
  matchSize,
  normalizeZOrder,
  nudgeElements,
  zOrderBackward,
  zOrderForward,
  zOrderToBack,
  zOrderToFront,
} from "@/lib/hmi/layout";
import { resolveGroupMoveDelta, type GuideLine } from "@/lib/hmi/snap";
import { hasCanvasLabel } from "@/lib/hmi/canvasLabel";
import { clientToCanvas, roundCanvasPoint, type CanvasRect } from "@/lib/hmi/viewport";
import { expandSelectionIds } from "@/lib/hmi/groups";
import { clamp } from "@/lib/hmiScale";
import type { HmiElement } from "@/lib/hmiTypes";
import { cn } from "@/lib/utils";

type DragMode =
  | { kind: "move"; ids: string[]; startX: number; startY: number; origin: Map<string, { x: number; y: number }> }
  | {
      kind: "resize";
      id: string;
      handle: ResizeHandle;
      startX: number;
      startY: number;
      orig: { x: number; y: number; w: number; h: number };
      aspect: number;
    }
  | { kind: "marquee"; x0: number; y0: number; x1: number; y1: number; additive: boolean }
  | { kind: "pan"; startX: number; startY: number; panX: number; panY: number }
  | { kind: "vertex"; id: string; index: number };

export type HmiEditorViewportProps = {
  canvasWidth: number;
  canvasHeight: number;
  elements: HmiElement[];
  hasBackground: boolean;
  screenId: string;
  versionId: string;
  backgroundRevision: number;
  selectedIds: string[];
  anchorId: string | null;
  canEdit: boolean;
  gridEnabled: boolean;
  gridSpacing: number;
  renderElement: (el: HmiElement) => ReactNode;
  onSelect: (ids: string[], anchorId: string | null) => void;
  onElementsChange: (next: HmiElement[], recordHistory: boolean) => void;
  zoom: number;
  setZoom: (z: number | ((prev: number) => number)) => void;
  pan: { x: number; y: number };
  setPan: (p: { x: number; y: number }) => void;
  onDropWidget?: (type: string, x: number, y: number) => void;
  onWidgetContextMenu?: (el: HmiElement, clientX: number, clientY: number) => void;
  editingElementId?: string | null;
  onBeginLabelEdit?: (id: string) => void;
};

function applyResize(
  orig: { x: number; y: number; w: number; h: number },
  handle: ResizeHandle,
  dx: number,
  dy: number,
  lockAspect: boolean,
  aspect: number,
  canvasWidth: number,
  canvasHeight: number,
): { x: number; y: number; width: number; height: number } {
  let { x, y } = orig;
  let w = orig.w;
  let h = orig.h;
  if (handle.includes("e")) w = orig.w + dx;
  if (handle.includes("w")) {
    w = orig.w - dx;
    x = orig.x + dx;
  }
  if (handle.includes("s")) h = orig.h + dy;
  if (handle.includes("n")) {
    h = orig.h - dy;
    y = orig.y + dy;
  }
  if (lockAspect) {
    if (Math.abs(dx) > Math.abs(dy)) h = w / aspect;
    else w = h * aspect;
  }
  const placed = placeElementAt(x, y, Math.max(1, Math.round(w)), Math.max(1, Math.round(h)), canvasWidth, canvasHeight);
  return { x: placed.x, y: placed.y, width: placed.width, height: placed.height };
}

export function HmiEditorViewport(props: HmiEditorViewportProps) {
  const {
    canvasWidth,
    canvasHeight,
    elements,
    canEdit,
    gridEnabled,
    gridSpacing,
    selectedIds,
    onSelect,
    onElementsChange,
  } = props;

  const zoom = props.zoom;
  const setZoom = props.setZoom;
  const pan = props.pan;
  const setPan = props.setPan;
  const [guides, setGuides] = useState<GuideLine[]>([]);
  const dragRef = useRef<DragMode | null>(null);
  const labelClickRef = useRef<{ id: string; at: number } | null>(null);
  const liveRef = useRef<{ elements: HmiElement[] } | null>(null);
  const [liveTick, setLiveTick] = useState(0);
  const stageWrapRef = useRef<HTMLDivElement>(null);
  const viewportRef = useRef<HTMLDivElement>(null);
  const suppressCanvasClickRef = useRef(false);

  const displayElements = liveRef.current?.elements ?? elements;

  const getCanvasRect = useCallback((): CanvasRect | null => {
    const el = stageWrapRef.current;
    if (!el) return null;
    const r = el.getBoundingClientRect();
    return { left: r.left, top: r.top, width: r.width, height: r.height };
  }, []);

  const pointerToCanvas = useCallback(
    (e: { clientX: number; clientY: number }, round = false) => {
      const rect = getCanvasRect();
      if (!rect) return { x: 0, y: 0 };
      const pt = clientToCanvas(e, rect, canvasWidth, canvasHeight);
      return round ? roundCanvasPoint(pt.x, pt.y) : pt;
    },
    [canvasWidth, canvasHeight, getCanvasRect],
  );

  const commitLive = useCallback(
    (recordHistory: boolean) => {
      if (liveRef.current) {
        const normalized = liveRef.current.elements.map((el) => {
          const placed = placeElementAt(
            el.x,
            el.y,
            el.width,
            el.height,
            canvasWidth,
            canvasHeight,
          );
          return { ...el, ...placed };
        });
        onElementsChange(normalized, recordHistory);
        liveRef.current = null;
        setLiveTick((t) => t + 1);
      }
    },
    [canvasHeight, canvasWidth, onElementsChange],
  );

  const onPointerMove = useCallback(
    (e: ReactPointerEvent) => {
      const mode = dragRef.current;
      if (!mode) return;
      const pt = pointerToCanvas(e);
      if (mode.kind === "marquee") {
        dragRef.current = { ...mode, x1: pt.x, y1: pt.y };
        setLiveTick((t) => t + 1);
        return;
      }
      if (mode.kind === "pan") {
        setPan({
          x: mode.panX + (e.clientX - mode.startX),
          y: mode.panY + (e.clientY - mode.startY),
        });
        return;
      }
      const base = liveRef.current?.elements ?? elements;
      if (mode.kind === "move") {
        const rawDx = pt.x - mode.startX;
        const rawDy = pt.y - mode.startY;
        const originBoxes = mode.ids
          .map((id) => {
            const o = mode.origin.get(id);
            const el = findEl(base, id);
            if (!o || !el) return null;
            return { x: o.x, y: o.y, width: el.width, height: el.height };
          })
          .filter((b): b is { x: number; y: number; width: number; height: number } => b != null);
        const anchorId = mode.ids[0];
        const anchorOrigin = anchorId ? mode.origin.get(anchorId) : null;
        const anchorEl = anchorId ? findEl(base, anchorId) : null;
        const alignmentMoving =
          anchorOrigin && anchorEl
            ? {
                x: anchorOrigin.x,
                y: anchorOrigin.y,
                width: anchorEl.width,
                height: anchorEl.height,
              }
            : null;
        const alignmentOthers = base
          .filter((el) => !mode.ids.includes(el.id))
          .map((el) => ({ x: el.x, y: el.y, width: el.width, height: el.height }));
        const { dx, dy, guides } = resolveGroupMoveDelta(
          originBoxes,
          rawDx,
          rawDy,
          canvasWidth,
          canvasHeight,
          gridSpacing,
          gridEnabled,
          alignmentMoving,
          alignmentOthers,
        );
        setGuides(guides);
        liveRef.current = {
          elements: base.map((el) => {
            const o = mode.origin.get(el.id);
            if (!o) return el;
            return { ...el, x: o.x + dx, y: o.y + dy };
          }),
        };
        setLiveTick((t) => t + 1);
        return;
      }
      if (mode.kind === "resize") {
        const dx = pt.x - mode.startX;
        const dy = pt.y - mode.startY;
        const geom = applyResize(
          { x: mode.orig.x, y: mode.orig.y, w: mode.orig.w, h: mode.orig.h },
          mode.handle,
          dx,
          dy,
          e.shiftKey,
          mode.aspect,
          canvasWidth,
          canvasHeight,
        );
        liveRef.current = {
          elements: base.map((el) =>
            el.id === mode.id
              ? { ...el, x: geom.x, y: geom.y, width: geom.width, height: geom.height }
              : el,
          ),
        };
        setLiveTick((t) => t + 1);
      }
      if (mode.kind === "vertex") {
        const el = findEl(base, mode.id);
        if (!el || el.type !== "SYMBOL" || el.symbolKey !== "TRIANGLE") return;
        const verts = triangleVertsOrDefault(el.triangleVerts ?? undefined);
        const nx = clampNorm((pt.x - el.x) / el.width);
        const ny = clampNorm((pt.y - el.y) / el.height);
        const nextVerts = verts.map((p, i) =>
          i === mode.index ? { x: nx, y: ny } : p,
        ) as HmiTriangleVerts;
        liveRef.current = {
          elements: base.map((item) =>
            item.id === mode.id ? { ...item, triangleVerts: nextVerts } : item,
          ),
        };
        setLiveTick((t) => t + 1);
      }
    },
    [pointerToCanvas, elements, canvasWidth, canvasHeight, gridEnabled, gridSpacing],
  );

  const endDrag = useCallback(() => {
    if (dragRef.current?.kind === "marquee") {
      const m = dragRef.current;
      const xMin = Math.min(m.x0, m.x1);
      const xMax = Math.max(m.x0, m.x1);
      const yMin = Math.min(m.y0, m.y1);
      const yMax = Math.max(m.y0, m.y1);
      const dragW = Math.abs(m.x1 - m.x0);
      const dragH = Math.abs(m.y1 - m.y0);
      if (dragW < 4 && dragH < 4) {
        if (!m.additive) onSelect([], null);
      } else {
        const hit = elements.filter(
          (el) =>
            el.x < xMax && el.x + el.width > xMin && el.y < yMax && el.y + el.height > yMin,
        );
        let hitIds = hit.map((h) => h.id);
        hitIds = expandSelectionIds(elements, hitIds);
        if (m.additive) {
          const merged = new Set([...selectedIds, ...hitIds]);
          hitIds = expandSelectionIds(elements, [...merged]);
        }
        onSelect(hitIds, hitIds[0] ?? null);
        suppressCanvasClickRef.current = true;
      }
    } else if (dragRef.current && dragRef.current.kind !== "pan") {
      commitLive(true);
    }
    dragRef.current = null;
    setGuides([]);
  }, [commitLive, elements, onSelect, selectedIds]);

  useEffect(() => {
    const up = () => endDrag();
    window.addEventListener("pointerup", up);
    return () => window.removeEventListener("pointerup", up);
  }, [endDrag]);

  const onWheel = useCallback((e: React.WheelEvent) => {
    if (e.ctrlKey || e.metaKey) {
      e.preventDefault();
      setZoom((z) => clamp(z * (e.deltaY < 0 ? 1.1 : 0.9), 0.25, 4));
    }
  }, []);

  void liveTick;

  return (
    <div
      ref={viewportRef}
      className="relative max-h-[min(70vh,720px)] min-h-[320px] overflow-hidden rounded-md border border-border bg-background"
      onWheel={onWheel}
      onPointerMove={onPointerMove}
    >
      <div
        className="flex size-full items-center justify-center overflow-auto p-4"
        style={{ cursor: dragRef.current?.kind === "pan" ? "grabbing" : undefined }}
      >
        <div
          className="w-full min-w-0 max-w-[960px]"
          style={{
            transform: `translate(${pan.x}px, ${pan.y}px) scale(${zoom})`,
            transformOrigin: "center center",
          }}
        >
          <div
            ref={stageWrapRef}
            className="relative w-full"
            onDragOver={(e) => e.preventDefault()}
            onDrop={(e) => {
              e.preventDefault();
              const type = e.dataTransfer.getData("application/x-hmi-widget");
              if (!type || !props.onDropWidget) return;
              const pt = pointerToCanvas(e, true);
              props.onDropWidget(type, pt.x, pt.y);
            }}
          >
            <HmiCanvasStage
              canvasWidth={canvasWidth}
              canvasHeight={canvasHeight}
              hasBackground={props.hasBackground}
              screenId={props.screenId}
              versionId={props.versionId}
              backgroundRevision={props.backgroundRevision}
              showGrid={gridEnabled}
              gridSpacing={gridSpacing}
              elements={displayElements}
              onCanvasClick={() => {
                if (suppressCanvasClickRef.current) {
                  suppressCanvasClickRef.current = false;
                  return;
                }
                onSelect([], null);
              }}
              onCanvasPointerDown={(e) => {
                if (!canEdit) return;
                const pt = pointerToCanvas(e);
                dragRef.current = {
                  kind: "marquee",
                  x0: pt.x,
                  y0: pt.y,
                  x1: pt.x,
                  y1: pt.y,
                  additive: e.shiftKey || e.metaKey || e.ctrlKey,
                };
                (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
              }}
              renderElement={(el) => {
                const selected = selectedIds.includes(el.id);
                const editing = props.editingElementId === el.id;
                return (
                  <div
                    className={cn(
                      "relative size-full",
                      canEdit && !editing && "cursor-move",
                      editing && "cursor-text",
                    )}
                    onDoubleClick={(e) => {
                      if (!canEdit || !hasCanvasLabel(el) || editing) return;
                      const target = e.target as HTMLElement;
                      if (target.closest("input, textarea, [data-hmi-resize], [data-hmi-vertex]")) return;
                      e.stopPropagation();
                      dragRef.current = null;
                      liveRef.current = null;
                      props.onBeginLabelEdit?.(el.id);
                    }}
                    onPointerDown={(e) => {
                      if (e.button !== 0) return;
                      const target = e.target as HTMLElement;
                      if (target.closest("input, textarea, select")) return;
                      if (editing) return;
                      e.stopPropagation();
                      const now = performance.now();
                      const prior = labelClickRef.current;
                      if (
                        canEdit &&
                        hasCanvasLabel(el) &&
                        prior?.id === el.id &&
                        now - prior.at < 400
                      ) {
                        dragRef.current = null;
                        liveRef.current = null;
                        labelClickRef.current = null;
                        props.onBeginLabelEdit?.(el.id);
                        return;
                      }
                      labelClickRef.current = { id: el.id, at: now };
                      const toggle = e.shiftKey || e.metaKey || e.ctrlKey;
                      let nextIds: string[];
                      if (toggle) {
                        if (selectedIds.includes(el.id)) {
                          nextIds = selectedIds.filter((id) => id !== el.id);
                          if (el.groupId) {
                            nextIds = nextIds.filter(
                              (id) =>
                                displayElements.find((x) => x.id === id)?.groupId !== el.groupId,
                            );
                          }
                        } else {
                          nextIds = expandSelectionIds(displayElements, [...selectedIds, el.id]);
                        }
                      } else {
                        nextIds = expandSelectionIds(displayElements, [el.id]);
                      }
                      onSelect(nextIds, el.id);
                      if (!canEdit || nextIds.length === 0) return;
                      const origin = new Map<string, { x: number; y: number }>();
                      for (const id of nextIds) {
                        const item = displayElements.find((x) => x.id === id);
                        if (item) origin.set(id, { x: item.x, y: item.y });
                      }
                      const pt = pointerToCanvas(e);
                      dragRef.current = {
                        kind: "move",
                        ids: nextIds,
                        startX: pt.x,
                        startY: pt.y,
                        origin,
                      };
                      (e.target as HTMLElement).setPointerCapture(e.pointerId);
                    }}
                    onContextMenu={(e) => {
                      e.preventDefault();
                      props.onWidgetContextMenu?.(el, e.clientX, e.clientY);
                    }}
                  >
                    {props.renderElement(el)}
                    {selected && selectedIds.length === 1 && canEdit ? (
                      el.type === "SYMBOL" && el.symbolKey === "TRIANGLE" ? (
                        <HmiTriangleVertexHandles
                          triangleVerts={el.triangleVerts}
                          onVertexStart={(index, ev) => {
                            dragRef.current = { kind: "vertex", id: el.id, index };
                            (ev.target as HTMLElement).setPointerCapture(ev.pointerId);
                          }}
                        />
                      ) : (
                        <HmiSelectionHandles
                          onResizeStart={(handle, ev) => {
                            const pt = pointerToCanvas(ev);
                            dragRef.current = {
                              kind: "resize",
                              id: el.id,
                              handle,
                              startX: pt.x,
                              startY: pt.y,
                              orig: { x: el.x, y: el.y, w: el.width, h: el.height },
                              aspect: el.width / el.height || 1,
                            };
                          }}
                        />
                      )
                    ) : null}
                  </div>
                );
              }}
            />
            {guides.map((g, i) => (
              <div
                key={`${g.orientation}-${g.position}-${i}`}
                className="pointer-events-none absolute bg-cyan-500/60"
                style={
                  g.orientation === "v"
                    ? {
                        left: `${(g.position / canvasWidth) * 100}%`,
                        top: 0,
                        width: 1,
                        height: "100%",
                      }
                    : {
                        top: `${(g.position / canvasHeight) * 100}%`,
                        left: 0,
                        height: 1,
                        width: "100%",
                      }
                }
              />
            ))}
            {dragRef.current?.kind === "marquee" ? (
              <div
                className="pointer-events-none absolute border border-dashed border-cyan-500/80 bg-cyan-500/10"
                style={{
                  left: `${(Math.min(dragRef.current.x0, dragRef.current.x1) / canvasWidth) * 100}%`,
                  top: `${(Math.min(dragRef.current.y0, dragRef.current.y1) / canvasHeight) * 100}%`,
                  width: `${(Math.abs(dragRef.current.x1 - dragRef.current.x0) / canvasWidth) * 100}%`,
                  height: `${(Math.abs(dragRef.current.y1 - dragRef.current.y0) / canvasHeight) * 100}%`,
                }}
              />
            ) : null}
          </div>
        </div>
      </div>
    </div>
  );
}

function findEl(els: HmiElement[], id: string): HmiElement | undefined {
  return els.find((e) => e.id === id);
}

export function useEditorLayoutActions(
  elements: HmiElement[],
  selectedIds: string[],
  anchorId: string | null,
  canvasWidth: number,
  canvasHeight: number,
  onElementsChange: (next: HmiElement[]) => void,
) {
  return {
    align: (mode: Parameters<typeof alignElements>[2]) =>
      onElementsChange(normalizeZOrder(alignElements(elements, selectedIds, mode))),
    distribute: (axis: "horizontal" | "vertical") =>
      onElementsChange(normalizeZOrder(distributeElements(elements, selectedIds, axis))),
    match: (mode: "width" | "height" | "both") =>
      onElementsChange(
        normalizeZOrder(matchSize(elements, selectedIds, anchorId ?? selectedIds[0] ?? "", mode)),
      ),
    zFront: () => onElementsChange(normalizeZOrder(zOrderToFront(elements, selectedIds))),
    zBack: () => onElementsChange(normalizeZOrder(zOrderToBack(elements, selectedIds))),
    zFwd: () => onElementsChange(normalizeZOrder(zOrderForward(elements, selectedIds))),
    zBwd: () => onElementsChange(normalizeZOrder(zOrderBackward(elements, selectedIds))),
    nudge: (dx: number, dy: number) =>
      onElementsChange(
        normalizeZOrder(nudgeElements(elements, selectedIds, dx, dy, canvasWidth, canvasHeight)),
      ),
    deleteSelected: () =>
      onElementsChange(elements.filter((e) => !selectedIds.includes(e.id))),
  };
}