import type { NextConfig } from "next";

const config: NextConfig = {
  devIndicators: false,
  agentRules: false,
  experimental: { agentUpgrade: false },
  typescript: { tsconfigPath: "tsconfig.next.json" },
};

export default config;
