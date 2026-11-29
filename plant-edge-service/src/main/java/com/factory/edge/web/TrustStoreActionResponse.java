package com.factory.edge.web;

public record TrustStoreActionResponse(String action, String thumbprintSha256, String phase, String message) {}