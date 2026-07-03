import type { Config } from "tailwindcss";

/**
 * Token system (from the design brief):
 *   ink     — slate-950 page ground
 *   panel   — deep navy surfaces
 *   line    — hairline borders
 *   pulse   — electric blue accent (interactive + live data)
 */
const config: Config = {
  content: ["./app/**/*.{ts,tsx}", "./components/**/*.{ts,tsx}"],
  theme: {
    extend: {
      colors: {
        ink: "#020617",        // slate-950
        panel: "#0A1428",      // deep navy surface
        "panel-2": "#0D1B33",  // raised navy
        line: "#1B2A4A",       // hairline
        pulse: "#38BDF8",      // electric blue
        "pulse-deep": "#0EA5E9",
        fg: "#E2E8F0",
        muted: "#64748B",
        ok: "#34D399",
        warn: "#FBBF24",
        err: "#F87171",
      },
      fontFamily: {
        display: ["Norwester", "Oswald", "var(--font-oswald)", "sans-serif"],
        body: ["var(--font-montserrat)", "Montserrat", "sans-serif"],
        mono: ["ui-monospace", "SFMono-Regular", "Menlo", "monospace"],
      },
      letterSpacing: { grand: "0.14em", wide2: "0.08em" },
      keyframes: {
        blink: { "0%,100%": { opacity: "1" }, "50%": { opacity: "0.25" } },
        rise: { from: { opacity: "0", transform: "translateY(4px)" }, to: { opacity: "1", transform: "translateY(0)" } },
      },
      animation: {
        blink: "blink 1.6s ease-in-out infinite",
        rise: "rise 220ms ease-out",
      },
    },
  },
  plugins: [],
};
export default config;
