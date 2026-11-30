"use client";

import { useRef, useState } from "react";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Textarea } from "@/components/ui/textarea";
import { importTagsBatch } from "@/lib/registryApi";
import { parseTagImport } from "@/lib/onboardingTagImport";
import type { TagMappingRequest } from "@/lib/types";

type Props = {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  siteId: string;
  lineId: string;
  onImported: () => void;
};

export function RegistryTagImportDialog({
  open,
  onOpenChange,
  siteId,
  lineId,
  onImported,
}: Props) {
  const fileRef = useRef<HTMLInputElement>(null);
  const [importText, setImportText] = useState("");
  const [drafts, setDrafts] = useState<TagMappingRequest[]>([]);
  const [parseError, setParseError] = useState<string | null>(null);
  const [notice, setNotice] = useState<{ tone: "ok" | "err"; text: string } | null>(null);
  const [busy, setBusy] = useState(false);

  const applyText = (text: string) => {
    setImportText(text);
    const parsed = parseTagImport(text, { siteId, lineId, endpointUrl: "" });
    if (parsed.error) {
      setParseError(parsed.error);
      setDrafts([]);
      return;
    }
    setParseError(null);
    setDrafts(parsed.drafts);
    setNotice(null);
  };

  const resetAndClose = () => {
    if (busy) return;
    setImportText("");
    setDrafts([]);
    setParseError(null);
    setNotice(null);
    onOpenChange(false);
  };

  const onSubmit = async () => {
    if (busy || drafts.length === 0 || parseError) return;
    setBusy(true);
    setNotice(null);
    const result = await importTagsBatch(drafts);
    setBusy(false);
    if (!result.ok) {
      const failed = result.body?.failed;
      const created = result.body?.created ?? 0;
      const updated = result.body?.updated ?? 0;
      setNotice({
        tone: "err",
        text:
          result.error.message +
          (failed != null ? ` · failed ${failed}, created ${created}, updated ${updated}` : ""),
      });
      return;
    }
    const body = result.body;
    setNotice({
      tone: "ok",
      text: `Imported ${body.created ?? 0} new, ${body.updated ?? 0} updated.`,
    });
    onImported();
    resetAndClose();
  };

  return (
    <Dialog
      open={open}
      onOpenChange={(next) => {
        if (!next) resetAndClose();
        else onOpenChange(true);
      }}
    >
      <DialogContent className="max-w-2xl">
        <DialogHeader>
          <DialogTitle>Import tags</DialogTitle>
          <DialogDescription>
            Paste JSON or CSV for site <span className="font-mono text-secondary-foreground">{siteId}</span> /{" "}
            <span className="font-mono text-secondary-foreground">{lineId}</span>. Rows default to DRAFT via batch
            upsert. Include <span className="font-mono">endpointUrl</span> per row when not in the file.
          </DialogDescription>
        </DialogHeader>
        <div className="flex flex-col gap-3">
          <div className="flex flex-wrap gap-2">
            <Button
              type="button"
              variant="secondary"
              size="sm"
              disabled={busy}
              onClick={() => fileRef.current?.click()}
            >
              Upload CSV/JSON
            </Button>
            <input
              ref={fileRef}
              type="file"
              accept=".csv,.json,.txt,text/csv,application/json"
              className="hidden"
              onChange={async (event) => {
                const file = event.target.files?.[0];
                event.target.value = "";
                if (!file) return;
                applyText(await file.text());
              }}
            />
            <span className="self-center font-mono text-sm text-muted-foreground">
              Parsed: {drafts.length} row{drafts.length === 1 ? "" : "s"}
            </span>
          </div>
          <Textarea
            className="min-h-40 font-mono text-xs"
            disabled={busy}
            value={importText}
            placeholder='[{"tagCode":"TEMP_101", ...}] or CSV with batch header'
            onChange={(event) => applyText(event.target.value)}
          />
          {parseError ? <p className="text-sm text-rose-400">{parseError}</p> : null}
          {notice ? (
            <p className={notice.tone === "ok" ? "text-sm text-emerald-400" : "text-sm text-rose-400"}>
              {notice.text}
            </p>
          ) : null}
        </div>
        <DialogFooter>
          <Button variant="secondary" disabled={busy} onClick={resetAndClose}>
            Cancel
          </Button>
          <Button
            variant="default"
            disabled={busy || drafts.length === 0 || parseError != null}
            onClick={() => void onSubmit()}
          >
            {busy ? "Importing…" : "Import"}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}