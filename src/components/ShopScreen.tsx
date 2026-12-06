import React, { useEffect, useRef, useState } from 'react';
import { ArrowLeft, Check, Crown, Flame, Magnet, PackageOpen, Shield, Sparkles, Zap } from 'lucide-react';
import { webSoundEngine } from '../utils/webSoundEngine';

export type ArmoryTab = 'UPGRADES' | 'SKINS' | 'VIP_DROPS';
export type ArmoryUpgradeId = 'fever_magnet' | 'shield_matrix' | 'combo_multiplier' | 'coin_surge';
export type SkinId = 'cyber_cyan' | 'solar_flare_gold' | 'void_pulse' | 'emerald_matrix';

export interface ArmoryUpgradeDef {
  id: ArmoryUpgradeId;
  title: string;
  preview: string;
  baseCost: number;
  costStep: number;
  accent: string;
}

export interface SkinDef {
  id: SkinId;
  name: string;
  cost: number;
  primary: string;
  secondary: string;
}

export const ARMORY_MAX_LEVEL = 5;

export const ARMORY_UPGRADES: ArmoryUpgradeDef[] = [
  {
    id: 'fever_magnet',
    title: 'Fever Magnet',
    preview: '+12% Fever Charge',
    baseCost: 150,
    costStep: 220,
    accent: '#E879F9',
  },
  {
    id: 'shield_matrix',
    title: 'Shield Matrix',
    preview: '1 Hit Shield · -8% Load',
    baseCost: 220,
    costStep: 280,
    accent: '#00F0FF',
  },
  {
    id: 'combo_multiplier',
    title: 'Combo Multiplier',
    preview: '+0.5s Window · +10% Pts',
    baseCost: 200,
    costStep: 260,
    accent: '#FFB800',
  },
  {
    id: 'coin_surge',
    title: 'Coin Surge',
    preview: '+15% Arena Coins',
    baseCost: 180,
    costStep: 240,
    accent: '#34D399',
  },
];

export const SKIN_OPTIONS: SkinDef[] = [
  { id: 'cyber_cyan', name: 'Cyber Cyan', cost: 0, primary: '#00F0FF', secondary: '#FFFFFF' },
  { id: 'solar_flare_gold', name: 'Solar Flare Gold', cost: 400, primary: '#FFB800', secondary: '#FF6B00' },
  { id: 'void_pulse', name: 'Void Pulse', cost: 800, primary: '#E879F9', secondary: '#7C3AED' },
  { id: 'emerald_matrix', name: 'Emerald Matrix', cost: 1200, primary: '#34D399', secondary: '#00F0FF' },
];

export function getUpgradeCost(upg: ArmoryUpgradeDef, level: number): number {
  return upg.baseCost + level * upg.costStep;
}

interface BurstParticle {
  x: number;
  y: number;
  vx: number;
  vy: number;
  r: number;
  color: string;
  life: number;
  maxLife: number;
}

interface FloatingPopup {
  text: string;
  x: number;
  y: number;
  vy: number;
  color: string;
  life: number;
  maxLife: number;
}

interface SkinOrbitCanvasProps {
  skin: SkinDef;
  equipped: boolean;
}

const SkinOrbitCanvas: React.FC<SkinOrbitCanvasProps> = ({ skin, equipped }) => {
  const ref = useRef<HTMLCanvasElement | null>(null);

  useEffect(() => {
    const canvas = ref.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    let raf = 0;
    const w = 136;
    const h = 44;
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    canvas.width = w * dpr;
    canvas.height = h * dpr;
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);

    const start = performance.now();
    const render = (now: number) => {
      const t = (now - start) / 1000;
      ctx.clearRect(0, 0, w, h);

      const cx = w * 0.5;
      const cy = h * 0.5;
      const rx = w * 0.34;
      const ry = h * 0.29;
      const head = t * (equipped ? 3.8 : 2.9);

      const pts: { x: number; y: number }[] = [];
      const steps = 18;
      for (let i = 0; i <= steps; i++) {
        const a = head - (i / steps) * Math.PI * 1.45;
        pts.push({
          x: cx + Math.cos(a) * rx,
          y: cy + Math.sin(a * 2) * ry * 0.72,
        });
      }

      // Faint orbital guide
      ctx.strokeStyle = 'rgba(255,255,255,0.06)';
      ctx.lineWidth = 1;
      ctx.beginPath();
      for (let i = 0; i <= 32; i++) {
        const a = (i / 32) * Math.PI * 2;
        const gx = cx + Math.cos(a) * rx;
        const gy = cy + Math.sin(a * 2) * ry * 0.72;
        if (i === 0) ctx.moveTo(gx, gy);
        else ctx.lineTo(gx, gy);
      }
      ctx.stroke();

      // Tapered glowing motion trail
      for (let i = 0; i < pts.length - 1; i++) {
        const p1 = pts[i];
        const p2 = pts[i + 1];
        const ratio = 1 - i / pts.length;
        ctx.strokeStyle = i % 2 === 0 ? skin.primary : skin.secondary;
        ctx.globalAlpha = 0.22 * ratio;
        ctx.lineWidth = 7.5 * ratio;
        ctx.lineCap = 'round';
        ctx.beginPath();
        ctx.moveTo(p1.x, p1.y);
        ctx.lineTo(p2.x, p2.y);
        ctx.stroke();

        ctx.globalAlpha = 0.9 * ratio;
        ctx.lineWidth = 2.4 * ratio;
        ctx.stroke();
      }

      // Orbiting micro-particles
      for (let i = 0; i < 3; i++) {
        const pIdx = Math.min(pts.length - 1, i * 5 + 2);
        const pt = pts[pIdx];
        ctx.globalAlpha = 0.65 - i * 0.18;
        ctx.fillStyle = i % 2 === 0 ? skin.secondary : skin.primary;
        ctx.beginPath();
        ctx.arc(pt.x + Math.sin(t * 7 + i) * 2.5, pt.y + Math.cos(t * 6 + i) * 2.5, 1.5, 0, Math.PI * 2);
        ctx.fill();
      }

      // Lead orbiting neon token
      const lead = pts[0];
      ctx.globalAlpha = 0.28;
      ctx.fillStyle = skin.primary;
      ctx.beginPath();
      ctx.arc(lead.x, lead.y, 7.2, 0, Math.PI * 2);
      ctx.fill();

      ctx.globalAlpha = 1;
      ctx.fillStyle = '#FFFFFF';
      ctx.beginPath();
      ctx.arc(lead.x, lead.y, 3.2, 0, Math.PI * 2);
      ctx.fill();

      raf = requestAnimationFrame(render);
    };

    raf = requestAnimationFrame(render);
    return () => cancelAnimationFrame(raf);
  }, [skin, equipped]);

  return <canvas ref={ref} className="w-full h-11 block" />;
};

interface ShopScreenProps {
  totalCoins: number;
  upgradeLevels: Record<ArmoryUpgradeId, number>;
  unlockedSkins: SkinId[];
  equippedSkin: SkinId;
  isVip: boolean;
  onClose: () => void;
  onPurchaseUpgrade: (upgrade: ArmoryUpgradeDef) => boolean;
  onSelectSkin: (skin: SkinDef) => 'equipped' | 'unlocked' | 'insufficient';
  onPurchaseVip: () => boolean;
  onClaimSupplyDrop: () => number;
}

export const ShopScreen: React.FC<ShopScreenProps> = ({
  totalCoins,
  upgradeLevels,
  unlockedSkins,
  equippedSkin,
  isVip,
  onClose,
  onPurchaseUpgrade,
  onSelectSkin,
  onPurchaseVip,
  onClaimSupplyDrop,
}) => {
  const rootRef = useRef<HTMLDivElement | null>(null);
  const fxCanvasRef = useRef<HTMLCanvasElement | null>(null);
  const particlesRef = useRef<BurstParticle[]>([]);
  const popupsRef = useRef<FloatingPopup[]>([]);

  const [activeTab, setActiveTab] = useState<ArmoryTab>('UPGRADES');
  const [displayedCoins, setDisplayedCoins] = useState(totalCoins);
  const prevCoinsRef = useRef(totalCoins);
  const [coinPopKey, setCoinPopKey] = useState(0);
  const [bouncedCard, setBouncedCard] = useState<string | null>(null);
  const [flashedSkin, setFlashedSkin] = useState<SkinId | null>(null);
  const [statusBanner, setStatusBanner] = useState<string | null>(null);

  const showBanner = (msg: string) => {
    setStatusBanner(msg);
    window.setTimeout(() => {
      setStatusBanner((cur) => (cur === msg ? null : cur));
    }, 1800);
  };

  // Animated coin roll-up counter & sparkle pop whenever coins change
  useEffect(() => {
    const from = prevCoinsRef.current;
    const to = totalCoins;
    if (from === to) return;
    prevCoinsRef.current = to;
    setCoinPopKey((k) => k + 1);

    const duration = 380;
    const start = performance.now();
    let raf = 0;

    const tick = (now: number) => {
      const p = Math.min(1, (now - start) / duration);
      const eased = 1 - Math.pow(1 - p, 3);
      setDisplayedCoins(Math.round(from + (to - from) * eased));
      if (p < 1) {
        raf = requestAnimationFrame(tick);
      }
    };
    raf = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(raf);
  }, [totalCoins]);

  // Ambient living #090C14 grid + drifting micro-sparks + particle/callout bursts
  useEffect(() => {
    const canvas = fxCanvasRef.current;
    const root = rootRef.current;
    if (!canvas || !root) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const sparks = Array.from({ length: 24 }, (_, idx) => ({
      xr: Math.random(),
      yr: Math.random(),
      vy: 0.02 + Math.random() * 0.045,
      phase: Math.random() * Math.PI * 2,
      r: 1 + Math.random() * 1.4,
      color: idx % 5 === 0 ? '#FFB800' : idx % 4 === 0 ? '#E879F9' : '#00F0FF',
    }));

    let width = 390;
    let height = 715;
    const resize = () => {
      const rect = root.getBoundingClientRect();
      const dpr = Math.min(window.devicePixelRatio || 1, 2);
      width = Math.max(280, Math.floor(rect.width));
      height = Math.max(460, Math.floor(rect.height));
      canvas.width = width * dpr;
      canvas.height = height * dpr;
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    };
    resize();
    window.addEventListener('resize', resize);

    let raf = 0;
    let last = performance.now();
    const render = (now: number) => {
      const dt = Math.min(0.05, Math.max(0.001, (now - last) / 1000));
      last = now;
      const t = now / 1000;

      ctx.clearRect(0, 0, width, height);

      // Subtle animated 6x11 grid
      const colStep = width / 6;
      const rowStep = height / 11;
      const dx = (t * 6) % colStep;
      const dy = (t * 4) % rowStep;
      ctx.strokeStyle = 'rgba(0, 240, 255, 0.08)';
      ctx.lineWidth = 1;
      ctx.beginPath();
      for (let x = -colStep + dx; x < width + colStep; x += colStep) {
        ctx.moveTo(x, 0);
        ctx.lineTo(x, height);
      }
      for (let y = -rowStep + dy; y < height + rowStep; y += rowStep) {
        ctx.moveTo(0, y);
        ctx.lineTo(width, y);
      }
      ctx.stroke();

      // Subtle 1px outer frame
      ctx.strokeStyle = 'rgba(0, 240, 255, 0.22)';
      ctx.strokeRect(0.5, 0.5, width - 1, height - 1);

      // Faint ambient pulse glow
      const pulseR = width * (0.48 + 0.06 * Math.sin(t * 1.4));
      const grad = ctx.createRadialGradient(width * 0.5, height * 0.36, 4, width * 0.5, height * 0.36, pulseR);
      grad.addColorStop(0, 'rgba(0, 240, 255, 0.08)');
      grad.addColorStop(1, 'rgba(0, 240, 255, 0)');
      ctx.fillStyle = grad;
      ctx.fillRect(0, 0, width, height);

      // Slow drifting neon micro-sparks
      for (const sp of sparks) {
        sp.yr -= sp.vy * dt;
        if (sp.yr < -0.02) {
          sp.yr = 1.02;
          sp.xr = Math.random();
        }
        const x = sp.xr * width + Math.sin(t * 1.6 + sp.phase) * 6;
        const y = sp.yr * height;
        ctx.save();
        ctx.globalAlpha = 0.28 + 0.24 * Math.sin(t * 2.5 + sp.phase);
        ctx.fillStyle = sp.color;
        ctx.beginPath();
        ctx.arc(x, y, sp.r, 0, Math.PI * 2);
        ctx.fill();
        ctx.restore();
      }

      // Burst particles
      const parts = particlesRef.current;
      for (let i = parts.length - 1; i >= 0; i--) {
        const p = parts[i];
        p.x += p.vx * dt;
        p.y += p.vy * dt;
        p.vx *= 0.93;
        p.vy *= 0.93;
        p.life -= dt;
        if (p.life <= 0) {
          parts.splice(i, 1);
          continue;
        }
        const a = Math.max(0, p.life / p.maxLife);
        ctx.save();
        ctx.globalAlpha = a;
        ctx.fillStyle = p.color;
        ctx.beginPath();
        ctx.arc(p.x, p.y, p.r * (0.4 + 0.6 * a), 0, Math.PI * 2);
        ctx.fill();
        ctx.restore();
      }

      // Floating +1 LVL / +150 COINS popups
      const pops = popupsRef.current;
      for (let i = pops.length - 1; i >= 0; i--) {
        const pop = pops[i];
        pop.y += pop.vy * dt;
        pop.life -= dt;
        if (pop.life <= 0) {
          pops.splice(i, 1);
          continue;
        }
        const a = Math.max(0, pop.life / pop.maxLife);
        ctx.save();
        ctx.globalAlpha = a;
        ctx.fillStyle = pop.color;
        ctx.font = '700 13px "JetBrains Mono", monospace';
        ctx.textAlign = 'center';
        ctx.fillText(pop.text, pop.x, pop.y);
        ctx.restore();
      }

      raf = requestAnimationFrame(render);
    };

    raf = requestAnimationFrame(render);
    return () => {
      cancelAnimationFrame(raf);
      window.removeEventListener('resize', resize);
    };
  }, []);

  const spawnBurstFromEvent = (
    e: React.MouseEvent<HTMLElement>,
    primary: string,
    secondary: string,
    popupText?: string
  ) => {
    const root = rootRef.current;
    if (!root) return;
    const rootRect = root.getBoundingClientRect();
    const btnRect = e.currentTarget.getBoundingClientRect();
    const cx = btnRect.left - rootRect.left + btnRect.width * 0.5;
    const cy = btnRect.top - rootRect.top + btnRect.height * 0.5;

    for (let i = 0; i < 20; i++) {
      const angle = Math.random() * Math.PI * 2;
      const speed = 75 + Math.random() * 170;
      const life = 0.34 + Math.random() * 0.28;
      particlesRef.current.push({
        x: cx,
        y: cy,
        vx: Math.cos(angle) * speed,
        vy: Math.sin(angle) * speed,
        r: 2 + Math.random() * 2.5,
        color: i % 2 === 0 ? primary : secondary,
        life,
        maxLife: life,
      });
    }
    if (popupText) {
      popupsRef.current.push({
        text: popupText,
        x: cx,
        y: cy - 10,
        vy: -56,
        color: primary,
        life: 0.9,
        maxLife: 0.9,
      });
    }
  };

  const triggerTabSwitch = (tab: ArmoryTab, idx: number) => {
    if (tab === activeTab) return;
    setActiveTab(tab);
    webSoundEngine.playTrailTick(idx + 1);
    if (typeof navigator !== 'undefined' && 'vibrate' in navigator) {
      navigator.vibrate(10);
    }
  };

  const handleUpgradeClick = (e: React.MouseEvent<HTMLButtonElement>, upg: ArmoryUpgradeDef) => {
    const lvl = upgradeLevels[upg.id] ?? 0;
    if (lvl >= ARMORY_MAX_LEVEL) {
      showBanner(`${upg.title} MAXED!`);
      return;
    }
    const ok = onPurchaseUpgrade(upg);
    if (ok) {
      setBouncedCard(upg.id);
      window.setTimeout(() => setBouncedCard((c) => (c === upg.id ? null : c)), 340);
      spawnBurstFromEvent(e, '#00F0FF', '#FFB800', '+1 LVL');
      webSoundEngine.playPopChime(lvl + 3, 2, false);
      if (typeof navigator !== 'undefined' && 'vibrate' in navigator) {
        navigator.vibrate(24);
      }
    } else {
      const cost = getUpgradeCost(upg, lvl);
      showBanner(`Need ${cost - totalCoins} more Coins`);
    }
  };

  const handleSkinClick = (e: React.MouseEvent<HTMLButtonElement>, skin: SkinDef) => {
    const result = onSelectSkin(skin);
    if (result === 'insufficient') {
      showBanner(`Need ${skin.cost - totalCoins} more Coins`);
      return;
    }
    setFlashedSkin(skin.id);
    window.setTimeout(() => setFlashedSkin((s) => (s === skin.id ? null : s)), 380);
    spawnBurstFromEvent(
      e,
      skin.primary,
      skin.secondary,
      result === 'unlocked' ? 'UNLOCKED!' : 'EQUIPPED'
    );
    if (result === 'unlocked') {
      webSoundEngine.playFeverFanfare();
    } else {
      webSoundEngine.playPopChime(3, 1, false);
    }
    if (typeof navigator !== 'undefined' && 'vibrate' in navigator) {
      navigator.vibrate(18);
    }
  };

  const handleVipClick = (e: React.MouseEvent<HTMLButtonElement>) => {
    if (isVip) {
      showBanner('VIP Pass Active — 2x Fever & Gold Star Trail!');
      return;
    }
    const activated = onPurchaseVip();
    if (activated) {
      spawnBurstFromEvent(e, '#FFB800', '#00F0FF', 'VIP UNLOCKED!');
      webSoundEngine.playFeverFanfare();
    }
  };

  const handleSupplyClick = (e: React.MouseEvent<HTMLButtonElement>) => {
    const gained = onClaimSupplyDrop();
    spawnBurstFromEvent(e, '#FFB800', '#00F0FF', `+${gained} COINS`);
    webSoundEngine.playFeverFanfare();
    if (typeof navigator !== 'undefined' && 'vibrate' in navigator) {
      navigator.vibrate(28);
    }
  };

  const renderUpgradeIcon = (id: ArmoryUpgradeId, accent: string) => {
    const cls = 'w-5 h-5 animate-armory-float';
    switch (id) {
      case 'fever_magnet':
        return <Magnet className={cls} style={{ color: accent }} />;
      case 'shield_matrix':
        return <Shield className={cls} style={{ color: accent }} />;
      case 'combo_multiplier':
        return <Flame className={cls} style={{ color: accent }} />;
      case 'coin_surge':
        return <Zap className={cls} style={{ color: accent }} />;
    }
  };

  const tabIndex = activeTab === 'UPGRADES' ? 0 : activeTab === 'SKINS' ? 1 : 2;

  return (
    <div
      ref={rootRef}
      className="absolute inset-0 z-30 flex flex-col bg-[#090C14] overflow-hidden select-none"
    >
      {/* Living Ambient & Burst FX Canvas */}
      <canvas ref={fxCanvasRef} className="pointer-events-none absolute inset-0 w-full h-full z-0" />

      {/* TOP BAR */}
      <header className="relative z-10 flex items-center justify-between px-3 pt-3 pb-2 shrink-0">
        <button
          type="button"
          onClick={() => {
            webSoundEngine.playTrailTick(0);
            onClose();
          }}
          className="inline-flex items-center gap-1 h-8 px-3 rounded-full border border-[#00F0FF]/55 bg-[#111625]/95 text-[#00F0FF] font-mono text-[10.5px] font-bold tracking-wide hover:bg-[#161E34] active:scale-90 transition-transform duration-150"
        >
          <ArrowLeft className="w-3.5 h-3.5" />
          <span>BACK</span>
        </button>

        <h2
          className="font-display text-lg font-extrabold tracking-[0.14em] text-white"
          style={{ textShadow: '0 0 14px rgba(0, 240, 255, 0.55)' }}
        >
          ARMORY
        </h2>

        <div
          key={coinPopKey}
          className="relative inline-flex items-center gap-1.5 h-8 px-3 rounded-full border border-[#FFB800]/70 bg-[#111625]/95 animate-armory-pop"
        >
          <span className="w-2.5 h-2.5 rounded-full bg-[#FFB800] shadow-[0_0_8px_#FFB800]" />
          <span className="font-mono text-xs font-bold text-[#FFB800] tabular-nums">
            {displayedCoins.toLocaleString()}
          </span>
          <Sparkles className="w-3 h-3 text-[#FFB800]/90" />
        </div>
      </header>

      {/* 3-TAB SEGMENTED SWITCHER */}
      <div className="relative z-10 px-3 pb-2.5 shrink-0">
        <div className="relative grid grid-cols-3 p-1 rounded-xl border border-[#00F0FF]/25 bg-[#111625]/95">
          <div
            className="absolute top-1 bottom-1 left-1 w-[calc((100%-8px)/3)] rounded-lg bg-[#00F0FF]/18 border border-[#00F0FF]/70 shadow-[0_0_12px_rgba(0,240,255,0.22)] transition-transform duration-200 ease-out"
            style={{ transform: `translateX(${tabIndex * 100}%)` }}
          />
          {(['UPGRADES', 'SKINS', 'VIP_DROPS'] as ArmoryTab[]).map((tab, idx) => {
            const label = tab === 'VIP_DROPS' ? 'VIP & DROPS' : tab;
            const active = activeTab === tab;
            return (
              <button
                key={tab}
                type="button"
                onClick={() => triggerTabSwitch(tab, idx)}
                className={`relative z-10 py-1.5 font-mono text-[10px] font-bold tracking-wider transition-colors ${
                  active ? 'text-[#00F0FF]' : 'text-slate-400 hover:text-slate-200'
                }`}
              >
                {label}
              </button>
            );
          })}
        </div>
      </div>

      {/* MAIN ZERO-SCROLL TAB CONTENT */}
      <div className="relative z-10 flex-1 min-h-0 px-3 pb-3 flex flex-col">
        {activeTab === 'UPGRADES' && (
          <div className="grid grid-cols-2 grid-rows-2 gap-2.5 h-full">
            {ARMORY_UPGRADES.map((upg) => {
              const lvl = upgradeLevels[upg.id] ?? 0;
              const isMax = lvl >= ARMORY_MAX_LEVEL;
              const cost = getUpgradeCost(upg, lvl);
              const canAfford = !isMax && totalCoins >= cost;
              const isBounced = bouncedCard === upg.id;

              return (
                <div
                  key={upg.id}
                  className={`flex flex-col justify-between rounded-2xl border bg-[#111625]/92 p-3 transition-transform ${
                    isBounced ? 'animate-armory-pop' : ''
                  }`}
                  style={{ borderColor: `${upg.accent}66` }}
                >
                  <div className="flex items-start justify-between gap-2">
                    <div
                      className="w-10 h-10 rounded-xl border flex items-center justify-center shrink-0"
                      style={{
                        backgroundColor: `${upg.accent}1A`,
                        borderColor: `${upg.accent}66`,
                      }}
                    >
                      {renderUpgradeIcon(upg.id, upg.accent)}
                    </div>
                    <span
                      className="px-2 py-0.5 rounded-full font-mono text-[9.5px] font-bold"
                      style={{
                        backgroundColor: `${upg.accent}22`,
                        color: upg.accent,
                      }}
                    >
                      {lvl}/{ARMORY_MAX_LEVEL}
                    </span>
                  </div>

                  <div className="my-1.5">
                    <div className="font-display text-sm font-bold text-white leading-tight">
                      {upg.title}
                    </div>
                    <div className="mt-0.5 text-[10.5px] font-medium text-slate-300 leading-snug">
                      {isMax ? 'Tier Maximum Active' : `Next: ${upg.preview}`}
                    </div>
                  </div>

                  {/* Sequential glowing level pips */}
                  <div>
                    <div className="grid grid-cols-5 gap-1 mb-2.5">
                      {Array.from({ length: ARMORY_MAX_LEVEL }, (_, pipIdx) => {
                        const filled = pipIdx < lvl;
                        return (
                          <div
                            key={pipIdx}
                            className="h-1.5 rounded-full transition-all duration-300"
                            style={{
                              backgroundColor: filled ? upg.accent : 'rgba(148,163,184,0.2)',
                              boxShadow: filled ? `0 0 8px ${upg.accent}` : 'none',
                            }}
                          />
                        );
                      })}
                    </div>

                    <button
                      type="button"
                      onClick={(e) => handleUpgradeClick(e, upg)}
                      className="w-full h-8 rounded-lg font-mono text-[10.5px] font-bold tracking-wide transition-transform active:scale-95"
                      style={
                        isMax
                          ? {
                              backgroundColor: 'rgba(52, 211, 153, 0.16)',
                              border: '1px solid rgba(52, 211, 153, 0.55)',
                              color: '#34D399',
                            }
                          : canAfford
                            ? {
                                backgroundColor: upg.accent,
                                color: '#090C14',
                                boxShadow: `0 0 14px ${upg.accent}4D`,
                              }
                            : {
                                backgroundColor: 'rgba(148,163,184,0.12)',
                                border: '1px solid rgba(148,163,184,0.35)',
                                color: '#94A3B8',
                              }
                      }
                    >
                      {isMax ? 'MAXED' : `UPGRADE · ${cost} C`}
                    </button>
                  </div>
                </div>
              );
            })}
          </div>
        )}

        {activeTab === 'SKINS' && (
          <div className="grid grid-cols-2 grid-rows-2 gap-2.5 h-full">
            {SKIN_OPTIONS.map((skin) => {
              const unlocked =
                skin.cost === 0 ||
                unlockedSkins.includes(skin.id) ||
                (skin.id === 'solar_flare_gold' && isVip);
              const equipped = equippedSkin === skin.id;
              const canAfford = totalCoins >= skin.cost;
              const isFlashing = flashedSkin === skin.id;

              return (
                <button
                  key={skin.id}
                  type="button"
                  onClick={(e) => handleSkinClick(e, skin)}
                  className={`flex flex-col justify-between rounded-2xl border bg-[#111625]/92 p-3 text-left transition-all active:scale-95 ${
                    isFlashing ? 'animate-armory-pop' : ''
                  }`}
                  style={{
                    borderColor: isFlashing
                      ? '#FFFFFF'
                      : equipped
                        ? '#00F0FF'
                        : `${skin.primary}55`,
                    boxShadow: equipped
                      ? '0 0 18px rgba(0, 240, 255, 0.25), inset 0 0 12px rgba(0, 240, 255, 0.08)'
                      : undefined,
                  }}
                >
                  <div className="w-full rounded-xl bg-[#090C14] border border-white/10 px-2 py-2.5 overflow-hidden">
                    <SkinOrbitCanvas skin={skin} equipped={equipped} />
                  </div>

                  <div className="my-1">
                    <div className="font-display text-sm font-bold text-white leading-tight">
                      {skin.name}
                    </div>
                    <div className="mt-0.5 text-[10px] font-mono text-slate-400">
                      {equipped
                        ? 'Active trail shader'
                        : unlocked
                          ? 'Unlocked · Tap to equip'
                          : 'Orbit particle skin'}
                    </div>
                  </div>

                  <div
                    className="w-full h-8 rounded-lg flex items-center justify-center font-mono text-[10.5px] font-bold tracking-wide"
                    style={
                      equipped
                        ? {
                            backgroundColor: 'rgba(0, 240, 255, 0.18)',
                            border: '1px solid #00F0FF',
                            color: '#00F0FF',
                            boxShadow: '0 0 12px rgba(0, 240, 255, 0.25)',
                          }
                        : unlocked
                          ? {
                              backgroundColor: `${skin.primary}22`,
                              border: `1px solid ${skin.primary}99`,
                              color: skin.primary,
                            }
                          : canAfford
                            ? {
                                backgroundColor: '#FFB800',
                                color: '#090C14',
                              }
                            : {
                                backgroundColor: 'rgba(148,163,184,0.12)',
                                border: '1px solid rgba(148,163,184,0.35)',
                                color: '#94A3B8',
                              }
                    }
                  >
                    {equipped ? 'EQUIPPED' : unlocked ? 'EQUIP' : `UNLOCK ${skin.cost} C`}
                  </div>
                </button>
              );
            })}
          </div>
        )}

        {activeTab === 'VIP_DROPS' && (
          <div className="grid grid-rows-[1.22fr_0.78fr] gap-3 h-full">
            {/* TOP HERO CARD: Ad-Free VIP Pass */}
            <div className="relative overflow-hidden flex flex-col justify-between rounded-2xl border-2 border-[#FFB800] bg-gradient-to-br from-[#171D32] via-[#111625] to-[#1A1624] p-4 shadow-[0_0_24px_rgba(255,184,0,0.18)]">
              {/* Diagonal light-shimmer sweep */}
              <div className="pointer-events-none absolute inset-y-0 w-1/2 bg-gradient-to-r from-transparent via-[#FFB800]/25 to-transparent animate-armory-shimmer" />

              <div className="relative z-10 flex items-center justify-between gap-2">
                <div className="flex items-center gap-2.5">
                  <div className="w-10 h-10 rounded-xl bg-[#FFB800]/18 border border-[#FFB800]/70 flex items-center justify-center text-[#FFB800]">
                    <Crown className="w-5 h-5" />
                  </div>
                  <div>
                    <h3 className="font-display text-base font-extrabold text-white leading-tight">
                      Ad-Free VIP Pass
                    </h3>
                    <div className="text-[10px] font-mono text-[#FFB800]/90">
                      Google Play Billing · One-Time Pass
                    </div>
                  </div>
                </div>

                <span className="px-2.5 py-1 rounded-full bg-[#FFB800] text-[#090C14] font-mono text-[9.5px] font-extrabold tracking-wider animate-pulse">
                  BEST VALUE
                </span>
              </div>

              <div className="relative z-10 space-y-2 my-2">
                {[
                  'Zero Interstitial Ads',
                  '2x Fever Charge Rate',
                  'Exclusive Gold Star Trail',
                ].map((perk) => (
                  <div key={perk} className="flex items-center gap-2 text-xs font-medium text-slate-100">
                    <span className="w-4 h-4 rounded-full bg-[#FFB800]/20 border border-[#FFB800]/60 flex items-center justify-center text-[#FFB800] shrink-0">
                      <Check className="w-2.5 h-2.5" />
                    </span>
                    <span>{perk}</span>
                  </div>
                ))}
              </div>

              <button
                type="button"
                onClick={handleVipClick}
                className="relative z-10 w-full h-10 rounded-xl font-mono text-xs font-extrabold tracking-wide transition-transform active:scale-95"
                style={
                  isVip
                    ? {
                        backgroundColor: 'rgba(52, 211, 153, 0.2)',
                        border: '1px solid rgba(52, 211, 153, 0.7)',
                        color: '#34D399',
                      }
                    : {
                        background: 'linear-gradient(90deg, #FFB800 0%, #FFD65A 50%, #FFB800 100%)',
                        color: '#090C14',
                        boxShadow: '0 0 20px rgba(255, 184, 0, 0.42)',
                      }
                }
              >
                {isVip ? 'VIP PASS ACTIVE' : 'UNLOCK VIP · $4.99'}
              </button>
            </div>

            {/* BOTTOM CARD: FREE SUPPLY DROP (AdMob Rewarded Flow) */}
            <div className="relative flex flex-col justify-between rounded-2xl border bg-[#111625]/95 p-3.5 animate-armory-breathe">
              <div className="flex items-center gap-3">
                <div className="w-12 h-12 rounded-xl bg-[#00F0FF]/15 border border-[#00F0FF]/60 flex items-center justify-center text-[#00F0FF] shrink-0">
                  <PackageOpen className="w-6 h-6 animate-armory-crate" />
                </div>
                <div className="min-w-0">
                  <div className="flex items-center gap-2">
                    <h3 className="font-display text-sm font-extrabold text-white">
                      FREE SUPPLY DROP
                    </h3>
                    <span className="px-1.5 py-0.5 rounded bg-emerald-400/20 text-emerald-300 font-mono text-[9px] font-bold">
                      +150 C
                    </span>
                  </div>
                  <p className="mt-0.5 text-[11px] text-slate-300 leading-snug">
                    {isVip
                      ? 'VIP Instant Drop · 0-second ad skip ready'
                      : 'Opt-in AdMob Rewarded Drop · Instant Arena Coins'}
                  </p>
                </div>
              </div>

              <button
                type="button"
                onClick={handleSupplyClick}
                className="w-full h-10 rounded-xl bg-[#00F0FF] hover:bg-cyan-300 text-[#090C14] font-mono text-xs font-extrabold tracking-wider shadow-[0_0_18px_rgba(0,240,255,0.38)] transition-transform active:scale-95"
              >
                {isVip ? 'CLAIM INSTANT DROP (+150 C)' : 'CLAIM BOOST (+150 C)'}
              </button>
            </div>
          </div>
        )}
      </div>

      {statusBanner && (
        <div className="pointer-events-none absolute inset-x-4 bottom-4 z-40 rounded-xl border border-[#00F0FF]/70 bg-[#111625]/95 px-3 py-2 text-center font-mono text-[11px] font-semibold text-white shadow-lg">
          {statusBanner}
        </div>
      )}
    </div>
  );
};
