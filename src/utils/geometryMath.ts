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
