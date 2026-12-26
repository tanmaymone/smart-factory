"use client";

import { Settings } from "lucide-react";
import { CommandButtonWithInfo } from "@/components/help/CommandButtonWithInfo";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import type { Protocol, RegistryLifecycle } from "@/lib/types";

const PROTOCOLS: Protocol[] = ["OPC_UA", "S7", "MODBUS_TCP", "BACNET_IP"];
const LIFECYCLES: RegistryLifecycle[] = ["ACTIVE", "VERIFIED", "DRAFT"];

export function RegistryTagFilters({
  protocol,
  writableFilter,
  searchQuery,
  lifecycleFilter,
  onProtocolChange,
  onWritableChange,
  onSearchQueryChange,
  onLifecycleFilterChange,
  onOpenScopeSettings,
  onCreate,
  onImport,
}: {
  protocol: string;
  writableFilter: "all" | "true" | "false";
  searchQuery: string;
  lifecycleFilter: "all" | RegistryLifecycle;
  onProtocolChange: (protocol: string) => void;
  onWritableChange: (value: "all" | "true" | "false") => void;
  onSearchQueryChange: (value: string) => void;
  onLifecycleFilterChange: (value: "all" | RegistryLifecycle) => void;
  onOpenScopeSettings?: () => void;
  onCreate?: () => void;
  onImport?: () => void;
}) {
  return (
    <div className="flex flex-wrap items-end justify-between gap-3 rounded-lg border border-border bg-card/80 px-4 py-3">
      <div className="flex flex-wrap items-end gap-3">
        {onOpenScopeSettings ? (
          <Button
            type="button"
            variant="ghost"
            size="sm"
            className="mb-0.5 h-9 w-9 px-0 text-muted-foreground hover:text-foreground"
            aria-label="Scope display words"
            onClick={onOpenScopeSettings}
          >
            <Settings className="h-4 w-4" aria-hidden />
          </Button>
        ) : null}
        <div className="flex min-w-[12rem] flex-1 flex-col gap-1.5 sm:min-w-[14rem] sm:max-w-xs">
          <Label htmlFor="reg-tag-search">Search</Label>
          <Input
            id="reg-tag-search"
            placeholder="Tag code or description"
            value={searchQuery}
            onChange={(event) => onSearchQueryChange(event.target.value)}
          />
        </div>
        <div className="flex min-w-[10rem] flex-col gap-1.5">
          <Label>Protocol</Label>
          <Select
            value={protocol || "ALL"}
            onValueChange={(value) => onProtocolChange(value === "ALL" ? "" : value)}
          >
            <SelectTrigger>
              <SelectValue placeholder="All protocols" />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">All protocols</SelectItem>
              {PROTOCOLS.map((item) => (
                <SelectItem key={item} value={item}>
                  {item}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="flex min-w-[10rem] flex-col gap-1.5">
          <Label>Writable</Label>
          <Select
            value={writableFilter}
            onValueChange={(value) =>
              onWritableChange(value as "all" | "true" | "false")
            }
          >
            <SelectTrigger>
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="all">All</SelectItem>
              <SelectItem value="true">Writable</SelectItem>
              <SelectItem value="false">Read-only</SelectItem>
            </SelectContent>
          </Select>
        </div>
        <div className="flex min-w-[10rem] flex-col gap-1.5">
          <Label>Lifecycle</Label>
          <Select
            value={lifecycleFilter}
            onValueChange={(value) =>
              onLifecycleFilterChange(value as "all" | RegistryLifecycle)
            }
          >
            <SelectTrigger>
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="all">All</SelectItem>
              {LIFECYCLES.map((item) => (
                <SelectItem key={item} value={item}>
                  {item}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
      </div>
      <div className="flex flex-wrap gap-2">
        {onImport ? (
          <CommandButtonWithInfo termId="registry.import-tags" showDisclosure={false}>
            <Button type="button" variant="secondary" onClick={onImport}>
              Import CSV/JSON
            </Button>
          </CommandButtonWithInfo>
        ) : null}
        {onCreate ? (
          <CommandButtonWithInfo termId="registry.create-tag" showDisclosure={false}>
            <Button type="button" variant="default" onClick={onCreate}>
              New tag
            </Button>
          </CommandButtonWithInfo>
        ) : null}
      </div>
    </div>
  );
}