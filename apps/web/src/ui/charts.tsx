"use client";

import {
  Area,
  AreaChart,
  CartesianGrid,
  Line,
  LineChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import { curve, type Sex } from "@/lib/who/who";

export function Trend({
  points,
  name,
  unit,
  color = "#a43e63",
}: {
  points: { label: string; value: number }[];
  name: string;
  unit: string;
  color?: string;
}) {
  return (
    <div
      className="chart"
      role="img"
      aria-label={`${name} trend. ${points.map((point) => `${point.label} ${point.value}${unit}`).join(", ")}`}
    >
      <ResponsiveContainer width="100%" height="100%" minWidth={1}>
        <AreaChart data={points} margin={{ top: 12, right: 10, bottom: 0, left: 0 }}>
          <CartesianGrid vertical={false} stroke="#efe4e9" strokeDasharray="4 5" />
          <XAxis
            dataKey="label"
            axisLine={false}
            tickLine={false}
            tick={{ fontSize: 12, fill: "#6f5b66" }}
          />
          <YAxis
            domain={["auto", "auto"]}
            width={35}
            axisLine={false}
            tickLine={false}
            tick={{ fontSize: 12, fill: "#6f5b66" }}
          />
          <Tooltip formatter={(value) => [`${value}${unit}`, name]} />
          <Area
            dataKey="value"
            stroke={color}
            strokeWidth={2.5}
            fill={color}
            fillOpacity={0.12}
            dot={false}
            isAnimationActive={false}
          />
        </AreaChart>
      </ResponsiveContainer>
    </div>
  );
}

export function WhoChart({
  sex,
  measurements,
}: {
  sex: Sex;
  measurements: { day: number; weight: number }[];
}) {
  const reference = curve("wfa", sex, 0, 1826).filter(
    (_point, index, points) => index % 4 === 0 || index === points.length - 1,
  );
  const points = new Map(reference.map((point) => [point.x, point]));
  for (const point of measurements) {
    const key = Math.max(0, Math.min(1830, point.day));
    points.set(key, { ...points.get(key), x: key, weight: point.weight });
  }
  const series = [...points.values()].sort((a, b) => a.x - b.x);
  return (
    <>
      <div
        className="chart chart-tall"
        role="img"
        aria-label="Child's recorded weight compared with WHO weight-for-age reference curves from birth through 60 months. Measurements are listed in the table below."
      >
        <ResponsiveContainer width="100%" height="100%" minWidth={1}>
          <LineChart data={series} margin={{ top: 12, right: 14, bottom: 8, left: 0 }}>
            <CartesianGrid vertical={false} stroke="#efe4e9" strokeDasharray="4 5" />
            <XAxis
              dataKey="x"
              type="number"
              domain={[0, 1830]}
              ticks={[0, 365, 730, 1095, 1460, 1825]}
              tickFormatter={(value) => `${Math.round(value / 30.4375)}m`}
              axisLine={false}
              tickLine={false}
              tick={{ fontSize: 12, fill: "#6f5b66" }}
            />
            <YAxis
              width={46}
              unit=" kg"
              axisLine={false}
              tickLine={false}
              tick={{ fontSize: 12, fill: "#6f5b66" }}
            />
            <Tooltip
              labelFormatter={(value) => `${Math.round(Number(value) / 30.4375)} months`}
              formatter={(value, name) => [`${value} kg`, name]}
            />
            <Line
              type="monotone"
              dataKey="sd2"
              name="WHO +2 SD"
              stroke="#a4b6a7"
              strokeDasharray="4 3"
              dot={false}
              connectNulls
              isAnimationActive={false}
            />
            <Line
              type="monotone"
              dataKey="sd0"
              name="WHO median"
              stroke="#779381"
              dot={false}
              connectNulls
              isAnimationActive={false}
            />
            <Line
              type="monotone"
              dataKey="sd-2"
              name="WHO −2 SD"
              stroke="#a4b6a7"
              strokeDasharray="4 3"
              dot={false}
              connectNulls
              isAnimationActive={false}
            />
            <Line
              type="monotone"
              dataKey="weight"
              name="Recorded weight"
              stroke="#a43e63"
              strokeWidth={2.5}
              dot={{ r: 3 }}
              connectNulls
              isAnimationActive={false}
            />
          </LineChart>
        </ResponsiveContainer>
      </div>
      <div className="legend">
        <span>
          <i />
          Recorded weight
        </span>
        <span>
          <i className="reference" />
          WHO median and ±2 SD
        </span>
      </div>
    </>
  );
}
