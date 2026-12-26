export interface Vec2 {
  x: number;
  y: number;
}

export interface LoopClosureResult {
  polygon: Vec2[];
  intersectionPoint: Vec2;
  area: number;
  centroid: Vec2;
}

const EPSILON = 1e-5;

export function distSq(a: Vec2, b: Vec2): number {
  const dx = a.x - b.x;
  const dy = a.y - b.y;
  return dx * dx + dy * dy;
}

export function dist(a: Vec2, b: Vec2): number {
  return Math.sqrt(distSq(a, b));
}

export function segmentsIntersect(a: Vec2, b: Vec2, c: Vec2, d: Vec2): Vec2 | null {
  const rX = b.x - a.x;
  const rY = b.y - a.y;
  const sX = d.x - c.x;
  const sY = d.y - c.y;

  const denom = rX * sY - rY * sX;
  if (Math.abs(denom) < EPSILON) return null;

  const qmpX = c.x - a.x;
  const qmpY = c.y - a.y;

  const t = (qmpX * sY - qmpY * sX) / denom;
  const u = (qmpX * rY - qmpY * rX) / denom;

  if (t >= 0 && t <= 1 && u >= 0 && u <= 1) {
    return { x: a.x + t * rX, y: a.y + t * rY };
  }
  return null;
}

export function computePolygonArea(polygon: Vec2[]): number {
  if (polygon.length < 3) return 0;
  let sum = 0;
  for (let i = 0; i < polygon.length; i++) {
    const curr = polygon[i];
    const next = polygon[(i + 1) % polygon.length];
    sum += curr.x * next.y - next.x * curr.y;
  }
  return Math.abs(sum) * 0.5;
}

export function computeSignedPolygonArea(polygon: Vec2[]): number {
  if (polygon.length < 3) return 0;
  let sum = 0;
  for (let i = 0; i < polygon.length; i++) {
    const curr = polygon[i];
    const next = polygon[(i + 1) % polygon.length];
    sum += curr.x * next.y - next.x * curr.y;
  }
  return sum * 0.5;
}

export function computeCentroid(polygon: Vec2[]): Vec2 {
  if (polygon.length === 0) return { x: 0, y: 0 };
  let signedArea = 0;
  let cx = 0;
  let cy = 0;

  for (let i = 0; i < polygon.length; i++) {
    const p0 = polygon[i];
    const p1 = polygon[(i + 1) % polygon.length];
    const cross = p0.x * p1.y - p1.x * p0.y;
    signedArea += cross;
    cx += (p0.x + p1.x) * cross;
    cy += (p0.y + p1.y) * cross;
  }

  signedArea *= 0.5;
  if (Math.abs(signedArea) < EPSILON) {
    let avgX = 0;
    let avgY = 0;
    for (const p of polygon) {
      avgX += p.x;
      avgY += p.y;
    }
    return { x: avgX / polygon.length, y: avgY / polygon.length };
  }

  const factor = 1 / (6 * signedArea);
  return { x: cx * factor, y: cy * factor };
}

export function findSelfIntersection(
  trail: Vec2[],
  minLoopVertices = 5,
  minLoopArea = 900
): LoopClosureResult | null {
  const n = trail.length;
  if (n < 5) return null;

  const lastStart = trail[n - 2];
  const lastEnd = trail[n - 1];

  for (let i = 0; i <= n - 4; i++) {
    const hit = segmentsIntersect(trail[i], trail[i + 1], lastStart, lastEnd);
    if (hit) {
      const polygon: Vec2[] = [{ ...hit }];
      for (let k = i + 1; k < n - 1; k++) {
        polygon.push({ ...trail[k] });
      }
      polygon.push({ ...hit });

      if (polygon.length - 1 >= minLoopVertices) {
        const area = computePolygonArea(polygon);
        if (area >= minLoopArea) {
          return {
            polygon,
            intersectionPoint: hit,
            area,
            centroid: computeCentroid(polygon),
          };
        }
      }
    }
  }
  return null;
}

export function checkStartSnapClosure(
  trail: Vec2[],
  snapRadius: number,
  minPerimeter: number,
  minLoopArea = 900
): LoopClosureResult | null {
  const n = trail.length;
  if (n < 8) return null;

  const first = trail[0];
  const last = trail[n - 1];
  if (distSq(first, last) > snapRadius * snapRadius) return null;

  let perimeter = 0;
  for (let i = 0; i < n - 1; i++) {
    perimeter += dist(trail[i], trail[i + 1]);
  }
  if (perimeter < minPerimeter) return null;

  const polygon = trail.map((p) => ({ ...p }));
  polygon.push({ ...first });

  const area = computePolygonArea(polygon);
  if (area < minLoopArea) return null;

  return {
    polygon,
    intersectionPoint: { ...first },
    area,
    centroid: computeCentroid(polygon),
  };
}

export function isPointInPolygon(point: Vec2, polygon: Vec2[]): boolean {
  const count = polygon.length;
  if (count < 3) return false;

  let inside = false;
  let j = count - 1;
  for (let i = 0; i < count; i++) {
    const pi = polygon[i];
    const pj = polygon[j];
    const intersects =
      pi.y > point.y !== pj.y > point.y &&
      point.x < ((pj.x - pi.x) * (point.y - pi.y)) / (pj.y - pi.y + 1e-9) + pi.x;
    if (intersects) inside = !inside;
    j = i;
  }
  return inside;
}

export function pointToSegmentDistanceSq(p: Vec2, a: Vec2, b: Vec2): number {
  const abX = b.x - a.x;
  const abY = b.y - a.y;
  const abLenSq = abX * abX + abY * abY;
  if (abLenSq < EPSILON) return distSq(p, a);
  const apX = p.x - a.x;
  const apY = p.y - a.y;
  const t = Math.max(0, Math.min(1, (apX * abX + apY * abY) / abLenSq));
  const projX = a.x + t * abX;
  const projY = a.y + t * abY;
  const dx = p.x - projX;
  const dy = p.y - projY;
  return dx * dx + dy * dy;
}

export function findFigureEightLoops(
  trail: Vec2[],
  minLoopVertices = 5,
  minLoopArea = 900
): [LoopClosureResult, LoopClosureResult] | null {
  const n = trail.length;
  if (n < 10) return null;

  interface RawCrossing {
    i: number;
    j: number;
    pt: Vec2;
  }

  const crossings: RawCrossing[] = [];
  for (let i = 0; i < n - 3; i++) {
    for (let j = i + 2; j < n - 1; j++) {
      // Skip adjacent wrap-around pair if checking full loop endpoints
      if (i === 0 && j === n - 2) continue;
      const hit = segmentsIntersect(trail[i], trail[i + 1], trail[j], trail[j + 1]);
      if (hit) {
        crossings.push({ i, j, pt: hit });
      }
    }
  }

  if (crossings.length === 0) return null;

  const buildLobe = (startPt: Vec2, fromIdx: number, toIdx: number, endPt: Vec2): (LoopClosureResult & { signedArea: number }) | null => {
    const polygon: Vec2[] = [{ ...startPt }];
    for (let k = fromIdx; k <= toIdx; k++) {
      polygon.push({ ...trail[k] });
    }
    polygon.push({ ...endPt });
    if (polygon.length - 1 < minLoopVertices) return null;
    const signedArea = computeSignedPolygonArea(polygon);
    const area = Math.abs(signedArea);
    if (area < minLoopArea) return null;
    return {
      polygon,
      intersectionPoint: { ...startPt },
      area,
      signedArea,
      centroid: computeCentroid(polygon),
    };
  };

  let bestPair: [LoopClosureResult, LoopClosureResult] | null = null;
  let bestScore = -Infinity;

  // Case 1: Single crossing in the middle where the start and end also return near the crossing/each other
  const first = trail[0];
  const last = trail[n - 1];
  for (const c of crossings) {
    // Lobe A: from trail[0..c.i] closed at c.pt; Lobe B: from c.pt through trail[c.j+1..n-1] closed back to c.pt
    const lobeA = buildLobe(c.pt, 0, c.i, c.pt);
    const lobeB = buildLobe(c.pt, c.j + 1, n - 1, c.pt);
    if (lobeA && lobeB) {
      const sep = dist(lobeA.centroid, lobeB.centroid);
      if (sep >= 32) {
        const endCloseBonus = distSq(first, c.pt) < 42 * 42 || distSq(last, c.pt) < 42 * 42 ? 1200 : 0;
        const oppositeWinding = lobeA.signedArea * lobeB.signedArea < 0 ? 5000 : 0;
        const score = oppositeWinding + endCloseBonus + sep * 2 + Math.min(lobeA.area, lobeB.area) * 0.05;
        if (score > bestScore) {
          bestScore = score;
          bestPair = [
            { polygon: lobeA.polygon, intersectionPoint: lobeA.intersectionPoint, area: lobeA.area, centroid: lobeA.centroid },
            { polygon: lobeB.polygon, intersectionPoint: lobeB.intersectionPoint, area: lobeB.area, centroid: lobeB.centroid },
          ];
        }
      }
    }
  }

  // Case 2: Two distinct crossings forming two separate closed lobes along the stroke
  if (crossings.length >= 2) {
    for (let a = 0; a < crossings.length; a++) {
      for (let b = a + 1; b < crossings.length; b++) {
        const c1 = crossings[a];
        const c2 = crossings[b];
        if (c2.i <= c1.i + 2 && c2.j <= c1.j + 2) continue;

        const lobe1 = buildLobe(c1.pt, c1.i + 1, c1.j, c1.pt);
        const lobe2 = buildLobe(c2.pt, c2.i + 1, c2.j, c2.pt);
        if (!lobe1 || !lobe2) continue;

        // Avoid counting the exact same lobe twice
        const sep = dist(lobe1.centroid, lobe2.centroid);
        if (sep < 36) continue;
        // Require the two lobes to be mostly non-overlapping in index space
        const overlap = Math.max(0, Math.min(c1.j, c2.j) - Math.max(c1.i, c2.i));
        const shorter = Math.min(c1.j - c1.i, c2.j - c2.i);
        if (shorter > 0 && overlap / shorter > 0.35) continue;

        const oppositeWinding = lobe1.signedArea * lobe2.signedArea < 0 ? 6000 : 0;
        const nearCrossing = distSq(c1.pt, c2.pt) < 70 * 70 ? 2000 : 0;
        const score = oppositeWinding + nearCrossing + sep * 2 + Math.min(lobe1.area, lobe2.area) * 0.05;
        if (score > bestScore) {
          bestScore = score;
          bestPair = [
            { polygon: lobe1.polygon, intersectionPoint: lobe1.intersectionPoint, area: lobe1.area, centroid: lobe1.centroid },
            { polygon: lobe2.polygon, intersectionPoint: lobe2.intersectionPoint, area: lobe2.area, centroid: lobe2.centroid },
          ];
        }
      }
    }
  }

  return bestPair;
}
