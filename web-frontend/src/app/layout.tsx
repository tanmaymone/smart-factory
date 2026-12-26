import type { Metadata } from "next";
import { Chakra_Petch, JetBrains_Mono, Saira } from "next/font/google";
import { AuthProvider } from "@/components/AuthProvider";
import { HelpModeProvider } from "@/components/help/HelpModeProvider";
import "./globals.css";

const chakraPetch = Chakra_Petch({
  subsets: ["latin"],
  weight: ["500", "600", "700"],
  variable: "--font-chakra-petch",
});

const saira = Saira({
  subsets: ["latin"],
  weight: ["400", "500", "600"],
  variable: "--font-saira",
});

const jetbrains = JetBrains_Mono({
  subsets: ["latin"],
  weight: ["400", "500", "600"],
  variable: "--font-jetbrains",
});

export const metadata: Metadata = {
  metadataBase: new URL(
    process.env.NEXT_PUBLIC_APP_URL ?? "http://localhost:3000",
  ),
  title: "Smart Factory · Live Console",
  description: "Multi-site live telemetry and alarm console",
  icons: {
    icon: { url: "/smart-factory-logo.png", type: "image/png" },
    apple: "/smart-factory-logo.png",
  },
  openGraph: {
    images: [
      {
        url: "/smart-factory-logo.png",
        alt: "Smart Factory",
      },
    ],
  },
};

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    <html
      lang="en"
      className={`${chakraPetch.variable} ${saira.variable} ${jetbrains.variable} dark h-full antialiased`}
    >
      <body className="min-h-full bg-background font-sans text-foreground">
        <AuthProvider>
          <HelpModeProvider>{children}</HelpModeProvider>
        </AuthProvider>
      </body>
    </html>
  );
}