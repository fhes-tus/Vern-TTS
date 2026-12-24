// The places of single words inside the pieces of text the renderer drew.

const cjk = '\\u2e80-\\u2fdf\\u3040-\\u30ff\\u3400-\\u4dbf\\u4e00-\\u9fff\\uf900-\\ufaff';
const word = new RegExp(`[${cjk}]|[^\\s${cjk}]+`, 'gu');
const rightToLeft = /[\u0590-\u08ff\ufb1d-\ufdff\ufe70-\ufeff]/;

/**
 * One place for each word of [run] = {text, x, y, w, h}: [word, x, y, w, h], in the units of the run. A run that is turned has
 * a matrix [a, b, c, d, e, f] around (cx, cy), as in CSS. [measure] gives the width of a piece of its text in any scale.
 */
export function splitWords(run, measure) {
  if (run.inlineContent || !run.text.trim()) return [];
  const whole = measure(run.text) || 1;
  const boxes = [];
  for (const match of run.text.matchAll(word)) {
    const start = match.index, end = start + match[0].length;
    const clusters = (run.clusterBoxes || []).filter((box) => box.start < end && box.end > start && box.width > 0);
    let left, right;
    if (clusters.length) {
      left = run.x + Math.min(...clusters.map((box) => box.x));
      right = run.x + Math.max(...clusters.map((box) => box.x + box.width));
    } else {
      const from = (measure(run.text.slice(0, start)) / whole) * run.w, to = (measure(run.text.slice(0, end)) / whole) * run.w;
      const mirrored = run.direction === 'rtl' || (!run.direction && rightToLeft.test(run.text));
      left = run.x + (mirrored ? run.w - to : from);
      right = run.x + (mirrored ? run.w - from : to);
    }
    boxes.push([match[0], ...turned(left, run.y, right - left, run.h, run)]);
  }
  return boxes;
}

/** The upright box around a turned one. */
function turned(x, y, w, h, { matrix, cx = 0, cy = 0 }) {
  if (!matrix) return [x, y, w, h];
  const [a, b, c, d, e, f] = matrix;
  const corners = [[x, y], [x + w, y], [x, y + h], [x + w, y + h]].map(([px, py]) => [cx + a * (px - cx) + c * (py - cy) + e, cy + b * (px - cx) + d * (py - cy) + f]);
  const xs = corners.map((corner) => corner[0]), ys = corners.map((corner) => corner[1]);
  const left = Math.min(...xs), top = Math.min(...ys);
  return [left, top, Math.max(...xs) - left, Math.max(...ys) - top];
}
