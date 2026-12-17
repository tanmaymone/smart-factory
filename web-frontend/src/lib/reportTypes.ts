export type ReportScope = "MANUAL_ONLY" | "REGISTERED_ONLY" | "COMBINED";
export type AggregationMode = "LAST_IN_BUCKET" | "AVG" | "MIN_MAX_AVG";
export type CombinedLayout = "SECTIONS" | "ALIGNED_GRID";
export type ReportFileFormat = "PDF" | "XLSX" | "CSV";

export type ReportErrorResponse = {
  code: string;
  message: string;
  fieldErrors: { field: string; message: string }[];
};

export type SiteBrandingResponse = {
  siteId: string;
  plantName: string;
  storedPlantDisplayName: string | null;
  logoPresent: boolean;
  logoContentType: string | null;
  updatedAt: string | null;
};

export type SiteBrandingUpdateRequest = {
  plantDisplayName?: string | null;
};

export type AreaSummaryResponse = {
  id: string;
  name: string;
  linkedTagCount: number;
  catalogParamCount: number;
};

export type ReportWarning = { code: string; message: string };

export type AreaReportPreviewResponse = {
  docNo: string | null;
  revNo: number;
  effectiveDate: string | null;
  formatVersionId: string;
  formatStatus: string;
  plantName: string;
  logbookCaption: string;
  logoPresent: boolean;
  areaName: string;
  reportScope: ReportScope;
  from: string;
  to: string;
  resolvedInterval: string;
  aggregationMode: AggregationMode;
  combinedLayout: CombinedLayout;
  bucketCount: number;
  manualRowCount: number;
  registeredColumnCount: number;
  warnings: ReportWarning[];
};

export type AreaReportRequest = {
  siteId: string;
  lineId: string;
  areaId: string;
  reportScope: ReportScope;
  from?: string;
  to?: string;
  interval?: string;
  aggregationMode?: AggregationMode;
  format?: ReportFileFormat;
  formatVersionId?: string;
};

export type FormatVersionSummaryResponse = {
  formatId: string;
  versionId: string;
  reportScope: ReportScope;
  status: string;
  revNo: number | null;
  versionNumber: number;
};

export type ReportVersionResponse = {
  id: string;
  formatId: string;
  siteId: string;
  lineId: string;
  areaId: string;
  reportScope: ReportScope;
  versionNumber: number;
  status: string;
  draftRevision: number;
  revNo: number | null;
  docNo: string | null;
  effectiveDate: string | null;
  captionTemplate: string;
  formatConfig: unknown;
  configHash: string | null;
  createdBy: string;
  createdAt: string;
  publishedBy: string | null;
  publishedAt: string | null;
};

export type ReportDraftCreateRequest = {
  siteId: string;
  lineId: string;
  areaId: string;
  reportScope: ReportScope;
};

export type ReportPublishRequest = {
  expectedDraftRevision: number;
  docNo: string;
  effectiveDate: string;
};

export type LogbookAreaResponse = {
  id: string;
  siteId: string;
  lineId: string;
  name: string;
};