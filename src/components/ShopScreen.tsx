import React, { useEffect, useRef, useState } from 'react';
import {
  ArrowLeft,
  Ban,
  Check,
  Crown,
  Flame,
  Lock,
  Magnet,
  PackageOpen,
  Shield,
  Sparkles,
  Star,
  Zap,
} from 'lucide-react';
import { webSoundEngine } from '../utils/webSoundEngine';

export type ArmoryTab = 'UPGRADES' | 'SKINS' | 'VIP_DROPS';
export type ArmoryUpgradeId = 'fever_magnet' | 'shield_matrix' | 'combo_multiplier' | 'coin_surge';
export type SkinId = 'cyber_cyan' | 'solar_flare_gold' | 'void_pulse' | 'emerald_matrix';
export type SkinRarity = 'STARTER' | 'RARE' | 'EPIC' | 'MYTHIC';

export interface ArmoryUpgradeDef {
  id: ArmoryUpgradeId;
  title: string;
  levelCosts: [number, number, number, number, number];
  accent: string;
}

export interface SkinDef {
  id: SkinId;
  name: string;
  rarity: SkinRarity;
  cost: number;
  primary: string;
  secondary: string;
}

export const ARMORY_MAX_LEVEL = 5;

export const ARMORY_UPGRADES: ArmoryUpgradeDef[] = [
  {
    id: 'fever_magnet',
    title: 'Fever Magnet',
    levelCosts: [300, 750, 1850, 4200, 9500],
    accent: '#E879F9',
  },
  {
    id: 'shield_matrix',
    title: 'Shield Matrix',
    levelCosts: [500, 1200, 2800, 6200, 13500],
    accent: '#00F0FF',
  },
  {
    id: 'combo_multiplier',
    title: 'Combo Multiplier',
    levelCosts: [250, 650, 1600, 3800, 8500],
    accent: '#FFB800',
  },
  {
    id: 'coin_surge',
    title: 'Coin Surge',
    levelCosts: [400, 950, 2200, 5000, 11000],
    accent: '#34D399',
  },
];

export const SKIN_OPTIONS: SkinDef[] = [
  {
    id: 'cyber_cyan',
    name: 'Cyber Cyan',
    rarity: 'STARTER',
    cost: 0,
    primary: '#00F0FF',
    secondary: '#FFFFFF',
  },
  {
    id: 'solar_flare_gold',
    name: 'Solar Flare Gold',
    rarity: 'RARE',
    cost: 1500,
    primary: '#FFB800',
    secondary: '#FF6B00',
  },
  {
    id: 'void_pulse',
    name: 'Void Pulse',
    rarity: 'EPIC',
    cost: 3500,
    primary: '#E879F9',
    secondary: '#7C3AED',
  },
  {
    id: 'emerald_matrix',
    name: 'Emerald Matrix',
    rarity: 'MYTHIC',
    cost: 7500,
    primary: '#34D399',
    secondary: '#00F0FF',
  },
];

export function getUpgradeCost(upg: ArmoryUpgradeDef, level: number): number {
  const idx = Math.min(upg.levelCosts.length - 1, Math.max(0, level));
  return upg.levelCosts[idx];
}

export function getUpgradeProgression(upg: ArmoryUpgradeDef, level: number): string {
  const lvl = Math.min(ARMORY_MAX_LEVEL, Math.max(0, level));
  const next = Math.min(ARMORY_MAX_LEVEL, lvl + 1);
  switch (upg.id) {
    case 'fever_magnet':
      return lvl >= ARMORY_MAX_LEVEL
        ? `+${lvl * 12}% Fever Charge`
        : `${lvl * 12}% → ${next * 12}% Fever`;
    case 'shield_matrix':
      return lvl >= ARMORY_MAX_LEVEL
        ? `Shield · -${lvl * 8}% Load`
        : `${lvl * 8}% → ${next * 8}% Load Resist`;
    case 'combo_multiplier':
      return lvl >= ARMORY_MAX_LEVEL
        ? `+${lvl * 10}% Pts · +${(lvl * 0.5).toFixed(1)}s`
        : `+${lvl * 10}% → +${next * 10}% Pts`;
    case 'coin_surge':
      return lvl >= ARMORY_MAX_LEVEL
        ? `+${lvl * 15}% Arena Coins`
        : `+${lvl * 15}% → +${next * 15}% Coins`;
  }
}

function getRarityStyle(rarity: SkinRarity): { text: string; bg: string; border: string } {
  switch (rarity) {
    case 'STARTER':
      return { text: '#00F0FF', bg: 'rgba(0, 240, 255, 0.14)', border: 'rgba(0, 240, 255, 0.45)' };
    case 'RARE':
      return { text: '#FFB800', bg: 'rgba(255, 184, 0, 0.15)', border: 'rgba(255, 184, 0, 0.5)' };
    case 'EPIC':
      return { text: '#E879F9', bg: 'rgba(232, 121, 249, 0.16)', border: 'rgba(232, 121, 249, 0.5)' };
    case 'MYTHIC':
      return { text: '#34D399', bg: 'rgba(52, 211, 153, 0.16)', border: 'rgba(52, 211, 153, 0.5)' };
  }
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
    const w = 148;
    const h = 54;
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    canvas.width = w * dpr;
    canvas.height = h * dpr;
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);

    const start = performance.now();
    const render = (now: number) => {
      const t = (now - start) / 1000;
      ctx.clearRect(0, 0, w, h);

      // Subtle grid backdrop inside preview window
      ctx.strokeStyle = `${skin.primary}1A`;
      ctx.lineWidth = 0.8;
      ctx.beginPath();
      for (let gx = w / 5; gx < w; gx += w / 5) {
        ctx.moveTo(gx, 0);
        ctx.lineTo(gx, h);
      }
      for (let gy = h / 3; gy < h; gy += h / 3) {
        ctx.moveTo(0, gy);
        ctx.lineTo(w, gy);
      }
      ctx.stroke();

      const cx = w * 0.5;
      const cy = h * 0.5;
      const rx = w * 0.35;
      const ry = h * 0.31;
      const head = t * (equipped ? 3.5 : 2.75);

      // Center glowing ring target inside the loop
      const ringPulse = 1 + 0.14 * Math.sin(t * 4.4);
      ctx.fillStyle = `${skin.primary}29`;
      ctx.beginPath();
      ctx.arc(cx, cy, 8.5 * ringPulse, 0, Math.PI * 2);
      ctx.fill();

      ctx.strokeStyle = skin.primary;
      ctx.lineWidth = 1.4;
      ctx.beginPath();
      ctx.arc(cx, cy, 5, 0, Math.PI * 2);
      ctx.stroke();

      ctx.fillStyle = '#FFFFFF';
      ctx.beginPath();
      ctx.arc(cx, cy, 1.9, 0, Math.PI * 2);
      ctx.fill();

      // Faint orbital guide loop
      ctx.strokeStyle = `${skin.primary}28`;
      ctx.lineWidth = 1;
      ctx.beginPath();
      ctx.ellipse(cx, cy, rx, ry, 0, 0, Math.PI * 2);
      ctx.stroke();

      const pts: { x: number; y: number }[] = [];
      const steps = 18;
      for (let i = 0; i <= steps; i++) {
        const a = head - (i / steps) * Math.PI * 1.35;
        pts.push({
          x: cx + Math.cos(a) * rx,
          y: cy + Math.sin(a) * ry,
        });
      }

      // Tapered glowing motion trail
      for (let i = 0; i < pts.length - 1; i++) {
        const p1 = pts[i];
        const p2 = pts[i + 1];
        const ratio = 1 - i / pts.length;
        ctx.strokeStyle = i % 2 === 0 ? skin.primary : skin.secondary;
        ctx.globalAlpha = 0.24 * ratio;
        ctx.lineWidth = 7.5 * ratio;
        ctx.lineCap = 'round';
        ctx.beginPath();
        ctx.moveTo(p1.x, p1.y);
        ctx.lineTo(p2.x, p2.y);
        ctx.stroke();

        ctx.globalAlpha = 0.92 * ratio;
        ctx.lineWidth = 2.4 * ratio;
        ctx.stroke();
      }

      // Sparkling trail particles
      for (let i = 1; i <= 6; i++) {
        const pIdx = Math.min(pts.length - 1, i * 2 + 1);
        const pt = pts[pIdx];
        ctx.globalAlpha = Math.max(0.2, 0.85 - i * 0.11);
        ctx.fillStyle = i % 2 === 0 ? skin.secondary : '#FFFFFF';
        ctx.beginPath();
        ctx.arc(
          pt.x + Math.sin(t * 6.5 + i * 1.3) * 2.8,
          pt.y + Math.cos(t * 5.8 + i * 1.7) * 2.8,
          1.9 - i * 0.2,
          0,
          Math.PI * 2
        );
        ctx.fill();
      }

      // Lead orbiting neon token
      const lead = pts[0];
      ctx.globalAlpha = 0.34;
      ctx.fillStyle = skin.primary;
      ctx.beginPath();
      ctx.arc(lead.x, lead.y, 7.5, 0, Math.PI * 2);
      ctx.fill();

      ctx.globalAlpha = 1;
      ctx.fillStyle = '#FFFFFF';
      ctx.beginPath();
      ctx.arc(lead.x, lead.y, 3.1, 0, Math.PI * 2);
      ctx.fill();

      raf = requestAnimationFrame(render);
    };

    raf = requestAnimationFrame(render);
    return () => cancelAnimationFrame(raf);
  }, [skin, equipped]);

  return <canvas ref={ref} className="w-full h-[54px] block" />;
};

function formatVipRemainingLabel(ms: number): string {
  if (ms <= 0) return '00H 00M REMAINING';
  if (ms < 60_000) {
    const secs = Math.max(1, Math.floor(ms / 1000));
    return `00H 00M ${String(secs).padStart(2, '0')}S REMAINING`;
  }
  const totalMinutes = Math.floor(ms / 60_000);
  const hours = Math.floor(totalMinutes / 60);
  const mins = totalMinutes % 60;
  return `${String(hours).padStart(2, '0')}H ${String(mins).padStart(2, '0')}M REMAINING`;
}

function formatCooldownMmSs(ms: number): string {
  if (ms <= 0) return '00:00';
  const totalSecs = Math.max(1, Math.ceil(ms / 1000));
  const mins = Math.floor(totalSecs / 60);
  const secs = totalSecs % 60;
  return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
}

interface ShopScreenProps {
  totalCoins: number;
  upgradeLevels: Record<ArmoryUpgradeId, number>;
  unlockedSkins: SkinId[];
  equippedSkin: SkinId;
  isVip: boolean;
  vipAdStamps: number;
  vipRemainingMs: number;
  megaVaultCooldownMs: number;
  initialTab?: ArmoryTab;
  externalNotice?: string | null;
  onClose: () => void;
  onPurchaseUpgrade: (upgrade: ArmoryUpgradeDef) => boolean;
  onSelectSkin: (skin: SkinDef) => 'equipped' | 'unlocked' | 'insufficient';
  onWatchVipAd: () =>
    | Promise<{ stamps: number; activated: boolean } | null>
    | { stamps: number; activated: boolean }
    | null;
  onClaimSupplyDrop: () => Promise<number> | number;
  onClaimMegaVault: () => Promise<number> | number;
  onSkipMegaVaultCooldown: () => void;
}

export const ShopScreen: React.FC<ShopScreenProps> = ({
  totalCoins,
  upgradeLevels,
  unlockedSkins,
  equippedSkin,
  isVip,
  vipAdStamps,
  vipRemainingMs,
  megaVaultCooldownMs,
  initialTab = 'UPGRADES',
  externalNotice = null,
  onClose,
  onPurchaseUpgrade,
  onSelectSkin,
  onWatchVipAd,
  onClaimSupplyDrop,
  onClaimMegaVault,
  onSkipMegaVaultCooldown,
}) => {
  const rootRef = useRef<HTMLDivElement | null>(null);
  const fxCanvasRef = useRef<HTMLCanvasElement | null>(null);
  const particlesRef = useRef<BurstParticle[]>([]);
  const popupsRef = useRef<FloatingPopup[]>([]);

  const [activeTab, setActiveTab] = useState<ArmoryTab>(initialTab);
  const [displayedCoins, setDisplayedCoins] = useState(totalCoins);
  const prevCoinsRef = useRef(totalCoins);
  const [coinPopKey, setCoinPopKey] = useState(0);
  const [bouncedCard, setBouncedCard] = useState<string | null>(null);
  const [flashedSkin, setFlashedSkin] = useState<SkinId | null>(null);
  const [statusBanner, setStatusBanner] = useState<string | null>(null);

  useEffect(() => {
    setActiveTab(initialTab);
  }, [initialTab]);

  const showBanner = (msg: string) => {
    setStatusBanner(msg);
    window.setTimeout(() => {
      setStatusBanner((cur) => (cur === msg ? null : cur));
    }, 1800);
  };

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

      ctx.strokeStyle = 'rgba(0, 240, 255, 0.22)';
      ctx.strokeRect(0.5, 0.5, width - 1, height - 1);

      const pulseR = width * (0.48 + 0.06 * Math.sin(t * 1.4));
      const grad = ctx.createRadialGradient(width * 0.5, height * 0.36, 4, width * 0.5, height * 0.36, pulseR);
      grad.addColorStop(0, 'rgba(0, 240, 255, 0.08)');
      grad.addColorStop(1, 'rgba(0, 240, 255, 0)');
      ctx.fillStyle = grad;
      ctx.fillRect(0, 0, width, height);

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

  const getEventBurstCenter = (e: React.MouseEvent<HTMLElement>): { cx: number; cy: number } | null => {
    const root = rootRef.current;
    if (!root) return null;
    const rootRect = root.getBoundingClientRect();
    const btnRect = e.currentTarget.getBoundingClientRect();
    return {
      cx: btnRect.left - rootRect.left + btnRect.width * 0.5,
      cy: btnRect.top - rootRect.top + btnRect.height * 0.5,
    };
  };

  const spawnBurstAt = (
    center: { cx: number; cy: number } | null,
    primary: string,
    secondary: string,
    popupText?: string
  ) => {
    if (!center) return;
    const { cx, cy } = center;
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

  const spawnBurstFromEvent = (
    e: React.MouseEvent<HTMLElement>,
    primary: string,
    secondary: string,
    popupText?: string
  ) => {
    spawnBurstAt(getEventBurstCenter(e), primary, secondary, popupText);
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
      spawnBurstFromEvent(e, upg.accent, '#FFB800', '+1 LVL');
      webSoundEngine.playPopChime(lvl + 3, 2, false);
      if (typeof navigator !== 'undefined' && 'vibrate' in navigator) {
        navigator.vibrate(24);
      }
    } else {
      const cost = getUpgradeCost(upg, lvl);
      showBanner(`Need ${(cost - totalCoins).toLocaleString()} more Coins`);
    }
  };

  const handleSkinClick = (e: React.MouseEvent<HTMLButtonElement>, skin: SkinDef) => {
    const result = onSelectSkin(skin);
    if (result === 'insufficient') {
      showBanner(`Need ${(skin.cost - totalCoins).toLocaleString()} more Coins`);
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

  const handleVipClick = async (e: React.MouseEvent<HTMLButtonElement>) => {
    if (isVip) {
      showBanner(`VIP Active • ${formatVipRemainingLabel(vipRemainingMs)}`);
      return;
    }
    const center = getEventBurstCenter(e);
    const result = await onWatchVipAd();
    if (!result) return;
    const { stamps, activated } = result;
    if (activated) {
      showBanner('24-Hour VIP Pass Unlocked!');
      spawnBurstAt(center, '#FFB800', '#34D399', '24H VIP ACTIVE!');
      webSoundEngine.playFeverFanfare();
    } else {
      showBanner(`VIP Progress: ${stamps}/5 Ads`);
      spawnBurstAt(center, '#FFB800', '#00F0FF', `STAMP ${stamps}/5`);
      webSoundEngine.playPopChime(stamps + 2, 2, false);
    }
    if (typeof navigator !== 'undefined' && 'vibrate' in navigator) {
      navigator.vibrate(22);
    }
  };

  const handleSupplyClick = async (e: React.MouseEvent<HTMLButtonElement>) => {
    const center = getEventBurstCenter(e);
    const gained = await onClaimSupplyDrop();
    if (gained <= 0) return;
    spawnBurstAt(center, '#FFB800', '#00F0FF', `+${gained} COINS`);
    webSoundEngine.playFeverFanfare();
    if (typeof navigator !== 'undefined' && 'vibrate' in navigator) {
      navigator.vibrate(28);
    }
  };

  const handleMegaVaultClick = async (e: React.MouseEvent<HTMLButtonElement>) => {
    if (megaVaultCooldownMs > 0) {
      onSkipMegaVaultCooldown();
      return;
    }
    const center = getEventBurstCenter(e);
    const gained = await onClaimMegaVault();
    if (gained > 0) {
      spawnBurstAt(center, '#34D399', '#FFB800', `+${gained} VAULT!`);
      webSoundEngine.playFeverFanfare();
      if (typeof navigator !== 'undefined' && 'vibrate' in navigator) {
        navigator.vibrate(32);
      }
    }
  };

  const renderUpgradeIcon = (id: ArmoryUpgradeId, accent: string) => {
    const cls = 'w-5 h-5 relative z-10 animate-armory-float';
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
      <canvas ref={fxCanvasRef} className="pointer-events-none absolute inset-0 w-full h-full z-0" />

      {/* TOP BAR */}
      <header className="relative z-10 flex items-center justify-between px-3 pt-3 pb-2 shrink-0">
        <button
          type="button"
          onClick={() => {
            webSoundEngine.playTrailTick(0);
            onClose();
          }}
          className="inline-flex items-center gap-1 h-8 px-3 rounded-full border border-[#00F0FF]/60 bg-[#0D1322] text-[#00F0FF] font-mono text-[10.5px] font-bold tracking-wide hover:bg-[#141D33] active:scale-90 transition-transform duration-150"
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
          className="relative inline-flex items-center gap-1.5 h-8 px-3 rounded-full border border-[#FFB800]/75 bg-[#0D1322] animate-armory-pop"
        >
          <span className="w-2.5 h-2.5 rounded-full bg-[#FFB800] shadow-[0_0_8px_#FFB800]" />
          <span className="font-mono text-xs font-bold text-[#FFB800] tabular-nums">
            {displayedCoins.toLocaleString()} C
          </span>
          <Sparkles className="w-3 h-3 text-[#FFB800]/90" />
        </div>
      </header>

      {/* 3-TAB SEGMENTED SWITCHER */}
      <div className="relative z-10 px-3 pb-2 shrink-0">
        <div className="relative grid grid-cols-3 p-1 rounded-xl border border-[#00F0FF]/30 bg-[#0D1322]">
          <div
            className="absolute top-1 bottom-1 left-1 w-[calc((100%-8px)/3)] rounded-lg bg-[#00F0FF]/20 border border-[#00F0FF]/75 shadow-[0_0_12px_rgba(0,240,255,0.22)] transition-transform duration-200 ease-out"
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
                  className={`flex flex-col justify-between rounded-2xl border bg-gradient-to-b from-[#0D1322] to-[#141D33] p-2.5 shadow-[inset_0_1px_0_rgba(255,255,255,0.14)] transition-transform ${
                    isBounced ? 'animate-armory-pop' : ''
                  }`}
                  style={{
                    borderColor: canAfford || isMax ? `${upg.accent}AA` : `${upg.accent}4D`,
                    boxShadow: canAfford
                      ? `inset 0 1px 0 rgba(255,255,255,0.16), 0 0 18px ${upg.accent}24`
                      : 'inset 0 1px 0 rgba(255,255,255,0.12)',
                  }}
                >
                  <div className="flex items-start justify-between gap-2">
                    <div
                      className="relative w-10 h-10 rounded-xl border flex items-center justify-center shrink-0 overflow-hidden"
                      style={{
                        background: `radial-gradient(circle, ${upg.accent}44 0%, ${upg.accent}12 70%, transparent 100%)`,
                        borderColor: `${upg.accent}77`,
                        boxShadow: `0 0 14px ${upg.accent}33`,
                      }}
                    >
                      {renderUpgradeIcon(upg.id, upg.accent)}
                    </div>
                    <span
                      className="px-2 py-0.5 rounded-full border font-mono text-[9px] font-bold tabular-nums"
                      style={{
                        backgroundColor: `${upg.accent}22`,
                        borderColor: `${upg.accent}66`,
                        color: upg.accent,
                      }}
                    >
                      LVL {lvl}/{ARMORY_MAX_LEVEL}
                    </span>
                  </div>

                  <div className="my-1">
                    <div className="font-display text-[13.5px] font-extrabold text-white leading-tight">
                      {upg.title}
                    </div>
                    <div
                      className="mt-0.5 font-mono text-[10px] font-bold leading-snug tabular-nums"
                      style={{ color: upg.accent }}
                    >
                      {getUpgradeProgression(upg, lvl)}
                    </div>
                  </div>

                  <div>
                    <div className="grid grid-cols-5 gap-1 mb-2">
                      {Array.from({ length: ARMORY_MAX_LEVEL }, (_, pipIdx) => {
                        const filled = pipIdx < lvl;
                        return (
                          <div
                            key={pipIdx}
                            className="h-1.5 rounded-full transition-all duration-300"
                            style={{
                              backgroundColor: filled ? upg.accent : 'rgba(148,163,184,0.22)',
                              boxShadow: filled ? `0 0 8px ${upg.accent}` : 'none',
                            }}
                          />
                        );
                      })}
                    </div>

                    <button
                      type="button"
                      onClick={(e) => handleUpgradeClick(e, upg)}
                      className={`w-full h-8.5 rounded-xl font-mono text-[10.5px] font-extrabold tracking-wide inline-flex items-center justify-center gap-1.5 transition-transform active:translate-y-0.5 ${
                        canAfford ? 'animate-pulse' : ''
                      }`}
                      style={
                        isMax
                          ? {
                              backgroundColor: 'rgba(52, 211, 153, 0.16)',
                              border: '1px solid rgba(52, 211, 153, 0.7)',
                              color: '#34D399',
                            }
                          : canAfford
                            ? {
                                background: `linear-gradient(180deg, #FFFFFF40 0%, transparent 35%), ${upg.accent}`,
                                borderBottom: '3px solid rgba(9, 12, 20, 0.55)',
                                color: '#090C14',
                                boxShadow: `0 0 16px ${upg.accent}59`,
                              }
                            : {
                                backgroundColor: '#1C2538',
                                border: '1px solid rgba(148,163,184,0.3)',
                                borderBottom: '3px solid #0E1320',
                                color: '#94A3B8',
                              }
                      }
                    >
                      {!isMax && !canAfford && <Lock className="w-3 h-3 shrink-0" />}
                      <span>{isMax ? '✓ MAXED' : `${cost.toLocaleString()} C`}</span>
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
              const rarity = getRarityStyle(skin.rarity);

              return (
                <button
                  key={skin.id}
                  type="button"
                  onClick={(e) => handleSkinClick(e, skin)}
                  className={`flex flex-col justify-between rounded-2xl border bg-gradient-to-b from-[#0D1322] to-[#141D33] p-2.5 text-left shadow-[inset_0_1px_0_rgba(255,255,255,0.14)] transition-all active:scale-95 ${
                    isFlashing ? 'animate-armory-pop' : ''
                  }`}
                  style={{
                    borderColor: isFlashing
                      ? '#FFFFFF'
                      : equipped
                        ? '#00F0FF'
                        : unlocked || canAfford
                          ? `${skin.primary}88`
                          : 'rgba(148,163,184,0.3)',
                    boxShadow: equipped
                      ? '0 0 22px rgba(0, 240, 255, 0.34), inset 0 1px 0 rgba(255,255,255,0.2)'
                      : 'inset 0 1px 0 rgba(255,255,255,0.12)',
                  }}
                >
                  <div className="flex items-center justify-between gap-1.5 w-full">
                    <span
                      className="px-1.5 py-0.5 rounded border font-mono text-[8.5px] font-extrabold tracking-wider"
                      style={{
                        color: rarity.text,
                        backgroundColor: rarity.bg,
                        borderColor: rarity.border,
                      }}
                    >
                      {skin.rarity}
                    </span>
                    {equipped && (
                      <span className="font-mono text-[8.5px] font-bold text-[#00F0FF]">ACTIVE</span>
                    )}
                  </div>

                  <div className="w-full rounded-xl bg-[#090C14] border border-white/12 px-1.5 py-1 overflow-hidden">
                    <SkinOrbitCanvas skin={skin} equipped={equipped} />
                  </div>

                  <div>
                    <div className="font-display text-[13px] font-extrabold text-white leading-tight">
                      {skin.name}
                    </div>
                    <div
                      className="mt-0.5 text-[9.5px] font-mono"
                      style={{ color: equipped ? '#00F0FF' : '#94A3B8' }}
                    >
                      {equipped
                        ? 'Active Loop Trail'
                        : skin.id === 'solar_flare_gold' && isVip
                          ? 'VIP Gold Star Perk'
                          : unlocked
                            ? 'Unlocked · Tap to equip'
                            : 'Neon Orbit Trail'}
                    </div>
                  </div>

                  <div
                    className="w-full h-8 rounded-xl flex items-center justify-center gap-1.5 font-mono text-[10px] font-extrabold tracking-wide"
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
                              background: `linear-gradient(180deg, #FFFFFF35 0%, transparent 35%), ${skin.primary}`,
                              borderBottom: '3px solid rgba(9, 12, 20, 0.55)',
                              color: '#090C14',
                            }
                          : canAfford
                            ? {
                                background: 'linear-gradient(180deg, #FFE07D 0%, #FFB800 100%)',
                                borderBottom: '3px solid #996A00',
                                color: '#090C14',
                                boxShadow: '0 0 14px rgba(255, 184, 0, 0.36)',
                              }
                            : {
                                backgroundColor: '#1C2538',
                                border: '1px solid rgba(148,163,184,0.3)',
                                borderBottom: '3px solid #0E1320',
                                color: '#94A3B8',
                              }
                    }
                  >
                    {!unlocked && !canAfford && <Lock className="w-3 h-3 shrink-0" />}
                    <span>
                      {equipped
                        ? '✓ EQUIPPED'
                        : unlocked
                          ? 'EQUIP'
                          : `${skin.cost.toLocaleString()} C`}
                    </span>
                  </div>
                </button>
              );
            })}
          </div>
        )}

        {activeTab === 'VIP_DROPS' && (
          <div className="flex flex-col gap-2 h-full overflow-y-auto pr-0.5">
            {/* TOP HERO CARD: 24-Hour VIP Pass (5 Rewarded Ads = 24H) */}
            <div className="relative shrink-0 overflow-hidden flex flex-col justify-between gap-2 rounded-2xl border-2 border-[#FFB800] bg-gradient-to-b from-[#1E170A] to-[#2B1F0A] p-3 shadow-[0_0_24px_rgba(255,184,0,0.22),inset_0_1px_0_rgba(255,214,90,0.3)]">
              <div className="pointer-events-none absolute inset-y-0 w-1/2 bg-gradient-to-r from-transparent via-[#FFB800]/25 to-transparent animate-armory-shimmer" />

              <div className="relative z-10 flex items-start justify-between gap-2">
                <div className="flex items-center gap-2.5 min-w-0">
                  <div
                    className="relative w-10 h-10 rounded-xl border border-[#FFB800]/75 flex items-center justify-center text-[#FFB800] shrink-0"
                    style={{
                      background: 'radial-gradient(circle, rgba(255,184,0,0.35) 0%, rgba(255,184,0,0.08) 72%)',
                      boxShadow: '0 0 18px rgba(255,184,0,0.32)',
                    }}
                  >
                    <Crown className="w-5 h-5" />
                  </div>
                  <div className="min-w-0">
                    <h3 className="font-display text-[15px] font-extrabold text-white leading-tight">
                      24-Hour VIP Pass
                    </h3>
                    <div className="text-[9px] font-mono font-bold text-[#FFB800] leading-snug">
                      WATCH 5 ADS TO UNLOCK FOR 24H
                    </div>
                  </div>
                </div>

                <span
                  className={`px-2 py-1 rounded-full font-mono text-[8.5px] font-extrabold tracking-wider shrink-0 ${
                    isVip
                      ? 'bg-[#34D399]/20 border border-[#34D399]/75 text-[#34D399]'
                      : 'bg-[#FFB800]/20 border border-[#FFB800]/75 text-[#FFB800]'
                  }`}
                >
                  {isVip ? 'VIP ACTIVE' : `LOCKED • ${vipAdStamps}/5 ADS`}
                </span>
              </div>

              <div className="relative z-10 space-y-1">
                {[
                  { Icon: Ban, label: 'No Forced Interstitials while active' },
                  { Icon: Sparkles, label: 'EMP Pulse + Reflex Slow' },
                  { Icon: Star, label: 'Orbiting Cyber Drone + Gold Star Trail' },
                  { Icon: Zap, label: '2× Fever Charge & 3× Fever Coin Magnet' },
                ].map(({ Icon, label }) => (
                  <div key={label} className="flex items-start gap-2 text-[10.5px] font-semibold text-slate-100 leading-snug">
                    <span className="w-4.5 h-4.5 mt-0.5 rounded-md bg-[#FFB800]/16 border border-[#FFB800]/55 flex items-center justify-center text-[#FFB800] shrink-0">
                      <Icon className="w-2.5 h-2.5" />
                    </span>
                    <span className="whitespace-normal break-words">{label}</span>
                  </div>
                ))}
              </div>

              <div className="relative z-10 space-y-1.5">
                <div className="flex items-center justify-between gap-2 font-mono text-[9px] font-bold">
                  <span className={isVip ? 'text-[#34D399]' : 'text-[#FFB800]'}>
                    VIP PROGRESS: {vipAdStamps} / 5 ADS
                  </span>
                  {isVip && (
                    <span className="text-[#34D399] tabular-nums">
                      {formatVipRemainingLabel(vipRemainingMs)}
                    </span>
                  )}
                </div>

                <div className="grid grid-cols-5 gap-1.5">
                  {Array.from({ length: 5 }, (_, idx) => {
                    const filled = idx < vipAdStamps;
                    return (
                      <div
                        key={idx}
                        className="h-2 rounded-full border transition-all duration-300"
                        style={{
                          backgroundColor: filled
                            ? isVip
                              ? '#34D399'
                              : '#FFB800'
                            : 'rgba(18, 24, 42, 0.85)',
                          borderColor: filled
                            ? 'rgba(255,255,255,0.6)'
                            : 'rgba(255,184,0,0.35)',
                          boxShadow: filled
                            ? isVip
                              ? '0 0 8px rgba(52,211,153,0.6)'
                              : '0 0 8px rgba(255,184,0,0.6)'
                            : 'none',
                        }}
                      />
                    );
                  })}
                </div>

                <button
                  type="button"
                  onClick={handleVipClick}
                  className="w-full h-9 rounded-xl font-mono text-[10.5px] font-extrabold tracking-wide inline-flex items-center justify-center gap-1.5 transition-transform active:translate-y-0.5"
                  style={
                    isVip
                      ? {
                          backgroundColor: 'rgba(52, 211, 153, 0.18)',
                          border: '1px solid rgba(52, 211, 153, 0.75)',
                          color: '#34D399',
                        }
                      : {
                          background: 'linear-gradient(180deg, #FFE07D 0%, #FFB800 100%)',
                          borderBottom: '3px solid #996A00',
                          color: '#090C14',
                          boxShadow: '0 0 18px rgba(255, 184, 0, 0.4)',
                        }
                  }
                >
                  {isVip ? (
                    <>
                      <Check className="w-3.5 h-3.5 shrink-0" />
                      <span>VIP ACTIVE • {formatVipRemainingLabel(vipRemainingMs)}</span>
                    </>
                  ) : (
                    <span>WATCH AD TO UNLOCK ({vipAdStamps}/5)</span>
                  )}
                </button>
              </div>
            </div>

            {/* MIDDLE CARD: SUPPLY DROP: +150 COINS (WATCH AD) */}
            <div className="relative shrink-0 flex flex-col justify-between gap-2 rounded-2xl border border-[#00F0FF]/70 bg-gradient-to-b from-[#0D1322] to-[#141D33] p-3 shadow-[inset_0_1px_0_rgba(255,255,255,0.14)]">
              <div className="flex items-start gap-2.5">
                <div
                  className="relative w-10 h-10 rounded-xl border border-[#00F0FF]/65 flex items-center justify-center text-[#00F0FF] shrink-0"
                  style={{
                    background: 'radial-gradient(circle, rgba(0,240,255,0.28) 0%, rgba(0,240,255,0.08) 72%)',
                    boxShadow: '0 0 14px rgba(0,240,255,0.24)',
                  }}
                >
                  <PackageOpen className="w-5 h-5 animate-armory-crate" />
                </div>
                <div className="min-w-0 flex-1">
                  <h3 className="font-display text-[12.5px] font-extrabold text-white leading-snug whitespace-normal break-words">
                    SUPPLY DROP: +150 COINS (WATCH AD)
                  </h3>
                  <div className="mt-0.5 font-mono text-[9.5px] font-bold text-[#00F0FF]">
                    INSTANT DROP · NO COOLDOWN
                  </div>
                </div>
              </div>

              <button
                type="button"
                onClick={handleSupplyClick}
                className="w-full h-9 rounded-xl bg-gradient-to-b from-[#66F6FF] to-[#00F0FF] border-b-[3px] border-[#008C96] text-[#090C14] font-mono text-[10.5px] font-extrabold tracking-wider shadow-[0_0_16px_rgba(0,240,255,0.38)] transition-transform active:translate-y-0.5"
              >
                CLAIM +150 COINS (WATCH AD)
              </button>
            </div>

            {/* BOTTOM CARD: MEGA VAULT: +400 COINS (WATCH AD) with 15-min cooldown */}
            <div
              className={`relative shrink-0 flex flex-col justify-between gap-2 rounded-2xl border bg-gradient-to-b from-[#0D1322] to-[#141D33] p-3 shadow-[inset_0_1px_0_rgba(255,255,255,0.14)] ${
                megaVaultCooldownMs > 0 ? 'border-[#FFB800]/55' : 'border-[#34D399]/80'
              }`}
            >
              <div className="flex items-start gap-2.5">
                <div
                  className="relative w-10 h-10 rounded-xl border border-[#FFB800]/65 flex items-center justify-center text-[#FFB800] shrink-0"
                  style={{
                    background: 'radial-gradient(circle, rgba(255,184,0,0.28) 0%, rgba(255,184,0,0.08) 72%)',
                    boxShadow: '0 0 14px rgba(255,184,0,0.24)',
                  }}
                >
                  <PackageOpen className="w-5 h-5" />
                </div>
                <div className="min-w-0 flex-1">
                  <h3 className="font-display text-[12.5px] font-extrabold text-[#FFB800] leading-snug whitespace-normal break-words">
                    MEGA VAULT: +400 COINS (WATCH AD)
                  </h3>
                  <div
                    className={`mt-0.5 font-mono text-[9.5px] font-bold ${
                      megaVaultCooldownMs > 0 ? 'text-[#FFB800]' : 'text-[#34D399]'
                    }`}
                  >
                    {megaVaultCooldownMs > 0
                      ? `COOLDOWN ACTIVE · READY IN ${formatCooldownMmSs(megaVaultCooldownMs)}`
                      : '15M COOLDOWN · VAULT UNLOCKED!'}
                  </div>
                </div>
              </div>

              {megaVaultCooldownMs > 0 ? (
                <div className="flex items-center gap-2">
                  <div className="h-9 px-3 rounded-xl border border-slate-400/35 bg-[#1C2538] border-b-[3px] border-b-[#0E1320] text-slate-300 font-mono text-[10.5px] font-extrabold inline-flex items-center justify-center gap-1.5 shrink-0 tabular-nums">
                    <Lock className="w-3 h-3 shrink-0" />
                    <span>{formatCooldownMmSs(megaVaultCooldownMs)}</span>
                  </div>
                  <button
                    type="button"
                    onClick={handleMegaVaultClick}
                    className="flex-1 h-9 rounded-xl font-mono text-[10.5px] font-extrabold tracking-wide inline-flex items-center justify-center gap-1.5 transition-transform active:translate-y-0.5"
                    style={{
                      background: 'linear-gradient(180deg, #FFE07D 0%, #FFB800 100%)',
                      borderBottom: '3px solid #996A00',
                      color: '#090C14',
                      boxShadow: '0 0 16px rgba(255, 184, 0, 0.36)',
                    }}
                  >
                    <span>Skip Wait (Watch Ad)</span>
                  </button>
                </div>
              ) : (
                <button
                  type="button"
                  onClick={handleMegaVaultClick}
                  className="w-full h-9 rounded-xl font-mono text-[10.5px] font-extrabold tracking-wider inline-flex items-center justify-center gap-1.5 transition-transform active:translate-y-0.5"
                  style={{
                    background: 'linear-gradient(180deg, #6EE7B7 0%, #34D399 100%)',
                    borderBottom: '3px solid #047857',
                    color: '#090C14',
                    boxShadow: '0 0 16px rgba(52, 211, 153, 0.38)',
                  }}
                >
                  <span>CLAIM +400 COINS (WATCH AD)</span>
                </button>
              )}
            </div>
          </div>
        )}
      </div>

      {(externalNotice || statusBanner) && (
        <div className="pointer-events-none absolute inset-x-4 bottom-4 z-40 rounded-xl border border-[#00F0FF]/70 bg-[#0D1322]/95 px-3 py-2 text-center font-mono text-[11px] font-semibold text-white shadow-lg">
          {externalNotice || statusBanner}
        </div>
      )}
    </div>
  );
};
