import type { RegistryLifecycle, TagMapping } from "@/lib/types";

/** OPC UA tags on this line stamped with the tested endpoint URL (commission set). */
export function commissionTargetTags(tags: TagMapping[], testedEndpointUrl: string): TagMapping[] {
  const endpoint = testedEndpointUrl.trim();
  if (!endpoint) return [];
  return tags.filter(
    (tag) => tag.protocol === "OPC_UA" && tag.endpointUrl.trim() === endpoint,
  );
}

export function commissionTargetCodes(tags: TagMapping[], testedEndpointUrl: string): string[] {
  return commissionTargetTags(tags, testedEndpointUrl).map((tag) => tag.tagCode.trim());
}

export function commissionLifecycleCounts(tags: TagMapping[]): {
  draft: number;
  verified: number;
  active: number;
} {
  let draft = 0;
  let verified = 0;
  let active = 0;
  for (const tag of tags) {
    if (tag.lifecycle === "DRAFT") draft += 1;
    else if (tag.lifecycle === "VERIFIED") verified += 1;
    else if (tag.lifecycle === "ACTIVE") active += 1;
  }
  return { draft, verified, active };
}

export function commissionScopeFullyActive(
  siteLifecycle: RegistryLifecycle | undefined,
  lineLifecycle: RegistryLifecycle | undefined,
  targets: TagMapping[],
): boolean {
  if (siteLifecycle !== "ACTIVE" || lineLifecycle !== "ACTIVE") return false;
  if (targets.length === 0) return false;
  return targets.every((tag) => tag.lifecycle === "ACTIVE");
}