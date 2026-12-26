import type { ThemePalette } from '../config/themes';

export interface SimplePoint {
  x: number;
  y: number;
}

export interface PeakLoopNode {
  x: number;
  y: number;
  type: string;
}

export interface PeakLoopSnapshot {
  /** One polygon for a standard loop, or two polygons for a Figure-8 Dual Sync. */
  polygons: SimplePoint[][];
  nodes: PeakLoopNode[];
  score: number;
  hadPrism: boolean;
  isDual: boolean;
}

/**
 * Downsamples a closed polyline to keep memory tiny while preserving smooth curves.
 */
function downsamplePolygon(poly: SimplePoint[], maxPts = 72): SimplePoint[] {
  if (poly.length <= maxPts) return poly.map((p) => ({ x: p.x, y: p.y }));
  const step = poly.length / maxPts;
  const out: SimplePoint[] = [];
  for (let i = 0; i < maxPts; i++) {
    const p = poly[Math.floor(i * step)];
    if (p) out.push({ x: p.x, y: p.y });
  }
  return out;
}

/**
 * Normalizes one or more closed loop polygons and enclosed node coordinates into
 * a centered [0, 1] bounding square with preserved aspect ratio.
 */
export function normalizePeakLoop(
  rawPolygons: SimplePoint[][],
  rawNodes: PeakLoopNode[],
  score: number,
  hadPrism: boolean,
  isDual: boolean
): PeakLoopSnapshot {
  const sampled = rawPolygons
    .filter((p) => p.length >= 3)
    .map((p) => downsamplePolygon(p, 72));

  let minX = Infinity;
  let maxX = -Infinity;
  let minY = Infinity;
  let maxY = -Infinity;

  for (const poly of sampled) {
    for (const p of poly) {
      if (p.x < minX) minX = p.x;
      if (p.x > maxX) maxX = p.x;
      if (p.y < minY) minY = p.y;
      if (p.y > maxY) maxY = p.y;
    }
  }
  for (const n of rawNodes) {
    if (n.x < minX) minX = n.x;
    if (n.x > maxX) maxX = n.x;
    if (n.y < minY) minY = n.y;
    if (n.y > maxY) maxY = n.y;
  }

  if (!Number.isFinite(minX) || !Number.isFinite(maxX)) {
    return {
      polygons: [],
      nodes: [],
      score,
      hadPrism,
      isDual,
    };
  }

  const width = Math.max(1, maxX - minX);
  const height = Math.max(1, maxY - minY);
  const span = Math.max(width, height);
  const padX = (span - width) * 0.5;
  const padY = (span - height) * 0.5;

  const normPt = (p: SimplePoint): SimplePoint => ({
    x: (p.x - minX + padX) / span,
    y: (p.y - minY + padY) / span,
  });

  return {
    polygons: sampled.map((poly) => poly.map(normPt)),
    nodes: rawNodes.map((n) => {
      const np = normPt(n);
      return { x: np.x, y: np.y, type: n.type };
    }),
    score,
    hadPrism,
    isDual,
  };
}

/**
 * Generates a subtle procedural paper-grain pattern for the Daylight Paper theme.
 */
export function createPaperGrainCanvas(size = 180): HTMLCanvasElement | null {
  if (typeof document === 'undefined') return null;
  const c = document.createElement('canvas');
  c.width = size;
  c.height = size;
  const ctx = c.getContext('2d');
  if (!ctx) return null;

  const img = ctx.createImageData(size, size);
  const data = img.data;
  let seed = 4219;
  const rand = () => {
    seed = (seed * 1664525 + 1013904223) >>> 0;
    return seed / 4294967296;
  };

  for (let i = 0; i < data.length; i += 4) {
    const n = rand();
    const shade = n > 0.5 ? 255 : 148;
    data[i] = shade;
    data[i + 1] = shade - 4;
    data[i + 2] = shade - 10;
    data[i + 3] = Math.floor(Math.abs(n - 0.5) * 18);
  }
  ctx.putImageData(img, 0, 0);
  return c;
}

/**
 * Renders the saved Peak Loop silhouette and captured node cores inside any canvas rect.
 * Shared by both the Session Debrief miniature preview and the 1080×1350 Share Card.
 */
export function drawPeakLoopSilhouette(
  ctx: CanvasRenderingContext2D,
  snapshot: PeakLoopSnapshot,
  x: number,
  y: number,
  w: number,
  h: number,
  theme: ThemePalette,
  options?: { lineWidth?: number; nodeRadius?: number; glowBlur?: number }
) {
  if (snapshot.polygons.length === 0) return;

  const pad = Math.min(w, h) * 0.14;
  const drawSize = Math.max(12, Math.min(w, h) - pad * 2);
  const ox = x + (w - drawSize) * 0.5;
  const oy = y + (h - drawSize) * 0.5;
  const lw = options?.lineWidth ?? Math.max(2, drawSize * 0.022);
  const nr = options?.nodeRadius ?? Math.max(2.6, drawSize * 0.032);
  const blur = options?.glowBlur ?? Math.max(6, drawSize * 0.06);

  const mapPt = (p: SimplePoint) => ({
    x: ox + p.x * drawSize,
    y: oy + p.y * drawSize,
  });

  // Soft golden aura fill + outline for each polygon
  ctx.save();
  ctx.lineJoin = 'round';
  ctx.lineCap = 'round';

  for (const poly of snapshot.polygons) {
    if (poly.length < 3) continue;
    const pts = poly.map(mapPt);

    ctx.beginPath();
    ctx.moveTo(pts[0].x, pts[0].y);
    for (let i = 1; i < pts.length; i++) {
      const prev = pts[i - 1];
      const curr = pts[i];
      ctx.quadraticCurveTo(prev.x, prev.y, (prev.x + curr.x) * 0.5, (prev.y + curr.y) * 0.5);
    }
    ctx.closePath();

    ctx.fillStyle = theme.isLight
      ? 'rgba(201, 138, 58, 0.09)'
      : 'rgba(245, 196, 105, 0.08)';
    ctx.fill();

    ctx.shadowColor = theme.shareGlow;
    ctx.shadowBlur = blur;
    ctx.strokeStyle = theme.shareGlow;
    ctx.lineWidth = lw;
    ctx.stroke();

    // Inner bright filament
    ctx.shadowBlur = 0;
    ctx.strokeStyle = theme.isLight ? 'rgba(255, 244, 218, 0.72)' : 'rgba(255, 248, 224, 0.88)';
    ctx.lineWidth = Math.max(1, lw * 0.34);
    ctx.stroke();
  }

  // Refraction lines if a Prism orb amplified this loop
  if (snapshot.hadPrism) {
    const prismNode = snapshot.nodes.find((n) => n.type === 'PRISM');
    if (prismNode) {
      const pp = mapPt(prismNode);
      ctx.strokeStyle = theme.isLight
        ? 'rgba(71, 85, 105, 0.32)'
        : 'rgba(235, 248, 255, 0.38)';
      ctx.lineWidth = Math.max(1, lw * 0.32);
      for (const n of snapshot.nodes) {
        if (n === prismNode) continue;
        const np = mapPt(n);
        ctx.beginPath();
        ctx.moveTo(pp.x, pp.y);
        ctx.lineTo(np.x, np.y);
        ctx.stroke();
      }
    }
  }

  // Draw captured node dots
  for (const n of snapshot.nodes) {
    const np = mapPt(n);
    const paletteKey =
      n.type === 'PRISM'
        ? 'PRISM'
        : n.type === 'GOLD'
        ? 'GOLD'
        : n.type === 'MAGENTA_PULSE'
        ? 'MAGENTA_PULSE'
        : n.type === 'RED_HAZARD'
        ? 'RED_HAZARD'
        : 'CYAN';
    const colors = theme.nodeColors[paletteKey];

    if (n.type === 'PRISM') {
      ctx.save();
      ctx.translate(np.x, np.y);
      ctx.rotate(Math.PI / 4);
      const r = nr * 1.15;
      ctx.fillStyle = colors.core;
      ctx.shadowColor = colors.halo;
      ctx.shadowBlur = blur * 0.7;
      ctx.fillRect(-r, -r, r * 2, r * 2);
      ctx.restore();
    } else {
      ctx.beginPath();
      ctx.arc(np.x, np.y, nr, 0, Math.PI * 2);
      ctx.fillStyle = colors.core;
      ctx.shadowColor = colors.halo;
      ctx.shadowBlur = blur * 0.6;
      ctx.fill();

      ctx.shadowBlur = 0;
      ctx.beginPath();
      ctx.arc(np.x - nr * 0.25, np.y - nr * 0.25, nr * 0.35, 0, Math.PI * 2);
      ctx.fillStyle = 'rgba(255, 255, 255, 0.55)';
      ctx.fill();
    }
  }

  ctx.restore();
}

export interface ShareCardParams {
  score: number;
  wave: number;
  razorClose: number;
  gameMode: 'ENDLESS' | 'DAILY' | 'ZEN';
  dailySeedDate?: string;
  peakLoop: PeakLoopSnapshot | null;
  theme: ThemePalette;
}

export type ShareCardResult = 'shared' | 'downloaded' | 'failed';

function roundRectPath(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  w: number,
  h: number,
  r: number
) {
  ctx.beginPath();
  ctx.moveTo(x + r, y);
  ctx.lineTo(x + w - r, y);
  ctx.quadraticCurveTo(x + w, y, x + w, y + r);
  ctx.lineTo(x + w, y + h - r);
  ctx.quadraticCurveTo(x + w, y + h, x + w - r, y + h);
  ctx.lineTo(x + r, y + h);
  ctx.quadraticCurveTo(x, y + h, x, y + h - r);
  ctx.lineTo(x, y + r);
  ctx.quadraticCurveTo(x, y, x + r, y);
  ctx.closePath();
}

/**
 * Generates an offscreen 1080×1350 studio-grade PNG share card and triggers
 * navigator.share (with safe WebView fallback to PNG download).
 */
export async function renderAndShareCard(params: ShareCardParams): Promise<ShareCardResult> {
  if (typeof document === 'undefined') return 'failed';
  const W = 1080;
  const H = 1350;
  const canvas = document.createElement('canvas');
  canvas.width = W;
  canvas.height = H;
  const ctx = canvas.getContext('2d');
  if (!ctx) return 'failed';

  const { score, wave, razorClose, gameMode, dailySeedDate, peakLoop, theme } = params;

  // 1. Theme background
  ctx.fillStyle = theme.bg;
  ctx.fillRect(0, 0, W, H);

  if (theme.paperTexture) {
    const grain = createPaperGrainCanvas(180);
    if (grain) {
      const pattern = ctx.createPattern(grain, 'repeat');
      if (pattern) {
        ctx.fillStyle = pattern;
        ctx.fillRect(0, 0, W, H);
      }
    }
  }

  // Soft center ambient radial glow
  const glow = ctx.createRadialGradient(W * 0.5, H * 0.44, 40, W * 0.5, H * 0.44, 640);
  glow.addColorStop(0, theme.bgGlowCenter);
  glow.addColorStop(0.55, theme.bgGlowMid);
  glow.addColorStop(1, theme.bgGlowOuter);
  ctx.fillStyle = glow;
  ctx.fillRect(0, 0, W, H);

  // Subtle architectural outer frame
  ctx.strokeStyle = theme.uiBorderStrong;
  ctx.lineWidth = 2;
  roundRectPath(ctx, 56, 56, W - 112, H - 112, 44);
  ctx.stroke();

  // 2. Wordmark header
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillStyle = theme.textPrimary;
  ctx.font = '300 44px system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif';
  ctx.fillText('L O O P S M I T H', W * 0.5, 146);

  ctx.fillStyle = theme.textMuted;
  ctx.font = '600 18px system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif';
  const subLabel =
    gameMode === 'DAILY' && dailySeedDate
      ? `DAILY SEED  •  ${dailySeedDate}`
      : `WAVE ${String(Math.max(1, wave)).padStart(2, '0')}  •  ${theme.name.toUpperCase()}`;
  ctx.fillText(subLabel, W * 0.5, 198);

  // 3. Peak Loop Silhouette Stage
  const boxSize = 520;
  const boxX = (W - boxSize) * 0.5;
  const boxY = 266;

  roundRectPath(ctx, boxX, boxY, boxSize, boxSize, 42);
  ctx.fillStyle = theme.isLight ? 'rgba(255, 255, 255, 0.55)' : 'rgba(255, 255, 255, 0.035)';
  ctx.fill();
  ctx.strokeStyle = theme.uiBorder;
  ctx.lineWidth = 2;
  ctx.stroke();

  if (peakLoop && peakLoop.polygons.length > 0) {
    drawPeakLoopSilhouette(ctx, peakLoop, boxX + 20, boxY + 12, boxSize - 40, boxSize - 70, theme, {
      lineWidth: 9,
      nodeRadius: 13,
      glowBlur: 28,
    });
  } else {
    // Minimal decorative ring fallback if no loop scored yet
    ctx.save();
    ctx.beginPath();
    ctx.arc(W * 0.5, boxY + boxSize * 0.46, 128, 0, Math.PI * 2);
    ctx.strokeStyle = theme.shareGlow;
    ctx.shadowColor = theme.shareGlow;
    ctx.shadowBlur = 22;
    ctx.lineWidth = 6;
    ctx.stroke();
    ctx.restore();
  }

  ctx.fillStyle = theme.textMuted;
  ctx.font = '600 18px system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif';
  const peakCaption =
    peakLoop && peakLoop.score > 0
      ? `PEAK LOOP  •  +${peakLoop.score.toLocaleString()}${peakLoop.isDual ? '  •  DUAL' : ''}${peakLoop.hadPrism ? '  •  2× PRISM' : ''}`
      : 'SIGNATURE LOOP SILHOUETTE';
  ctx.fillText(peakCaption, W * 0.5, boxY + boxSize - 38);

  // 4. Final Score Hero
  ctx.fillStyle = theme.textMuted;
  ctx.font = '600 20px system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif';
  ctx.fillText('FINAL SCORE', W * 0.5, 864);

  ctx.fillStyle = theme.textPrimary;
  ctx.font = '200 124px system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif';
  ctx.fillText(Math.floor(score).toLocaleString(), W * 0.5, 962);

  // 5. Bottom Stats Row
  const dividerY = 1072;
  ctx.strokeStyle = theme.uiBorder;
  ctx.lineWidth = 2;
  ctx.beginPath();
  ctx.moveTo(156, dividerY);
  ctx.lineTo(W - 156, dividerY);
  ctx.stroke();

  const colLeftX = W * 0.31;
  const colRightX = W * 0.69;

  ctx.fillStyle = theme.textMuted;
  ctx.font = '600 18px system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif';
  ctx.fillText(gameMode === 'DAILY' ? 'DAILY SEED' : 'WAVE REACHED', colLeftX, 1126);
  ctx.fillText('RAZOR CLOSE', colRightX, 1126);

  ctx.fillStyle = theme.textPrimary;
  ctx.font =
    gameMode === 'DAILY'
      ? '400 34px system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif'
      : '300 48px system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif';
  ctx.fillText(
    gameMode === 'DAILY' && dailySeedDate
      ? dailySeedDate
      : `WAVE ${String(Math.max(1, wave)).padStart(2, '0')}`,
    colLeftX,
    1182
  );

  ctx.fillStyle = theme.accent;
  ctx.font = '300 48px system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif';
  ctx.fillText(String(Math.max(0, razorClose)), colRightX, 1182);

  // 6. Export PNG blob
  const blob: Blob | null = await new Promise((resolve) =>
    canvas.toBlob((b) => resolve(b), 'image/png')
  );
  if (!blob) return 'failed';

  const fileName =
    gameMode === 'DAILY' && dailySeedDate
      ? `loopsmith-daily-${dailySeedDate}.png`
      : `loopsmith-${Math.floor(score)}.png`;

  const shareText =
    gameMode === 'DAILY' && dailySeedDate
      ? `LoopSmith Daily (${dailySeedDate}) — ${Math.floor(score).toLocaleString()} pts • ${razorClose} Razor Close`
      : `LoopSmith — ${Math.floor(score).toLocaleString()} pts • Wave ${String(Math.max(1, wave)).padStart(2, '0')}`;

  // Try native file share first (safe inside Android WebView)
  try {
    const file =
      typeof File !== 'undefined' ? new File([blob], fileName, { type: 'image/png' }) : null;
    const nav = navigator as Navigator & {
      canShare?: (data?: ShareData) => boolean;
      share?: (data?: ShareData) => Promise<void>;
    };
    if (file && typeof nav.share === 'function' && (!nav.canShare || nav.canShare({ files: [file] }))) {
      await nav.share({
        title: 'LoopSmith',
        text: shareText,
        files: [file],
      });
      return 'shared';
    }
  } catch (err) {
    // User cancelled share sheet or WebView rejected file share — fall through to download
    const name = (err as { name?: string })?.name;
    if (name === 'AbortError') return 'shared';
  }

  // Fallback: direct PNG download via temporary anchor element
  try {
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = fileName;
    a.style.display = 'none';
    document.body.appendChild(a);
    a.click();
    setTimeout(() => {
      document.body.removeChild(a);
      URL.revokeObjectURL(url);
    }, 1000);
    return 'downloaded';
  } catch {
    // Final safe fallback: text-only share
    try {
      const nav = navigator as Navigator & { share?: (data?: ShareData) => Promise<void> };
      if (typeof nav.share === 'function') {
        await nav.share({ title: 'LoopSmith', text: shareText });
        return 'shared';
      }
    } catch {
      // swallow safely
    }
    return 'failed';
  }
}
