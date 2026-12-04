export type TextSegment = { type: "text" | "token"; value: string };

const PATTERNS: { regex: RegExp }[] = [
  { regex: /(?:https?|ssl|opc\.tcp):\/\/[^\s,;)]+/g },
  { regex: /\/api\/[^\s,;)]+/g },
  { regex: /(?:infra|scripts)\/[^\s,;)]+/g },
  { regex: /[\w.-]+\.(?:yml|yaml|conf|md|ps1|crt|json)/g },
  { regex: /app\.[a-z0-9.-]+/g },
  { regex: /\b[A-Z][A-Z0-9]*(?:_[A-Z0-9]+)+\b/g },
  { regex: /\^[^\s]+/g },
  { regex: /:\d{4,5}/g },
];

type Match = { start: number; end: number; value: string };

function collectMatches(input: string): Match[] {
  const matches: Match[] = [];
  for (const { regex } of PATTERNS) {
    const re = new RegExp(regex.source, regex.flags);
    let m: RegExpExecArray | null;
    while ((m = re.exec(input)) !== null) {
      matches.push({ start: m.index, end: m.index + m[0].length, value: m[0] });
    }
  }
  matches.sort((a, b) => a.start - b.start || b.end - a.end);
  const kept: Match[] = [];
  let cursor = -1;
  for (const match of matches) {
    if (match.start >= cursor) {
      kept.push(match);
      cursor = match.end;
    }
  }
  return kept;
}

export function tokenizeTechnicalText(input: string): TextSegment[] {
  if (!input) return [];
  const matches = collectMatches(input);
  if (matches.length === 0) return [{ type: "text", value: input }];
  const segments: TextSegment[] = [];
  let pos = 0;
  for (const match of matches) {
    if (match.start > pos) {
      segments.push({ type: "text", value: input.slice(pos, match.start) });
    }
    segments.push({ type: "token", value: match.value });
    pos = match.end;
  }
  if (pos < input.length) {
    segments.push({ type: "text", value: input.slice(pos) });
  }
  return segments;
}