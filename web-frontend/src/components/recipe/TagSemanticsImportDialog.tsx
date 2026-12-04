"use client";

import { useState } from "react";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import { importTagSemantics, type RecipeApiError } from "@/lib/recipeApi";
import type { TagSemanticsImportResponse } from "@/lib/recipeTypes";

export function TagSemanticsImportDialog({
  open,
  siteId,
  lineId,
  onOpenChange,
  onImported,
}: {
  open: boolean;
  siteId: string;
  lineId: string;
  onOpenChange: (open: boolean) => void;
  onImported: () => void;
}) {
  const [format, setFormat] = useState<"json" | "csv">("json");
  const [text, setText] = useState("");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<RecipeApiError | null>(null);
  const [result, setResult] = useState<TagSemanticsImportResponse | null>(null);

  const submit = async () => {
    setLoading(true);
    setError(null);
    setResult(null);
    try {
      const contentType = format === "csv" ? "text/csv" : "application/json";
      void contentType;
      const res = await importTagSemantics(siteId, lineId, text, format);
      setResult(res);
      if (res.failed === 0) onImported();
    } catch (e) {
      setError(e as RecipeApiError);
    } finally {
      setLoading(false);
    }
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Import tag semantics</DialogTitle>
          <DialogDescription>JSON array or CSV (tagCode, signalRole, …)</DialogDescription>
        </DialogHeader>
        <div className="flex gap-2">
          <Button
            type="button"
            variant={format === "json" ? "default" : "secondary"}
            onClick={() => setFormat("json")}
          >
            JSON
          </Button>
          <Button
            type="button"
            variant={format === "csv" ? "default" : "secondary"}
            onClick={() => setFormat("csv")}
          >
            CSV
          </Button>
        </div>
        <div className="space-y-1">
          <Label>Paste or edit payload</Label>
          <Textarea rows={8} value={text} onChange={(e) => setText(e.target.value)} />
        </div>
        {error ? (
          <p className="text-sm text-rose-400" role="alert">
            {error.code}: {error.message}
          </p>
        ) : null}
        {result ? (
          <div className="max-h-48 overflow-y-auto text-sm" data-testid="import-result">
            <p>
              {result.created} created · {result.updated} updated · {result.failed} failed
            </p>
            <table className="mt-2 w-full text-compact">
              <thead>
                <tr className="text-left text-muted-foreground">
                  <th>Line</th>
                  <th>Tag</th>
                  <th>Outcome</th>
                </tr>
              </thead>
              <tbody>
                {result.rows.map((row) => (
                  <tr key={row.index}>
                    <td>{row.sourceLine ?? "—"}</td>
                    <td>{row.tagCode ?? "—"}</td>
                    <td>
                      {row.outcome}
                      {row.errors.length
                        ? ` · ${row.errors.map((err) => err.message).join("; ")}`
                        : ""}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : null}
        <DialogFooter>
          <Button type="button" disabled={loading || !text.trim()} onClick={() => void submit()}>
            Import
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}