import { clsx, type ClassValue } from "clsx";
import { extendTailwindMerge } from "tailwind-merge";

/** Tailwind v4 `@theme` font size `text-compact` must merge with `text-*` color utilities. */
const twMerge = extendTailwindMerge({
  extend: {
    theme: {
      text: ["compact"],
    },
  },
});

export function cn(...inputs: ClassValue[]) {
  return twMerge(clsx(inputs));
}
