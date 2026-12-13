import data from "./who-lms.json";

/** WHO Child Growth Standards (2006) — LMS method. Raw tables: WHO anthro package. */
export type Sex = "M" | "F";
export type Indicator = "wfa" | "lhfa" | "bmi" | "wfl" | "wfh";
type Row = [number, number, number, number]; // x, L, M, S
const tables = data as unknown as Record<Indicator, Record<Sex, Row[]>>;

export const WHO_SOURCE = (data as unknown as { meta: { source: string } }).meta.source;
export const MAX_AGE_DAYS = 1856;

export function range(ind: Indicator, sex: Sex) {
  const t = tables[ind][sex];
  return { min: t[0]![0], max: t[t.length - 1]![0] };
}

/** Linear interpolation of L, M, S at x; null when x is outside the official table. */
export function lmsAt(
  ind: Indicator,
  sex: Sex,
  x: number,
): { L: number; M: number; S: number } | null {
  const t = tables[ind][sex];
  if (!t.length || x < t[0]![0] || x > t[t.length - 1]![0]) return null;
  let lo = 0,
    hi = t.length - 1;
  while (hi - lo > 1) {
    const mid = (lo + hi) >> 1;
    if (t[mid]![0] <= x) lo = mid;
    else hi = mid;
  }
  const a = t[lo]!,
    b = t[hi]!;
  const f = b[0] === a[0] ? 0 : (x - a[0]) / (b[0] - a[0]);
  return { L: a[1] + f * (b[1] - a[1]), M: a[2] + f * (b[2] - a[2]), S: a[3] + f * (b[3] - a[3]) };
}

const valueAt = (L: number, M: number, S: number, z: number) =>
  L === 0 ? M * Math.exp(S * z) : M * Math.pow(1 + L * S * z, 1 / L);

/** z-score with WHO restricted application beyond ±3 SD for weight-based indicators. */
export function zScore(ind: Indicator, sex: Sex, x: number, y: number): number | null {
  const p = lmsAt(ind, sex, x);
  if (!p || !(y > 0)) return null;
  const { L, M, S } = p;
  let z = L === 0 ? Math.log(y / M) / S : (Math.pow(y / M, L) - 1) / (L * S);
  if (ind !== "lhfa") {
    if (z > 3) {
      const sd3 = valueAt(L, M, S, 3);
      z = 3 + (y - sd3) / (sd3 - valueAt(L, M, S, 2));
    } else if (z < -3) {
      const sd3 = valueAt(L, M, S, -3);
      z = -3 + (y - sd3) / (valueAt(L, M, S, -2) - sd3);
    }
  }
  return Math.round(z * 100) / 100;
}

export const SD_LINES = [-3, -2, -1, 0, 1, 2, 3] as const;

/** Reference curve points (x, sd-3..sd3) between from and to, sampled from the official table. */
export function curve(ind: Indicator, sex: Sex, from: number, to: number) {
  return tables[ind][sex]
    .filter((r) => r[0] >= from && r[0] <= to)
    .map(([x, L, M, S]) => {
      const pt: { x: number; [key: string]: number } = { x };
      for (const z of SD_LINES) pt[`sd${z}`] = Math.round(valueAt(L, M, S, z) * 100) / 100;
      return pt;
    });
}
