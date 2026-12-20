import { useCallback, useRef } from "react";

/** Returns a monotonic generation id; abandon results when `gen !== getGeneration()` at resolve time. */
export function useScopedRequestGeneration() {
  const genRef = useRef(0);

  const bumpGeneration = useCallback(() => {
    genRef.current += 1;
    return genRef.current;
  }, []);

  const getGeneration = useCallback(() => genRef.current, []);

  const isCurrentGeneration = useCallback((gen: number) => gen === genRef.current, []);

  return { bumpGeneration, getGeneration, isCurrentGeneration, generationRef: genRef };
}