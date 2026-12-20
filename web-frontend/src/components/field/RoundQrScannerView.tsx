"use client";

import { useEffect, useRef, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { PageTitleWithInfo } from "@/components/help/PageTitleWithInfo";
import { Button } from "@/components/ui/button";
import { grantQrScan } from "@/lib/roundQrGrant";

function extractTokenFromScan(text: string): string | null {
  const trimmed = text.trim();
  const match = trimmed.match(/\/round\/scan\/([0-9a-fA-F-]{36})/);
  if (match) return match[1];
  if (/^[0-9a-fA-F-]{36}$/.test(trimmed)) return trimmed;
  return null;
}

export function RoundQrScannerView() {
  const router = useRouter();
  const videoRef = useRef<HTMLVideoElement>(null);
  const [error, setError] = useState<string | null>(null);
  const [retryKey, setRetryKey] = useState(0);

  useEffect(() => {
    let active = true;
    let controls: { stop: () => void } | null = null;

    async function start() {
      if (typeof window === "undefined" || !window.isSecureContext) {
        setError("Camera and QR scanning require HTTPS (or localhost).");
        return;
      }
      try {
        const { BrowserQRCodeReader } = await import("@zxing/browser");
        const reader = new BrowserQRCodeReader();
        const stream = await navigator.mediaDevices.getUserMedia({
          video: { facingMode: { ideal: "environment" } },
          audio: false,
        });
        if (!active || !videoRef.current) {
          stream.getTracks().forEach((t) => t.stop());
          return;
        }
        videoRef.current.srcObject = stream;
        await videoRef.current.play();
        controls = await reader.decodeFromVideoDevice(undefined, videoRef.current, (result, err) => {
          if (!active || !result) {
            if (err && err.name !== "NotFoundException") {
              /* ignore frame noise */
            }
            return;
          }
          const token = extractTokenFromScan(result.getText());
          if (!token) return;
          grantQrScan(token);
          controls?.stop();
          router.push(`/round/scan/${token}`);
        });
      } catch (err) {
        if (!active) return;
        if (err instanceof DOMException && err.name === "NotAllowedError") {
          setError("Camera permission denied. Allow camera access and tap Retry.");
        } else {
          setError(err instanceof Error ? err.message : "Camera unavailable");
        }
      }
    }

    const video = videoRef.current;
    void start();
    return () => {
      active = false;
      controls?.stop();
      const media = video?.srcObject;
      if (media instanceof MediaStream) {
        media.getTracks().forEach((t) => t.stop());
      }
    };
  }, [router, retryKey]);

  return (
    <div className="flex flex-col gap-4">
      <PageTitleWithInfo termId="round.scanner.title" variant="field">
        <h1 className="font-display text-xl font-semibold uppercase tracking-wide text-amber-400">
          Scan equipment QR
        </h1>
      </PageTitleWithInfo>
      <div className="relative aspect-[3/4] overflow-hidden rounded-md border border-zinc-700 bg-black">
        <video ref={videoRef} className="h-full w-full object-cover" playsInline muted />
      </div>
      {error ? (
        <p className="text-sm text-amber-300" role="alert">
          {error}
        </p>
      ) : (
        <p className="text-sm text-zinc-400">Point the camera at the equipment QR label.</p>
      )}
      <Button
        type="button"
        variant="secondary"
        className="min-h-12 border-zinc-600"
        onClick={() => {
          setError(null);
          setRetryKey((k) => k + 1);
        }}
      >
        Retry camera
      </Button>
      <Button type="button" variant="ghost" className="min-h-12" asChild>
        <Link href="/round/sign-in">Back to sign-in</Link>
      </Button>
    </div>
  );
}