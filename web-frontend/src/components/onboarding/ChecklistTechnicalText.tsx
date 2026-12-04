import { tokenizeTechnicalText } from "@/lib/checklistTechnicalText";

export function ChecklistTechnicalText({ text }: { text: string }) {
  const segments = tokenizeTechnicalText(text);
  return (
    <>
      {segments.map((seg, i) =>
        seg.type === "token" ? (
          <span
            key={`${i}-${seg.value}`}
            className="font-mono text-xs rounded-sm bg-secondary px-1 py-0.5 text-secondary-foreground"
          >
            {seg.value}
          </span>
        ) : (
          <span key={`${i}-t`}>{seg.value}</span>
        ),
      )}
    </>
  );
}