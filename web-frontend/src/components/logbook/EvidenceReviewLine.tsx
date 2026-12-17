import type { EvidenceReviewView } from "@/lib/logbookTypes";

export function EvidenceReviewLine({ review }: { review: EvidenceReviewView | null | undefined }) {
  if (!review) return null;
  if (review.verdict === "PENDING") {
    return <p className="text-xs text-muted-foreground">Photo check running</p>;
  }
  if (review.verdict === "OK") {
    return <p className="text-xs text-muted-foreground">Photo check OK</p>;
  }
  if (review.verdict === "NOT_OK") {
    return (
      <p className="text-xs text-amber-400/90">
        Photo check: {review.issues ?? "Review flagged a mismatch"}
      </p>
    );
  }
  return (
    <p className="text-xs text-muted-foreground">
      Photo check unavailable{review.issues ? ` — ${review.issues}` : ""}
    </p>
  );
}