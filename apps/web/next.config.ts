import type { NextConfig } from "next";

const config: NextConfig = {
  output: "standalone",
  devIndicators: false,
  agentRules: false,
  experimental: { agentUpgrade: false },
  typescript: { tsconfigPath: "tsconfig.next.json" },
};

export default config;
