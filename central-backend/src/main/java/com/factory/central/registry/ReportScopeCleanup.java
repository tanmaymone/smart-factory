package com.factory.central.registry;

public interface ReportScopeCleanup {

    void purgeForSite(String siteId);

    void purgeForLine(String siteId, String lineId);
}