import type { Config } from "tailwindcss";

const config: Config = {
  content: ["./app/**/*.{ts,tsx}"],
  theme: {
    extend: {
      colors: { oled: "#0A0A0C", surface: "#141418", accent: "#FF2A6D" },
    },
  },
  plugins: [],
};
export default config;
