import type { Metadata } from "next";
import { Montserrat, Oswald } from "next/font/google";
import "./globals.css";

const montserrat = Montserrat({
  subsets: ["latin"],
  variable: "--font-montserrat",
  weight: ["400", "500", "600", "700"],
});

// Fallback display face when Norwester's file isn't present locally.
const oswald = Oswald({
  subsets: ["latin"],
  variable: "--font-oswald",
  weight: ["500", "600"],
});

export const metadata: Metadata = {
  title: "Dispatch — Job Scheduler Control",
  description: "Live control plane for the distributed job scheduler",
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="en" className={`${montserrat.variable} ${oswald.variable}`}>
      <body>{children}</body>
    </html>
  );
}
