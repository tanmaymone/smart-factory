import Image from "next/image";
import { cn } from "@/lib/utils";

export const BRAND_LOGO_SRC = "/smart-factory-logo.png";

type BrandLogoProps = {
  priority?: boolean;
  className?: string;
};

export function BrandLogo({ priority = false, className }: BrandLogoProps) {
  return (
    <Image
      src={BRAND_LOGO_SRC}
      alt="Smart Factory"
      width={40}
      height={40}
      priority={priority}
      className={cn(
        "h-10 w-10 shrink-0 object-contain",
        className,
      )}
    />
  );
}