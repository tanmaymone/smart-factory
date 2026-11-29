export type MiddleTruncateOptions = {
  maxLength?: number;
};

const DEFAULT_MAX = 44;

/**
 * Middle-truncates long OPC UA node ids (nsu=/ns= URIs) while preserving
 * the qualifier prefix and the ;i=/;s= suffix.
 */
export function middleTruncateExternalAddress(
  full: string,
  options?: MiddleTruncateOptions,
): string {
  const text = full.trim();
  if (!text) return text;
  const maxLength = options?.maxLength ?? DEFAULT_MAX;
  if (text.length <= maxLength) return text;

  const uriMatch = /^(nsu?=)(.+)(;[is]=.+)$/i.exec(text);
  if (!uriMatch) {
    return ellipsisMiddle(text, maxLength);
  }

  const [, prefix, uriBody, suffix] = uriMatch;
  const tail = lastPathSegment(uriBody);
  const headBudget = maxLength - prefix.length - suffix.length - tail.length - 1;
  if (headBudget < 8) {
    return ellipsisMiddle(text, maxLength);
  }

  const headSlice = uriBody.slice(0, headBudget);
  const shortened = `${prefix}${headSlice}…${tail}${suffix}`;
  if (shortened.length <= maxLength) return shortened;
  return ellipsisMiddle(text, maxLength);
}

function lastPathSegment(uriBody: string): string {
  const trimmed = uriBody.replace(/[/\\]+$/, "");
  const slash = Math.max(trimmed.lastIndexOf("/"), trimmed.lastIndexOf("\\"));
  if (slash < 0) return "";
  const segment = trimmed.slice(slash);
  return uriBody.endsWith("/") || uriBody.endsWith("\\") ? `${segment}/` : segment;
}

function ellipsisMiddle(text: string, maxLength: number): string {
  if (text.length <= maxLength) return text;
  const keep = Math.max(4, Math.floor((maxLength - 1) / 2));
  return `${text.slice(0, keep)}…${text.slice(-keep)}`;
}