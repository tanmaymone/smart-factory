"use client";

import React, { useEffect, useRef, useState } from "react";
import { AnimatePresence, motion } from "motion/react";
import { cn } from "@/lib/utils";

export const GlowingStarsBackgroundCard = ({
  className,
  children,
  layout = "default",
  illustrationClassName,
  starDim = "#666",
  starBright = "#fff",
  glowClassName,
}: {
  className?: string;
  children?: React.ReactNode;
  /** default = Aceternity demo; overlay = full-card (avoid on forms); overlay-header = top band only */
  layout?: "default" | "overlay" | "overlay-header";
  illustrationClassName?: string;
  starDim?: string;
  starBright?: string;
  glowClassName?: string;
}) => {
  const [mouseEnter, setMouseEnter] = useState(false);

  const intensifyOnHover = layout !== "overlay-header";

  const illustration = (
    <Illustration
      mouseEnter={mouseEnter}
      intensifyOnHover={intensifyOnHover}
      className={illustrationClassName}
      starDim={starDim}
      starBright={starBright}
      glowClassName={glowClassName}
    />
  );

  return (
    <div
      onMouseEnter={() => {
        setMouseEnter(true);
      }}
      onMouseLeave={() => {
        setMouseEnter(false);
      }}
      className={cn(
        layout === "default" &&
          "h-full max-h-[20rem] w-full max-w-md rounded-xl border border-[#eaeaea] bg-[linear-gradient(110deg,#333_0.6%,#222)] p-4 dark:border-neutral-600",
        (layout === "overlay" || layout === "overlay-header") && "relative overflow-hidden",
        className
      )}
    >
      {layout === "overlay" ? (
        <div className="pointer-events-none absolute inset-0 flex items-center justify-center opacity-90">
          {illustration}
        </div>
      ) : null}
      {layout === "overlay-header" ? (
        <div
          className="pointer-events-none absolute inset-x-0 top-0 z-0 h-[8.5rem] overflow-hidden opacity-50 [mask-image:linear-gradient(180deg,#000_0%,#000_40%,transparent_100%)]"
          aria-hidden
        >
          <div className="flex h-full items-start justify-center pt-1">{illustration}</div>
        </div>
      ) : null}
      {layout === "default" ? (
        <div className="flex items-center justify-center">{illustration}</div>
      ) : null}
      <div
        className={cn(
          layout === "default" ? "px-2 pb-6" : "relative z-10",
          layout === "overlay-header" && "flex flex-col gap-0",
        )}
      >
        {children}
      </div>
    </div>
  );
};

export const GlowingStarsDescription = ({
  className,
  children,
}: {
  className?: string;
  children?: React.ReactNode;
}) => {
  return (
    <p className={cn("text-base text-white max-w-[16rem]", className)}>
      {children}
    </p>
  );
};

export const GlowingStarsTitle = ({
  className,
  children,
}: {
  className?: string;
  children?: React.ReactNode;
}) => {
  return (
    <h2 className={cn("font-bold text-2xl text-[#eaeaea]", className)}>
      {children}
    </h2>
  );
};

export const Illustration = ({
  mouseEnter,
  intensifyOnHover = true,
  className,
  starDim = "#666",
  starBright = "#fff",
  glowClassName,
}: {
  mouseEnter: boolean;
  intensifyOnHover?: boolean;
  className?: string;
  starDim?: string;
  starBright?: string;
  glowClassName?: string;
}) => {
  const stars = 108;
  const columns = 18;

  const [glowingStars, setGlowingStars] = useState<number[]>([]);

  const highlightedStars = useRef<number[]>([]);

  useEffect(() => {
    const interval = setInterval(() => {
      highlightedStars.current = Array.from({ length: 5 }, () =>
        Math.floor(Math.random() * stars)
      );
      setGlowingStars([...highlightedStars.current]);
    }, 3000);

    return () => clearInterval(interval);
  }, []);

  return (
    <div
      className={cn("h-48 w-full p-1", className)}
      style={{
        display: "grid",
        gridTemplateColumns: `repeat(${columns}, 1fr)`,
        gap: `1px`,
      }}
    >
      {[...Array(stars)].map((_, starIdx) => {
        const isGlowing = glowingStars.includes(starIdx);
        const delay = (starIdx % 10) * 0.1;
        const staticDelay = starIdx * 0.01;
        return (
          <div
            key={`matrix-col-${starIdx}`}
            className="relative flex items-center justify-center"
          >
            <Star
              isGlowing={mouseEnter && intensifyOnHover ? true : isGlowing}
              delay={mouseEnter && intensifyOnHover ? staticDelay : delay}
              starDim={starDim}
              starBright={starBright}
              subdued={!intensifyOnHover}
            />
            {mouseEnter && intensifyOnHover ? (
              <Glow delay={staticDelay} glowClassName={glowClassName} />
            ) : null}
            <AnimatePresence mode="wait">
              {isGlowing && <Glow delay={delay} glowClassName={glowClassName} />}
            </AnimatePresence>
          </div>
        );
      })}
    </div>
  );
};

const Star = ({
  isGlowing,
  delay,
  starDim,
  starBright,
  subdued = false,
}: {
  isGlowing: boolean;
  delay: number;
  starDim: string;
  starBright: string;
  subdued?: boolean;
}) => {
  const glowScale = subdued ? [1, 1.15, 1.4, 1.25, 1.1] : [1, 1.2, 2.5, 2.2, 1.5];

  return (
    <motion.div
      key={delay}
      initial={{
        scale: 1,
      }}
      animate={{
        scale: isGlowing ? glowScale : 1,
        background: isGlowing ? starBright : starDim,
      }}
      transition={{
        duration: 2,
        ease: "easeInOut",
        delay: delay,
      }}
      className={cn("relative z-20 h-[1px] w-[1px] rounded-full")}
    ></motion.div>
  );
};

const Glow = ({
  delay,
  glowClassName,
}: {
  delay: number;
  glowClassName?: string;
}) => {
  return (
    <motion.div
      initial={{
        opacity: 0,
      }}
      animate={{
        opacity: 1,
      }}
      transition={{
        duration: 2,
        ease: "easeInOut",
        delay: delay,
      }}
      exit={{
        opacity: 0,
      }}
      className={cn(
        "absolute left-1/2 z-10 h-[4px] w-[4px] -translate-x-1/2 rounded-full bg-blue-500 blur-[1px] shadow-2xl shadow-blue-400",
        glowClassName
      )}
    />
  );
};
