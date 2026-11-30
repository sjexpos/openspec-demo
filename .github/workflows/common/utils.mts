import type { ChoiceQuestion, NoulQuestion, ScoreQuestion } from "@receptron/laya";

export const choice = (instructions: string, criteria: Record<string, string | null>): ChoiceQuestion => ({ type: "choice", instructions, criteria });

export const noul = (instructions: string, criteria?: { true: string; false: string }): NoulQuestion => ({ type: "noul", instructions, criteria });

export const score = (instructions: string, criteria: string[]): ScoreQuestion => ({ type: "score", instructions, criteria });

const BYTES_PER_UNIT = 1024;
const UNITS = /** @type {const} */ (['B', 'KB', 'MB', 'GB']);

/**
 * Formats a byte count as a human-readable string.
 * @param {number} bytes - Byte count to format.
 * @returns {string} Formatted value with its unit.
 */
export function formatBytes(bytes: number) {
  if (typeof bytes !== 'number' || !Number.isFinite(bytes) || bytes < 0) {
    return '0 B';
  }
  let value = bytes;
  let unitIndex = 0;
  while (value >= BYTES_PER_UNIT && unitIndex < UNITS.length - 1) {
    value /= BYTES_PER_UNIT;
    unitIndex += 1;
  }
  return `${Number(value.toFixed(2))} ${UNITS[unitIndex]}`;
}

export function layaLoadOnProgress({ file, received, total }) {
    const perc = total > 0 ? Math.round((received/total)*100) : 0
    const receivedFmt = formatBytes(received)
    const totalFmt = formatBytes(total)
    process.stdout.write(`\r ${perc}% - (${receivedFmt}/${totalFmt})                     \r`);
}
