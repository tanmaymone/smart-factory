"use client";

import { EvidenceReviewLine } from "@/components/logbook/EvidenceReviewLine";
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import type { EvidenceReviewView } from "@/lib/logbookTypes";

type Props = {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  evidenceUrl: string | null | undefined;
  title?: string;
  evidenceReview?: EvidenceReviewView | null;
};

export function LogbookEvidenceLightbox({
  open,
  onOpenChange,
  evidenceUrl,
  title = "Evidence",
  evidenceReview,
}: Props) {
  if (!evidenceUrl) return null;
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-lg border-border bg-card">
        <DialogHeader>
          <DialogTitle className="font-display text-sm tracking-wide">{title}</DialogTitle>
        </DialogHeader>
        {/* eslint-disable-next-line @next/next/no-img-element */}
        <img
          src={evidenceUrl}
          alt={title}
          className="max-h-[70vh] w-full rounded-md border border-border object-contain"
        />
        {evidenceReview ? <EvidenceReviewLine review={evidenceReview} /> : null}
      </DialogContent>
    </Dialog>
  );
}