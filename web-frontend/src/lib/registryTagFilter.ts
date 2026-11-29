import type { RegistryLifecycle, TagMapping } from "@/lib/types";

export function tagLifecycleValue(tag: TagMapping): RegistryLifecycle {
  return tag.lifecycle ?? "DRAFT";
}

export function filterRegistryTags(
  tags: TagMapping[],
  query: {
    searchQuery: string;
    lifecycleFilter: "all" | RegistryLifecycle;
  },
): TagMapping[] {
  const needle = query.searchQuery.trim().toLowerCase();
  return tags.filter((tag) => {
    if (query.lifecycleFilter !== "all" && tagLifecycleValue(tag) !== query.lifecycleFilter) {
      return false;
    }
    if (!needle) return true;
    const code = tag.tagCode.toLowerCase();
    const desc = (tag.description ?? "").toLowerCase();
    return code.includes(needle) || desc.includes(needle);
  });
}