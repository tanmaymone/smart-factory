"use client";

import { useCallback, useMemo, useState } from "react";
import { compressEvidenceImage } from "@/lib/compressEvidenceImage";

const MAX_COMPRESSED_BYTES = 1.5 * 1024 * 1024;

export type EvidenceBlob = { file: File; previewUrl: string; label: string };

function newRef(): string {
  return crypto.randomUUID().replace(/-/g, "").slice(0, 12);
}

export function useRoundEvidence() {
  const [byRef, setByRef] = useState<Record<string, EvidenceBlob>>({});
  const [rowRef, setRowRef] = useState<Record<string, string>>({});
  const [blocked, setBlocked] = useState<Record<string, string>>({});

  const reuseOptions = useMemo(
    () =>
      Object.entries(byRef).map(([evidenceRef, blob]) => ({
        evidenceRef,
        label: blob.label,
      })),
    [byRef],
  );

  const assignCapture = useCallback(async (rowKey: string, label: string, file: File) => {
    const compressed = await compressEvidenceImage(file);
    if (compressed.size > MAX_COMPRESSED_BYTES) {
      setBlocked((b) => ({ ...b, [rowKey]: "Photo is too large after compression (max 1.5 MB)." }));
      return;
    }
    setBlocked((b) => {
      const next = { ...b };
      delete next[rowKey];
      return next;
    });
    const evidenceRef = newRef();
    const previewUrl = URL.createObjectURL(compressed);
    setByRef((prev) => ({ ...prev, [evidenceRef]: { file: compressed, previewUrl, label } }));
    setRowRef((prev) => ({ ...prev, [rowKey]: evidenceRef }));
  }, []);

  const retake = useCallback((rowKey: string) => {
    setRowRef((prev) => {
      const next = { ...prev };
      delete next[rowKey];
      return next;
    });
    setBlocked((b) => {
      const next = { ...b };
      delete next[rowKey];
      return next;
    });
  }, []);

  const reuse = useCallback((rowKey: string, evidenceRef: string) => {
    if (!byRef[evidenceRef]) return;
    setRowRef((prev) => ({ ...prev, [rowKey]: evidenceRef }));
    setBlocked((b) => {
      const next = { ...b };
      delete next[rowKey];
      return next;
    });
  }, [byRef]);

  const resetAll = useCallback(() => {
    for (const blob of Object.values(byRef)) {
      URL.revokeObjectURL(blob.previewUrl);
    }
    setByRef({});
    setRowRef({});
    setBlocked({});
  }, [byRef]);

  const filesForRefs = useCallback(
    (refs: Set<string>) => {
      const map = new Map<string, File>();
      for (const ref of refs) {
        const blob = byRef[ref];
        if (blob) map.set(ref, blob.file);
      }
      return map;
    },
    [byRef],
  );

  return {
    rowRef,
    byRef,
    blocked,
    reuseOptions,
    assignCapture,
    retake,
    reuse,
    resetAll,
    filesForRefs,
  };
}