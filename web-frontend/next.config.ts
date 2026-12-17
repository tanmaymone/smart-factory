import type { NextConfig } from "next";

const backendOrigin = process.env.BACKEND_ORIGIN ?? "http://localhost:8080";

const nextConfig: NextConfig = {
  output: "standalone",
  cacheComponents: true,
  partialPrefetching: true,
  turbopack: {
    rules: {
      "*.css": {
        loaders: ["@tailwindcss/turbopack"],
        as: "*.css",
      },
    },
  },
  async rewrites() {
    return [
      {
        source: "/api/telemetry/:path*",
        destination: `${backendOrigin}/api/telemetry/:path*`,
      },
      {
        source: "/api/registry/:path*",
        destination: `${backendOrigin}/api/registry/:path*`,
      },
      {
        source: "/api/onboarding/:path*",
        destination: `${backendOrigin}/api/onboarding/:path*`,
      },
      {
        source: "/api/access/:path*",
        destination: `${backendOrigin}/api/access/:path*`,
      },
      {
        source: "/api/auth/:path*",
        destination: `${backendOrigin}/api/auth/:path*`,
      },
      {
        source: "/api/stream/:path*",
        destination: `${backendOrigin}/api/stream/:path*`,
      },
      {
        source: "/api/commands/:path*",
        destination: `${backendOrigin}/api/commands/:path*`,
      },
      {
        source: "/api/commands",
        destination: `${backendOrigin}/api/commands`,
      },
      {
        source: "/api/logbook/:path*",
        destination: `${backendOrigin}/api/logbook/:path*`,
      },
      {
        source: "/api/report/:path*",
        destination: `${backendOrigin}/api/report/:path*`,
      },
      {
        source: "/api/recipes",
        destination: `${backendOrigin}/api/recipes`,
      },
      {
        source: "/api/recipes/:path*",
        destination: `${backendOrigin}/api/recipes/:path*`,
      },
      {
        source: "/api/batches",
        destination: `${backendOrigin}/api/batches`,
      },
      {
        source: "/api/batches/:path*",
        destination: `${backendOrigin}/api/batches/:path*`,
      },
      {
        source: "/api/batch-ai/:path*",
        destination: `${backendOrigin}/api/batch-ai/:path*`,
      },
      {
        source: "/api/hmi/:path*",
        destination: `${backendOrigin}/api/hmi/:path*`,
      },
      {
        source: "/api/shift-reports/:path*",
        destination: `${backendOrigin}/api/shift-reports/:path*`,
      },
    ];
  },
};

export default nextConfig;
