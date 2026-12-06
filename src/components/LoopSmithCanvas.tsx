import React, { useEffect, useRef, useState, useCallback } from 'react';
import { Volume2, VolumeX, RotateCcw } from 'lucide-react';
import {
  Vec2,
  findSelfIntersection,
  checkStartSnapClosure,
  isPointInPolygon,
  pointToSegmentDistanceSq,
} from '../utils/geometryMath';
import { webSoundEngine } from '../utils/webSoundEngine';

type NodeType = 'CYAN' | 'GOLD' | 'MAGENTA_PULSE' | 'RED_HAZARD';
type TempoWave = 'ESCALATING_HAZARDS' | 'GOLD_RUSH';
type EngineState = 'PLAYING' | 'GAME_OVER';

interface GameNode {
  id: number;
  pos: Vec2;
  vel: Vec2;
  type: NodeType;
  radius: number;
  phase: number;
  rotation: number;
  spawnGrace: number;
}

interface Particle {
  x: number;
  y: number;
  vx: number;
  vy: number;
  radius: number;
  color: string;
  life: number;
  maxLife: number;
}

interface FlashPoly {
  vertices: Vec2[];
  fill: string;
  stroke: string;
  life: number;
  maxLife: number;
}

interface Shockwave {
  x: number;
  y: number;
  radius: number;
  maxRadius: number;
  color: string;
  life: number;
  maxLife: number;
}

interface ZapArc {
  x1: number;
  y1: number;
  x2: number;
  y2: number;
  color: string;
  life: number;
  maxLife: number;
}

interface Callout {
  text: string;
  x: number;
  y: number;
  vy: number;
  color: string;
  life: number;
  maxLife: number;
  scale: number;
}

const KEY_HIGH = 'loopsmith_save_high_v2';
const KEY_COINS = 'loopsmith_save_coins_v2';
const KEY_RUNS = 'loopsmith_save_runs_v2';

export const LoopSmithCanvas: React.FC = () => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const [muted, setMuted] = useState(false);

  const [hud, setHud] = useState(() => ({
    state: 'PLAYING' as EngineState,
    score: 0,
    highScore: Number(localStorage.getItem(KEY_HIGH) || '0'),
    totalCoins: Number(localStorage.getItem(KEY_COINS) || '0'),
    runCount: Number(localStorage.getItem(KEY_RUNS) || '0'),
    runCoins: 0,
    combo: 1,
    overload: 0,
    fever: 0,
    feverTime: 0,
    waveNumber: 1,
    waveType: 'ESCALATING_HAZARDS' as TempoWave,
    waveTimeRemaining: 45,
    gameOverReason: '',
  }));

  const simRef = useRef({
    state: 'PLAYING' as EngineState,
    width: 640,
    height: 580,
    nextId: 1,
    timeSec: 0,
    hitStop: 0,
    shakeAmp: 0,
    score: 0,
    highScore: Number(localStorage.getItem(KEY_HIGH) || '0'),
    totalCoins: Number(localStorage.getItem(KEY_COINS) || '0'),
    runCount: Number(localStorage.getItem(KEY_RUNS) || '0'),
    runCoins: 0,
    combo: 1,
    comboTimer: 0,
    overload: 0,
    fever: 0,
    feverTime: 0,
    waveNumber: 1,
    waveType: 'ESCALATING_HAZARDS' as TempoWave,
    cycleElapsed: 0,
    waveRemaining: 45,
    gameOverReason: '',
    nodeTimer: 0.3,
    hazardTimer: 1.2,
    isDrawing: false,
    tickCount: 0,
    grazedIds: new Set<number>(),
    lasso: [] as Vec2[],
    nodes: [] as GameNode[],
    particles: [] as Particle[],
    flashes: [] as FlashPoly[],
    shockwaves: [] as Shockwave[],
    zaps: [] as ZapArc[],
    callouts: [] as Callout[],
  });

  useEffect(() => {
    webSoundEngine.enabled = !muted;
  }, [muted]);

  const syncHud = useCallback(() => {
    const s = simRef.current;
    setHud({
      state: s.state,
      score: s.score,
      highScore: s.highScore,
      totalCoins: s.totalCoins,
      runCount: s.runCount,
      runCoins: s.runCoins,
      combo: s.combo,
      overload: s.overload,
      fever: s.fever,
      feverTime: s.feverTime,
      waveNumber: s.waveNumber,
      waveType: s.waveType,
      waveTimeRemaining: s.waveRemaining,
      gameOverReason: s.gameOverReason,
    });
  }, []);

  const nodeColor = (type: NodeType): string => {
    switch (type) {
      case 'CYAN':
        return '#22D3EE';
      case 'GOLD':
        return '#FACC15';
      case 'MAGENTA_PULSE':
        return '#E879F9';
      case 'RED_HAZARD':
        return '#FF3B5C';
    }
  };

  const comboTrailColor = (s: typeof simRef.current): string => {
    if (s.feverTime > 0 || s.combo >= 10) return '#E879F9';
    if (s.combo >= 6) return '#FACC15';
    if (s.combo >= 3) return '#34D399';
    return '#22D3EE';
  };

  const spawnStandardOrBonus = (s: typeof simRef.current) => {
    const mx = 42;
    const top = 74;
    const bot = 46;
    const x = mx + Math.random() * Math.max(40, s.width - mx * 2);
    const y = top + Math.random() * Math.max(40, s.height - top - bot);
    const r = Math.random();
    const type: NodeType =
      s.waveType === 'GOLD_RUSH'
        ? r < 0.55
          ? 'GOLD'
          : r < 0.72
            ? 'MAGENTA_PULSE'
            : 'CYAN'
        : r < 0.14
          ? 'MAGENTA_PULSE'
          : r < 0.32
            ? 'GOLD'
            : 'CYAN';
    const speed = 28 + Math.random() * 38;
    const a = Math.random() * Math.PI * 2;
    s.nodes.push({
      id: s.nextId++,
      pos: { x, y },
      vel: { x: Math.cos(a) * speed, y: Math.sin(a) * speed },
      type,
      radius: type === 'CYAN' ? 12 : type === 'GOLD' ? 14 : 15,
      phase: Math.random() * 6.28,
      rotation: 0,
      spawnGrace: 0.65,
    });
  };

  const spawnHazard = (s: typeof simRef.current) => {
    const mx = 46;
    const top = 78;
    const bot = 48;
    const x = mx + Math.random() * Math.max(40, s.width - mx * 2);
    const y = top + Math.random() * Math.max(40, s.height - top - bot);
    const speed = 72 + Math.random() * 48;
    const a = Math.random() * Math.PI * 2;
    s.nodes.push({
      id: s.nextId++,
      pos: { x, y },
      vel: { x: Math.cos(a) * speed, y: Math.sin(a) * speed },
      type: 'RED_HAZARD',
      radius: 14,
      phase: Math.random() * 6.28,
      rotation: 0,
      spawnGrace: 0.65,
    });
  };

  const spawnBurst = (s: typeof simRef.current, x: number, y: number, color: string, count: number) => {
    for (let i = 0; i < count; i++) {
      const a = Math.random() * Math.PI * 2;
      const sp = 65 + Math.random() * 200;
      const life = 0.25 + Math.random() * 0.34;
      s.particles.push({
        x,
        y,
        vx: Math.cos(a) * sp,
        vy: Math.sin(a) * sp,
        radius: 2.2 + Math.random() * 3.2,
        color,
        life,
        maxLife: life,
      });
    }
  };

  const convertHazardsToGold = (s: typeof simRef.current, label: string) => {
    for (const n of s.nodes) {
      if (n.type === 'RED_HAZARD') {
        n.type = 'GOLD';
        spawnBurst(s, n.pos.x, n.pos.y, '#FACC15', 14);
      }
    }
    s.callouts.push({
      text: label,
      x: s.width * 0.5,
      y: s.height * 0.34,
      vy: -30,
      color: '#FACC15',
      life: 1.35,
      maxLife: 1.35,
      scale: 1.35,
    });
  };

  const startNewRun = useCallback(() => {
    const s = simRef.current;
    s.state = 'PLAYING';
    s.gameOverReason = '';
    s.score = 0;
    s.runCoins = 0;
    s.combo = 1;
    s.comboTimer = 0;
    s.overload = 0;
    s.fever = 0;
    s.feverTime = 0;
    s.waveNumber = 1;
    s.waveType = 'ESCALATING_HAZARDS';
    s.cycleElapsed = 0;
    s.waveRemaining = 45;
    s.hitStop = 0;
    s.shakeAmp = 0;
    s.lasso = [];
    s.nodes = [];
    s.particles = [];
    s.flashes = [];
    s.shockwaves = [];
    s.zaps = [];
    s.callouts = [];
    s.grazedIds.clear();
    s.isDrawing = false;
    s.runCount += 1;
    localStorage.setItem(KEY_RUNS, String(s.runCount));
    for (let i = 0; i < 6; i++) spawnStandardOrBonus(s);
    for (let i = 0; i < 2; i++) spawnHazard(s);
    syncHud();
  }, [syncHud]);

  const triggerGameOver = useCallback(
    (s: typeof simRef.current, reason: string) => {
      s.state = 'GAME_OVER';
      s.gameOverReason = reason;
      s.isDrawing = false;
      s.lasso = [];
      s.grazedIds.clear();
      s.shakeAmp = 18;
      if (s.score > s.highScore) {
        s.highScore = s.score;
      }
      localStorage.setItem(KEY_HIGH, String(s.highScore));
      localStorage.setItem(KEY_COINS, String(s.totalCoins));
      webSoundEngine.playGameOverThud();
      syncHud();
    },
    [syncHud]
  );

  useEffect(() => {
    startNewRun();
  }, [startNewRun]);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    let rafId = 0;
    let lastTime = performance.now();
    let hudAccum = 0;

    const handleResize = () => {
      const parent = canvas.parentElement;
      if (!parent) return;
      const rect = parent.getBoundingClientRect();
      const dpr = Math.min(window.devicePixelRatio || 1, 2);
      const w = Math.max(320, Math.floor(rect.width));
      const h = Math.max(420, Math.floor(rect.height));
      canvas.width = w * dpr;
      canvas.height = h * dpr;
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      simRef.current.width = w;
      simRef.current.height = h;
    };

    handleResize();
    window.addEventListener('resize', handleResize);

    const checkSegment = (s: typeof simRef.current, a: Vec2, b: Vec2): boolean => {
      for (const n of s.nodes) {
        if (n.type !== 'RED_HAZARD' || n.spawnGrace > 0) continue;
        const dSq = pointToSegmentDistanceSq(n.pos, a, b);
        if (dSq <= (n.radius + 3.5) ** 2) {
          spawnBurst(s, n.pos.x, n.pos.y, '#FF3B5C', 28);
          triggerGameOver(s, 'HAZARD COLLISION');
          return true;
        }
        if (dSq <= (n.radius + 18) ** 2 && !s.grazedIds.has(n.id)) {
          s.grazedIds.add(n.id);
          s.score += 75 * s.combo;
          if (s.feverTime <= 0) {
            s.fever = Math.min(1, s.fever + 0.06);
            if (s.fever >= 1) {
              s.feverTime = 8;
              convertHazardsToGold(s, 'FEVER MODE · 8s');
              webSoundEngine.playFeverFanfare();
            }
          }
          s.callouts.push({
            text: '+2x GRAZE',
            x: n.pos.x,
            y: n.pos.y - 16,
            vy: -48,
            color: '#FACC15',
            life: 0.85,
            maxLife: 0.85,
            scale: 1.05,
          });
          webSoundEngine.playGrazeTick(s.combo);
        }
      }
      return false;
    };

    const step = (now: number) => {
      const dt = Math.min(0.05, Math.max(0.001, (now - lastTime) / 1000));
      lastTime = now;
      const s = simRef.current;
      s.timeSec += dt;

      if (s.shakeAmp > 0.1) s.shakeAmp *= Math.max(0, 1 - dt * 15);
      else s.shakeAmp = 0;

      for (let i = s.particles.length - 1; i >= 0; i--) {
        const p = s.particles[i];
        p.x += p.vx * dt;
        p.y += p.vy * dt;
        p.vx *= 0.93;
        p.vy *= 0.93;
        p.life -= dt;
        if (p.life <= 0) s.particles.splice(i, 1);
      }
      for (let i = s.callouts.length - 1; i >= 0; i--) {
        s.callouts[i].y += s.callouts[i].vy * dt;
        s.callouts[i].life -= dt;
        if (s.callouts[i].life <= 0) s.callouts.splice(i, 1);
      }
      for (let i = s.shockwaves.length - 1; i >= 0; i--) {
        const sw = s.shockwaves[i];
        sw.life -= dt;
        sw.radius = sw.maxRadius * (1 - Math.max(0, sw.life / sw.maxLife));
        if (sw.life <= 0) s.shockwaves.splice(i, 1);
      }
      for (let i = s.zaps.length - 1; i >= 0; i--) {
        s.zaps[i].life -= dt;
        if (s.zaps[i].life <= 0) s.zaps.splice(i, 1);
      }
      for (let i = s.flashes.length - 1; i >= 0; i--) {
        s.flashes[i].life -= dt;
        if (s.flashes[i].life <= 0) s.flashes.splice(i, 1);
      }

      if (s.state === 'PLAYING') {
        if (s.hitStop > 0) {
          s.hitStop = Math.max(0, s.hitStop - dt);
        } else {
          if (s.combo > 1) {
            s.comboTimer -= dt;
            if (s.comboTimer <= 0) {
              s.combo = 1;
              s.comboTimer = 0;
            }
          }
          if (s.feverTime > 0) {
            s.feverTime = Math.max(0, s.feverTime - dt);
            s.fever = s.feverTime / 8;
          }

          s.cycleElapsed += dt;
          if (s.cycleElapsed >= 60) {
            s.cycleElapsed -= 60;
            s.waveNumber += 1;
          }
          const prevWave = s.waveType;
          if (s.cycleElapsed < 45) {
            s.waveType = 'ESCALATING_HAZARDS';
            s.waveRemaining = 45 - s.cycleElapsed;
          } else {
            s.waveType = 'GOLD_RUSH';
            s.waveRemaining = 60 - s.cycleElapsed;
          }
          if (prevWave !== s.waveType && s.waveType === 'GOLD_RUSH') {
            convertHazardsToGold(s, 'GOLD RUSH · 15s');
          }

          const nonHazard = s.nodes.filter((n) => n.type !== 'RED_HAZARD').length;
          const hazards = s.nodes.length - nonHazard;

          s.nodeTimer -= dt;
          if (s.nodeTimer <= 0 && nonHazard < 16) {
            spawnStandardOrBonus(s);
            s.nodeTimer = s.waveType === 'GOLD_RUSH' ? 0.34 : Math.max(0.45, 0.95 - s.waveNumber * 0.05);
          }

          if (s.waveType === 'ESCALATING_HAZARDS' && s.feverTime <= 0) {
            const cap = Math.min(9, 2 + s.waveNumber + Math.floor(s.cycleElapsed / 14));
            s.hazardTimer -= dt;
            if (s.hazardTimer <= 0 && hazards < cap) {
              spawnHazard(s);
              s.hazardTimer = Math.max(1.1, 3.0 - s.waveNumber * 0.18);
            }
          }

          if (nonHazard > 7) {
            s.overload = Math.min(1, s.overload + (0.014 + (nonHazard - 7) * 0.011) * dt);
          } else {
            s.overload = Math.max(0, s.overload - 0.025 * dt);
          }

          if (s.overload >= 1) {
            triggerGameOver(s, 'ARENA OVERLOAD');
          } else {
            const mx = 26;
            const top = 60;
            const bot = 28;
            const speedScale = s.waveType === 'GOLD_RUSH' ? 1.15 : 1 + (s.waveNumber - 1) * 0.08;
            for (const n of s.nodes) {
              if (n.spawnGrace > 0) n.spawnGrace = Math.max(0, n.spawnGrace - dt);
              n.pos.x += n.vel.x * dt * speedScale;
              n.pos.y += n.vel.y * dt * speedScale;
              n.rotation = (n.rotation + 75 * dt) % 360;
              if (n.pos.x < mx + n.radius) {
                n.pos.x = mx + n.radius;
                n.vel.x = Math.abs(n.vel.x);
              } else if (n.pos.x > s.width - mx - n.radius) {
                n.pos.x = s.width - mx - n.radius;
                n.vel.x = -Math.abs(n.vel.x);
              }
              if (n.pos.y < top + n.radius) {
                n.pos.y = top + n.radius;
                n.vel.y = Math.abs(n.vel.y);
              } else if (n.pos.y > s.height - bot - n.radius) {
                n.pos.y = s.height - bot - n.radius;
                n.vel.y = -Math.abs(n.vel.y);
              }
            }

            if (s.isDrawing && s.lasso.length >= 2) {
              checkSegment(s, s.lasso[s.lasso.length - 2], s.lasso[s.lasso.length - 1]);
            }
          }
        }
      }

      // Render #070913 arena
      const sx = s.shakeAmp > 0 ? (Math.random() * 2 - 1) * s.shakeAmp : 0;
      const sy = s.shakeAmp > 0 ? (Math.random() * 2 - 1) * s.shakeAmp : 0;

      ctx.fillStyle = '#070913';
      ctx.fillRect(0, 0, s.width, s.height);

      ctx.save();
      ctx.translate(sx, sy);

      const spacing = 48;
      const dx = (s.timeSec * 10) % spacing;
      const dy = (s.timeSec * 6) % spacing;
      ctx.strokeStyle = 'rgba(56, 189, 248, 0.11)';
      ctx.lineWidth = 1;
      ctx.beginPath();
      for (let x = -spacing + dx; x < s.width + spacing; x += spacing) {
        ctx.moveTo(x, 0);
        ctx.lineTo(x, s.height);
      }
      for (let y = -spacing + dy; y < s.height + spacing; y += spacing) {
        ctx.moveTo(0, y);
        ctx.lineTo(s.width, y);
      }
      ctx.stroke();

      for (const f of s.flashes) {
        const p = Math.max(0, f.life / f.maxLife);
        ctx.save();
        ctx.globalAlpha = p;
        ctx.beginPath();
        f.vertices.forEach((v, idx) => (idx === 0 ? ctx.moveTo(v.x, v.y) : ctx.lineTo(v.x, v.y)));
        ctx.closePath();
        ctx.fillStyle = f.fill;
        ctx.fill();
        ctx.strokeStyle = f.stroke;
        ctx.lineWidth = 3 * p;
        ctx.stroke();
        ctx.restore();
      }

      for (const sw of s.shockwaves) {
        const p = Math.max(0, sw.life / sw.maxLife);
        ctx.save();
        ctx.globalAlpha = p * 0.85;
        ctx.strokeStyle = sw.color;
        ctx.lineWidth = 3 * (p + 0.25);
        ctx.beginPath();
        ctx.arc(sw.x, sw.y, sw.radius, 0, Math.PI * 2);
        ctx.stroke();
        ctx.restore();
      }

      for (const z of s.zaps) {
        const p = Math.max(0, z.life / z.maxLife);
        const mx = (z.x1 + z.x2) * 0.5 + Math.sin(s.timeSec * 45) * 10;
        const my = (z.y1 + z.y2) * 0.5 + Math.cos(s.timeSec * 40) * 10;
        ctx.save();
        ctx.globalAlpha = p;
        ctx.strokeStyle = z.color;
        ctx.lineWidth = 3;
        ctx.beginPath();
        ctx.moveTo(z.x1, z.y1);
        ctx.lineTo(mx, my);
        ctx.lineTo(z.x2, z.y2);
        ctx.stroke();
        ctx.restore();
      }

      for (const n of s.nodes) {
        const c = nodeColor(n.type);
        const pulse = 1 + 0.1 * Math.sin(s.timeSec * 5.2 + n.phase);
        const r = n.radius * pulse;

        ctx.save();
        ctx.globalAlpha = n.spawnGrace > 0 ? 0.14 : 0.2;
        ctx.fillStyle = c;
        ctx.beginPath();
        ctx.arc(n.pos.x, n.pos.y, r * 1.65, 0, Math.PI * 2);
        ctx.fill();

        if (n.type === 'RED_HAZARD' && s.lasso.length > 0 && n.spawnGrace <= 0) {
          ctx.setLineDash([5, 5]);
          ctx.strokeStyle = 'rgba(250, 204, 21, 0.38)';
          ctx.lineWidth = 1.2;
          ctx.beginPath();
          ctx.arc(n.pos.x, n.pos.y, n.radius + 18, 0, Math.PI * 2);
          ctx.stroke();
          ctx.setLineDash([]);
        }

        ctx.translate(n.pos.x, n.pos.y);
        ctx.rotate((n.rotation * Math.PI) / 180);
        ctx.globalAlpha = n.spawnGrace > 0 ? 0.5 : 1;
        ctx.strokeStyle = c;
        ctx.lineWidth = 2.4;

        ctx.beginPath();
        if (n.type === 'MAGENTA_PULSE') {
          ctx.arc(0, 0, r, 0, Math.PI * 2);
          ctx.stroke();
          ctx.fillStyle = c;
          ctx.beginPath();
          ctx.arc(0, 0, r * 0.48, 0, Math.PI * 2);
          ctx.fill();
        } else if (n.type === 'GOLD' || n.type === 'RED_HAZARD') {
          const pts = n.type === 'RED_HAZARD' ? 8 : 6;
          for (let i = 0; i < pts * 2; i++) {
            const rad = i % 2 === 0 ? r * 1.15 : r * 0.55;
            const a = (Math.PI * i) / pts - Math.PI / 2;
            const px = Math.cos(a) * rad;
            const py = Math.sin(a) * rad;
            if (i === 0) ctx.moveTo(px, py);
            else ctx.lineTo(px, py);
          }
          ctx.closePath();
          ctx.stroke();
        } else {
          for (let i = 0; i < 4; i++) {
            const a = (Math.PI * 2 * i) / 4 - Math.PI / 2;
            const px = Math.cos(a) * r;
            const py = Math.sin(a) * r;
            if (i === 0) ctx.moveTo(px, py);
            else ctx.lineTo(px, py);
          }
          ctx.closePath();
          ctx.stroke();
          ctx.fillStyle = '#FFFFFF';
          ctx.beginPath();
          ctx.arc(0, 0, r * 0.28, 0, Math.PI * 2);
          ctx.fill();
        }
        ctx.restore();
      }

      if (s.lasso.length >= 2) {
        const trailColor = comboTrailColor(s);
        ctx.save();
        ctx.lineCap = 'round';
        ctx.lineJoin = 'round';
        ctx.beginPath();
        s.lasso.forEach((p, i) => (i === 0 ? ctx.moveTo(p.x, p.y) : ctx.lineTo(p.x, p.y)));

        ctx.strokeStyle = trailColor;
        ctx.globalAlpha = 0.25;
        ctx.lineWidth = 16;
        ctx.stroke();

        ctx.globalAlpha = 0.65;
        ctx.lineWidth = 7;
        ctx.stroke();

        ctx.strokeStyle = '#FFFFFF';
        ctx.globalAlpha = 1;
        ctx.lineWidth = 2.5;
        ctx.stroke();

        if (s.lasso.length >= 8) {
          const st = s.lasso[0];
          const pulse = 1 + 0.14 * Math.sin(s.timeSec * 7);
          ctx.strokeStyle = trailColor;
          ctx.lineWidth = 2;
          ctx.beginPath();
          ctx.arc(st.x, st.y, 16 * pulse, 0, Math.PI * 2);
          ctx.stroke();
        }
        ctx.restore();
      }

      for (const p of s.particles) {
        const a = Math.max(0, p.life / p.maxLife);
        ctx.save();
        ctx.globalAlpha = a;
        ctx.fillStyle = p.color;
        ctx.beginPath();
        ctx.arc(p.x, p.y, p.radius * (0.35 + 0.65 * a), 0, Math.PI * 2);
        ctx.fill();
        ctx.restore();
      }

      for (const c of s.callouts) {
        ctx.save();
        ctx.globalAlpha = Math.max(0, c.life / c.maxLife);
        ctx.fillStyle = c.color;
        ctx.font = `700 ${Math.round(14 * c.scale)}px "JetBrains Mono", monospace`;
        ctx.textAlign = 'center';
        ctx.fillText(c.text, c.x, c.y);
        ctx.restore();
      }

      ctx.restore();

      // Overload Perimeter Border Gauge
      const pad = 6;
      const rw = s.width - pad * 2;
      const rh = s.height - pad * 2;
      ctx.save();
      ctx.strokeStyle = 'rgba(148, 163, 184, 0.16)';
      ctx.lineWidth = 4;
      ctx.strokeRect(pad, pad, rw, rh);

      if (s.overload > 0.005) {
        const perim = 2 * (rw + rh);
        const gaugeLen = perim * Math.min(1, s.overload);
        ctx.strokeStyle = s.overload >= 0.78 ? '#FF3B5C' : s.overload >= 0.5 ? '#FB923C' : '#38BDF8';
        ctx.lineWidth = 5;
        ctx.setLineDash([gaugeLen, perim]);
        ctx.strokeRect(pad, pad, rw, rh);
      }
      ctx.restore();

      hudAccum += dt;
      if (hudAccum >= 0.08) {
        hudAccum = 0;
        syncHud();
      }

      rafId = requestAnimationFrame(step);
    };

    rafId = requestAnimationFrame(step);
    return () => {
      cancelAnimationFrame(rafId);
      window.removeEventListener('resize', handleResize);
    };
  }, [syncHud, triggerGameOver]);

  const getPt = (e: React.PointerEvent<HTMLCanvasElement>): Vec2 => {
    const rect = e.currentTarget.getBoundingClientRect();
    return { x: e.clientX - rect.left, y: e.clientY - rect.top };
  };

  const resolveLoop = (s: typeof simRef.current, polygon: Vec2[]) => {
    const initial: GameNode[] = [];
    for (let i = s.nodes.length - 1; i >= 0; i--) {
      const n = s.nodes[i];
      if (n.type !== 'RED_HAZARD' && isPointInPolygon(n.pos, polygon)) {
        initial.push(n);
        s.nodes.splice(i, 1);
      }
    }

    if (initial.length === 0) {
      webSoundEngine.playEmptyLoop();
      s.lasso = [];
      s.isDrawing = false;
      s.grazedIds.clear();
      return;
    }

    const popped: GameNode[] = [...initial];
    const queue: GameNode[] = initial.filter((n) => n.type === 'MAGENTA_PULSE');
    let hadChain = false;
    const zapSq = 155 * 155;

    while (queue.length > 0) {
      const src = queue.shift()!;
      s.shockwaves.push({
        x: src.pos.x,
        y: src.pos.y,
        radius: 10,
        maxRadius: 155,
        color: '#E879F9',
        life: 0.36,
        maxLife: 0.36,
      });

      for (let i = s.nodes.length - 1; i >= 0; i--) {
        const cand = s.nodes[i];
        if (cand.type === 'RED_HAZARD') continue;
        const dx = src.pos.x - cand.pos.x;
        const dy = src.pos.y - cand.pos.y;
        if (dx * dx + dy * dy <= zapSq) {
          hadChain = true;
          s.nodes.splice(i, 1);
          popped.push(cand);
          s.zaps.push({
            x1: src.pos.x,
            y1: src.pos.y,
            x2: cand.pos.x,
            y2: cand.pos.y,
            color: '#F0ABFC',
            life: 0.32,
            maxLife: 0.32,
          });
          if (cand.type === 'MAGENTA_PULSE') queue.push(cand);
        }
      }
    }

    s.combo = Math.min(30, s.combo + popped.length);
    s.comboTimer = 4.0;
    const fMult = s.feverTime > 0 ? 2 : 1;
    let pts = 0;
    let coins = 0;
    for (const n of popped) {
      pts += n.type === 'GOLD' ? 350 : n.type === 'MAGENTA_PULSE' ? 200 : 100;
      coins += n.type === 'GOLD' ? 4 : n.type === 'MAGENTA_PULSE' ? 2 : 1;
      spawnBurst(s, n.pos.x, n.pos.y, nodeColor(n.type), 16);
    }
    const gain = pts * s.combo * fMult;
    s.score += gain;
    s.runCoins += coins * fMult;
    s.totalCoins += coins * fMult;
    if (s.score > s.highScore) s.highScore = s.score;
    localStorage.setItem(KEY_HIGH, String(s.highScore));
    localStorage.setItem(KEY_COINS, String(s.totalCoins));

    s.overload = Math.max(0, s.overload - (0.14 + popped.length * 0.055));
    if (s.feverTime <= 0) {
      s.fever = Math.min(1, s.fever + (0.08 + popped.length * 0.055));
      if (s.fever >= 1) {
        s.feverTime = 8;
        convertHazardsToGold(s, 'FEVER MODE · 8s');
        webSoundEngine.playFeverFanfare();
      }
    }

    if (popped.length >= 3 || hadChain) {
      s.hitStop = 0.04;
      s.shakeAmp = Math.min(14, 4 + popped.length * 1.8);
    } else {
      s.shakeAmp = 3.5;
    }

    const trailC = comboTrailColor(s);
    s.flashes.push({
      vertices: polygon,
      fill: `${trailC}44`,
      stroke: '#FFFFFF',
      life: 0.42,
      maxLife: 0.42,
    });
    const cx = polygon.reduce((acc, p) => acc + p.x, 0) / polygon.length;
    const cy = polygon.reduce((acc, p) => acc + p.y, 0) / polygon.length;
    s.callouts.push({
      text: `+${gain}${s.combo > 1 ? ` x${s.combo}` : ''}${hadChain ? ' ZAP!' : ''}`,
      x: cx,
      y: cy,
      vy: -50,
      color: popped.length >= 3 ? '#FACC15' : '#FFFFFF',
      life: 0.92,
      maxLife: 0.92,
      scale: popped.length >= 3 ? 1.2 : 1,
    });
    webSoundEngine.playPopChime(s.combo, popped.length, hadChain);

    s.lasso = [];
    s.isDrawing = false;
    s.grazedIds.clear();
    syncHud();
  };

  const handlePointerDown = (e: React.PointerEvent<HTMLCanvasElement>) => {
    const s = simRef.current;
    if (s.state !== 'PLAYING') return;
    e.currentTarget.setPointerCapture(e.pointerId);
    s.isDrawing = true;
    s.lasso = [getPt(e)];
    s.grazedIds.clear();
    s.tickCount = 0;
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLCanvasElement>) => {
    const s = simRef.current;
    if (s.state !== 'PLAYING' || !s.isDrawing || s.lasso.length === 0) return;
    const pt = getPt(e);
    const last = s.lasso[s.lasso.length - 1];
    const dx = pt.x - last.x;
    const dy = pt.y - last.y;
    if (dx * dx + dy * dy < 144) return;

    s.lasso.push(pt);
    s.tickCount++;
    if (s.tickCount % 2 === 0) {
      webSoundEngine.playTrailTick((s.tickCount / 2) % 8);
    }

    // Immediate graze/collision check
    for (const n of s.nodes) {
      if (n.type !== 'RED_HAZARD' || n.spawnGrace > 0) continue;
      const dSq = pointToSegmentDistanceSq(n.pos, last, pt);
      if (dSq <= (n.radius + 3.5) ** 2) {
        spawnBurst(s, n.pos.x, n.pos.y, '#FF3B5C', 28);
        triggerGameOver(s, 'HAZARD COLLISION');
        return;
      }
      if (dSq <= (n.radius + 18) ** 2 && !s.grazedIds.has(n.id)) {
        s.grazedIds.add(n.id);
        s.score += 75 * s.combo;
        if (s.feverTime <= 0) {
          s.fever = Math.min(1, s.fever + 0.06);
          if (s.fever >= 1) {
            s.feverTime = 8;
            convertHazardsToGold(s, 'FEVER MODE · 8s');
            webSoundEngine.playFeverFanfare();
          }
        }
        s.callouts.push({
          text: '+2x GRAZE',
          x: n.pos.x,
          y: n.pos.y - 16,
          vy: -48,
          color: '#FACC15',
          life: 0.85,
          maxLife: 0.85,
          scale: 1.05,
        });
        webSoundEngine.playGrazeTick(s.combo);
      }
    }

    const selfHit = findSelfIntersection(s.lasso, 5, 1444);
    if (selfHit) {
      resolveLoop(s, selfHit.polygon);
      return;
    }

    const snapHit = checkStartSnapClosure(s.lasso, 26, 140, 1444);
    if (snapHit) {
      resolveLoop(s, snapHit.polygon);
      return;
    }

    if (s.lasso.length > 160) s.lasso.shift();
  };

  const handlePointerUp = () => {
    const s = simRef.current;
    s.isDrawing = false;
    s.lasso = [];
    s.grazedIds.clear();
  };

  return (
    <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-stretch">
      <div className="lg:col-span-8 flex flex-col rounded-xl border border-white/10 bg-[#101622] overflow-hidden">
        <div className="flex flex-wrap items-center justify-between gap-4 px-5 py-3.5 border-b border-white/10 bg-[#0B101B]">
          <div className="flex items-center gap-6">
            <div>
              <div className="text-[11px] text-slate-400">Score</div>
              <div className="text-xl font-mono font-semibold text-white tabular-nums">{hud.score}</div>
            </div>
            <div>
              <div className="text-[11px] text-slate-400">Best · Coins</div>
              <div className="text-sm font-mono font-semibold text-slate-300 tabular-nums">
                {hud.highScore} · {hud.totalCoins}
              </div>
            </div>
            <div>
              <div className="text-[11px] text-slate-400">
                {hud.waveType === 'GOLD_RUSH' ? 'Gold Rush' : `Wave ${hud.waveNumber}`}
              </div>
              <div
                className={`text-sm font-mono font-semibold tabular-nums ${
                  hud.waveType === 'GOLD_RUSH' ? 'text-amber-300' : 'text-cyan-300'
                }`}
              >
                {Math.ceil(hud.waveTimeRemaining)}s · x{hud.combo}
              </div>
            </div>
          </div>

          <div className="flex items-center gap-3">
            <div className="w-28">
              <div className="flex justify-between text-[10px] font-mono text-slate-400 mb-1">
                <span>{hud.feverTime > 0 ? 'FEVER 2X' : 'FEVER'}</span>
                <span className="tabular-nums">
                  {hud.feverTime > 0 ? `${hud.feverTime.toFixed(1)}s` : `${Math.round(hud.fever * 100)}%`}
                </span>
              </div>
              <div className="h-1.5 w-full rounded-full bg-slate-800 overflow-hidden">
                <div
                  className={`h-full transition-all ${
                    hud.feverTime > 0 ? 'bg-amber-400' : 'bg-fuchsia-400'
                  }`}
                  style={{ width: `${Math.round(hud.fever * 100)}%` }}
                />
              </div>
            </div>

            <button
              type="button"
              onClick={() => setMuted((v) => !v)}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg border border-white/10 bg-white/5 hover:bg-white/10 text-xs font-medium text-slate-200 transition-colors whitespace-nowrap shrink-0"
            >
              {muted ? (
                <VolumeX className="w-3.5 h-3.5 text-slate-400" />
              ) : (
                <Volume2 className="w-3.5 h-3.5 text-cyan-400" />
              )}
              <span>{muted ? 'Muted' : 'SFX On'}</span>
            </button>
          </div>
        </div>

        <div className="relative h-[520px] sm:h-[580px] w-full select-none touch-none">
          <canvas
            ref={canvasRef}
            onPointerDown={handlePointerDown}
            onPointerMove={handlePointerMove}
            onPointerUp={handlePointerUp}
            onPointerCancel={handlePointerUp}
            className="block w-full h-full cursor-crosshair"
          />

          {hud.state === 'GAME_OVER' && (
            <div className="absolute inset-0 flex flex-col items-center justify-center bg-[#070913]/85 backdrop-blur-sm p-6 text-center">
              <div className="text-xs font-mono font-semibold text-rose-400">{hud.gameOverReason}</div>
              <div className="mt-1 text-5xl font-mono font-bold text-white tabular-nums">{hud.score}</div>
              <div className="mt-2 text-xs font-mono text-amber-300 tabular-nums">
                BEST {hud.highScore} · +{hud.runCoins} COINS · RUN #{hud.runCount}
              </div>
              <button
                type="button"
                onClick={startNewRun}
                className="mt-7 inline-flex items-center gap-2 px-7 py-3 rounded-lg bg-cyan-400 hover:bg-cyan-300 text-slate-950 font-semibold text-sm transition-colors whitespace-nowrap shrink-0"
              >
                <RotateCcw className="w-4 h-4" />
                <span>PLAY AGAIN</span>
              </button>
            </div>
          )}
        </div>
      </div>

      <aside className="lg:col-span-4 flex flex-col gap-5">
        <div className="rounded-xl border border-white/10 bg-[#101622] p-5">
          <h3 className="text-base font-display font-semibold text-white">Arena Rules & Nodes</h3>
          <div className="mt-3.5 space-y-3 text-xs text-slate-300">
            <div className="flex items-start justify-between gap-3 pb-2.5 border-b border-white/5">
              <div>
                <div className="font-medium text-cyan-300">Cyan · Gold Nodes</div>
                <div className="text-slate-400 mt-0.5">Standard 100 pts and High Value 350 pts</div>
              </div>
              <span className="font-mono text-slate-300 shrink-0">+1..4 Coins</span>
            </div>
            <div className="flex items-start justify-between gap-3 pb-2.5 border-b border-white/5">
              <div>
                <div className="font-medium text-fuchsia-300">Magenta Pulse</div>
                <div className="text-slate-400 mt-0.5">Zaps nearby nodes in an electric chain reaction</div>
              </div>
              <span className="font-mono text-fuchsia-300 shrink-0">Chain Zap</span>
            </div>
            <div className="flex items-start justify-between gap-3 pb-2.5 border-b border-white/5">
              <div>
                <div className="font-medium text-rose-400">Red Spiked Hazard</div>
                <div className="text-slate-400 mt-0.5">Pass within 18dp without touching for +2x GRAZE</div>
              </div>
              <span className="font-mono text-amber-300 shrink-0">Graze</span>
            </div>
            <div className="flex items-start justify-between gap-3">
              <div>
                <div className="font-medium text-white">Overload Ring & Fever</div>
                <div className="text-slate-400 mt-0.5">Overload fills if crowded; Fever turns hazards Gold for 8s</div>
              </div>
              <span className="font-mono text-amber-300 shrink-0">45s / 15s</span>
            </div>
          </div>
        </div>

        <div className="rounded-xl border border-white/10 bg-[#101622] p-5">
          <div className="flex items-center justify-between">
            <h3 className="text-base font-display font-semibold text-white">Overload Perimeter</h3>
            <span className="font-mono text-xs text-slate-300 tabular-nums">
              {Math.round(hud.overload * 100)}%
            </span>
          </div>
          <div className="mt-3 h-2 w-full rounded-full bg-slate-800 overflow-hidden">
            <div
              className={`h-full transition-all ${
                hud.overload >= 0.78
                  ? 'bg-rose-500'
                  : hud.overload >= 0.5
                    ? 'bg-orange-400'
                    : 'bg-sky-400'
              }`}
              style={{ width: `${Math.round(hud.overload * 100)}%` }}
            />
          </div>
          <p className="mt-3 text-xs text-slate-400 leading-relaxed">
            Closing loops drains Overload pressure and builds Fever charge. Every 45s escalating hazard wave transitions into a 15s hazard-free Gold Rush.
          </p>
        </div>
      </aside>
    </div>
  );
};
