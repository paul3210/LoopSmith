import React, { useEffect, useRef, useState, useCallback } from 'react';
import {
  Volume2,
  VolumeX,
  RotateCcw,
  Pause,
  Play,
  Home,
  ShoppingBag,
  Flame,
  Crown,
  X,
  Settings,
  ChevronUp,
  ChevronDown,
  Vibrate,
  Check,
  Lock,
  Share2,
  Shield,
  Zap,
  Gift,
} from 'lucide-react';
import {
  Vec2,
  findSelfIntersection,
  findFigureEightLoops,
  checkStartSnapClosure,
  isPointInPolygon,
  pointToSegmentDistanceSq,
} from '../utils/geometryMath';
import { getTodayDateKey, hashDateSeed, createMulberry32 } from '../utils/seededRandom';
import { webSoundEngine } from '../utils/webSoundEngine';
import {
  ThemeId,
  ThemePalette,
  THEME_OPTIONS,
  KEY_UNLOCKED_THEMES,
  KEY_EQUIPPED_THEME,
  getThemeById,
} from '../config/themes';
import {
  PeakLoopSnapshot,
  normalizePeakLoop,
  drawPeakLoopSilhouette,
  createPaperGrainCanvas,
  renderAndShareCard,
} from '../utils/shareCard';
import {
  isNativePlatform,
  initializeAndPreloadNativeAds,
  preloadNativeInterstitial,
  showNativeInterstitial,
  showNativeRewarded,
} from '../utils/admobService';
import {
  ShopScreen,
  ArmoryTab,
  ArmoryUpgradeId,
  ArmoryUpgradeDef,
  SkinId,
  SkinDef,
  ARMORY_MAX_LEVEL,
  SKIN_OPTIONS,
  getUpgradeCost,
} from './ShopScreen';

type NodeType = 'CYAN' | 'GOLD' | 'MAGENTA_PULSE' | 'PRISM' | 'RED_HAZARD';
type TempoWave = 'FLOW' | 'POLARITY' | 'PULSE';
type OuterRingColor = 'AMBER' | 'TEAL' | 'CORAL';
type EngineState = 'TITLE' | 'HOME' | 'PLAYING' | 'PAUSED' | 'REVIVE_PROMPT' | 'GAME_OVER';
type GameMode = 'ENDLESS' | 'DAILY' | 'ZEN';
type AdBreakPhase = 'NONE' | 'WARNING_PILL' | 'PRE_AD_COUNTDOWN' | 'AD_SHOWING';
type PendingRewardSource =
  | 'NONE'
  | 'VIP_MODE'
  | 'STORE_COIN_CACHE'
  | 'SUPPLY_DROP'
  | 'MEGA_PACK_CLAIM'
  | 'MEGA_PACK_SKIP'
  | 'REVIVE'
  | 'DAILY_STREAK_DOUBLE'
  | 'DAILY_STREAK_RESTORE'
  | 'MISSION_DOUBLE'
  | 'MISSION_REROLL'
  | 'SECOND_WIND'
  | 'DOUBLE_RUN_COINS';

interface GameNode {
  id: number;
  pos: Vec2;
  vel: Vec2;
  type: NodeType;
  radius: number;
  hitRadius: number;
  phase: number;
  rotation: number;
  spawnGrace: number;
  telegraphTimer: number;
  pulseActiveTimer: number;
  pulseCooldown: number;
  nearMissGlow?: number;
  outerRing?: OuterRingColor;
  outerRingAlpha?: number;
  isPhaseNode?: boolean;
  phaseArmed?: boolean;
  phaseTimer?: number;
  phaseTickTimer?: number;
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
  shard?: boolean;
  angle?: number;
  spin?: number;
  aspect?: number;
}

interface Ripple {
  x: number;
  y: number;
  radius: number;
  maxRadius: number;
  delay: number;
  life: number;
  maxLife: number;
  alpha: number;
  color: string;
}

interface CapturedImplosion {
  startX: number;
  startY: number;
  targetX: number;
  targetY: number;
  type: NodeType;
  radius: number;
  rotation: number;
  delay: number;
  life: number;
  maxLife: number;
  shattered: boolean;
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
  straight?: boolean;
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
const KEY_SPARKS = 'loopsmith_save_sparks_v2';
const KEY_RUNS = 'loopsmith_save_runs_v2';
const KEY_TUTORIAL = 'loopsmith_has_seen_tutorial_v1';
const KEY_TRAILS = 'loopsmith_unlocked_trails_v1';
const KEY_EQUIPPED_TRAIL = 'loopsmith_equipped_trail_v1';
const KEY_UPGRADES = 'loopsmith_armory_upgrades_v1';
const KEY_VIP_STAMPS = 'vipAdStamps';
const KEY_VIP_EXPIRES_AT = 'vipExpiresAtTimestamp';
const KEY_MEGA_VAULT_NEXT_AT = 'loopsmith_mega_vault_next_at_v1';
const KEY_WEB_STREAK = 'loopsmith_web_streak_v1';
const KEY_WEB_MISSIONS = 'loopsmith_web_missions_v1';
const KEY_HAPTICS = 'loopsmith_haptics_enabled_v1';
const KEY_TITLE_PERKS = 'loopsmith_title_perks_v1';
const KEY_TITLE_TRIALS = 'loopsmith_title_trials_v1';
const KEY_BEST_WAVE = 'loopsmith_best_wave_v1';
const KEY_DAILY_BEST_PREFIX = 'loopsmith_daily_best_v1_';
const KEY_STORE_CACHE_CLAIMS = 'loopsmith_store_cache_claims_v1';
const KEY_STORE_BOOSTS = 'loopsmith_store_boosts_v1';
const KEY_COMPLETED_RUNS = 'loopsmith_completed_runs_v1';
const DAILY_DURATION_SEC = 60;
const DAILY_HAZARD_PENALTY_SEC = 5;
const VIP_REQUIRED_ADS = 5;
const COIN_CACHE_MAX_DAILY = 3;
const COIN_CACHE_REWARD = 350;
const AEGIS_SHIELD_COST = 400;
const OVERDRIVE_START_COST = 600;
const INTERSTITIAL_RUN_INTERVAL = 3;

interface StoreBoostInventory {
  aegisShield: number;
  overdriveStart: number;
}

interface DailyCoinCacheState {
  dateKey: string;
  claimed: number;
}

function loadStoreBoosts(): StoreBoostInventory {
  try {
    const raw = localStorage.getItem(KEY_STORE_BOOSTS);
    if (!raw) return { aegisShield: 0, overdriveStart: 0 };
    const parsed = JSON.parse(raw) as Partial<StoreBoostInventory>;
    return {
      aegisShield: Math.max(0, Math.floor(Number(parsed.aegisShield) || 0)),
      overdriveStart: Math.max(0, Math.floor(Number(parsed.overdriveStart) || 0)),
    };
  } catch {
    return { aegisShield: 0, overdriveStart: 0 };
  }
}

function saveStoreBoosts(inv: StoreBoostInventory): void {
  try {
    localStorage.setItem(KEY_STORE_BOOSTS, JSON.stringify(inv));
  } catch {
    // ignore
  }
}

function loadDailyCoinCache(): DailyCoinCacheState {
  const today = getTodayDateKey();
  try {
    const raw = localStorage.getItem(KEY_STORE_CACHE_CLAIMS);
    if (!raw) return { dateKey: today, claimed: 0 };
    const parsed = JSON.parse(raw) as Partial<DailyCoinCacheState>;
    if (parsed.dateKey !== today) return { dateKey: today, claimed: 0 };
    return {
      dateKey: today,
      claimed: Math.max(0, Math.min(COIN_CACHE_MAX_DAILY, Math.floor(Number(parsed.claimed) || 0))),
    };
  } catch {
    return { dateKey: today, claimed: 0 };
  }
}

function saveDailyCoinCache(state: DailyCoinCacheState): void {
  try {
    localStorage.setItem(KEY_STORE_CACHE_CLAIMS, JSON.stringify(state));
  } catch {
    // ignore
  }
}

function loadCompletedRunsCount(): number {
  try {
    return Math.max(0, Math.floor(Number(localStorage.getItem(KEY_COMPLETED_RUNS) || '0')));
  } catch {
    return 0;
  }
}

function formatVipCountdown(remainingMs: number): string {
  const totalMin = Math.max(0, Math.floor(remainingMs / 60_000));
  const hrs = Math.floor(totalMin / 60);
  const mins = totalMin % 60;
  return `${hrs}h ${String(mins).padStart(2, '0')}m`;
}

function loadBestWave(): number {
  try {
    return Math.max(1, Number(localStorage.getItem(KEY_BEST_WAVE) || '1'));
  } catch {
    return 1;
  }
}

function loadDailyBest(dateKey: string): number {
  try {
    return Math.max(0, Number(localStorage.getItem(`${KEY_DAILY_BEST_PREFIX}${dateKey}`) || '0'));
  } catch {
    return 0;
  }
}

function saveDailyBest(dateKey: string, score: number): void {
  try {
    localStorage.setItem(`${KEY_DAILY_BEST_PREFIX}${dateKey}`, String(score));
  } catch {
    // ignore
  }
}

function loadUnlockedThemes(): ThemeId[] {
  try {
    const raw = localStorage.getItem(KEY_UNLOCKED_THEMES);
    if (!raw) return ['obsidian_slate'];
    const parsed = JSON.parse(raw);
    if (Array.isArray(parsed)) {
      const valid = parsed.filter((id): id is ThemeId =>
        THEME_OPTIONS.some((t) => t.id === id)
      );
      if (!valid.includes('obsidian_slate')) valid.unshift('obsidian_slate');
      return valid;
    }
    return ['obsidian_slate'];
  } catch {
    return ['obsidian_slate'];
  }
}

function loadEquippedTheme(): ThemeId {
  try {
    const raw = localStorage.getItem(KEY_EQUIPPED_THEME) as ThemeId | null;
    return THEME_OPTIONS.some((t) => t.id === raw) ? (raw as ThemeId) : 'obsidian_slate';
  } catch {
    return 'obsidian_slate';
  }
}

function hexToRgbTuple(hex: string): [number, number, number] {
  const m = hex.match(/rgba?\((\d+),\s*(\d+),\s*(\d+)/);
  if (m) return [Number(m[1]), Number(m[2]), Number(m[3])];
  const h = hex.replace('#', '');
  if (h.length === 6) {
    return [
      parseInt(h.slice(0, 2), 16),
      parseInt(h.slice(2, 4), 16),
      parseInt(h.slice(4, 6), 16),
    ];
  }
  return [245, 196, 105];
}

const PeakLoopPreview: React.FC<{
  snapshot: PeakLoopSnapshot;
  theme: ThemePalette;
}> = ({ snapshot, theme }) => {
  const previewRef = useRef<HTMLCanvasElement | null>(null);
  useEffect(() => {
    const canvas = previewRef.current;
    if (!canvas) return;
    const dpr = Math.min(2, window.devicePixelRatio || 1);
    const w = 136;
    const h = 104;
    canvas.width = w * dpr;
    canvas.height = h * dpr;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.clearRect(0, 0, w, h);
    drawPeakLoopSilhouette(ctx, snapshot, 4, 2, w - 8, h - 4, theme, {
      lineWidth: 2.5,
      nodeRadius: 3.4,
      glowBlur: 8,
    });
  }, [snapshot, theme]);

  return (
    <canvas
      ref={previewRef}
      className="w-[136px] h-[104px] block mx-auto"
      aria-label="Peak loop silhouette preview"
    />
  );
};
const VIP_24H_MS = 86_400_000;
const MEGA_VAULT_COOLDOWN_MS = 15 * 60 * 1000;
const DAILY_STREAK_COINS = [50, 100, 150, 200, 300, 400, 750];
const SCHEDULED_AD_INTERVAL_SEC = 180;
const SCHEDULED_AD_WARNING_SEC = 30;
const SCHEDULED_AD_MODAL_SEC = 3;
const WATCH_NOW_BONUS_COINS = 50;
const WAVE_DURATION_SEC = 20;
const PHASE_STATE_SEC = 2.5;
const PHASE_TELEGRAPH_SEC = 0.5;
const WAVE_CYCLE: TempoWave[] = ['FLOW', 'POLARITY', 'PULSE'];

function outerRingHex(color: OuterRingColor): string {
  switch (color) {
    case 'AMBER':
      return '#F5AD5C';
    case 'TEAL':
      return '#3CE2D8';
    case 'CORAL':
      return '#F27B72';
  }
}

function outerRingRgb(color: OuterRingColor): [number, number, number] {
  switch (color) {
    case 'AMBER':
      return [245, 173, 92];
    case 'TEAL':
      return [60, 226, 216];
    case 'CORAL':
      return [242, 123, 114];
  }
}

function pickContrastingOuterRing(type: NodeType, rng: () => number = Math.random): OuterRingColor {
  const pool: OuterRingColor[] =
    type === 'CYAN'
      ? ['AMBER', 'CORAL']
      : type === 'GOLD'
        ? ['TEAL', 'CORAL']
        : ['AMBER', 'TEAL', 'CORAL'];
  return pool[Math.floor(rng() * pool.length)];
}

function waveBannerText(wave: TempoWave): string {
  switch (wave) {
    case 'FLOW':
      return 'FLOW WAVE • ENCIRCLE & CHAIN';
    case 'POLARITY':
      return 'POLARITY WAVE • MATCH OUTER RING';
    case 'PULSE':
      return 'PULSE WAVE • LOOP ON DORMANT';
  }
}

type MissionType =
  | 'SCORE_SINGLE_RUN'
  | 'COLLECT_COINS'
  | 'SURVIVE_SECONDS'
  | 'COMPLETE_RUNS'
  | 'CLEAR_WAVE'
  | 'TRIGGER_ZAP';

interface MiniMissionDef {
  id: string;
  title: string;
  type: MissionType;
  target: number;
  rewardCoins: number;
}

interface MiniMissionSlot extends MiniMissionDef {
  progress: number;
  completed: boolean;
}

const MINI_MISSION_POOL: MiniMissionDef[] = [
  { id: 'score_1500', title: 'Score 1,500 pts in 1 run', type: 'SCORE_SINGLE_RUN', target: 1500, rewardCoins: 100 },
  { id: 'score_3500', title: 'Score 3,500 pts in 1 run', type: 'SCORE_SINGLE_RUN', target: 3500, rewardCoins: 150 },
  { id: 'coins_25', title: 'Collect 25 Coins', type: 'COLLECT_COINS', target: 25, rewardCoins: 120 },
  { id: 'coins_60', title: 'Collect 60 Coins', type: 'COLLECT_COINS', target: 60, rewardCoins: 175 },
  { id: 'survive_45', title: 'Survive 45s in 1 run', type: 'SURVIVE_SECONDS', target: 45, rewardCoins: 125 },
  { id: 'runs_3', title: 'Complete 3 runs', type: 'COMPLETE_RUNS', target: 3, rewardCoins: 130 },
  { id: 'wave_2', title: 'Clear 2 waves', type: 'CLEAR_WAVE', target: 2, rewardCoins: 150 },
  { id: 'zap_3', title: 'Trigger 3 Chain Zaps', type: 'TRIGGER_ZAP', target: 3, rewardCoins: 140 },
];

type TitlePerkId = 'magnetic_snap' | 'razor_bonus' | 'polarity_link' | 'coin_yield';

interface TitlePerkDef {
  id: TitlePerkId;
  name: string;
  effectLabel: (level: number) => string;
  costs: [number, number, number, number, number];
}

const TITLE_PERK_MAX_LEVEL = 5;

const TITLE_PERKS: TitlePerkDef[] = [
  {
    id: 'magnetic_snap',
    name: 'Magnetic Snap',
    effectLabel: (lvl) => `+${lvl * 6}px pull radius`,
    costs: [120, 260, 520, 950, 1600],
  },
  {
    id: 'razor_bonus',
    name: 'Razor Bonus',
    effectLabel: (lvl) => `${(1 + lvl * 0.25).toFixed(2)}× near-miss pts`,
    costs: [140, 300, 580, 1050, 1800],
  },
  {
    id: 'polarity_link',
    name: 'Polarity Link',
    effectLabel: (lvl) => `+${(lvl * 0.8).toFixed(1)}s ring chain window`,
    costs: [130, 280, 540, 980, 1700],
  },
  {
    id: 'coin_yield',
    name: 'Coin Yield',
    effectLabel: (lvl) => `+${lvl} base coins / wave`,
    costs: [160, 340, 680, 1250, 2100],
  },
];

const DEFAULT_TITLE_PERKS: Record<TitlePerkId, number> = {
  magnetic_snap: 0,
  razor_bonus: 0,
  polarity_link: 0,
  coin_yield: 0,
};

function loadTitlePerks(): Record<TitlePerkId, number> {
  try {
    const raw = localStorage.getItem(KEY_TITLE_PERKS);
    if (!raw) return { ...DEFAULT_TITLE_PERKS };
    const p = JSON.parse(raw) as Partial<Record<TitlePerkId, number>>;
    return {
      magnetic_snap: Math.min(TITLE_PERK_MAX_LEVEL, Math.max(0, Math.floor(p.magnetic_snap ?? 0))),
      razor_bonus: Math.min(TITLE_PERK_MAX_LEVEL, Math.max(0, Math.floor(p.razor_bonus ?? 0))),
      polarity_link: Math.min(TITLE_PERK_MAX_LEVEL, Math.max(0, Math.floor(p.polarity_link ?? 0))),
      coin_yield: Math.min(TITLE_PERK_MAX_LEVEL, Math.max(0, Math.floor(p.coin_yield ?? 0))),
    };
  } catch {
    return { ...DEFAULT_TITLE_PERKS };
  }
}

type TrialMetricType = 'NEAR_MISS' | 'REACH_WAVE' | 'POLARITY_CHAIN';

interface TitleTrialDef {
  id: string;
  title: string;
  type: TrialMetricType;
  target: number;
  rewardCoins: number;
}

interface TitleTrialSlot extends TitleTrialDef {
  progress: number;
  claimed: boolean;
}

const TITLE_TRIAL_SLOTS_DEFAULT: TitleTrialDef[] = [
  { id: 'trial_near_miss_3', title: 'Score 3 Razor-Close Near Misses', type: 'NEAR_MISS', target: 3, rewardCoins: 150 },
  { id: 'trial_wave_3', title: 'Reach Wave 03', type: 'REACH_WAVE', target: 3, rewardCoins: 180 },
  { id: 'trial_polarity_5', title: 'Chain 5 Polarity Loops', type: 'POLARITY_CHAIN', target: 5, rewardCoins: 220 },
];

const TITLE_TRIAL_NEXT_POOL: Record<TrialMetricType, TitleTrialDef[]> = {
  NEAR_MISS: [
    { id: 'trial_near_miss_8', title: 'Score 8 Razor-Close Near Misses', type: 'NEAR_MISS', target: 8, rewardCoins: 300 },
    { id: 'trial_near_miss_15', title: 'Score 15 Razor-Close Near Misses', type: 'NEAR_MISS', target: 15, rewardCoins: 480 },
  ],
  REACH_WAVE: [
    { id: 'trial_wave_5', title: 'Reach Wave 05', type: 'REACH_WAVE', target: 5, rewardCoins: 320 },
    { id: 'trial_wave_8', title: 'Reach Wave 08', type: 'REACH_WAVE', target: 8, rewardCoins: 520 },
  ],
  POLARITY_CHAIN: [
    { id: 'trial_polarity_12', title: 'Chain 12 Polarity Loops', type: 'POLARITY_CHAIN', target: 12, rewardCoins: 380 },
    { id: 'trial_polarity_24', title: 'Chain 24 Polarity Loops', type: 'POLARITY_CHAIN', target: 24, rewardCoins: 600 },
  ],
};

function loadTitleTrials(): TitleTrialSlot[] {
  try {
    const raw = localStorage.getItem(KEY_TITLE_TRIALS);
    if (raw) {
      const parsed = JSON.parse(raw) as TitleTrialSlot[];
      if (Array.isArray(parsed) && parsed.length === 3 && parsed.every((t) => t && t.id && t.target > 0)) {
        return parsed;
      }
    }
  } catch {
    // ignore storage errors
  }
  const initial = TITLE_TRIAL_SLOTS_DEFAULT.map((d) => ({ ...d, progress: 0, claimed: false }));
  try {
    localStorage.setItem(KEY_TITLE_TRIALS, JSON.stringify(initial));
  } catch {
    // ignore
  }
  return initial;
}

interface DailyStreakStore {
  streakDay: number;
  lastClaimDateKey: string | null;
}

interface DailyStreakSnapshot {
  activeCycleDay: number;
  claimedDaysCompleted: number;
  isClaimableToday: boolean;
  isBroken: boolean;
  brokenFromDay: number;
  canRestoreWithAd: boolean;
  baseCoins: number;
  hoursUntilNextClaim: number;
  dayCooldownProgress: number;
}

function getLocalDateKey(offsetDays = 0): string {
  const d = new Date();
  d.setDate(d.getDate() + offsetDays);
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

function loadDailyStreakStore(): DailyStreakStore {
  try {
    const raw = localStorage.getItem(KEY_WEB_STREAK);
    if (!raw) return { streakDay: 0, lastClaimDateKey: null };
    const parsed = JSON.parse(raw) as Partial<DailyStreakStore>;
    return {
      streakDay: typeof parsed.streakDay === 'number' ? Math.max(0, Math.floor(parsed.streakDay)) : 0,
      lastClaimDateKey: typeof parsed.lastClaimDateKey === 'string' ? parsed.lastClaimDateKey : null,
    };
  } catch {
    return { streakDay: 0, lastClaimDateKey: null };
  }
}

function getDailyStreakSnapshotFromStore(store: DailyStreakStore): DailyStreakSnapshot {
  const today = getLocalDateKey(0);
  const yesterday = getLocalDateKey(-1);
  const now = new Date();
  const elapsedSecToday = now.getHours() * 3600 + now.getMinutes() * 60 + now.getSeconds();
  const remainingSec = Math.max(0, Math.min(86400, 86400 - elapsedSecToday));
  const hoursUntilNextClaim = Math.max(1, Math.min(24, Math.ceil(remainingSec / 3600)));
  const dayCooldownProgress = Math.max(0.05, Math.min(1, elapsedSecToday / 86400));

  if (store.lastClaimDateKey === today) {
    const completed = ((Math.max(1, store.streakDay) - 1) % 7) + 1;
    return {
      activeCycleDay: completed,
      claimedDaysCompleted: completed,
      isClaimableToday: false,
      isBroken: false,
      brokenFromDay: 0,
      canRestoreWithAd: false,
      baseCoins: DAILY_STREAK_COINS[completed - 1],
      hoursUntilNextClaim,
      dayCooldownProgress,
    };
  }
  if (!store.lastClaimDateKey || store.streakDay <= 0 || store.lastClaimDateKey === yesterday) {
    const nextDay = store.lastClaimDateKey === yesterday ? (store.streakDay % 7) + 1 : 1;
    return {
      activeCycleDay: nextDay,
      claimedDaysCompleted: nextDay - 1,
      isClaimableToday: true,
      isBroken: false,
      brokenFromDay: 0,
      canRestoreWithAd: false,
      baseCoins: DAILY_STREAK_COINS[nextDay - 1],
      hoursUntilNextClaim,
      dayCooldownProgress,
    };
  }
  const previousDay = ((Math.max(1, store.streakDay) - 1) % 7) + 1;
  return {
    activeCycleDay: 1,
    claimedDaysCompleted: 0,
    isClaimableToday: true,
    isBroken: true,
    brokenFromDay: previousDay,
    canRestoreWithAd: true,
    baseCoins: DAILY_STREAK_COINS[0],
    hoursUntilNextClaim,
    dayCooldownProgress,
  };
}

function pickFreshMission(excludeIds: string[]): MiniMissionSlot {
  const candidates = MINI_MISSION_POOL.filter((m) => !excludeIds.includes(m.id));
  const def = (candidates.length > 0 ? candidates : MINI_MISSION_POOL)[
    Math.floor(Math.random() * (candidates.length > 0 ? candidates.length : MINI_MISSION_POOL.length))
  ];
  return { ...def, progress: 0, completed: false };
}

function loadInitialMissions(): MiniMissionSlot[] {
  try {
    const raw = localStorage.getItem(KEY_WEB_MISSIONS);
    if (raw) {
      const parsed = JSON.parse(raw) as MiniMissionSlot[];
      if (Array.isArray(parsed) && parsed.length === 3 && parsed.every((m) => m && m.id && m.target > 0)) {
        return parsed;
      }
    }
  } catch {
    // ignore storage errors
  }
  const slots: MiniMissionSlot[] = [];
  for (let i = 0; i < 3; i++) {
    slots.push(pickFreshMission(slots.map((s) => s.id)));
  }
  try {
    localStorage.setItem(KEY_WEB_MISSIONS, JSON.stringify(slots));
  } catch {
    // ignore
  }
  return slots;
}

function formatVipCompactCountdown(ms: number): string {
  if (ms <= 0) return '00H 00M';
  if (ms < 60_000) {
    const secs = Math.max(1, Math.floor(ms / 1000));
    return `00M ${String(secs).padStart(2, '0')}S`;
  }
  const totalMins = Math.floor(ms / 60_000);
  const hours = Math.floor(totalMins / 60);
  const mins = totalMins % 60;
  return `${String(hours).padStart(2, '0')}H ${String(mins).padStart(2, '0')}M`;
}

function readNormalizedVipState(): {
  isVip: boolean;
  stamps: number;
  expiresAt: number;
  remainingMs: number;
} {
  try {
    // Clear legacy paid/cached VIP flags so VIP starts inactive (0/5 stamps)
    if (localStorage.getItem('loopsmith_vip_pass_v1') !== null) {
      localStorage.removeItem('loopsmith_vip_pass_v1');
    }
    if (localStorage.getItem('vipActive') !== null) {
      localStorage.removeItem('vipActive');
    }
    const expiresRaw = Number(localStorage.getItem(KEY_VIP_EXPIRES_AT) || '0');
    const expiresAt = Number.isFinite(expiresRaw) ? expiresRaw : 0;
    const now = Date.now();
    if (expiresAt > 0) {
      if (now < expiresAt) {
        return {
          isVip: true,
          stamps: VIP_REQUIRED_ADS,
          expiresAt,
          remainingMs: expiresAt - now,
        };
      }
      localStorage.setItem(KEY_VIP_EXPIRES_AT, '0');
      localStorage.setItem(KEY_VIP_STAMPS, '0');
      return { isVip: false, stamps: 0, expiresAt: 0, remainingMs: 0 };
    }
    const rawStamps = Number(localStorage.getItem(KEY_VIP_STAMPS) || '0');
    const stamps = Number.isFinite(rawStamps)
      ? Math.max(0, Math.min(VIP_REQUIRED_ADS - 1, Math.floor(rawStamps)))
      : 0;
    return { isVip: false, stamps, expiresAt: 0, remainingMs: 0 };
  } catch {
    return { isVip: false, stamps: 0, expiresAt: 0, remainingMs: 0 };
  }
}

function readMegaVaultCooldownMs(): number {
  try {
    const nextAt = Number(localStorage.getItem(KEY_MEGA_VAULT_NEXT_AT) || '0');
    if (!Number.isFinite(nextAt) || nextAt <= 0) return 0;
    return Math.max(0, nextAt - Date.now());
  } catch {
    return 0;
  }
}

const DEFAULT_UPGRADES: Record<ArmoryUpgradeId, number> = {
  fever_magnet: 0,
  shield_matrix: 0,
  combo_multiplier: 0,
  coin_surge: 0,
};

function mapLegacySkinId(id: string | null | undefined): SkinId {
  switch (id) {
    case 'solar_gold':
    case 'prismatic':
    case 'solar_flare_gold':
      return 'solar_flare_gold';
    case 'plasma_magenta':
    case 'void_pulse':
      return 'void_pulse';
    case 'emerald_matrix':
      return 'emerald_matrix';
    default:
      return 'cyber_cyan';
  }
}

function loadUnlockedSkins(): SkinId[] {
  try {
    const raw = localStorage.getItem(KEY_TRAILS);
    const parsed = raw ? (JSON.parse(raw) as string[]) : [];
    const mapped = Array.from(new Set(parsed.map((id) => mapLegacySkinId(id))));
    if (!mapped.includes('cyber_cyan')) mapped.unshift('cyber_cyan');
    return mapped;
  } catch {
    return ['cyber_cyan'];
  }
}

function loadArmoryUpgrades(): Record<ArmoryUpgradeId, number> {
  try {
    const raw = localStorage.getItem(KEY_UPGRADES);
    const parsed = raw ? (JSON.parse(raw) as Partial<Record<ArmoryUpgradeId, number>>) : {};
    return {
      fever_magnet: Math.min(ARMORY_MAX_LEVEL, Math.max(0, parsed.fever_magnet ?? 0)),
      shield_matrix: Math.min(ARMORY_MAX_LEVEL, Math.max(0, parsed.shield_matrix ?? 0)),
      combo_multiplier: Math.min(ARMORY_MAX_LEVEL, Math.max(0, parsed.combo_multiplier ?? 0)),
      coin_surge: Math.min(ARMORY_MAX_LEVEL, Math.max(0, parsed.coin_surge ?? 0)),
    };
  } catch {
    return { ...DEFAULT_UPGRADES };
  }
}

function loadInitialCoins(): number {
  try {
    const raw = localStorage.getItem(KEY_COINS);
    if (raw === null) return 50;
    const parsed = Number(raw);
    return Number.isFinite(parsed) && parsed >= 0 ? parsed : 50;
  } catch {
    return 50;
  }
}

export const LoopSmithCanvas: React.FC = () => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const [muted, setMuted] = useState(false);
  const [hapticsEnabled, setHapticsEnabled] = useState<boolean>(() => {
    try {
      const raw = localStorage.getItem(KEY_HAPTICS);
      return raw === null ? true : raw === 'true';
    } catch {
      return true;
    }
  });
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [drawerOpen, setDrawerOpen] = useState(true);
  const [drawerTab, setDrawerTab] = useState<'UPGRADES' | 'TRIALS' | 'THEMES' | 'STORE'>('UPGRADES');
  const [unlockedThemes, setUnlockedThemes] = useState<ThemeId[]>(() => loadUnlockedThemes());
  const [equippedThemeId, setEquippedThemeId] = useState<ThemeId>(() => loadEquippedTheme());
  const [shareFeedback, setShareFeedback] = useState<string | null>(null);
  const [storeBoosts, setStoreBoosts] = useState<StoreBoostInventory>(() => loadStoreBoosts());
  const [dailyCoinCache, setDailyCoinCache] = useState<DailyCoinCacheState>(() => loadDailyCoinCache());
  const pendingPostRunActionRef = useRef<(() => void) | null>(null);
  const postRunInterstitialReadyRef = useRef(false);
  const [postRunAdModal, setPostRunAdModal] = useState(false);
  const paperPatternRef = useRef<HTMLCanvasElement | null>(null);
  const [titleTransitioning, setTitleTransitioning] = useState(false);
  const [titlePerks, setTitlePerks] = useState<Record<TitlePerkId, number>>(() => loadTitlePerks());
  const [titleTrials, setTitleTrials] = useState<TitleTrialSlot[]>(() => loadTitleTrials());
  const [shopOpen, setShopOpen] = useState(false);
  const [shopInitialTab, setShopInitialTab] = useState<ArmoryTab>('UPGRADES');
  const [dailyStreakModalOpen, setDailyStreakModalOpen] = useState(false);
  const [streakStore, setStreakStore] = useState<DailyStreakStore>(() => loadDailyStreakStore());
  const [missions, setMissions] = useState<MiniMissionSlot[]>(() => loadInitialMissions());

  const [upgradeLevels, setUpgradeLevels] = useState<Record<ArmoryUpgradeId, number>>(() =>
    loadArmoryUpgrades()
  );
  const [unlockedSkins, setUnlockedSkins] = useState<SkinId[]>(() => loadUnlockedSkins());
  const [equippedSkin, setEquippedSkin] = useState<SkinId>(() =>
    mapLegacySkinId(localStorage.getItem(KEY_EQUIPPED_TRAIL))
  );
  const [vipState, setVipState] = useState(() => readNormalizedVipState());
  const isVip = vipState.isVip;
  const [megaVaultCooldownMs, setMegaVaultCooldownMs] = useState<number>(() =>
    readMegaVaultCooldownMs()
  );
  const isNative = isNativePlatform();
  const mutedRef = useRef(muted);
  const hapticsRef = useRef(hapticsEnabled);
  const pendingRewardSourceRef = useRef<PendingRewardSource>('NONE');
  const nativeAdActiveRef = useRef(false);
  const interstitialLaunchRef = useRef(false);
  const [nativeAdActive, setNativeAdActive] = useState(false);
  const [rewardedAdModal, setRewardedAdModal] = useState<{
    open: boolean;
    source: PendingRewardSource;
  }>({ open: false, source: 'NONE' });
  const [armoryNotice, setArmoryNotice] = useState<string | null>(null);
  const [hudNotice, setHudNotice] = useState<string | null>(null);

  const [homeEntered, setHomeEntered] = useState(false);
  const [selectedMode, setSelectedMode] = useState<GameMode>('ENDLESS');
  const [bestWave, setBestWave] = useState<number>(() => loadBestWave());
  const [zenLockShake, setZenLockShake] = useState(false);

  const [hud, setHud] = useState(() => {
    const todayKey = getTodayDateKey();
    return {
      state: 'TITLE' as EngineState,
      gameMode: 'ENDLESS' as GameMode,
      dailyRemaining: DAILY_DURATION_SEC,
      dailySeedDate: todayKey,
      dailyBest: loadDailyBest(todayKey),
      runBeatDailyBest: false,
      dailyPenaltyCount: 0,
      bestWave: loadBestWave(),
      score: 0,
      lastScoreGain: 0,
      lastScoreGainAlpha: 0,
      highScore: Number(localStorage.getItem(KEY_HIGH) || '0'),
      prevHighScoreAtRunStart: Number(localStorage.getItem(KEY_HIGH) || '0'),
      runBeatHighScore: false,
      runNearMisses: 0,
      runPolaritySyncs: 0,
      secondWindUsedThisRun: false,
      coinsDoubledThisRun: false,
      totalCoins: loadInitialCoins(),
      sparks: Number(localStorage.getItem(KEY_SPARKS) || '0'),
      runCount: Number(localStorage.getItem(KEY_RUNS) || '0'),
      runCoins: 0,
      combo: 1,
      shieldCharges: 0,
      reviveInvuln: 0,
      reviveCountdown: 5,
      reviveUsedThisRun: false,
      overload: 0,
      fever: 0,
      feverTime: 0,
      waveNumber: 1,
      waveType: 'FLOW' as TempoWave,
      waveTimeRemaining: WAVE_DURATION_SEC,
      gameOverReason: '',
      tutorialActive: false,
      adBreakPhase: 'NONE' as AdBreakPhase,
      adWarningRemaining: 0,
      adPreCountdown: 0,
      peakLoop: null as PeakLoopSnapshot | null,
    };
  });

  const simRef = useRef({
    state: 'TITLE' as EngineState,
    gameMode: 'ENDLESS' as GameMode,
    themeId: loadEquippedTheme() as ThemeId,
    peakLoop: null as PeakLoopSnapshot | null,
    dailyRng: null as (() => number) | null,
    dailySeedDate: getTodayDateKey(),
    dailyRemaining: DAILY_DURATION_SEC,
    dailyBest: loadDailyBest(getTodayDateKey()),
    runBeatDailyBest: false,
    dailyPenaltyCount: 0,
    bestWave: loadBestWave(),
    shopOpen: false,
    width: 390,
    height: 715,
    nextId: 1,
    timeSec: 0,
    hitStop: 0,
    shakeAmp: 0,
    score: 0,
    lastScoreGain: 0,
    lastScoreGainTimer: 0,
    highScore: Number(localStorage.getItem(KEY_HIGH) || '0'),
    prevHighScoreAtRunStart: Number(localStorage.getItem(KEY_HIGH) || '0'),
    runBeatHighScore: false,
    runNearMisses: 0,
    runPolaritySyncs: 0,
    secondWindUsedThisRun: false,
    coinsDoubledThisRun: false,
    totalCoins: loadInitialCoins(),
    sparks: Number(localStorage.getItem(KEY_SPARKS) || '0'),
    runCount: Number(localStorage.getItem(KEY_RUNS) || '0'),
    hasSeenTutorial: localStorage.getItem(KEY_TUTORIAL) === 'true',
    tutorialActive: false,
    tutorialAlpha: 0,
    tutorialCenter: { x: 195, y: 386 },
    tutorialRadius: 82,
    equippedSkin: mapLegacySkinId(localStorage.getItem(KEY_EQUIPPED_TRAIL)),
    isVip: readNormalizedVipState().isVip,
    upgrades: loadArmoryUpgrades(),
    titlePerks: loadTitlePerks(),
    shieldCharges: 0,
    reviveUsedThisRun: false,
    reviveInvuln: 0,
    reviveCountdown: 5,
    pendingBreachReason: 'HAZARD COLLISION',
    breachPoint: { x: 195, y: 357 } as Vec2,
    runCoins: 0,
    combo: 1,
    loopStreak: 0,
    comboTimer: 0,
    overload: 0,
    fever: 0,
    feverTime: 0,
    waveNumber: 1,
    waveType: 'FLOW' as TempoWave,
    cycleElapsed: 0,
    waveRemaining: WAVE_DURATION_SEC,
    syncChain: 0,
    polarityShift: 0,
    pulseShift: 0,
    runSurvivalSec: 0,
    lastMissionSurvivalSec: 0,
    gameOverReason: '',
    activeGameplaySec: 0,
    adBreakPhase: 'NONE' as AdBreakPhase,
    adWarningRemaining: 0,
    adPreCountdown: 0,
    interstitialPreloaded: !isNativePlatform(),
    nodeTimer: 0.25,
    hazardTimer: 0.85,
    isDrawing: false,
    lassoLengthPx: 0,
    tickCount: 0,
    grazedIds: new Set<number>(),
    grazedHazards: new Map<number, Vec2>(),
    lasso: [] as Vec2[],
    nodes: [] as GameNode[],
    particles: [] as Particle[],
    ripples: [] as Ripple[],
    implosions: [] as CapturedImplosion[],
    flashes: [] as FlashPoly[],
    shockwaves: [] as Shockwave[],
    zaps: [] as ZapArc[],
    callouts: [] as Callout[],
    recentLobe: null as {
      centroid: Vec2;
      outerRing: OuterRingColor | null;
      timeSec: number;
      count: number;
      crossingPoint: Vec2;
      polaritySynced: boolean;
    } | null,
  });

  const advanceMissions = useCallback((type: MissionType, amount: number, isAbsolute = false) => {
    if (amount <= 0) return;
    setMissions((prev) => {
      let changed = false;
      const next = prev.map((slot) => {
        if (slot.completed || slot.type !== type) return slot;
        const nextVal = isAbsolute
          ? Math.min(slot.target, Math.max(slot.progress, amount))
          : Math.min(slot.target, slot.progress + amount);
        if (nextVal !== slot.progress) {
          changed = true;
          return {
            ...slot,
            progress: nextVal,
            completed: nextVal >= slot.target,
          };
        }
        return slot;
      });
      if (changed) {
        try {
          localStorage.setItem(KEY_WEB_MISSIONS, JSON.stringify(next));
        } catch {
          // ignore
        }
        return next;
      }
      return prev;
    });
  }, []);

  useEffect(() => {
    mutedRef.current = muted;
  }, [muted]);

  useEffect(() => {
    hapticsRef.current = hapticsEnabled;
    try {
      localStorage.setItem(KEY_HAPTICS, String(hapticsEnabled));
    } catch {
      // ignore
    }
  }, [hapticsEnabled]);

  useEffect(() => {
    simRef.current.titlePerks = titlePerks;
  }, [titlePerks]);

  const triggerHaptic = useCallback((ms: number | number[]) => {
    if (!hapticsRef.current) return;
    try {
      if (typeof navigator !== 'undefined' && typeof navigator.vibrate === 'function') {
        navigator.vibrate(ms);
      }
    } catch {
      // ignore
    }
  }, []);

  const advanceTitleTrials = useCallback(
    (type: TrialMetricType, amount: number, isAbsolute = false) => {
      if (amount <= 0) return;
      setTitleTrials((prev) => {
        let changed = false;
        const next = prev.map((slot) => {
          if (slot.claimed || slot.type !== type || slot.progress >= slot.target) return slot;
          const nextVal = isAbsolute
            ? Math.min(slot.target, Math.max(slot.progress, amount))
            : Math.min(slot.target, slot.progress + amount);
          if (nextVal !== slot.progress) {
            changed = true;
            return { ...slot, progress: nextVal };
          }
          return slot;
        });
        if (changed) {
          try {
            localStorage.setItem(KEY_TITLE_TRIALS, JSON.stringify(next));
          } catch {
            // ignore
          }
          return next;
        }
        return prev;
      });
    },
    []
  );

  useEffect(() => {
    const adMuted =
      hud.adBreakPhase === 'PRE_AD_COUNTDOWN' ||
      hud.adBreakPhase === 'AD_SHOWING' ||
      rewardedAdModal.open ||
      nativeAdActive;
    webSoundEngine.enabled = !muted && !adMuted;
    if (hud.state !== 'PLAYING' || adMuted) {
      webSoundEngine.stopDrawHum();
    }
  }, [muted, hud.state, hud.adBreakPhase, rewardedAdModal.open, nativeAdActive]);

  useEffect(() => {
    if (!isNativePlatform()) return;
    let cancelled = false;
    const syncNativeAds = () => {
      void initializeAndPreloadNativeAds().then(({ interstitialReady }) => {
        if (!cancelled) {
          simRef.current.interstitialPreloaded = interstitialReady;
        }
      });
    };
    syncNativeAds();
    window.addEventListener('online', syncNativeAds);
    return () => {
      cancelled = true;
      window.removeEventListener('online', syncNativeAds);
    };
  }, []);

  const showHudNotice = useCallback((msg: string) => {
    setHudNotice(msg);
    window.setTimeout(() => {
      setHudNotice((cur) => (cur === msg ? null : cur));
    }, 2200);
  }, []);

  const requestNativeRewardedAd = useCallback(
    async (
      source: Exclude<PendingRewardSource, 'NONE'>,
      onUnavailable?: () => void
    ): Promise<boolean> => {
      if (pendingRewardSourceRef.current !== 'NONE') return false;
      pendingRewardSourceRef.current = source;
      nativeAdActiveRef.current = true;
      setNativeAdActive(true);
      webSoundEngine.enabled = false;
      try {
        const { rewarded } = await showNativeRewarded(source);
        const matched = pendingRewardSourceRef.current === source;
        if (rewarded && matched) {
          return true;
        }
        onUnavailable?.();
        return false;
      } catch {
        onUnavailable?.();
        return false;
      } finally {
        pendingRewardSourceRef.current = 'NONE';
        nativeAdActiveRef.current = false;
        setNativeAdActive(false);
        webSoundEngine.enabled = !mutedRef.current;
      }
    },
    []
  );

  useEffect(() => {
    simRef.current.shopOpen = shopOpen;
  }, [shopOpen]);

  useEffect(() => {
    simRef.current.equippedSkin = equippedSkin;
  }, [equippedSkin]);

  useEffect(() => {
    simRef.current.upgrades = upgradeLevels;
  }, [upgradeLevels]);

  useEffect(() => {
    simRef.current.isVip = isVip;
  }, [isVip]);

  // Live VIP countdown refresh (every 30s) & day-rollover refresh for daily coin cache
  useEffect(() => {
    const id = window.setInterval(() => {
      const nextVip = readNormalizedVipState();
      setVipState((prev) =>
        prev.isVip === nextVip.isVip &&
        prev.stamps === nextVip.stamps &&
        Math.floor(prev.remainingMs / 60_000) === Math.floor(nextVip.remainingMs / 60_000)
          ? prev
          : nextVip
      );
      setDailyCoinCache((prev) =>
        prev.dateKey === getTodayDateKey() ? prev : loadDailyCoinCache()
      );
    }, 30_000);
    return () => window.clearInterval(id);
  }, []);

  const syncHud = useCallback(() => {
    const s = simRef.current;
    setHud({
      state: s.state,
      gameMode: s.gameMode,
      dailyRemaining: s.dailyRemaining,
      dailySeedDate: s.dailySeedDate,
      dailyBest: s.dailyBest,
      runBeatDailyBest: s.runBeatDailyBest,
      dailyPenaltyCount: s.dailyPenaltyCount,
      bestWave: s.bestWave,
      score: s.score,
      lastScoreGain: s.lastScoreGain,
      lastScoreGainAlpha: Math.max(0, Math.min(1, s.lastScoreGainTimer / 0.8)),
      highScore: s.highScore,
      prevHighScoreAtRunStart: s.prevHighScoreAtRunStart,
      runBeatHighScore: s.runBeatHighScore,
      runNearMisses: s.runNearMisses,
      runPolaritySyncs: s.runPolaritySyncs,
      secondWindUsedThisRun: s.secondWindUsedThisRun,
      coinsDoubledThisRun: s.coinsDoubledThisRun,
      totalCoins: s.totalCoins,
      sparks: s.sparks,
      runCount: s.runCount,
      runCoins: s.runCoins,
      combo: s.combo,
      shieldCharges: s.shieldCharges,
      reviveInvuln: s.reviveInvuln,
      reviveCountdown: s.reviveCountdown,
      reviveUsedThisRun: s.reviveUsedThisRun,
      overload: s.overload,
      fever: s.fever,
      feverTime: s.feverTime,
      waveNumber: s.waveNumber,
      waveType: s.waveType,
      waveTimeRemaining: s.waveRemaining,
      gameOverReason: s.gameOverReason,
      tutorialActive: s.tutorialActive,
      adBreakPhase: s.adBreakPhase,
      adWarningRemaining: s.adWarningRemaining,
      adPreCountdown: s.adPreCountdown,
      peakLoop: s.peakLoop,
    });
  }, []);

  // Keep sound engine and simRef synchronized with equipped theme
  useEffect(() => {
    simRef.current.themeId = equippedThemeId;
    webSoundEngine.setTheme(equippedThemeId);
  }, [equippedThemeId]);

  const handleSelectOrUnlockTheme = useCallback(
    (theme: ThemePalette) => {
      const s = simRef.current;
      const isUnlocked = unlockedThemes.includes(theme.id);
      if (isUnlocked) {
        setEquippedThemeId(theme.id);
        s.themeId = theme.id;
        try {
          localStorage.setItem(KEY_EQUIPPED_THEME, theme.id);
        } catch {
          // ignore
        }
        webSoundEngine.previewThemeChord(theme.id);
        triggerHaptic(10);
        return;
      }

      if (s.totalCoins < theme.cost) {
        triggerHaptic([10, 18, 10]);
        return;
      }

      s.totalCoins -= theme.cost;
      try {
        localStorage.setItem(KEY_COINS, String(s.totalCoins));
      } catch {
        // ignore
      }
      const nextUnlocked = unlockedThemes.includes(theme.id)
        ? unlockedThemes
        : [...unlockedThemes, theme.id];
      setUnlockedThemes(nextUnlocked);
      setEquippedThemeId(theme.id);
      s.themeId = theme.id;
      try {
        localStorage.setItem(KEY_UNLOCKED_THEMES, JSON.stringify(nextUnlocked));
        localStorage.setItem(KEY_EQUIPPED_THEME, theme.id);
      } catch {
        // ignore
      }
      webSoundEngine.previewThemeChord(theme.id);
      triggerHaptic([12, 20, 14]);
      syncHud();
    },
    [syncHud, triggerHaptic, unlockedThemes]
  );

  const handleShareCard = useCallback(async () => {
    const activeTheme = getThemeById(equippedThemeId);
    setShareFeedback('CREATING...');
    const result = await renderAndShareCard({
      score: hud.score,
      wave: hud.waveNumber,
      razorClose: hud.runNearMisses,
      gameMode: hud.gameMode,
      dailySeedDate: hud.dailySeedDate,
      peakLoop: hud.peakLoop,
      theme: activeTheme,
    });
    setShareFeedback(
      result === 'shared' ? 'SHARED' : result === 'downloaded' ? 'SAVED PNG' : 'UNAVAILABLE'
    );
    window.setTimeout(() => setShareFeedback(null), 2200);
  }, [
    equippedThemeId,
    hud.dailySeedDate,
    hud.gameMode,
    hud.peakLoop,
    hud.runNearMisses,
    hud.score,
    hud.waveNumber,
  ]);

  // Backgrounding audio hygiene: auto-pause active runs & suspend Web Audio on visibilitychange / pagehide
  useEffect(() => {
    const handleBackground = () => {
      const s = simRef.current;
      if (s.state === 'PLAYING') {
        s.state = 'PAUSED';
        s.isDrawing = false;
        s.lasso = [];
        s.lassoLengthPx = 0;
        syncHud();
      }
      webSoundEngine.suspend();
    };
    const handleVisibility = () => {
      if (document.hidden) {
        handleBackground();
      } else if (!mutedRef.current && !nativeAdActiveRef.current) {
        webSoundEngine.resume();
      }
    };
    document.addEventListener('visibilitychange', handleVisibility);
    window.addEventListener('pagehide', handleBackground);
    return () => {
      document.removeEventListener('visibilitychange', handleVisibility);
      window.removeEventListener('pagehide', handleBackground);
    };
  }, [syncHud]);

  const nodeColor = (type: NodeType): string => {
    switch (type) {
      case 'CYAN':
        return '#3CE2D8';
      case 'GOLD':
        return '#F5AD5C';
      case 'MAGENTA_PULSE':
        return '#B998F7';
      case 'PRISM':
        return '#E2F6FF';
      case 'RED_HAZARD':
        return '#DC475A';
    }
  };

  const comboTrailColor = (s: typeof simRef.current): string => {
    const skin = SKIN_OPTIONS.find((item) => item.id === s.equippedSkin);
    if (s.equippedSkin !== 'cyber_cyan' && skin) return skin.primary;
    if (s.isVip) return '#F5C469';
    return '#F5C469';
  };

  const computeVisualRadius = (type: NodeType, arenaWidth: number): number => {
    const cellW = Math.max(42, arenaWidth / 6);
    switch (type) {
      case 'CYAN':
        return Math.min(14.5, cellW * 0.24);
      case 'GOLD':
        return Math.min(15.2, cellW * 0.255);
      case 'MAGENTA_PULSE':
        return Math.min(15.5, cellW * 0.26);
      case 'PRISM':
        return Math.min(15.8, cellW * 0.265);
      case 'RED_HAZARD':
        return Math.min(14.2, cellW * 0.235);
    }
  };

  const computeHitRadius = (type: NodeType, visualRadius: number): number => {
    if (type === 'RED_HAZARD') return visualRadius;
    return Math.max(22, visualRadius * 1.65);
  };

  const isNodeCapturedByPolygon = (
    center: Vec2,
    hitRadius: number,
    polygon: Vec2[],
    edgeMagnetPx = 0
  ): boolean => {
    if (isPointInPolygon(center, polygon)) return true;
    const probe = hitRadius * 0.6;
    if (
      isPointInPolygon({ x: center.x + probe, y: center.y }, polygon) ||
      isPointInPolygon({ x: center.x - probe, y: center.y }, polygon) ||
      isPointInPolygon({ x: center.x, y: center.y + probe }, polygon) ||
      isPointInPolygon({ x: center.x, y: center.y - probe }, polygon)
    ) {
      return true;
    }
    if (edgeMagnetPx > 0 && polygon.length >= 3) {
      const maxSq = edgeMagnetPx * edgeMagnetPx;
      for (let i = 0; i < polygon.length; i++) {
        const a = polygon[i];
        const b = polygon[(i + 1) % polygon.length];
        if (pointToSegmentDistanceSq(center, a, b) <= maxSq) {
          return true;
        }
      }
    }
    return false;
  };

  const nextRand = (s: typeof simRef.current): number => {
    return s.gameMode === 'DAILY' && s.dailyRng ? s.dailyRng() : Math.random();
  };

  const spawnStandardOrBonus = (s: typeof simRef.current) => {
    const rnd = () => nextRand(s);
    const mx = s.width >= 260 ? 44 : 24;
    const top = s.height >= 420 ? 104 : 76;
    const bot = 44;
    const x = mx + rnd() * Math.max(40, s.width - mx * 2);
    const y = top + rnd() * Math.max(40, s.height - top - bot);
    const r = rnd();
    const prismCount = s.nodes.filter((n) => n.type === 'PRISM').length;
    const isZen = s.gameMode === 'ZEN';
    const maxPrisms = isZen ? 3 : 1;
    const prismChance = isZen ? 0.26 : 0.11;
    const canSpawnPrism = s.state === 'PLAYING' && prismCount < maxPrisms;
    const type: NodeType =
      canSpawnPrism && r < prismChance
        ? 'PRISM'
        : r < (isZen ? 0.44 : 0.19)
          ? 'MAGENTA_PULSE'
          : r < (isZen ? 0.68 : 0.39)
            ? 'GOLD'
            : 'CYAN';
    const isPrism = type === 'PRISM';
    const isTitleOrHome = s.state === 'TITLE' || s.state === 'HOME';
    const speed = isTitleOrHome
      ? 45 + rnd() * 20
      : isZen
        ? 50 + rnd() * 25
        : s.waveNumber >= 4
          ? 115 + rnd() * 35
          : s.waveType === 'PULSE' || s.waveNumber === 3
            ? 90 + rnd() * 35
            : s.waveType === 'POLARITY' || s.waveNumber === 2
              ? 80 + rnd() * 35
              : 65 + rnd() * 30;
    // Choose a lively non-axis diagonal direction so nothing stalls along walls
    const a = 0.28 + rnd() * 1.01 + Math.floor(rnd() * 4) * (Math.PI * 0.5);
    const vr = computeVisualRadius(type, s.width);
    const shouldPhase =
      !isZen &&
      !isPrism &&
      s.waveType === 'PULSE' &&
      s.nodes.filter((n) => n.isPhaseNode).length < 4 &&
      rnd() < 0.45;
    s.nodes.push({
      id: s.nextId++,
      pos: { x, y },
      vel: { x: Math.cos(a) * speed, y: Math.sin(a) * speed },
      type,
      radius: vr,
      hitRadius: computeHitRadius(type, vr),
      phase: rnd() * 6.28,
      rotation: isPrism ? rnd() * 360 : 0,
      spawnGrace: 0.65,
      telegraphTimer: 0,
      pulseActiveTimer: 0,
      pulseCooldown: 3.5,
      outerRing: isPrism || isZen ? undefined : pickContrastingOuterRing(type, rnd),
      outerRingAlpha: !isPrism && !isZen && s.waveType === 'POLARITY' ? 0.1 : 0,
      isPhaseNode: shouldPhase,
      phaseArmed: false,
      phaseTimer: PHASE_STATE_SEC,
      phaseTickTimer: 0.6,
    });
  };

  const spawnHazard = (s: typeof simRef.current) => {
    if (s.gameMode === 'ZEN') return;
    const rnd = () => nextRand(s);
    const mx = s.width >= 260 ? 44 : 24;
    const top = s.height >= 420 ? 104 : 76;
    const bot = 44;
    const minSpacing = s.waveNumber <= 2 ? Math.max(84, s.width * 0.24) : Math.max(54, s.width * 0.16);
    const minSpacingSq = minSpacing * minSpacing;
    let x = mx + rnd() * Math.max(40, s.width - mx * 2);
    let y = top + rnd() * Math.max(40, s.height - top - bot);
    for (let attempt = 0; attempt < 8; attempt++) {
      const cx = mx + rnd() * Math.max(40, s.width - mx * 2);
      const cy = top + rnd() * Math.max(40, s.height - top - bot);
      const tooClose = s.nodes.some(
        (n) => n.type === 'RED_HAZARD' && (n.pos.x - cx) ** 2 + (n.pos.y - cy) ** 2 < minSpacingSq
      );
      x = cx;
      y = cy;
      if (!tooClose) break;
    }
    const speed = s.state === 'HOME' ? 45 + rnd() * 20 : 55 + rnd() * 25;
    const a = 0.35 + rnd() * 0.78 + Math.floor(rnd() * 4) * (Math.PI * 0.5);
    const vr = computeVisualRadius('RED_HAZARD', s.width);
    s.nodes.push({
      id: s.nextId++,
      pos: { x, y },
      vel: { x: Math.cos(a) * speed, y: Math.sin(a) * speed },
      type: 'RED_HAZARD',
      radius: vr,
      hitRadius: computeHitRadius('RED_HAZARD', vr),
      phase: rnd() * 6.28,
      rotation: 0,
      spawnGrace: 0.65,
      telegraphTimer: 0,
      pulseActiveTimer: 0,
      pulseCooldown: 3.5 + rnd() * 3.0,
    });
  };

  const emitRipples = (
    s: typeof simRef.current,
    x: number,
    y: number,
    rings: number,
    maxRadius: number,
    alpha: number,
    color = '#E2E8F0'
  ) => {
    for (let i = 0; i < rings; i++) {
      const life = 0.85 + i * 0.18;
      s.ripples.push({
        x,
        y,
        radius: 6 + i * 4,
        maxRadius: maxRadius + i * 34,
        delay: i * 0.11,
        life,
        maxLife: life,
        alpha: alpha * Math.pow(0.76, i),
        color,
      });
    }
  };

  const spawnBurst = (
    s: typeof simRef.current,
    x: number,
    y: number,
    color: string,
    count: number,
    glassShatter = false
  ) => {
    for (let i = 0; i < count; i++) {
      const a = Math.random() * Math.PI * 2;
      const isShard = glassShatter && i % 3 !== 0;
      const sp = isShard ? 52 + Math.random() * 145 : 42 + Math.random() * 115;
      const life = isShard ? 0.36 + Math.random() * 0.38 : 0.26 + Math.random() * 0.32;
      s.particles.push({
        x,
        y,
        vx: Math.cos(a) * sp,
        vy: Math.sin(a) * sp,
        radius: isShard ? 3.2 + Math.random() * 3.8 : 1.6 + Math.random() * 2.2,
        color: isShard && i % 2 === 0 ? '#F8FAFC' : color,
        life,
        maxLife: life,
        shard: isShard,
        angle: Math.random() * Math.PI * 2,
        spin: (Math.random() - 0.5) * 9.5,
        aspect: 0.45 + Math.random() * 0.38,
      });
    }
  };

  const convertHazardsToGold = (s: typeof simRef.current, label: string) => {
    for (const n of s.nodes) {
      if (n.type === 'RED_HAZARD') {
        n.type = 'GOLD';
        n.radius = computeVisualRadius('GOLD', s.width);
        n.hitRadius = computeHitRadius('GOLD', n.radius);
        spawnBurst(s, n.pos.x, n.pos.y, '#FFB800', 14);
      }
    }
    s.callouts.push({
      text: label,
      x: s.width * 0.5,
      y: s.height * 0.34,
      vy: -30,
      color: '#FFB800',
      life: 1.35,
      maxLife: 1.35,
      scale: 1.35,
    });
  };

  const initTitleShowcase = useCallback(() => {
    const s = simRef.current;
    s.state = 'TITLE';
    s.tutorialActive = false;
    s.tutorialAlpha = 0;
    s.isDrawing = false;
    s.lasso = [];
    s.nodes = [];
    s.particles = [];
    s.ripples = [];
    s.implosions = [];
    s.flashes = [];
    s.shockwaves = [];
    s.zaps = [];
    s.callouts = [];
    s.recentLobe = null;
    s.grazedIds.clear();
    s.grazedHazards.clear();
    s.lassoLengthPx = 0;
    s.overload = 0;
    s.fever = 0;
    s.feverTime = 0;
    s.combo = 1;
    s.loopStreak = 0;
    webSoundEngine.stopDrawHum();
    s.adBreakPhase = 'NONE';
    s.adWarningRemaining = 0;
    s.adPreCountdown = 0;
    for (let i = 0; i < 9; i++) {
      spawnStandardOrBonus(s);
      const n = s.nodes[s.nodes.length - 1];
      if (n) {
        const tSpd = 45 + Math.random() * 20;
        const tAng = 0.28 + Math.random() * 1.01 + Math.floor(Math.random() * 4) * (Math.PI * 0.5);
        n.pos.x = 44 + Math.random() * Math.max(40, s.width - 88);
        n.pos.y = 104 + Math.random() * Math.max(60, s.height - 230);
        n.vel.x = Math.cos(tAng) * tSpd;
        n.vel.y = Math.sin(tAng) * tSpd;
        n.spawnGrace = 0;
      }
    }
    setSettingsOpen(false);
    setTitleTransitioning(false);
    setHomeEntered(false);
    syncHud();
  }, [syncHud]);

  const initHomeShowcase = useCallback(() => {
    const s = simRef.current;
    s.state = 'HOME';
    s.tutorialActive = false;
    s.tutorialAlpha = 0;
    s.isDrawing = false;
    s.lasso = [];
    s.nodes = [];
    s.particles = [];
    s.ripples = [];
    s.implosions = [];
    s.flashes = [];
    s.shockwaves = [];
    s.zaps = [];
    s.callouts = [];
    s.recentLobe = null;
    s.grazedIds.clear();
    s.grazedHazards.clear();
    s.lassoLengthPx = 0;
    s.overload = 0;
    s.fever = 0;
    s.feverTime = 0;
    s.combo = 1;
    s.loopStreak = 0;
    webSoundEngine.stopDrawHum();
    s.adBreakPhase = 'NONE';
    s.adWarningRemaining = 0;
    s.adPreCountdown = 0;
    if (s.activeGameplaySec > SCHEDULED_AD_INTERVAL_SEC) {
      s.activeGameplaySec = SCHEDULED_AD_INTERVAL_SEC;
    }
    for (let i = 0; i < 6; i++) spawnStandardOrBonus(s);
    for (let i = 0; i < 2; i++) spawnHazard(s);
    const safeL = Math.max(38, s.width * 0.11);
    const safeR = Math.min(s.width - 38, s.width * 0.89);
    const safeT = Math.max(76, s.height * 0.13);
    const maxY = Math.max(safeT + 20, s.height - 56);
    s.nodes.forEach((n, idx) => {
      if (idx % 3 === 0) {
        n.pos.x = Math.max(16, safeL * 0.5);
        n.pos.y = Math.min(n.pos.y, maxY);
      } else if (idx % 3 === 1) {
        n.pos.y = Math.max(38, safeT * 0.56);
      } else {
        n.pos.x = Math.min(s.width - 16, s.width - (s.width - safeR) * 0.5);
        n.pos.y = Math.min(n.pos.y, maxY);
      }
    });
    setHomeEntered(true);
    syncHud();
  }, [syncHud]);

  const handleEnterHubFromTitle = useCallback(() => {
    const s = simRef.current;
    if (s.state !== 'TITLE') return;
    webSoundEngine.playStartWhoosh();
    s.state = 'HOME';
    for (let i = 0; i < 2; i++) spawnHazard(s);
    const safeL = Math.max(38, s.width * 0.11);
    const safeR = Math.min(s.width - 38, s.width * 0.89);
    const safeT = Math.max(76, s.height * 0.13);
    const maxY = Math.max(safeT + 20, s.height - 56);
    s.nodes.forEach((n, idx) => {
      if (idx % 3 === 0) {
        n.pos.x = Math.max(16, safeL * 0.5);
        n.pos.y = Math.min(n.pos.y, maxY);
      } else if (idx % 3 === 1) {
        n.pos.y = Math.max(38, safeT * 0.56);
      } else {
        n.pos.x = Math.min(s.width - 16, s.width - (s.width - safeR) * 0.5);
        n.pos.y = Math.min(n.pos.y, maxY);
      }
    });
    setHomeEntered(false);
    syncHud();
    window.requestAnimationFrame(() => setHomeEntered(true));
  }, [syncHud]);

  const startNewRun = useCallback(
    (forceTutorial = false, modeOverride?: GameMode) => {
      const s = simRef.current;
      const requestedMode: GameMode = modeOverride ?? selectedMode;
      const activeMode: GameMode = requestedMode === 'ZEN' && s.bestWave < 3 ? 'ENDLESS' : requestedMode;
      s.gameMode = activeMode;
      setSelectedMode(activeMode);

      s.state = 'PLAYING';
      // Guardrail: ensure stale ad states can never block instant PLAY AGAIN restarts
      pendingRewardSourceRef.current = 'NONE';
      nativeAdActiveRef.current = false;
      setNativeAdActive(false);
      setRewardedAdModal({ open: false, source: 'NONE' });
      setShopOpen(false);
      setDailyStreakModalOpen(false);
      setSettingsOpen(false);
      setTitleTransitioning(false);
      webSoundEngine.enabled = !mutedRef.current;
      s.gameOverReason = '';
      if (activeMode === 'DAILY') {
        const todayKey = getTodayDateKey();
        s.dailySeedDate = todayKey;
        s.dailyRng = createMulberry32(hashDateSeed(todayKey));
        s.dailyRemaining = DAILY_DURATION_SEC;
        s.dailyBest = loadDailyBest(todayKey);
        s.runBeatDailyBest = false;
        s.dailyPenaltyCount = 0;
      } else {
        s.dailyRng = null;
        s.dailyRemaining = DAILY_DURATION_SEC;
        s.runBeatDailyBest = false;
        s.dailyPenaltyCount = 0;
      }
      s.prevHighScoreAtRunStart = activeMode === 'DAILY' ? s.dailyBest : s.highScore;
      s.runBeatHighScore = false;
      s.peakLoop = null;
      s.runNearMisses = 0;
      s.runPolaritySyncs = 0;
      s.secondWindUsedThisRun = false;
      s.coinsDoubledThisRun = false;
      s.score = 0;
      s.lastScoreGain = 0;
      s.lastScoreGainTimer = 0;
      s.runCoins = 0;
      s.runSurvivalSec = 0;
      s.lastMissionSurvivalSec = 0;
      s.combo = 1;
      s.loopStreak = 0;
      s.comboTimer = 0;
      // Consume stackable Store Boosts & grant VIP Free Aegis Shield on Endless start
      const latestBoosts = loadStoreBoosts();
      let consumedAegis = false;
      let consumedOverdrive = false;
      let startingShields = activeMode === 'ENDLESS' && s.upgrades.shield_matrix > 0 ? 1 : 0;
      if (activeMode === 'ENDLESS' && s.isVip) {
        startingShields += 1;
      }
      if (activeMode !== 'ZEN' && latestBoosts.aegisShield > 0) {
        latestBoosts.aegisShield -= 1;
        startingShields += 1;
        consumedAegis = true;
      }
      if (activeMode === 'ENDLESS' && latestBoosts.overdriveStart > 0) {
        latestBoosts.overdriveStart -= 1;
        consumedOverdrive = true;
      }
      if (consumedAegis || consumedOverdrive) {
        saveStoreBoosts(latestBoosts);
        setStoreBoosts({ ...latestBoosts });
      }
      s.shieldCharges = startingShields;
      s.reviveUsedThisRun = false;
      s.reviveInvuln = 0;
      s.reviveCountdown = 5;
      s.overload = 0;
      s.fever = 0;
      s.feverTime = 0;
      if (consumedOverdrive) {
        s.waveNumber = 2;
        s.waveType = 'POLARITY';
        s.cycleElapsed = WAVE_DURATION_SEC;
        s.waveRemaining = WAVE_DURATION_SEC;
        s.combo = 2;
        s.loopStreak = 2;
        s.comboTimer = 6.0;
      } else {
        s.waveNumber = 1;
        s.waveType = 'FLOW';
        s.cycleElapsed = 0;
        s.waveRemaining = WAVE_DURATION_SEC;
      }
      s.syncChain = 0;
      s.polarityShift = consumedOverdrive ? 1 : 0;
      s.pulseShift = 0;
      s.hitStop = 0;
      s.shakeAmp = 0;
      s.lasso = [];
      s.nodes = [];
      s.particles = [];
      s.ripples = [];
      s.implosions = [];
      s.flashes = [];
      s.shockwaves = [];
      s.zaps = [];
      s.callouts = [];
      s.recentLobe = null;
      s.grazedIds.clear();
      s.grazedHazards.clear();
      s.lassoLengthPx = 0;
      s.isDrawing = false;
      webSoundEngine.stopDrawHum();
      s.adBreakPhase = 'NONE';
      s.adWarningRemaining = 0;
      s.adPreCountdown = 0;
      if (s.activeGameplaySec > SCHEDULED_AD_INTERVAL_SEC) {
        s.activeGameplaySec = SCHEDULED_AD_INTERVAL_SEC;
      }
      s.nodeTimer = 0.25;
      s.hazardTimer = 0.85;
      s.runCount += 1;
      localStorage.setItem(KEY_RUNS, String(s.runCount));

      const shouldTutorial = activeMode === 'ENDLESS' && (forceTutorial || !s.hasSeenTutorial);
      s.tutorialActive = shouldTutorial;
      s.tutorialAlpha = shouldTutorial ? 1 : 0;

      if (activeMode === 'ZEN') {
        for (let i = 0; i < 8; i++) spawnStandardOrBonus(s);
      } else if (shouldTutorial) {
        const cx = s.width * 0.5;
        const cy = s.height * 0.54;
        const cellW = s.width / 6;
        s.tutorialCenter = { x: cx, y: cy };
        s.tutorialRadius = Math.max(70, cellW * 1.35);
        const cyanR = computeVisualRadius('CYAN', s.width);
        const goldR = computeVisualRadius('GOLD', s.width);
        const hazardR = computeVisualRadius('RED_HAZARD', s.width);

        s.nodes.push({
          id: s.nextId++,
          pos: { x: cx - cellW * 0.52, y: cy - cellW * 0.14 },
          vel: { x: 68, y: 26 },
          type: 'CYAN',
          radius: cyanR,
          hitRadius: computeHitRadius('CYAN', cyanR),
          phase: 0.2,
          rotation: 0,
          spawnGrace: 0,
          telegraphTimer: 0,
          pulseActiveTimer: 0,
          pulseCooldown: 3.5,
        });
        s.nodes.push({
          id: s.nextId++,
          pos: { x: cx + cellW * 0.52, y: cy + cellW * 0.14 },
          vel: { x: -68, y: -26 },
          type: 'GOLD',
          radius: goldR,
          hitRadius: computeHitRadius('GOLD', goldR),
          phase: 1.8,
          rotation: 0,
          spawnGrace: 0,
          telegraphTimer: 0,
          pulseActiveTimer: 0,
          pulseCooldown: 3.5,
        });
        for (let i = 0; i < 4; i++) spawnStandardOrBonus(s);
        s.nodes.push({
          id: s.nextId++,
          pos: { x: Math.max(48, cx - cellW * 1.9), y: Math.max(108, cy - cellW * 2.1) },
          vel: { x: 52, y: 38 },
          type: 'RED_HAZARD',
          radius: hazardR,
          hitRadius: computeHitRadius('RED_HAZARD', hazardR),
          phase: 0.5,
          rotation: 0,
          spawnGrace: 0,
          telegraphTimer: 0,
          pulseActiveTimer: 0,
          pulseCooldown: 3.5,
        });
        s.nodes.push({
          id: s.nextId++,
          pos: { x: Math.min(s.width - 48, cx + cellW * 1.9), y: Math.min(s.height - 64, cy + cellW * 2.1) },
          vel: { x: -50, y: -38 },
          type: 'RED_HAZARD',
          radius: hazardR,
          hitRadius: computeHitRadius('RED_HAZARD', hazardR),
          phase: 2.4,
          rotation: 0,
          spawnGrace: 0,
          telegraphTimer: 0,
          pulseActiveTimer: 0,
          pulseCooldown: 3.5,
        });
      } else {
        for (let i = 0; i < 6; i++) spawnStandardOrBonus(s);
        for (let i = 0; i < 2; i++) spawnHazard(s);
      }
      if (consumedOverdrive) {
        const polarityCandidates = s.nodes.filter((n) => n.type !== 'RED_HAZARD' && n.type !== 'PRISM');
        for (const n of polarityCandidates) {
          n.isPhaseNode = false;
          n.phaseArmed = false;
          n.outerRing = pickContrastingOuterRing(n.type);
          n.outerRingAlpha = 1;
        }
        s.callouts.push({
          text: 'OVERDRIVE • WAVE 02 • x2',
          x: s.width * 0.5,
          y: s.height * 0.34,
          vy: -22,
          color: '#F5C469',
          life: 1.5,
          maxLife: 1.5,
          scale: 1.06,
        });
      } else if (startingShields > 0 && activeMode !== 'ZEN') {
        s.callouts.push({
          text: startingShields > 1 ? `AEGIS SHIELD ×${startingShields}` : 'AEGIS SHIELD ACTIVE',
          x: s.width * 0.5,
          y: s.height * 0.34,
          vy: -22,
          color: '#6EE7F5',
          life: 1.35,
          maxLife: 1.35,
          scale: 1.0,
        });
      }
      postRunInterstitialReadyRef.current = false;
      syncHud();
    },
    [selectedMode, syncHud]
  );

  const bankAndExitZen = useCallback(() => {
    const s = simRef.current;
    if (s.runCoins > 0) {
      s.totalCoins += s.runCoins;
      localStorage.setItem(KEY_COINS, String(s.totalCoins));
      s.runCoins = 0;
    }
    initTitleShowcase();
  }, [initTitleShowcase]);

  const finalizeGameOver = useCallback(
    (s: typeof simRef.current, reason: string) => {
      s.state = 'GAME_OVER';
      s.gameOverReason = reason;
      s.isDrawing = false;
      s.lasso = [];
      s.lassoLengthPx = 0;
      s.grazedIds.clear();
      s.grazedHazards.clear();
      webSoundEngine.stopDrawHum();
      s.adBreakPhase = 'NONE';
      s.adWarningRemaining = 0;
      s.adPreCountdown = 0;
      if (s.activeGameplaySec > SCHEDULED_AD_INTERVAL_SEC) {
        s.activeGameplaySec = SCHEDULED_AD_INTERVAL_SEC;
      }
      if (s.runCoins > 0) {
        s.totalCoins += s.runCoins;
      }
      if (s.gameMode === 'DAILY') {
        if (s.score > s.dailyBest && s.score > 0) {
          s.dailyBest = s.score;
          s.runBeatDailyBest = true;
          saveDailyBest(s.dailySeedDate, s.dailyBest);
        }
      } else if (s.gameMode === 'ENDLESS') {
        if (s.score > s.prevHighScoreAtRunStart && s.score > 0) {
          s.runBeatHighScore = true;
        }
        if (s.score > s.highScore) {
          s.highScore = s.score;
        }
        localStorage.setItem(KEY_HIGH, String(s.highScore));
        if (s.waveNumber > s.bestWave) {
          s.bestWave = s.waveNumber;
          setBestWave(s.bestWave);
          localStorage.setItem(KEY_BEST_WAVE, String(s.bestWave));
        }
      }
      localStorage.setItem(KEY_COINS, String(s.totalCoins));
      // Smart interstitial counter: ONLY completed runs, NEVER Zen, NEVER while 24H VIP is active
      if (s.gameMode !== 'ZEN' && !s.isVip) {
        const nextCompleted = loadCompletedRunsCount() + 1;
        try {
          localStorage.setItem(KEY_COMPLETED_RUNS, String(nextCompleted));
        } catch {
          // ignore
        }
        postRunInterstitialReadyRef.current =
          nextCompleted > 0 && nextCompleted % INTERSTITIAL_RUN_INTERVAL === 0;
      } else {
        postRunInterstitialReadyRef.current = false;
      }
      advanceMissions('COMPLETE_RUNS', 1, false);
      syncHud();
    },
    [advanceMissions, syncHud]
  );

  const handleDefeatBreach = useCallback(
    (s: typeof simRef.current, reason: string, hitPos: Vec2) => {
      s.isDrawing = false;
      s.lasso = [];
      s.grazedIds.clear();
      s.shakeAmp = 18;
      s.pendingBreachReason = reason;
      s.breachPoint = { x: hitPos.x, y: hitPos.y };
      webSoundEngine.playGameOverThud();
      triggerHaptic([30, 40, 60]);
      finalizeGameOver(s, reason);
    },
    [finalizeGameOver, triggerHaptic]
  );

  const handleAcceptRevive = useCallback(async () => {
    const s = simRef.current;
    if (s.state !== 'REVIVE_PROMPT' || s.reviveUsedThisRun) return;
    if (isNativePlatform()) {
      const granted = await requestNativeRewardedAd('REVIVE', () =>
        showHudNotice('Ad not ready — try again')
      );
      if (!granted || s.state !== 'REVIVE_PROMPT' || s.reviveUsedThisRun) return;
    }
    s.reviveUsedThisRun = true;
    s.state = 'PLAYING';
    s.reviveInvuln = 3.0;
    s.overload = Math.min(s.overload, 0.3);
    s.lasso = [];
    s.isDrawing = false;
    s.grazedIds.clear();

    const blastCenter = s.breachPoint;
    const blastRadius = Math.max(s.width * 0.65, 220);
    const blastSq = blastRadius * blastRadius;
    for (let i = s.nodes.length - 1; i >= 0; i--) {
      const n = s.nodes[i];
      if (
        n.type === 'RED_HAZARD' &&
        (n.pos.x - blastCenter.x) ** 2 + (n.pos.y - blastCenter.y) ** 2 <= blastSq
      ) {
        spawnBurst(s, n.pos.x, n.pos.y, '#00F0FF', 16);
        s.nodes.splice(i, 1);
      }
    }
    s.shockwaves.push({
      x: blastCenter.x,
      y: blastCenter.y,
      radius: 12,
      maxRadius: blastRadius,
      color: '#00F0FF',
      life: 0.55,
      maxLife: 0.55,
    });
    s.callouts.push({
      text: 'SHIELD ACTIVE · 3s',
      x: s.width * 0.5,
      y: s.height * 0.36,
      vy: -30,
      color: '#00F0FF',
      life: 1.2,
      maxLife: 1.2,
      scale: 1.25,
    });
    webSoundEngine.playFeverFanfare();
    syncHud();
  }, [requestNativeRewardedAd, showHudNotice, syncHud]);

  const handleDeclineRevive = useCallback(() => {
    const s = simRef.current;
    if (s.state !== 'REVIVE_PROMPT') return;
    finalizeGameOver(s, s.pendingBreachReason);
  }, [finalizeGameOver]);

  useEffect(() => {
    initTitleShowcase();
  }, [initTitleShowcase]);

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
      const dpr = Math.min(window.devicePixelRatio || 1, 3);
      const w = Math.max(300, Math.floor(rect.width));
      const h = Math.max(480, Math.floor(rect.height));
      canvas.width = Math.round(w * dpr);
      canvas.height = Math.round(h * dpr);
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      simRef.current.width = w;
      simRef.current.height = h;
      for (const n of simRef.current.nodes) {
        const vr = computeVisualRadius(n.type, w);
        n.radius = vr;
        n.hitRadius = computeHitRadius(n.type, vr);
      }
    };

    handleResize();
    window.addEventListener('resize', handleResize);

    const addFever = (s: typeof simRef.current, baseDelta: number) => {
      if (s.feverTime > 0) return;
      const feverMult = 1 + s.upgrades.fever_magnet * 0.12;
      const vipMult = s.isVip ? 2 : 1;
      s.fever = Math.min(1, s.fever + baseDelta * feverMult * vipMult);
      if (s.fever >= 1) {
        s.feverTime = 8;
        convertHazardsToGold(s, 'FEVER MODE · 8s');
        webSoundEngine.playFeverFanfare();
      }
    };

    const shatterActiveLasso = (s: typeof simRef.current, hitPos: Vec2) => {
      // Emit delicate glass-shatter shards along the active lasso path
      const stride = Math.max(1, Math.floor(s.lasso.length / 10));
      for (let i = 0; i < s.lasso.length; i += stride) {
        const pt = s.lasso[i];
        spawnBurst(s, pt.x, pt.y, i % 2 === 0 ? '#DC475A' : '#F8FAFC', 4, true);
      }
      spawnBurst(s, hitPos.x, hitPos.y, '#DC475A', 16, true);
      emitRipples(s, hitPos.x, hitPos.y, 2, 86, 0.28, '#DC475A');
      s.shakeAmp = 9.5;
      s.combo = 1;
      s.loopStreak = 0;
      s.syncChain = 0;
      s.comboTimer = 0;
      s.isDrawing = false;
      s.lasso = [];
      s.lassoLengthPx = 0;
      s.grazedIds.clear();
      s.grazedHazards.clear();
      webSoundEngine.playLassoShatterThud();
      const isDaily = s.gameMode === 'DAILY';
      if (isDaily) {
        s.dailyPenaltyCount += 1;
        s.dailyRemaining = Math.max(0, s.dailyRemaining - DAILY_HAZARD_PENALTY_SEC);
      }
      s.callouts.push({
        text: isDaily ? 'SHATTERED • -5.0s' : 'SHATTERED',
        x: hitPos.x,
        y: hitPos.y - 20,
        vy: -34,
        color: '#F26D7D',
        life: 0.9,
        maxLife: 0.9,
        scale: isDaily ? 1.04 : 0.96,
      });
      if (isDaily && s.dailyRemaining <= 0) {
        finalizeGameOver(s, 'TIME UP');
        return;
      }
      syncHud();
    };

    const checkSegment = (s: typeof simRef.current, a: Vec2, b: Vec2): boolean => {
      if (s.lassoLengthPx <= 14) return false;
      const streakMult = Math.min(5, Math.max(1, s.loopStreak));
      for (const n of s.nodes) {
        const isArmedPhase = Boolean(n.isPhaseNode && n.phaseArmed);
        if ((n.type !== 'RED_HAZARD' && !isArmedPhase) || n.spawnGrace > 0) continue;
        const dSq = pointToSegmentDistanceSq(n.pos, a, b);
        const pulseMult = !isArmedPhase && n.pulseActiveTimer > 0 ? 1.55 : 1;
        const lethalRadius = n.radius * pulseMult + 2.5;
        if (dSq <= lethalRadius * lethalRadius) {
          if (s.reviveInvuln > 0) {
            if (!s.grazedIds.has(n.id)) {
              s.grazedIds.add(n.id);
              spawnBurst(s, n.pos.x, n.pos.y, '#00F0FF', 10);
            }
            continue;
          }
          if (s.shieldCharges > 0) {
            s.shieldCharges -= 1;
            n.type = 'GOLD';
            n.radius = computeVisualRadius('GOLD', s.width);
            n.hitRadius = computeHitRadius('GOLD', n.radius);
            n.telegraphTimer = 0;
            n.pulseActiveTimer = 0;
            n.nearMissGlow = 0;
            s.shockwaves.push({
              x: n.pos.x,
              y: n.pos.y,
              radius: 8,
              maxRadius: 110,
              color: '#00F0FF',
              life: 0.35,
              maxLife: 0.35,
            });
            spawnBurst(s, n.pos.x, n.pos.y, '#00F0FF', 22, true);
            s.callouts.push({
              text: 'SHIELD DEFLECT!',
              x: n.pos.x,
              y: n.pos.y - 18,
              vy: -42,
              color: '#00F0FF',
              life: 1.0,
              maxLife: 1.0,
              scale: 1.15,
            });
            webSoundEngine.playPopChime(streakMult, 2, true);
            syncHud();
            return false;
          }

          n.nearMissGlow = 1;
          shatterActiveLasso(s, n.pos);
          return true;
        }
        // Tight near-miss warning zone: 15px to 45px outside hazard collision radius
        const nearInner = lethalRadius + 15;
        const nearOuter = lethalRadius + 45;
        if (dSq >= nearInner * nearInner && dSq <= nearOuter * nearOuter) {
          n.nearMissGlow = 1;
          if (!s.grazedIds.has(n.id)) {
            s.grazedIds.add(n.id);
            s.grazedHazards.set(n.id, { x: n.pos.x, y: n.pos.y });
            webSoundEngine.playNearMissTick(streakMult);
          } else {
            s.grazedHazards.set(n.id, { x: n.pos.x, y: n.pos.y });
          }
        }
      }
      return false;
    };

    const stepNodes = (
      s: typeof simRef.current,
      dt: number,
      speedScale: number,
      freezeHazards: boolean,
      isHomeShowcase: boolean
    ) => {
      // Soft arena boundaries: keep nodes at least 44px from edges and safely below the top HUD
      const mx = s.width >= 260 ? 44 : 24;
      const top = s.height >= 420 ? 104 : 76;
      const bot = isHomeShowcase && s.state === 'HOME' ? 68 : 44;
      const minX = mx;
      const maxX = Math.max(minX + 20, s.width - mx);
      const minY = top;
      const maxY = Math.max(minY + 20, s.height - bot);
      const centerX = s.width * 0.5;
      const centerY = (minY + maxY) * 0.5;
      const trailTip = !isHomeShowcase && s.isDrawing && s.lasso.length > 0 ? s.lasso[s.lasso.length - 1] : null;

      const clampVelocity = (vel: Vec2, minSpd: number, maxSpd: number, phase: number) => {
        let spd = Math.hypot(vel.x, vel.y);
        if (spd < 1e-3 || !Number.isFinite(spd)) {
          const ang = phase + s.timeSec * 0.7;
          const reset = (minSpd + maxSpd) * 0.5;
          vel.x = Math.cos(ang) * reset;
          vel.y = Math.sin(ang) * reset;
          return;
        }
        if (spd < minSpd) {
          vel.x = (vel.x / spd) * minSpd;
          vel.y = (vel.y / spd) * minSpd;
        } else if (spd > maxSpd) {
          vel.x = (vel.x / spd) * maxSpd;
          vel.y = (vel.y / spd) * maxSpd;
        }
      };

      const rotateVelocity = (vel: Vec2, rad: number) => {
        if (rad === 0) return;
        const c = Math.cos(rad);
        const sn = Math.sin(rad);
        const nvx = vel.x * c - vel.y * sn;
        const nvy = vel.x * sn + vel.y * c;
        vel.x = nvx;
        vel.y = nvy;
      };

      for (const n of s.nodes) {
        if (n.spawnGrace > 0) n.spawnGrace = Math.max(0, n.spawnGrace - dt);
        if (n.nearMissGlow && n.nearMissGlow > 0) {
          n.nearMissGlow = Math.max(0, n.nearMissGlow - dt * 2.4);
        }
        // Smoothly transition Polarity outer halo ring opacity (Prism orbs & Zen mode stay ring-free)
        if (n.type !== 'RED_HAZARD' && n.type !== 'PRISM' && !n.isPhaseNode) {
          const targetAlpha = s.gameMode !== 'ZEN' && s.waveType === 'POLARITY' ? 1 : 0;
          const curAlpha = n.outerRingAlpha ?? 0;
          if (Math.abs(targetAlpha - curAlpha) > 0.005) {
            n.outerRingAlpha = curAlpha + (targetAlpha - curAlpha) * Math.min(1, dt * 4.2);
          } else {
            n.outerRingAlpha = targetAlpha;
          }
        }
        // Rhythmically cycle Pulse Wave Phase Nodes on a 2.5s interval (disabled in Zen mode)
        if (
          !isHomeShowcase &&
          s.state === 'PLAYING' &&
          s.gameMode !== 'ZEN' &&
          n.isPhaseNode &&
          n.type !== 'RED_HAZARD' &&
          n.type !== 'PRISM'
        ) {
          n.phaseTimer = (n.phaseTimer ?? PHASE_STATE_SEC) - dt;
          if (n.phaseTimer <= 0) {
            n.phaseArmed = !n.phaseArmed;
            n.phaseTimer = PHASE_STATE_SEC;
            n.phaseTickTimer = 0.05;
          }
          if (n.phaseArmed) {
            n.phaseTickTimer = (n.phaseTickTimer ?? 0.5) - dt;
            if (n.phaseTickTimer <= 0) {
              n.phaseTickTimer = 0.62;
              webSoundEngine.playPulseTick();
            }
          }
        }
        if (freezeHazards && n.type === 'RED_HAZARD') continue;

        if (!isHomeShowcase && n.type === 'RED_HAZARD') {
          n.rotation = (n.rotation + 82 * dt) % 360;

          // Keep crimson hazards drifting steadily at 55-80 px/s in Wave 01, gently scaling upward later
          const waveHazardBoost = Math.min(15, (s.waveNumber - 1) * 4);
          const hMin = 55 + waveHazardBoost;
          const hMax = 80 + waveHazardBoost;
          clampVelocity(n.vel, hMin, hMax, n.phase);

          const turnRad =
            (Math.sin(s.timeSec * 1.15 + n.phase) + 0.35 * Math.cos(s.timeSec * 2.1 + n.phase * 1.4)) *
            (s.waveNumber <= 1 ? 0.32 : 0.48) *
            dt;
          rotateVelocity(n.vel, turnRad);

          let surgeMult = 1.0;
          if (s.waveNumber >= 4) {
            if (n.telegraphTimer > 0) {
              n.telegraphTimer -= dt;
              if (n.telegraphTimer <= 0) {
                n.telegraphTimer = 0;
                n.pulseActiveTimer = 1.0;
              }
            } else if (n.pulseActiveTimer > 0) {
              n.pulseActiveTimer = Math.max(0, n.pulseActiveTimer - dt);
            } else {
              n.pulseCooldown -= dt;
              if (n.pulseCooldown <= 0) {
                n.telegraphTimer = 0.9;
                n.pulseCooldown = 3.2 + Math.random() * 2.0;
              }
            }

            // Very soft drift toward active trail so players can still comfortably graze
            if (trailTip && n.spawnGrace <= 0) {
              const dx = trailTip.x - n.pos.x;
              const dy = trailTip.y - n.pos.y;
              const dist = Math.hypot(dx, dy);
              if (dist >= 36 && dist <= 165) {
                const pull = 7.0;
                n.vel.x += (dx / dist) * pull * dt;
                n.vel.y += (dy / dist) * pull * dt;
              }
            }

            surgeMult = 1 + 0.05 * Math.sin(s.timeSec * 2.6 + n.phase);
          }

          clampVelocity(n.vel, hMin, hMax, n.phase);
          n.pos.x += n.vel.x * dt * surgeMult;
          n.pos.y += n.vel.y * dt * surgeMult;
        } else if (isHomeShowcase) {
          // Live Title / Home showcase: smooth ambient drift at 45-65 px/s with gentle meandering curl
          const curl = Math.sin(s.timeSec * 0.72 + n.phase) * 0.42 * dt;
          rotateVelocity(n.vel, curl);
          clampVelocity(n.vel, 45, 65, n.phase);
          n.pos.x += n.vel.x * dt * speedScale;
          n.pos.y += n.vel.y * dt * speedScale;
          n.rotation = (n.rotation + 44 * dt) % 360;
        } else if (s.gameMode === 'ZEN') {
          // Unwind (Zen Mode): calm, continuous currents at 50-75 px/s with extra Prisms and zero hazards
          const curl =
            (Math.sin(s.timeSec * 0.68 + n.phase) + 0.35 * Math.cos(s.timeSec * 0.42 + n.phase * 1.5)) *
            0.38 *
            dt;
          rotateVelocity(n.vel, curl);
          clampVelocity(n.vel, 50, 75, n.phase);
          n.pos.x += n.vel.x * dt;
          n.pos.y += n.vel.y * dt;
          n.rotation = (n.rotation + (n.type === 'PRISM' ? 40 : 28) * dt) % 360;
        } else if (s.waveNumber >= 4) {
          // Wave 04+ (Tidal Overdrive): 115-150 px/s with gentle orbital swirls around arena center
          const rx = n.pos.x - centerX;
          const ry = n.pos.y - centerY;
          const rDist = Math.max(24, Math.hypot(rx, ry));
          const swirlSign = n.phase > Math.PI ? 1 : -1;
          // Tangential orbital swirl + mild radial pull so orbs curve smoothly around the arena
          const tx = (-ry / rDist) * swirlSign;
          const ty = (rx / rDist) * swirlSign;
          const radialPull = rDist > Math.min(s.width, s.height) * 0.34 ? -0.35 : 0.12;
          const targetSpd = 120 + (Math.sin(s.timeSec * 0.9 + n.phase) * 0.5 + 0.5) * 28;
          const goalVx = (tx + (rx / rDist) * radialPull) * targetSpd;
          const goalVy = (ty + (ry / rDist) * radialPull) * targetSpd;
          const blend = Math.min(1, dt * 1.45);
          n.vel.x += (goalVx - n.vel.x) * blend;
          n.vel.y += (goalVy - n.vel.y) * blend;
          clampVelocity(n.vel, 115, 150, n.phase);
          n.pos.x += n.vel.x * dt;
          n.pos.y += n.vel.y * dt;
          n.rotation = (n.rotation + (n.type === 'PRISM' ? 62 : 52) * dt) % 360;
        } else if (s.waveType === 'PULSE' || s.waveNumber === 3) {
          // Wave 03 (Pulse Wave): smooth figure-eight / sweeping diagonal patrol paths at 90-125 px/s
          const t = s.timeSec * 0.95 + n.phase;
          const goalX = Math.cos(t) * 1.15;
          const goalY = Math.cos(t * 2) * 0.85 + Math.sin(n.phase) * 0.4;
          const gLen = Math.max(1e-3, Math.hypot(goalX, goalY));
          const targetSpd = 94 + (Math.sin(s.timeSec * 1.2 + n.phase) * 0.5 + 0.5) * 28;
          const blend = Math.min(1, dt * 1.35);
          n.vel.x += ((goalX / gLen) * targetSpd - n.vel.x) * blend;
          n.vel.y += ((goalY / gLen) * targetSpd - n.vel.y) * blend;
          clampVelocity(n.vel, 90, 125, n.phase);
          n.pos.x += n.vel.x * dt;
          n.pos.y += n.vel.y * dt;
          n.rotation = (n.rotation + (n.type === 'PRISM' ? 54 : 42) * dt) % 360;
        } else if (s.waveType === 'POLARITY' || s.waveNumber === 2) {
          // Wave 02 (Polarity Wave): contrasting horizontal or curved streams (80-115 px/s) grouping matching outer rings
          const ringStreamDir =
            n.outerRing === 'AMBER' ? 1 : n.outerRing === 'TEAL' ? -1 : n.phase > Math.PI ? 1 : -1;
          const curveWave = Math.sin(s.timeSec * 1.45 + n.phase * 0.9 + n.pos.x * 0.01) * 0.52;
          const streamX = ringStreamDir * 0.92;
          const streamY = curveWave;
          const sLen = Math.max(1e-3, Math.hypot(streamX, streamY));
          const targetSpd = 84 + (Math.sin(s.timeSec * 0.85 + n.phase) * 0.5 + 0.5) * 28;
          const blend = Math.min(1, dt * 1.15);
          n.vel.x += ((streamX / sLen) * targetSpd - n.vel.x) * blend;
          n.vel.y += ((streamY / sLen) * targetSpd - n.vel.y) * blend;
          clampVelocity(n.vel, 80, 115, n.phase);
          n.pos.x += n.vel.x * dt;
          n.pos.y += n.vel.y * dt;
          n.rotation = (n.rotation + (n.type === 'PRISM' ? 48 : 38) * dt) % 360;
        } else {
          // Wave 01 (Flow Wave): smooth meandering currents at 65-95 px/s
          const curl =
            (Math.sin(s.timeSec * 1.05 + n.phase) + 0.4 * Math.cos(s.timeSec * 0.62 + n.phase * 1.7)) *
            0.55 *
            dt;
          rotateVelocity(n.vel, curl);
          clampVelocity(n.vel, 65, 95, n.phase);
          n.pos.x += n.vel.x * dt;
          n.pos.y += n.vel.y * dt;
          n.rotation = (n.rotation + (n.type === 'PRISM' ? 42 : 32) * dt) % 360;
        }

        // Smooth elastic reflection inside soft arena boundaries (never stuck in corners)
        let hitX = false;
        let hitY = false;
        if (n.pos.x < minX) {
          n.pos.x = minX;
          n.vel.x = Math.abs(n.vel.x);
          hitX = true;
        } else if (n.pos.x > maxX) {
          n.pos.x = maxX;
          n.vel.x = -Math.abs(n.vel.x);
          hitX = true;
        }
        if (n.pos.y < minY) {
          n.pos.y = minY;
          n.vel.y = Math.abs(n.vel.y);
          hitY = true;
        } else if (n.pos.y > maxY) {
          n.pos.y = maxY;
          n.vel.y = -Math.abs(n.vel.y);
          hitY = true;
        }
        // Corner escape nudge if touching two edges simultaneously
        if (hitX && hitY) {
          const toCX = centerX - n.pos.x;
          const toCY = centerY - n.pos.y;
          const dC = Math.max(1, Math.hypot(toCX, toCY));
          n.vel.x += (toCX / dC) * 28;
          n.vel.y += (toCY / dC) * 28;
        }

        // Keep Home showcase nodes in outer margins, while Title orbs drift freely across the whole live arena
        if (isHomeShowcase && s.state === 'HOME') {
          const pad = n.radius + 4;
          const sL = Math.max(38, s.width * 0.11) - pad;
          const sR = Math.min(s.width - 38, s.width * 0.89) + pad;
          const sT = Math.max(76, s.height * 0.13) - pad;
          const sB = s.height + pad;
          if (n.pos.x > sL && n.pos.x < sR && n.pos.y > sT && n.pos.y < sB) {
            const penL = n.pos.x - sL;
            const penR = sR - n.pos.x;
            const penT = n.pos.y - sT;
            const penB = sB - n.pos.y;
            const minPen = Math.min(penL, penR, penT, penB);
            if (minPen === penL) {
              n.pos.x = sL;
              n.vel.x = -Math.abs(n.vel.x);
            } else if (minPen === penR) {
              n.pos.x = sR;
              n.vel.x = Math.abs(n.vel.x);
            } else if (minPen === penT) {
              n.pos.y = sT;
              n.vel.y = -Math.abs(n.vel.y);
            } else {
              n.pos.y = sB;
              n.vel.y = Math.abs(n.vel.y);
            }
          }
        }
      }

      // Gentle node-to-node separation so orbs never overlap or clump in corners
      const nodeCount = s.nodes.length;
      for (let i = 0; i < nodeCount; i++) {
        const a = s.nodes[i];
        for (let j = i + 1; j < nodeCount; j++) {
          const b = s.nodes[j];
          const dx = b.pos.x - a.pos.x;
          const dy = b.pos.y - a.pos.y;
          const minDist = a.radius + b.radius + 14;
          const dSq = dx * dx + dy * dy;
          if (dSq < minDist * minDist) {
            const d = Math.max(0.01, Math.sqrt(dSq));
            const nx = dx / d;
            const ny = dy / d;
            const overlap = (minDist - d) * 0.5;
            a.pos.x -= nx * overlap;
            a.pos.y -= ny * overlap;
            b.pos.x += nx * overlap;
            b.pos.y += ny * overlap;

            const pushVel = Math.min(26, overlap * 2.8);
            a.vel.x -= nx * pushVel * dt * 6;
            a.vel.y -= ny * pushVel * dt * 6;
            b.vel.x += nx * pushVel * dt * 6;
            b.vel.y += ny * pushVel * dt * 6;

            // Keep separated nodes within soft arena bounds
            a.pos.x = Math.max(minX, Math.min(maxX, a.pos.x));
            a.pos.y = Math.max(minY, Math.min(maxY, a.pos.y));
            b.pos.x = Math.max(minX, Math.min(maxX, b.pos.x));
            b.pos.y = Math.max(minY, Math.min(maxY, b.pos.y));
          }
        }
      }
    };

    const step = (now: number) => {
      const dt = Math.min(0.05, Math.max(0.001, (now - lastTime) / 1000));
      lastTime = now;
      const s = simRef.current;
      s.timeSec += dt;

      if (!s.tutorialActive && s.tutorialAlpha > 0) {
        s.tutorialAlpha = Math.max(0, s.tutorialAlpha - dt * 3);
      }

      if (s.shakeAmp > 0.1) s.shakeAmp *= Math.max(0, 1 - dt * 15);
      else s.shakeAmp = 0;

      if (s.lastScoreGainTimer > 0) {
        s.lastScoreGainTimer = Math.max(0, s.lastScoreGainTimer - dt);
      }

      for (let i = s.particles.length - 1; i >= 0; i--) {
        const p = s.particles[i];
        p.x += p.vx * dt;
        p.y += p.vy * dt;
        p.vx *= p.shard ? 0.945 : 0.93;
        p.vy *= p.shard ? 0.945 : 0.93;
        if (p.shard && p.spin) {
          p.angle = (p.angle ?? 0) + p.spin * dt;
        }
        p.life -= dt;
        if (p.life <= 0) s.particles.splice(i, 1);
      }
      for (let i = s.ripples.length - 1; i >= 0; i--) {
        const rp = s.ripples[i];
        if (rp.delay > 0) {
          rp.delay -= dt;
          continue;
        }
        rp.life -= dt;
        const prog = 1 - Math.max(0, rp.life / rp.maxLife);
        const eased = 1 - Math.pow(1 - prog, 2.2);
        rp.radius = rp.maxRadius * eased;
        if (rp.life <= 0) s.ripples.splice(i, 1);
      }
      for (let i = s.implosions.length - 1; i >= 0; i--) {
        const imp = s.implosions[i];
        if (imp.delay > 0) {
          imp.delay = Math.max(0, imp.delay - dt);
          continue;
        }
        imp.life -= dt;
        if (imp.life <= 0) {
          if (!imp.shattered) {
            imp.shattered = true;
            spawnBurst(s, imp.targetX, imp.targetY, nodeColor(imp.type), 12, true);
            emitRipples(s, imp.targetX, imp.targetY, 1, 68 + imp.radius * 2.4, 0.2, nodeColor(imp.type));
          }
          s.implosions.splice(i, 1);
        }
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

      if (!s.shopOpen) {
        if (s.state === 'TITLE') {
          stepNodes(s, dt, 1.0, false, true);
          if (s.nodes.length < 8) {
            s.nodeTimer -= dt;
            if (s.nodeTimer <= 0) {
              spawnStandardOrBonus(s);
              const added = s.nodes[s.nodes.length - 1];
              if (added) {
                added.pos.x = 44 + Math.random() * Math.max(40, s.width - 88);
                added.pos.y = 104 + Math.random() * Math.max(60, s.height - 230);
                added.spawnGrace = 0.25;
              }
              s.nodeTimer = 0.75;
            }
          }
        } else if (s.state === 'HOME') {
          stepNodes(s, dt, 1.0, false, true);
        } else if (s.state === 'REVIVE_PROMPT') {
          if (!nativeAdActiveRef.current) {
            s.reviveCountdown -= dt;
            if (s.reviveCountdown <= 0) {
              finalizeGameOver(s, s.pendingBreachReason);
            }
          }
        } else if (s.state === 'PLAYING') {
          if (s.adBreakPhase === 'PRE_AD_COUNTDOWN') {
            s.adPreCountdown -= dt;
            if (s.adPreCountdown <= 0) {
              s.adPreCountdown = 0;
              s.adBreakPhase = 'AD_SHOWING';
              syncHud();
            }
          } else if (s.adBreakPhase === 'AD_SHOWING') {
            // Frozen while interstitial ad is displayed
          } else {
            // Smart interstitials are shown only between runs (every 3rd completed run),
            // never mid-run, never in Zen, and never while 24H VIP is active.
            if (s.adBreakPhase === 'WARNING_PILL') {
              s.adBreakPhase = 'NONE';
              s.adWarningRemaining = 0;
            }

            {
              if (s.reviveInvuln > 0) {
                s.reviveInvuln = Math.max(0, s.reviveInvuln - dt);
              }
              if (s.hitStop > 0) {
                s.hitStop = Math.max(0, s.hitStop - dt);
              } else {
            if (!s.tutorialActive) {
              if (s.combo > 1 || s.loopStreak > 0) {
                s.comboTimer -= dt;
                if (s.comboTimer <= 0) {
                  s.combo = 1;
                  s.loopStreak = 0;
                  s.syncChain = 0;
                  s.comboTimer = 0;
                }
              }
              if (s.feverTime > 0) {
                s.feverTime = Math.max(0, s.feverTime - dt);
                s.fever = s.feverTime / 8;
              }

              s.runSurvivalSec += dt;
              const wholeSec = Math.floor(s.runSurvivalSec);
              if (wholeSec > s.lastMissionSurvivalSec) {
                s.lastMissionSurvivalSec = wholeSec;
                advanceMissions('SURVIVE_SECONDS', wholeSec, true);
              }

              if (s.gameMode === 'DAILY') {
                s.dailyRemaining = Math.max(0, s.dailyRemaining - dt);
                const nextWave: TempoWave =
                  s.dailyRemaining > 40 ? 'FLOW' : s.dailyRemaining > 20 ? 'POLARITY' : 'PULSE';
                const nextWaveNum = nextWave === 'FLOW' ? 1 : nextWave === 'POLARITY' ? 2 : 3;
                if (nextWave !== s.waveType) {
                  s.waveType = nextWave;
                  s.waveNumber = nextWaveNum;
                  s.syncChain = 0;
                  emitRipples(
                    s,
                    s.width * 0.5,
                    s.height * 0.5,
                    2,
                    Math.max(s.width, s.height) * 0.56,
                    0.26,
                    '#F5C469'
                  );
                  webSoundEngine.playWaveChord();
                  const candidates = s.nodes.filter((n) => n.type !== 'RED_HAZARD' && n.type !== 'PRISM');
                  if (nextWave === 'POLARITY') {
                    for (const n of candidates) {
                      n.isPhaseNode = false;
                      n.phaseArmed = false;
                      n.outerRing = pickContrastingOuterRing(n.type, () => nextRand(s));
                    }
                  } else if (nextWave === 'PULSE') {
                    const targetPhaseCount = Math.min(4, Math.max(3, Math.floor(candidates.length * 0.5)));
                    candidates.forEach((n, idx) => {
                      n.isPhaseNode = idx < targetPhaseCount;
                      n.phaseArmed = idx % 2 === 1;
                      n.phaseTimer = PHASE_STATE_SEC - (idx % 2) * 0.9;
                      n.phaseTickTimer = 0.5;
                    });
                  }
                }
                s.waveRemaining = s.dailyRemaining;
                if (s.dailyRemaining <= 0) {
                  finalizeGameOver(s, 'TIME UP');
                }
              } else if (s.gameMode === 'ENDLESS') {
                s.cycleElapsed += dt;
                if (s.cycleElapsed >= WAVE_DURATION_SEC) {
                  s.cycleElapsed -= WAVE_DURATION_SEC;
                  s.waveNumber += 1;
                  if (s.waveNumber > s.bestWave) {
                    s.bestWave = s.waveNumber;
                    setBestWave(s.bestWave);
                    localStorage.setItem(KEY_BEST_WAVE, String(s.bestWave));
                  }
                  const nextWave = WAVE_CYCLE[(s.waveNumber - 1) % WAVE_CYCLE.length];
                  s.waveType = nextWave;
                  s.syncChain = 0;

                  const coinMult = (1 + s.upgrades.coin_surge * 0.15) * (s.isVip ? 1.25 : 1);
                  const baseWaveCoins = 2 + s.titlePerks.coin_yield;
                  const waveCoins = Math.max(2, Math.ceil(baseWaveCoins * coinMult));
                  s.runCoins += waveCoins;
                  advanceMissions('COLLECT_COINS', waveCoins, false);
                  advanceMissions('CLEAR_WAVE', 1, false);
                  advanceTitleTrials('REACH_WAVE', s.waveNumber, true);

                  emitRipples(
                    s,
                    s.width * 0.5,
                    s.height * 0.5,
                    2,
                    Math.max(s.width, s.height) * 0.56,
                    0.26,
                    '#F5C469'
                  );
                  webSoundEngine.playWaveChord();

                  const candidates = s.nodes.filter((n) => n.type !== 'RED_HAZARD' && n.type !== 'PRISM');
                  if (nextWave === 'POLARITY') {
                    for (const n of candidates) {
                      n.isPhaseNode = false;
                      n.phaseArmed = false;
                      n.outerRing = pickContrastingOuterRing(n.type);
                    }
                  } else if (nextWave === 'PULSE') {
                    const targetPhaseCount = Math.min(4, Math.max(3, Math.floor(candidates.length * 0.5)));
                    candidates.forEach((n, idx) => {
                      n.isPhaseNode = idx < targetPhaseCount;
                      n.phaseArmed = idx % 2 === 1;
                      n.phaseTimer = PHASE_STATE_SEC - (idx % 2) * 0.9;
                      n.phaseTickTimer = 0.5;
                    });
                  } else {
                    for (const n of candidates) {
                      n.isPhaseNode = false;
                      n.phaseArmed = false;
                    }
                  }
                }
                s.waveRemaining = Math.max(0, WAVE_DURATION_SEC - s.cycleElapsed);
              }

              const nonHazard = s.nodes.filter((n) => n.type !== 'RED_HAZARD').length;
              const hazards = s.nodes.length - nonHazard;
              const cycleBoost = s.gameMode === 'ENDLESS' ? Math.floor((s.waveNumber - 1) / 3) * 0.14 : 0;

              s.nodeTimer -= dt;
              const nodeCap = s.gameMode === 'ZEN' ? 11 : 14;
              if (s.nodeTimer <= 0 && nonHazard < nodeCap) {
                spawnStandardOrBonus(s);
                s.nodeTimer = s.gameMode === 'ZEN' ? 0.65 : Math.max(0.42, 0.85 - cycleBoost * 0.35);
              }

              if (s.gameMode !== 'ZEN' && s.waveType === 'PULSE') {
                const phaseNodes = s.nodes.filter((n) => n.isPhaseNode && n.type !== 'RED_HAZARD' && n.type !== 'PRISM');
                if (phaseNodes.length < 3) {
                  const pool = s.nodes.filter((n) => !n.isPhaseNode && n.type !== 'RED_HAZARD' && n.type !== 'PRISM');
                  if (pool.length > 0) {
                    const pick = pool[0];
                    pick.isPhaseNode = true;
                    pick.phaseArmed = false;
                    pick.phaseTimer = PHASE_STATE_SEC;
                    pick.phaseTickTimer = 0.5;
                  }
                }
              }

              if (s.gameMode !== 'ZEN' && s.feverTime <= 0) {
                const baseCap = s.waveType === 'PULSE' ? 2 : s.waveType === 'POLARITY' ? 3 : 2;
                const cap = Math.min(8, baseCap + Math.floor((s.waveNumber - 1) / 3));
                s.hazardTimer -= dt;
                if (s.hazardTimer <= 0 && hazards < cap) {
                  spawnHazard(s);
                  s.hazardTimer = Math.max(0.95, 1.85 - cycleBoost * 0.45);
                }
              }

              if (s.gameMode === 'ENDLESS') {
                if (nonHazard > 8) {
                  const shieldReduction = Math.max(0.55, 1 - s.upgrades.shield_matrix * 0.08);
                  s.overload = Math.min(
                    1,
                    s.overload + (0.012 + (nonHazard - 8) * 0.01) * shieldReduction * dt
                  );
                } else {
                  s.overload = Math.max(0, s.overload - 0.025 * dt);
                }
              } else {
                s.overload = 0;
              }
            }

            if (s.state === 'PLAYING') {
              if (s.gameMode === 'ENDLESS' && s.overload >= 1) {
                handleDefeatBreach(s, 'ARENA OVERLOAD', { x: s.width * 0.5, y: s.height * 0.5 });
              } else {
                stepNodes(s, dt, 1.0, false, false);

                if (s.gameMode !== 'ZEN' && s.isDrawing && s.lasso.length >= 2) {
                  checkSegment(s, s.lasso[s.lasso.length - 2], s.lasso[s.lasso.length - 1]);
                }
              }
            }
          }
            }
          }
        }
      }

      // Active theme backdrop (slate-obsidian, daylight paper, brushed brass, or deep sea glass)
      const activeTheme = getThemeById(s.themeId);
      const sx = s.shakeAmp > 0 ? (Math.random() * 2 - 1) * s.shakeAmp : 0;
      const sy = s.shakeAmp > 0 ? (Math.random() * 2 - 1) * s.shakeAmp : 0;

      ctx.fillStyle = activeTheme.bg;
      ctx.fillRect(0, 0, s.width, s.height);

      // Subtle tactile paper grain texture for Daylight Paper theme
      if (activeTheme.paperTexture) {
        if (!paperPatternRef.current) {
          paperPatternRef.current = createPaperGrainCanvas(180);
        }
        if (paperPatternRef.current) {
          const pat = ctx.createPattern(paperPatternRef.current, 'repeat');
          if (pat) {
            ctx.fillStyle = pat;
            ctx.fillRect(0, 0, s.width, s.height);
          }
        }
      }

      // Smoothly shift ambient radial glow per active wave
      const targetPol = s.state === 'PLAYING' && s.waveType === 'POLARITY' ? 1 : 0;
      const targetPul = s.state === 'PLAYING' && s.waveType === 'PULSE' ? 1 : 0;
      s.polarityShift += (targetPol - s.polarityShift) * Math.min(1, dt * 2.2);
      s.pulseShift += (targetPul - s.pulseShift) * Math.min(1, dt * 2.2);

      const ambientPulse = 0.88 + 0.12 * Math.sin(s.timeSec * 0.85);
      const ambientR = Math.max(s.width, s.height) * 0.56;
      const bgGrad = ctx.createRadialGradient(
        s.width * 0.5,
        s.height * 0.48,
        0,
        s.width * 0.5,
        s.height * 0.48,
        ambientR
      );
      if (s.feverTime > 0) {
        bgGrad.addColorStop(0, `rgba(245, 196, 105, ${(activeTheme.isLight ? 0.18 : 0.09) * ambientPulse})`);
        bgGrad.addColorStop(0.45, activeTheme.bgGlowMid);
      } else {
        bgGrad.addColorStop(0, activeTheme.bgGlowCenter);
        bgGrad.addColorStop(0.5, activeTheme.bgGlowMid);
      }
      bgGrad.addColorStop(1, activeTheme.bgGlowOuter);
      ctx.fillStyle = bgGrad;
      ctx.fillRect(0, 0, s.width, s.height);

      if (s.polarityShift > 0.02) {
        ctx.save();
        ctx.globalAlpha = s.polarityShift;
        ctx.fillStyle = activeTheme.polarityGlow;
        ctx.fillRect(0, 0, s.width, s.height);
        ctx.restore();
      }
      if (s.pulseShift > 0.02) {
        ctx.save();
        ctx.globalAlpha = s.pulseShift;
        ctx.fillStyle = activeTheme.pulseGlow;
        ctx.fillRect(0, 0, s.width, s.height);
        ctx.restore();
      }

      ctx.save();
      ctx.translate(sx, sy);

      // Concentric water-like ripples (on tap and loop completion)
      for (const rp of s.ripples) {
        if (rp.delay > 0) continue;
        const p = Math.max(0, rp.life / rp.maxLife);
        ctx.save();
        ctx.globalAlpha = rp.alpha * p * p;
        ctx.strokeStyle = rp.color;
        ctx.lineWidth = 1.25 * (0.4 + 0.6 * p);
        ctx.beginPath();
        ctx.arc(rp.x, rp.y, rp.radius, 0, Math.PI * 2);
        ctx.stroke();
        ctx.restore();
      }

      // Smooth micro-flash for closed loops
      for (const f of s.flashes) {
        const p = Math.max(0, f.life / f.maxLife);
        ctx.save();
        ctx.globalAlpha = p;
        ctx.beginPath();
        if (f.vertices.length >= 3) {
          const pts = f.vertices;
          const firstMidX = (pts[pts.length - 1].x + pts[0].x) * 0.5;
          const firstMidY = (pts[pts.length - 1].y + pts[0].y) * 0.5;
          ctx.moveTo(firstMidX, firstMidY);
          for (let i = 0; i < pts.length; i++) {
            const cur = pts[i];
            const nxt = pts[(i + 1) % pts.length];
            const mx = (cur.x + nxt.x) * 0.5;
            const my = (cur.y + nxt.y) * 0.5;
            ctx.quadraticCurveTo(cur.x, cur.y, mx, my);
          }
          ctx.closePath();
        }
        ctx.fillStyle = f.fill;
        ctx.fill();
        ctx.strokeStyle = f.stroke;
        ctx.lineWidth = 2.2 * p;
        ctx.stroke();
        ctx.restore();
      }

      for (const sw of s.shockwaves) {
        const p = Math.max(0, sw.life / sw.maxLife);
        ctx.save();
        ctx.globalAlpha = p * 0.45;
        ctx.strokeStyle = sw.color;
        ctx.lineWidth = 1.8 * (p + 0.25);
        ctx.beginPath();
        ctx.arc(sw.x, sw.y, sw.radius, 0, Math.PI * 2);
        ctx.stroke();
        ctx.restore();
      }

      for (const z of s.zaps) {
        const p = Math.max(0, z.life / z.maxLife);
        ctx.save();
        ctx.globalAlpha = p * (z.straight ? 0.92 : 0.85);
        ctx.strokeStyle = z.color;
        ctx.lineWidth = z.straight ? 1.9 : 2.2;
        ctx.lineCap = 'round';
        ctx.beginPath();
        ctx.moveTo(z.x1, z.y1);
        if (z.straight) {
          ctx.lineTo(z.x2, z.y2);
        } else {
          const mx = (z.x1 + z.x2) * 0.5 + Math.sin(s.timeSec * 36) * 8;
          const my = (z.y1 + z.y2) * 0.5 + Math.cos(s.timeSec * 32) * 8;
          ctx.quadraticCurveTo(mx, my, z.x2, z.y2);
        }
        ctx.stroke();
        if (z.straight) {
          ctx.globalAlpha = p * 0.34;
          ctx.lineWidth = 5.2;
          ctx.beginPath();
          ctx.moveTo(z.x1, z.y1);
          ctx.lineTo(z.x2, z.y2);
          ctx.stroke();
        }
        ctx.restore();
      }

      // Helper to trace a rounded diamond path
      const traceRoundedDiamond = (rad: number, cornerRatio = 0.28) => {
        const pts: Vec2[] = [
          { x: 0, y: -rad * 1.06 },
          { x: rad * 1.06, y: 0 },
          { x: 0, y: rad * 1.06 },
          { x: -rad * 1.06, y: 0 },
        ];
        ctx.beginPath();
        for (let i = 0; i < 4; i++) {
          const prev = pts[(i + 3) % 4];
          const cur = pts[i];
          const next = pts[(i + 1) % 4];
          const p1x = cur.x + (prev.x - cur.x) * cornerRatio;
          const p1y = cur.y + (prev.y - cur.y) * cornerRatio;
          const p2x = cur.x + (next.x - cur.x) * cornerRatio;
          const p2y = cur.y + (next.y - cur.y) * cornerRatio;
          if (i === 0) ctx.moveTo(p1x, p1y);
          else ctx.lineTo(p1x, p1y);
          ctx.quadraticCurveTo(cur.x, cur.y, p2x, p2y);
        }
        ctx.closePath();
      };

      // Helper to render a single 3D-shaded tactile frosted-glass node
      const drawTactileNode = (
        x: number,
        y: number,
        r: number,
        type: NodeType,
        rotationDeg: number,
        alpha: number,
        pulsePhase: number,
        isTelegraph: boolean,
        isPulseActive: boolean,
        nearMissGlow = 0
      ) => {
        const nodePalette = activeTheme.nodeColors[type] ?? activeTheme.nodeColors.CYAN;
        ctx.save();
        ctx.globalAlpha = alpha;

        // Delicate ambient drop shadow below node (softer paper shadow on light theme)
        const shadowGrad = ctx.createRadialGradient(x, y + r * 0.42, 0, x, y + r * 0.42, r * 1.25);
        if (activeTheme.isLight) {
          shadowGrad.addColorStop(0, 'rgba(30, 34, 41, 0.22)');
          shadowGrad.addColorStop(0.65, 'rgba(30, 34, 41, 0.08)');
          shadowGrad.addColorStop(1, 'rgba(30, 34, 41, 0)');
        } else {
          shadowGrad.addColorStop(0, 'rgba(6, 8, 12, 0.48)');
          shadowGrad.addColorStop(0.65, 'rgba(6, 8, 12, 0.16)');
          shadowGrad.addColorStop(1, 'rgba(6, 8, 12, 0)');
        }
        ctx.fillStyle = shadowGrad;
        ctx.beginPath();
        ctx.arc(x, y + r * 0.42, r * 1.25, 0, Math.PI * 2);
        ctx.fill();

        if (type === 'RED_HAZARD') {
          // Understated calm crimson orb ring when far away
          const ringBreath = 1.15 + 0.08 * Math.sin(s.timeSec * 3.0 + pulsePhase);
          ctx.save();
          if (isTelegraph || isPulseActive) {
            ctx.strokeStyle = isTelegraph
              ? `rgba(245, 196, 105, ${(0.45 + 0.3 * Math.sin(s.timeSec * 20)).toFixed(3)})`
              : 'rgba(220, 71, 90, 0.58)';
            ctx.lineWidth = 1.6;
            ctx.beginPath();
            ctx.arc(x, y, isTelegraph ? r * 1.38 : r * 1.48, 0, Math.PI * 2);
            ctx.stroke();
          } else {
            ctx.strokeStyle = 'rgba(220, 71, 90, 0.16)';
            ctx.lineWidth = 1.0;
            ctx.beginPath();
            ctx.arc(x, y, r * ringBreath, 0, Math.PI * 2);
            ctx.stroke();
          }

          // Razor-close crimson proximity telegraph warning ring
          if (nearMissGlow > 0.02) {
            const warnR = r + 15 + (1 - nearMissGlow) * 6;
            ctx.strokeStyle = `rgba(239, 68, 92, ${(0.88 * nearMissGlow).toFixed(3)})`;
            ctx.lineWidth = 1.5;
            ctx.beginPath();
            ctx.arc(x, y, warnR, 0, Math.PI * 2);
            ctx.stroke();

            ctx.strokeStyle = `rgba(255, 145, 160, ${(0.32 * nearMissGlow).toFixed(3)})`;
            ctx.lineWidth = 0.8;
            ctx.beginPath();
            ctx.arc(x, y, r + 45, 0, Math.PI * 2);
            ctx.stroke();
          }
          ctx.restore();
        } else {
          // Subtle internal ambient halo
          const haloGrad = ctx.createRadialGradient(x, y, 0, x, y, r * (type === 'PRISM' ? 2.05 : 1.75));
          haloGrad.addColorStop(0, nodePalette.halo);
          if (type === 'PRISM' && !activeTheme.isLight) {
            haloGrad.addColorStop(0.5, 'rgba(196, 178, 255, 0.1)');
          }
          haloGrad.addColorStop(1, 'rgba(0, 0, 0, 0)');
          ctx.fillStyle = haloGrad;
          ctx.beginPath();
          ctx.arc(x, y, r * (type === 'PRISM' ? 2.05 : 1.75), 0, Math.PI * 2);
          ctx.fill();
        }

        ctx.translate(x, y);
        ctx.rotate((rotationDeg * Math.PI) / 180);

        if (type === 'RED_HAZARD') {
          // Dark faceted crimson frosted-glass 8-point mine/star
          const pts = 8;
          const outerR = r * 1.1;
          const innerR = r * 0.56;
          ctx.beginPath();
          for (let i = 0; i < pts * 2; i++) {
            const rad = i % 2 === 0 ? outerR : innerR;
            const a = (Math.PI * i) / pts - Math.PI / 2;
            const px = Math.cos(a) * rad;
            const py = Math.sin(a) * rad;
            if (i === 0) ctx.moveTo(px, py);
            else ctx.lineTo(px, py);
          }
          ctx.closePath();

          const bodyGrad = ctx.createRadialGradient(-r * 0.25, -r * 0.28, r * 0.08, 0, 0, outerR);
          bodyGrad.addColorStop(0, nodePalette.fillTop);
          bodyGrad.addColorStop(0.55, nodePalette.fillMid);
          bodyGrad.addColorStop(1, nodePalette.fillBot);
          ctx.fillStyle = bodyGrad;
          ctx.fill();

          ctx.strokeStyle = isTelegraph ? 'rgba(245, 196, 105, 0.85)' : nodePalette.rim;
          ctx.lineWidth = 1.2;
          ctx.stroke();

          // Subtle internal bevel facets
          ctx.strokeStyle = 'rgba(255, 185, 195, 0.14)';
          ctx.lineWidth = 0.8;
          ctx.beginPath();
          for (let i = 0; i < pts * 2; i += 2) {
            const a = (Math.PI * i) / pts - Math.PI / 2;
            ctx.moveTo(0, 0);
            ctx.lineTo(Math.cos(a) * outerR * 0.92, Math.sin(a) * outerR * 0.92);
          }
          ctx.stroke();

          // Tight themed hazard core
          const coreGrad = ctx.createRadialGradient(-r * 0.08, -r * 0.08, 0, 0, 0, r * 0.34);
          coreGrad.addColorStop(0, isTelegraph ? '#F5C469' : nodePalette.core);
          coreGrad.addColorStop(0.65, isTelegraph ? 'rgba(245, 173, 92, 0.65)' : nodePalette.fillMid);
          coreGrad.addColorStop(1, 'rgba(60, 14, 24, 0)');
          ctx.fillStyle = coreGrad;
          ctx.beginPath();
          ctx.arc(0, 0, r * 0.34, 0, Math.PI * 2);
          ctx.fill();
        } else if (type === 'MAGENTA_PULSE') {
          // Translucent frosted-glass / ceramic sphere themed to active palette
          ctx.beginPath();
          ctx.arc(0, 0, r, 0, Math.PI * 2);

          const shell = ctx.createRadialGradient(-r * 0.32, -r * 0.36, r * 0.1, 0, 0, r);
          shell.addColorStop(0, nodePalette.fillTop);
          shell.addColorStop(0.55, nodePalette.fillMid);
          shell.addColorStop(1, nodePalette.fillBot);
          ctx.fillStyle = shell;
          ctx.fill();

          // Volumetric inner glowing core
          const corePulse = 0.92 + 0.08 * Math.sin(s.timeSec * 4.2 + pulsePhase);
          const core = ctx.createRadialGradient(0, 0, 0, 0, 0, r * 0.6 * corePulse);
          core.addColorStop(0, activeTheme.isLight ? nodePalette.fillTop : 'rgba(248, 244, 255, 0.95)');
          core.addColorStop(0.45, nodePalette.core);
          core.addColorStop(1, 'rgba(0, 0, 0, 0)');
          ctx.fillStyle = core;
          ctx.beginPath();
          ctx.arc(0, 0, r * 0.6 * corePulse, 0, Math.PI * 2);
          ctx.fill();

          // Crisp rim highlight
          ctx.strokeStyle = nodePalette.rim;
          ctx.lineWidth = 1.1;
          ctx.beginPath();
          ctx.arc(0, 0, r - 0.5, 0, Math.PI * 2);
          ctx.stroke();

          // Delicate upper-left specular reflection arc
          ctx.fillStyle = activeTheme.isLight ? 'rgba(255, 255, 255, 0.62)' : 'rgba(255, 255, 255, 0.45)';
          ctx.beginPath();
          ctx.ellipse(-r * 0.3, -r * 0.34, r * 0.24, r * 0.12, -0.7, 0, Math.PI * 2);
          ctx.fill();
        } else if (type === 'PRISM') {
          // Clear diamond-faceted translucent crystal orb with subtle iridescent light refraction
          const shimmer = 0.5 + 0.5 * Math.sin(s.timeSec * 3.1 + pulsePhase);
          const dR = r * 1.18;
          ctx.beginPath();
          ctx.moveTo(0, -dR);
          ctx.lineTo(dR * 0.88, 0);
          ctx.lineTo(0, dR);
          ctx.lineTo(-dR * 0.88, 0);
          ctx.closePath();

          const shell = ctx.createLinearGradient(-dR * 0.8, -dR * 0.8, dR * 0.8, dR * 0.8);
          shell.addColorStop(0, `rgba(216, 252, 255, ${(0.52 + shimmer * 0.12).toFixed(3)})`);
          shell.addColorStop(0.38, 'rgba(255, 255, 255, 0.22)');
          shell.addColorStop(0.68, 'rgba(205, 186, 255, 0.30)');
          shell.addColorStop(1, 'rgba(252, 214, 152, 0.38)');
          ctx.fillStyle = shell;
          ctx.fill();

          // Internal crystal refraction facets
          ctx.strokeStyle = 'rgba(255, 255, 255, 0.45)';
          ctx.lineWidth = 0.75;
          ctx.beginPath();
          ctx.moveTo(0, -dR);
          ctx.lineTo(0, dR);
          ctx.moveTo(-dR * 0.88, 0);
          ctx.lineTo(dR * 0.88, 0);
          ctx.moveTo(-dR * 0.44, -dR * 0.5);
          ctx.lineTo(dR * 0.44, dR * 0.5);
          ctx.stroke();

          // Crisp spectral diamond border
          ctx.beginPath();
          ctx.moveTo(0, -dR);
          ctx.lineTo(dR * 0.88, 0);
          ctx.lineTo(0, dR);
          ctx.lineTo(-dR * 0.88, 0);
          ctx.closePath();
          const rimGrad = ctx.createLinearGradient(-dR, -dR, dR, dR);
          rimGrad.addColorStop(0, 'rgba(130, 245, 255, 0.92)');
          rimGrad.addColorStop(0.5, 'rgba(255, 255, 255, 0.95)');
          rimGrad.addColorStop(1, 'rgba(250, 200, 130, 0.92)');
          ctx.strokeStyle = rimGrad;
          ctx.lineWidth = 1.35;
          ctx.stroke();

          // Inner bright 4-point refraction star
          const sR = r * (0.44 + shimmer * 0.08);
          ctx.fillStyle = 'rgba(255, 255, 255, 0.95)';
          ctx.beginPath();
          ctx.moveTo(0, -sR);
          ctx.lineTo(sR * 0.24, -sR * 0.24);
          ctx.lineTo(sR, 0);
          ctx.lineTo(sR * 0.24, sR * 0.24);
          ctx.lineTo(0, sR);
          ctx.lineTo(-sR * 0.24, sR * 0.24);
          ctx.lineTo(-sR, 0);
          ctx.lineTo(-sR * 0.24, -sR * 0.24);
          ctx.closePath();
          ctx.fill();
        } else {
          // Themed rounded-diamond tactile frosted-glass / ceramic gems
          traceRoundedDiamond(r, 0.3);

          const shell = ctx.createRadialGradient(-r * 0.3, -r * 0.34, r * 0.08, 0, 0, r * 1.12);
          shell.addColorStop(0, nodePalette.fillTop);
          shell.addColorStop(0.55, nodePalette.fillMid);
          shell.addColorStop(1, nodePalette.fillBot);
          ctx.fillStyle = shell;
          ctx.fill();

          // Inner glowing volumetric core
          const core = ctx.createRadialGradient(0, 0, 0, 0, 0, r * 0.56);
          core.addColorStop(0, activeTheme.isLight ? nodePalette.fillTop : 'rgba(255, 250, 240, 0.94)');
          core.addColorStop(0.45, nodePalette.core);
          core.addColorStop(1, 'rgba(0, 0, 0, 0)');
          ctx.fillStyle = core;
          ctx.beginPath();
          ctx.arc(0, 0, r * 0.56, 0, Math.PI * 2);
          ctx.fill();

          // Crisp rim edge
          traceRoundedDiamond(r - 0.3, 0.3);
          ctx.strokeStyle = nodePalette.rim;
          ctx.lineWidth = 1.05;
          ctx.stroke();

          // Specular highlight droplet
          ctx.fillStyle = activeTheme.isLight ? 'rgba(255, 255, 255, 0.62)' : 'rgba(255, 255, 255, 0.44)';
          ctx.beginPath();
          ctx.ellipse(-r * 0.24, -r * 0.26, r * 0.2, r * 0.095, -0.78, 0, Math.PI * 2);
          ctx.fill();
        }
        ctx.restore();
      };

      for (const n of s.nodes) {
        const isTelegraph = n.type === 'RED_HAZARD' && n.telegraphTimer > 0;
        const isPulseActive = n.type === 'RED_HAZARD' && n.pulseActiveTimer > 0;
        const pulseScale = isPulseActive ? 1.25 : 1;
        const pulse = (1 + 0.045 * Math.sin(s.timeSec * 3.2 + n.phase)) * pulseScale;
        const r = n.radius * pulse;
        const alpha = n.spawnGrace > 0 ? 0.52 : 1;
        const drawX = n.pos.x;
        const drawY = n.pos.y;
        // Polarity Wave outer halo ring (contrasting Stroop cue; Prism orbs stay ring-free)
        const ringAlpha = n.outerRingAlpha ?? 0;
        if (n.type !== 'RED_HAZARD' && n.type !== 'PRISM' && !n.isPhaseNode && ringAlpha > 0.02 && n.outerRing) {
          const [rr, rg, rb] = outerRingRgb(n.outerRing);
          ctx.save();
          ctx.globalAlpha = alpha * ringAlpha;
          ctx.strokeStyle = `rgba(${rr}, ${rg}, ${rb}, 0.24)`;
          ctx.lineWidth = 6.5;
          ctx.beginPath();
          ctx.arc(drawX, drawY, r * 1.44, 0, Math.PI * 2);
          ctx.stroke();

          ctx.strokeStyle = `rgba(${rr}, ${rg}, ${rb}, 0.92)`;
          ctx.lineWidth = 2.1;
          ctx.beginPath();
          ctx.arc(drawX, drawY, r * 1.44, 0, Math.PI * 2);
          ctx.stroke();
          ctx.restore();
        }

        // Pulse Wave Phase Node: rhythmic 2.5s Dormant (slate-teal safe) <-> Armed (crimson hazard) with 0.5s telegraph
        if (n.isPhaseNode && n.type !== 'RED_HAZARD') {
          const armed = Boolean(n.phaseArmed);
          const timeLeft = n.phaseTimer ?? PHASE_STATE_SEC;
          const isFlipTelegraph = timeLeft <= PHASE_TELEGRAPH_SEC;
          const teleProgress = isFlipTelegraph ? 1 - Math.max(0, timeLeft / PHASE_TELEGRAPH_SEC) : 0;
          ctx.save();
          ctx.globalAlpha = alpha;

          // Ambient soft shadow
          const shGrad = ctx.createRadialGradient(n.pos.x, n.pos.y + r * 0.42, 0, n.pos.x, n.pos.y + r * 0.42, r * 1.3);
          shGrad.addColorStop(0, 'rgba(6, 8, 12, 0.5)');
          shGrad.addColorStop(1, 'rgba(6, 8, 12, 0)');
          ctx.fillStyle = shGrad;
          ctx.beginPath();
          ctx.arc(n.pos.x, n.pos.y + r * 0.42, r * 1.3, 0, Math.PI * 2);
          ctx.fill();

          // Contracting telegraph ring (0.5s before state flip)
          const ringR = isFlipTelegraph
            ? r * (1.72 - teleProgress * 0.62)
            : armed
              ? r * (1.36 + 0.1 * Math.sin(s.timeSec * 9.5 + n.phase))
              : r * 1.46;
          ctx.strokeStyle = isFlipTelegraph
            ? armed
              ? 'rgba(94, 194, 198, 0.85)'
              : 'rgba(239, 68, 92, 0.85)'
            : armed
              ? 'rgba(239, 68, 92, 0.72)'
              : 'rgba(94, 194, 198, 0.28)';
          ctx.lineWidth = armed || isFlipTelegraph ? 1.85 : 1.1;
          ctx.beginPath();
          ctx.arc(n.pos.x, n.pos.y, ringR, 0, Math.PI * 2);
          ctx.stroke();

          // Translucent frosted-glass orb body
          const shellGrad = ctx.createRadialGradient(
            n.pos.x - r * 0.3,
            n.pos.y - r * 0.32,
            r * 0.08,
            n.pos.x,
            n.pos.y,
            r * 1.05
          );
          if (armed) {
            shellGrad.addColorStop(0, 'rgba(255, 196, 206, 0.52)');
            shellGrad.addColorStop(0.45, 'rgba(220, 71, 90, 0.42)');
            shellGrad.addColorStop(1, 'rgba(72, 18, 28, 0.72)');
          } else {
            shellGrad.addColorStop(0, 'rgba(218, 246, 248, 0.36)');
            shellGrad.addColorStop(0.45, 'rgba(94, 194, 198, 0.22)');
            shellGrad.addColorStop(1, 'rgba(24, 48, 56, 0.55)');
          }
          ctx.fillStyle = shellGrad;
          ctx.beginPath();
          ctx.arc(n.pos.x, n.pos.y, r * 1.04, 0, Math.PI * 2);
          ctx.fill();

          ctx.strokeStyle = armed ? 'rgba(255, 152, 166, 0.75)' : 'rgba(165, 224, 228, 0.55)';
          ctx.lineWidth = 1.25;
          ctx.beginPath();
          ctx.arc(n.pos.x, n.pos.y, r * 1.04, 0, Math.PI * 2);
          ctx.stroke();

          // Calm inner dot (dormant) vs glowing crimson core (armed)
          ctx.fillStyle = armed ? '#FF8FA0' : '#A9E6E8';
          ctx.beginPath();
          ctx.arc(n.pos.x, n.pos.y, armed ? r * 0.4 : r * 0.24, 0, Math.PI * 2);
          ctx.fill();
          ctx.restore();
        } else {
          drawTactileNode(
            drawX,
            drawY,
            r,
            n.type,
            n.rotation,
            alpha,
            n.phase,
            isTelegraph,
            isPulseActive,
            n.nearMissGlow ?? 0
          );
        }
      }

      // Captured nodes being pulled smoothly inward before shattering
      for (const imp of s.implosions) {
        const prog = 1 - Math.max(0, imp.life / imp.maxLife);
        const eased = prog * prog * (3 - 2 * prog);
        const ix = imp.startX + (imp.targetX - imp.startX) * eased;
        const iy = imp.startY + (imp.targetY - imp.startY) * eased;
        const ir = imp.radius * (1 - eased * 0.58);
        drawTactileNode(
          ix,
          iy,
          Math.max(3, ir),
          imp.type,
          imp.rotation + eased * 120,
          Math.max(0.15, 1 - eased * 0.65),
          0,
          false,
          false
        );
      }

      // Zero-tutorial first-loop cue: faint animated dashed guide loop around two nearby orbs
      if (s.state === 'PLAYING' && s.tutorialAlpha > 0.01) {
        const orbs = s.nodes.filter((n) => n.type !== 'RED_HAZARD');
        let cx = s.tutorialCenter.x;
        let cy = s.tutorialCenter.y;
        let rx = s.tutorialRadius;
        let ry = s.tutorialRadius * 0.68;
        let rot = 0;
        if (orbs.length >= 2) {
          const a = orbs[0];
          const b = orbs[1];
          cx = (a.pos.x + b.pos.x) * 0.5;
          cy = (a.pos.y + b.pos.y) * 0.5;
          const dist = Math.hypot(b.pos.x - a.pos.x, b.pos.y - a.pos.y);
          rx = Math.max(58, Math.min(118, dist * 0.5 + 42));
          ry = Math.max(42, Math.min(64, rx * 0.66));
          rot = Math.atan2(b.pos.y - a.pos.y, b.pos.x - a.pos.x);
        }
        ctx.save();
        ctx.globalAlpha = s.tutorialAlpha * 0.72;
        ctx.translate(cx, cy);
        ctx.rotate(rot);
        ctx.setLineDash([7, 8]);
        ctx.lineDashOffset = -s.timeSec * 24;
        ctx.strokeStyle = 'rgba(244, 239, 230, 0.36)';
        ctx.lineWidth = 1.6;
        ctx.beginPath();
        ctx.ellipse(0, 0, rx, ry, 0, 0, Math.PI * 2);
        ctx.stroke();
        ctx.setLineDash([]);

        const ang = s.timeSec * 1.8;
        const gx = Math.cos(ang) * rx;
        const gy = Math.sin(ang) * ry;
        ctx.fillStyle = 'rgba(245, 196, 105, 0.24)';
        ctx.beginPath();
        ctx.arc(gx, gy, 10, 0, Math.PI * 2);
        ctx.fill();
        ctx.fillStyle = '#F4EFE6';
        ctx.beginPath();
        ctx.arc(gx, gy, 3.2, 0, Math.PI * 2);
        ctx.fill();
        ctx.restore();
      }

      // Fluid "Pearl-to-Gold" Lasso Trail with quadratic Bézier smoothing
      if (s.lasso.length >= 2) {
        const pts = s.lasso;
        const n = pts.length;
        const lerpRgb = (
          a: [number, number, number],
          b: [number, number, number],
          t: number
        ) => {
          const r = Math.round(a[0] + (b[0] - a[0]) * t);
          const g = Math.round(a[1] + (b[1] - a[1]) * t);
          const bl = Math.round(a[2] + (b[2] - a[2]) * t);
          return `rgb(${r}, ${g}, ${bl})`;
        };
        const pearl: [number, number, number] = hexToRgbTuple(activeTheme.lassoStart);
        const gold: [number, number, number] = hexToRgbTuple(activeTheme.lassoEnd);

        // Build smoothed quadratic curve segments
        const segs: { x0: number; y0: number; cx: number; cy: number; x1: number; y1: number; t: number }[] = [];
        if (n === 2) {
          segs.push({
            x0: pts[0].x,
            y0: pts[0].y,
            cx: (pts[0].x + pts[1].x) * 0.5,
            cy: (pts[0].y + pts[1].y) * 0.5,
            x1: pts[1].x,
            y1: pts[1].y,
            t: 0.25,
          });
        } else {
          for (let i = 1; i < n - 1; i++) {
            const p0 = i === 1 ? pts[0] : { x: (pts[i - 1].x + pts[i].x) * 0.5, y: (pts[i - 1].y + pts[i].y) * 0.5 };
            const p1 = pts[i];
            const p2 =
              i === n - 2
                ? pts[n - 1]
                : { x: (pts[i].x + pts[i + 1].x) * 0.5, y: (pts[i].y + pts[i + 1].y) * 0.5 };
            segs.push({
              x0: p0.x,
              y0: p0.y,
              cx: p1.x,
              cy: p1.y,
              x1: p2.x,
              y1: p2.y,
              t: i / Math.max(1, n - 2),
            });
          }
        }

        // Diegetic combo momentum: shift trail glow deeper into molten gold from x1 -> x5
        const momentumT = Math.min(1, Math.max(0, (s.loopStreak - 1) / 4));
        const warmGoldBoost = momentumT * 0.38;

        // Factor in how close the drawing tip is to looping back to start
        let closureBoost = 0;
        if (n >= 6) {
          const dxS = pts[n - 1].x - pts[0].x;
          const dyS = pts[n - 1].y - pts[0].y;
          const dist = Math.sqrt(dxS * dxS + dyS * dyS);
          closureBoost = Math.max(0, Math.min(0.45, (1 - dist / 140) * 0.45));
        }

        ctx.save();
        ctx.lineCap = 'round';
        ctx.lineJoin = 'round';

        // Soft outer luminous halo
        for (const seg of segs) {
          const mix = Math.min(1, seg.t * 0.88 + closureBoost + warmGoldBoost);
          ctx.strokeStyle = lerpRgb(pearl, gold, mix);
          ctx.globalAlpha = 0.14 + mix * (0.1 + momentumT * 0.06);
          ctx.lineWidth = 14 + mix * 4 + momentumT * 3;
          ctx.beginPath();
          ctx.moveTo(seg.x0, seg.y0);
          ctx.quadraticCurveTo(seg.cx, seg.cy, seg.x1, seg.y1);
          ctx.stroke();
        }

        // Smooth warm mid glow
        for (const seg of segs) {
          const mix = Math.min(1, seg.t * 0.92 + closureBoost + warmGoldBoost);
          ctx.strokeStyle = lerpRgb(pearl, gold, mix);
          ctx.globalAlpha = 0.42 + mix * (0.14 + momentumT * 0.08);
          ctx.lineWidth = 5.4 + mix * 1.4 + momentumT * 0.8;
          ctx.beginPath();
          ctx.moveTo(seg.x0, seg.y0);
          ctx.quadraticCurveTo(seg.cx, seg.cy, seg.x1, seg.y1);
          ctx.stroke();
        }

        // Crisp luminous core
        for (const seg of segs) {
          const mix = Math.min(1, seg.t * 0.95 + closureBoost + warmGoldBoost);
          ctx.strokeStyle = lerpRgb([255, 255, 255], [252, 224, 152], mix);
          ctx.globalAlpha = 0.96;
          ctx.lineWidth = 2.3;
          ctx.beginPath();
          ctx.moveTo(seg.x0, seg.y0);
          ctx.quadraticCurveTo(seg.cx, seg.cy, seg.x1, seg.y1);
          ctx.stroke();
        }

        // Delicate pearl start anchor that warms toward gold near closure
        if (n >= 5) {
          const st = pts[0];
          const pulse = 1 + 0.1 * Math.sin(s.timeSec * 5.2);
          ctx.strokeStyle = lerpRgb(pearl, gold, Math.min(1, closureBoost * 2.1));
          ctx.globalAlpha = 0.55 + closureBoost * 0.65;
          ctx.lineWidth = 1.4;
          ctx.beginPath();
          ctx.arc(st.x, st.y, 11 * pulse, 0, Math.PI * 2);
          ctx.stroke();

          ctx.fillStyle = '#F8FAFC';
          ctx.globalAlpha = 0.85;
          ctx.beginPath();
          ctx.arc(st.x, st.y, 2.8, 0, Math.PI * 2);
          ctx.fill();
        }
        ctx.restore();
      }

      // Delicate glass-shatter shards & soft luminous droplets
      for (const p of s.particles) {
        const a = Math.max(0, p.life / p.maxLife);
        ctx.save();
        if (p.shard) {
          ctx.translate(p.x, p.y);
          ctx.rotate(p.angle ?? 0);
          ctx.globalAlpha = a * 0.78;
          const sz = p.radius * (0.45 + 0.55 * a);
          const asp = p.aspect ?? 0.55;
          ctx.beginPath();
          ctx.moveTo(-sz, -sz * asp * 0.4);
          ctx.lineTo(sz * 0.9, -sz * asp);
          ctx.lineTo(sz * 0.35, sz * asp);
          ctx.closePath();
          ctx.fillStyle = p.color;
          ctx.fill();
          ctx.strokeStyle = 'rgba(255, 255, 255, 0.55)';
          ctx.lineWidth = 0.65;
          ctx.stroke();
        } else {
          ctx.globalAlpha = a * 0.85;
          ctx.fillStyle = p.color;
          ctx.beginPath();
          ctx.arc(p.x, p.y, p.radius * (0.35 + 0.65 * a), 0, Math.PI * 2);
          ctx.fill();
        }
        ctx.restore();
      }

      for (const c of s.callouts) {
        ctx.save();
        ctx.globalAlpha = Math.max(0, c.life / c.maxLife) * 0.92;
        ctx.fillStyle = c.color;
        ctx.font = `600 ${Math.round(13 * c.scale)}px "Plus Jakarta Sans", sans-serif`;
        ctx.textAlign = 'center';
        ctx.fillText(c.text, c.x, c.y);
        ctx.restore();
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
      webSoundEngine.stopDrawHum();
    };
  }, [finalizeGameOver, handleDefeatBreach, syncHud]);

  const getPt = (e: React.PointerEvent<HTMLCanvasElement>): Vec2 => {
    const rect = e.currentTarget.getBoundingClientRect();
    return { x: e.clientX - rect.left, y: e.clientY - rect.top };
  };

  interface LobeOutcome {
    valid: boolean;
    releasedPrismOnly: boolean;
    armedShattered: boolean;
    centroid: Vec2;
    loopGain: number;
    poppedCount: number;
    coinGain: number;
    hadChain: boolean;
    hadPrismLens: boolean;
    polaritySynced: boolean;
    polarityMismatch: boolean;
    syncedRing: OuterRingColor | null;
    syncMult: number;
    dormantPhaseBonus: number;
    capturedNodes?: { x: number; y: number; type: string }[];
  }

  const evaluateLobe = (
    s: typeof simRef.current,
    polygon: Vec2[],
    edgeMagnetPx: number,
    isDualMember = false
  ): LobeOutcome => {
    const cx = polygon.reduce((acc, p) => acc + p.x, 0) / polygon.length;
    const cy = polygon.reduce((acc, p) => acc + p.y, 0) / polygon.length;
    const centroid = { x: cx, y: cy };

    const empty: LobeOutcome = {
      valid: false,
      releasedPrismOnly: false,
      armedShattered: false,
      centroid,
      loopGain: 0,
      poppedCount: 0,
      coinGain: 0,
      hadChain: false,
      hadPrismLens: false,
      polaritySynced: false,
      polarityMismatch: false,
      syncedRing: null,
      syncMult: 1,
      dormantPhaseBonus: 0,
    };

    // Pulse Wave Go/No-Go check: trapping an ARMED Phase Node inside a closed loop shatters the lasso (never in Zen)
    const trappedArmed =
      s.gameMode === 'ZEN'
        ? undefined
        : s.nodes.find(
            (n) =>
              n.isPhaseNode &&
              n.phaseArmed &&
              isNodeCapturedByPolygon(n.pos, n.hitRadius, polygon, 2)
          );
    if (trappedArmed) {
      trappedArmed.nearMissGlow = 1;
      const stride = Math.max(1, Math.floor(s.lasso.length / 10));
      for (let i = 0; i < s.lasso.length; i += stride) {
        const lp = s.lasso[i];
        spawnBurst(s, lp.x, lp.y, i % 2 === 0 ? '#DC475A' : '#F8FAFC', 4, true);
      }
      spawnBurst(s, trappedArmed.pos.x, trappedArmed.pos.y, '#DC475A', 16, true);
      emitRipples(s, trappedArmed.pos.x, trappedArmed.pos.y, 2, 86, 0.28, '#DC475A');
      s.shakeAmp = 9.5;
      s.combo = 1;
      s.loopStreak = 0;
      s.syncChain = 0;
      s.comboTimer = 0;
      webSoundEngine.playLassoShatterThud();
      const isDaily = s.gameMode === 'DAILY';
      if (isDaily) {
        s.dailyPenaltyCount += 1;
        s.dailyRemaining = Math.max(0, s.dailyRemaining - DAILY_HAZARD_PENALTY_SEC);
      }
      s.callouts.push({
        text: isDaily ? 'ARMED • -5.0s' : 'ARMED • SHATTERED',
        x: trappedArmed.pos.x,
        y: trappedArmed.pos.y - 20,
        vy: -34,
        color: '#F26D7D',
        life: 0.88,
        maxLife: 0.88,
        scale: isDaily ? 1.04 : 0.94,
      });
      if (isDaily && s.dailyRemaining <= 0) {
        finalizeGameOver(s, 'TIME UP');
      }
      return { ...empty, armedShattered: true };
    }

    const initial: GameNode[] = [];
    for (let i = s.nodes.length - 1; i >= 0; i--) {
      const n = s.nodes[i];
      if (n.type !== 'RED_HAZARD' && isNodeCapturedByPolygon(n.pos, n.hitRadius, polygon, edgeMagnetPx)) {
        initial.push(n);
        s.nodes.splice(i, 1);
      }
    }

    if (initial.length === 0) {
      return empty;
    }

    // Solo Prism Orb capture: yields 0 points and gently releases it back into the arena (no combo break)
    const prismNodes = initial.filter((n) => n.type === 'PRISM');
    const nonPrismInitial = initial.filter((n) => n.type !== 'PRISM');
    if (prismNodes.length > 0 && nonPrismInitial.length === 0) {
      for (const pNode of prismNodes) {
        const angle = Math.atan2(pNode.pos.y - cy, pNode.pos.x - cx);
        pNode.vel.x = Math.cos(angle) * 32;
        pNode.vel.y = Math.sin(angle) * 32;
        pNode.spawnGrace = 0.25;
        s.nodes.push(pNode);
        emitRipples(s, pNode.pos.x, pNode.pos.y, 1, 76, 0.24, '#D8F8FF');
      }
      webSoundEngine.playPrismShimmer();
      s.callouts.push({
        text: 'PRISM • +ORB',
        x: cx,
        y: cy - 12,
        vy: -28,
        color: '#DFF6FF',
        life: 0.8,
        maxLife: 0.8,
        scale: 0.92,
      });
      return { ...empty, releasedPrismOnly: true };
    }

    const popped: GameNode[] = [...initial];
    const queue: GameNode[] = nonPrismInitial.filter((n) => n.type === 'MAGENTA_PULSE');
    let hadChain = false;
    const zapRadius = 155 + s.upgrades.fever_magnet * 12;
    const zapSq = zapRadius * zapRadius;

    while (queue.length > 0) {
      const src = queue.shift()!;
      s.shockwaves.push({
        x: src.pos.x,
        y: src.pos.y,
        radius: 10,
        maxRadius: zapRadius,
        color: '#E879F9',
        life: 0.36,
        maxLife: 0.36,
      });

      for (let i = s.nodes.length - 1; i >= 0; i--) {
        const cand = s.nodes[i];
        if (cand.type === 'RED_HAZARD' || cand.type === 'PRISM') continue;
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

    // Prism 2× Multiplier Lens: draw crisp iridescent refraction beams from Prism to every captured orb
    const hadPrismLens = prismNodes.length > 0 && nonPrismInitial.length > 0;
    if (hadPrismLens) {
      const prismTargets = popped.filter((n) => n.type !== 'PRISM');
      prismNodes.forEach((pNode) => {
        prismTargets.forEach((target, idx) => {
          s.zaps.push({
            x1: pNode.pos.x,
            y1: pNode.pos.y,
            x2: target.pos.x,
            y2: target.pos.y,
            color: idx % 2 === 0 ? '#E2F6FF' : '#F5D38E',
            life: 0.46,
            maxLife: 0.46,
            straight: true,
          });
        });
      });
      webSoundEngine.playPrismShimmer();
    }

    s.loopStreak += 1;
    const streakMult = Math.min(5, Math.max(1, s.loopStreak));
    s.combo = Math.min(30, s.combo + popped.length);
    s.comboTimer = 4.2 + s.upgrades.combo_multiplier * 0.5 + s.titlePerks.polarity_link * 0.8;
    const fMult = s.feverTime > 0 ? 2 : 1;

    // Polarity Wave Stroop outer-ring matching rule (Prism orbs are neutral wildcards)
    let polaritySynced = false;
    let polarityMismatch = false;
    let syncedRing: OuterRingColor | null = null;
    if (s.waveType === 'POLARITY') {
      const ringCandidates = nonPrismInitial.filter((n) => !n.isPhaseNode && n.outerRing);
      const ringSet = new Set(ringCandidates.map((n) => n.outerRing as OuterRingColor));
      if (ringCandidates.length >= 2 && ringSet.size === 1) {
        polaritySynced = true;
        syncedRing = Array.from(ringSet)[0];
        s.syncChain = Math.min(5, s.syncChain + 1);
        s.runPolaritySyncs += 1;
        advanceTitleTrials('POLARITY_CHAIN', 1, false);
        for (let i = 0; i < ringCandidates.length - 1; i++) {
          s.zaps.push({
            x1: ringCandidates[i].pos.x,
            y1: ringCandidates[i].pos.y,
            x2: ringCandidates[i + 1].pos.x,
            y2: ringCandidates[i + 1].pos.y,
            color: '#FFF3D6',
            life: 0.44,
            maxLife: 0.44,
            straight: true,
          });
        }
        webSoundEngine.playSyncChime(s.syncChain);
      } else if (ringCandidates.length === 1 && ringSet.size === 1 && isDualMember) {
        syncedRing = Array.from(ringSet)[0];
      } else if (ringSet.size >= 2) {
        polarityMismatch = true;
        s.syncChain = 0;
      }
    }

    let pts = 0;
    let goldCount = 0;
    let dormantPhaseBonus = 0;
    const staggerSec = popped.length > 1 ? Math.min(0.032, 0.09 / popped.length) : 0;
    popped.forEach((n, idx) => {
      if (n.type === 'PRISM') {
        // Prism multiplies loop score rather than adding flat base points
      } else if (n.isPhaseNode && !n.phaseArmed) {
        pts += 300;
        dormantPhaseBonus += 300;
      } else {
        pts += n.type === 'GOLD' ? 350 : n.type === 'MAGENTA_PULSE' ? 200 : 100;
      }
      if (n.type === 'GOLD') goldCount += 1;
      const delay = idx * staggerSec;
      s.implosions.push({
        startX: n.pos.x,
        startY: n.pos.y,
        targetX: cx,
        targetY: cy,
        type: n.type,
        radius: n.radius,
        rotation: n.rotation,
        delay,
        life: 0.12,
        maxLife: 0.12,
        shattered: false,
      });
      webSoundEngine.playNodePopChime(
        idx,
        streakMult,
        n.type === 'GOLD' || n.type === 'PRISM' || polaritySynced,
        0.04 + delay
      );
    });

    const comboScoreMult = 1 + s.upgrades.combo_multiplier * 0.1;
    const syncMult = polaritySynced ? Math.max(2, s.syncChain + 1) : 1;
    const prismMult = hadPrismLens ? 2 : 1;
    const loopGain = polarityMismatch
      ? Math.round(pts * prismMult)
      : Math.round(pts * (polaritySynced ? syncMult : s.combo) * fMult * comboScoreMult * prismMult);

    const comboCoinBase = s.combo >= 12 ? 3 : s.combo >= 8 ? 2 : s.combo >= 5 ? 1 : 0;
    const rawCoinDrops = goldCount + comboCoinBase + (hadPrismLens ? 1 : 0);
    const coinMult = (1 + s.upgrades.coin_surge * 0.15) * (s.isVip ? 1.25 : 1);
    const coinGain = rawCoinDrops > 0 ? Math.max(1, Math.ceil(rawCoinDrops * coinMult)) : 0;

    return {
      valid: true,
      releasedPrismOnly: false,
      armedShattered: false,
      centroid,
      loopGain,
      poppedCount: popped.length,
      coinGain,
      hadChain,
      hadPrismLens,
      polaritySynced,
      polarityMismatch,
      syncedRing,
      syncMult,
      dormantPhaseBonus,
      capturedNodes: popped.map((n) => ({ x: n.pos.x, y: n.pos.y, type: n.type })),
    };
  };

  const applyRazorAndProgress = (
    s: typeof simRef.current,
    totalLoopGain: number,
    totalPopped: number,
    totalCoinGain: number,
    hadChain: boolean,
    bonusComboMomentum = false
  ) => {
    const razorMult = 1 + s.titlePerks.razor_bonus * 0.25;
    const perGrazeBonus = Math.round(500 * razorMult);
    let nearMissBonus = 0;
    if (s.grazedHazards.size > 0) {
      const grazeCount = s.grazedHazards.size;
      s.runNearMisses += grazeCount;
      advanceTitleTrials('NEAR_MISS', grazeCount, false);
      s.grazedHazards.forEach((hPos) => {
        nearMissBonus += perGrazeBonus;
        s.callouts.push({
          text: `RAZOR CLOSE • +${perGrazeBonus.toLocaleString()}`,
          x: hPos.x,
          y: hPos.y - 24,
          vy: -32,
          color: '#F5C469',
          life: 1.05,
          maxLife: 1.05,
          scale: 0.9,
        });
        emitRipples(s, hPos.x, hPos.y, 1, 78, 0.25, '#F5C469');
      });
    }

    if (s.tutorialActive) {
      s.tutorialActive = false;
      s.hasSeenTutorial = true;
      try {
        localStorage.setItem(KEY_TUTORIAL, 'true');
      } catch {
        // ignore
      }
    }

    if (s.grazedHazards.size > 0) {
      triggerHaptic([8, 25, 12]);
    } else if (bonusComboMomentum) {
      triggerHaptic([14, 22, 18]);
    } else {
      triggerHaptic(12);
    }

    const gain = totalLoopGain + nearMissBonus;
    s.score += gain;
    s.lastScoreGain = gain;
    s.lastScoreGainTimer = 2.2;
    s.runCoins += totalCoinGain;
    if (s.gameMode === 'ENDLESS' && s.score > s.highScore) {
      s.highScore = s.score;
      localStorage.setItem(KEY_HIGH, String(s.highScore));
    } else if (s.gameMode === 'DAILY' && s.score > s.dailyBest) {
      s.dailyBest = s.score;
      s.runBeatDailyBest = true;
      saveDailyBest(s.dailySeedDate, s.dailyBest);
    }
    advanceMissions('SCORE_SINGLE_RUN', s.score, true);
    if (totalCoinGain > 0) advanceMissions('COLLECT_COINS', totalCoinGain, false);
    if (hadChain) advanceMissions('TRIGGER_ZAP', 1, false);

    s.overload = Math.max(0, s.overload - (0.14 + totalPopped * 0.055));
    if (s.feverTime <= 0) {
      const feverGain =
        (0.08 + totalPopped * 0.055) *
        (1 + s.upgrades.fever_magnet * 0.12) *
        (s.isVip ? 2 : 1) *
        (bonusComboMomentum ? 1.5 : 1);
      s.fever = Math.min(1, s.fever + feverGain);
      if (s.fever >= 1) {
        s.feverTime = 8;
        convertHazardsToGold(s, 'FEVER MODE · 8s');
        webSoundEngine.playFeverFanfare();
      }
    }
  };

  const triggerDualSyncVisuals = (
    s: typeof simRef.current,
    centroidA: Vec2,
    centroidB: Vec2,
    totalGain: number,
    hasDifferentRings: boolean,
    hadPrismLens: boolean
  ) => {
    const midX = (centroidA.x + centroidB.x) * 0.5;
    const midY = (centroidA.y + centroidB.y) * 0.5;
    // Double combo momentum bonus
    s.loopStreak += 1;
    s.combo = Math.min(30, s.combo + 4);
    s.comboTimer = Math.max(s.comboTimer, 5.2 + s.upgrades.combo_multiplier * 0.5);
    // Twin concentric ripples radiating from both lobe centers
    emitRipples(s, centroidA.x, centroidA.y, 3, 148, 0.3, '#E2F6FF');
    emitRipples(s, centroidB.x, centroidB.y, 3, 148, 0.3, '#F5C469');
    s.zaps.push({
      x1: centroidA.x,
      y1: centroidA.y,
      x2: centroidB.x,
      y2: centroidB.y,
      color: '#FFF3D6',
      life: 0.55,
      maxLife: 0.55,
      straight: true,
    });
    webSoundEngine.playDualSyncChord();
    const label = hadPrismLens
      ? `DUAL SYNC • x6 +2x PRISM`
      : hasDifferentRings
        ? `DUAL SYNC • x6`
        : `DUAL SYNC • x6`;
    s.callouts.push({
      text: label,
      x: midX,
      y: midY - 12,
      vy: -36,
      color: '#FFF3D6',
      life: 1.25,
      maxLife: 1.25,
      scale: 1.22,
    });
    s.callouts.push({
      text: `+${totalGain.toLocaleString()}`,
      x: midX,
      y: midY + 14,
      vy: -26,
      color: '#F5C469',
      life: 1.1,
      maxLife: 1.1,
      scale: 1.0,
    });
  };

  const resolveDualLoop = (s: typeof simRef.current, polyA: Vec2[], polyB: Vec2[]) => {
    const activeStreakTier = Math.min(5, Math.max(1, s.loopStreak));
    const edgeMagnetPx = 6 + (activeStreakTier - 1) * 5.5 + s.titlePerks.magnetic_snap * 6;
    const outA = evaluateLobe(s, polyA, edgeMagnetPx, true);
    const outB = evaluateLobe(s, polyB, edgeMagnetPx, true);

    if (outA.armedShattered || outB.armedShattered) {
      s.recentLobe = null;
      s.isDrawing = false;
      s.lasso = [];
      s.lassoLengthPx = 0;
      s.grazedIds.clear();
      s.grazedHazards.clear();
      webSoundEngine.stopDrawHum();
      syncHud();
      return;
    }

    if (outA.valid && outB.valid) {
      const hasDiffRings =
        Boolean(outA.syncedRing && outB.syncedRing && outA.syncedRing !== outB.syncedRing);
      const dualBonusMult = hasDiffRings ? 1.8 : 1.5;
      const totalLoopGain = Math.round((outA.loopGain + outB.loopGain) * dualBonusMult);
      const totalPopped = outA.poppedCount + outB.poppedCount;
      const totalCoins = outA.coinGain + outB.coinGain + (hasDiffRings ? 2 : 1);
      const hadPrismLens = outA.hadPrismLens || outB.hadPrismLens;

      s.hitStop = 0.036;
      s.shakeAmp = Math.min(8.0, 3.2 + totalPopped * 0.7);
      s.flashes.push({
        vertices: polyA,
        fill: 'rgba(226, 246, 255, 0.18)',
        stroke: 'rgba(226, 246, 255, 0.92)',
        life: 0.44,
        maxLife: 0.44,
      });
      s.flashes.push({
        vertices: polyB,
        fill: 'rgba(245, 196, 105, 0.18)',
        stroke: 'rgba(245, 196, 105, 0.92)',
        life: 0.44,
        maxLife: 0.44,
      });

      applyRazorAndProgress(s, totalLoopGain, totalPopped, totalCoins, outA.hadChain || outB.hadChain, true);
      if (s.gameMode !== 'ZEN' && totalLoopGain > (s.peakLoop?.score ?? 0)) {
        s.peakLoop = normalizePeakLoop(
          [polyA, polyB],
          [...(outA.capturedNodes ?? []), ...(outB.capturedNodes ?? [])],
          totalLoopGain,
          hadPrismLens,
          true
        );
      }
      triggerDualSyncVisuals(s, outA.centroid, outB.centroid, totalLoopGain, hasDiffRings, hadPrismLens);
      s.recentLobe = null;
      s.isDrawing = false;
      s.lasso = [];
      s.lassoLengthPx = 0;
      s.grazedIds.clear();
      s.grazedHazards.clear();
      webSoundEngine.stopDrawHum();
      syncHud();
      return;
    }

    // Fallback: if only one lobe captured valid orbs, finalize that lobe cleanly
    const onlyValid = outA.valid ? { out: outA, poly: polyA } : outB.valid ? { out: outB, poly: polyB } : null;
    if (!onlyValid) {
      if (!outA.releasedPrismOnly && !outB.releasedPrismOnly) {
        webSoundEngine.playEmptyLoop();
        s.loopStreak = 0;
        s.syncChain = 0;
        s.combo = 1;
        s.comboTimer = 0;
      }
      s.recentLobe = null;
      s.isDrawing = false;
      s.lasso = [];
      s.lassoLengthPx = 0;
      s.grazedIds.clear();
      s.grazedHazards.clear();
      webSoundEngine.stopDrawHum();
      syncHud();
      return;
    }

    const { out, poly } = onlyValid;
    const streakMult = Math.min(5, Math.max(1, s.loopStreak));
    const momentumT = (streakMult - 1) / 4;
    applyRazorAndProgress(s, out.loopGain, out.poppedCount, out.coinGain, out.hadChain, false);
    if (s.gameMode !== 'ZEN' && out.loopGain > (s.peakLoop?.score ?? 0)) {
      s.peakLoop = normalizePeakLoop(
        [poly],
        out.capturedNodes ?? [],
        out.loopGain,
        out.hadPrismLens,
        false
      );
    }
    s.hitStop = 0.03;
    s.shakeAmp = Math.min(7.0, 2.0 + out.poppedCount * 0.75 + momentumT * 1.4);
    emitRipples(s, out.centroid.x, out.centroid.y, 3, Math.min(172, 92 + out.poppedCount * 16 + momentumT * 18), 0.24 + momentumT * 0.08, out.hadPrismLens ? '#E2F6FF' : '#F5C469');
    s.flashes.push({
      vertices: poly,
      fill: out.hadPrismLens ? 'rgba(226, 246, 255, 0.20)' : `rgba(245, 196, 105, ${(0.13 + momentumT * 0.16).toFixed(3)})`,
      stroke: out.hadPrismLens ? 'rgba(226, 246, 255, 0.94)' : momentumT > 0.35 ? 'rgba(245, 196, 105, 0.94)' : 'rgba(248, 250, 252, 0.85)',
      life: 0.36 + momentumT * 0.12,
      maxLife: 0.36 + momentumT * 0.12,
    });
    const calloutLabel = out.hadPrismLens
      ? `+${out.loopGain.toLocaleString()} • +2x PRISM`
      : out.polaritySynced
        ? `+${out.loopGain.toLocaleString()} • x${out.syncMult}`
        : out.dormantPhaseBonus > 0
          ? `+${out.loopGain.toLocaleString()} • DORMANT`
          : !out.polarityMismatch && streakMult >= 2
            ? `+${out.loopGain.toLocaleString()} • x${streakMult}`
            : `+${out.loopGain.toLocaleString()}`;
    s.callouts.push({
      text: calloutLabel,
      x: out.centroid.x,
      y: out.centroid.y,
      vy: -36,
      color: out.hadPrismLens ? '#E2F6FF' : out.polaritySynced ? '#FFF3D6' : out.polarityMismatch ? '#CBD5E1' : streakMult >= 2 ? '#F5C469' : '#F8FAFC',
      life: 0.98,
      maxLife: 0.98,
      scale: out.hadPrismLens || out.polaritySynced || out.poppedCount >= 3 || streakMult >= 3 ? 1.14 : 0.98,
    });
    s.recentLobe = null;
    s.isDrawing = false;
    s.lasso = [];
    s.lassoLengthPx = 0;
    s.grazedIds.clear();
    s.grazedHazards.clear();
    webSoundEngine.stopDrawHum();
    syncHud();
  };

  const resolveLoop = (
    s: typeof simRef.current,
    polygon: Vec2[],
    crossingPoint?: Vec2,
    continueFromCrossing?: Vec2
  ) => {
    const activeStreakTier = Math.min(5, Math.max(1, s.loopStreak));
    const edgeMagnetPx = 6 + (activeStreakTier - 1) * 5.5 + s.titlePerks.magnetic_snap * 6;

    // Interactive Live Title Screen: gently pop ambient frosted-glass orbs without score/penalties
    if (s.state === 'TITLE') {
      const capturedTitle: GameNode[] = [];
      for (let i = s.nodes.length - 1; i >= 0; i--) {
        const n = s.nodes[i];
        if (isNodeCapturedByPolygon(n.pos, n.hitRadius, polygon, edgeMagnetPx + 8)) {
          capturedTitle.push(n);
          s.nodes.splice(i, 1);
        }
      }
      const cxT = polygon.reduce((acc, p) => acc + p.x, 0) / polygon.length;
      const cyT = polygon.reduce((acc, p) => acc + p.y, 0) / polygon.length;
      if (capturedTitle.length > 0) {
        capturedTitle.forEach((n, idx) => {
          s.implosions.push({
            startX: n.pos.x,
            startY: n.pos.y,
            targetX: cxT,
            targetY: cyT,
            type: n.type,
            radius: n.radius,
            rotation: n.rotation,
            delay: idx * 0.025,
            life: 0.12,
            maxLife: 0.12,
            shattered: false,
          });
          webSoundEngine.playNodePopChime(idx, 2, n.type === 'GOLD', 0.03 + idx * 0.025);
        });
        emitRipples(s, cxT, cyT, 2, 118, 0.24, '#F5C469');
        s.flashes.push({
          vertices: polygon,
          fill: 'rgba(245, 196, 105, 0.12)',
          stroke: 'rgba(248, 250, 252, 0.72)',
          life: 0.34,
          maxLife: 0.34,
        });
        triggerHaptic(12);
      } else {
        emitRipples(s, cxT, cyT, 1, 72, 0.14, '#E2E8F0');
        webSoundEngine.playEmptyLoop();
      }
      webSoundEngine.stopDrawHum();
      s.lasso = [];
      s.lassoLengthPx = 0;
      s.isDrawing = false;
      return;
    }

    const out = evaluateLobe(s, polygon, edgeMagnetPx, false);

    if (out.armedShattered) {
      s.recentLobe = null;
      s.isDrawing = false;
      s.lasso = [];
      s.lassoLengthPx = 0;
      s.grazedIds.clear();
      s.grazedHazards.clear();
      webSoundEngine.stopDrawHum();
      syncHud();
      return;
    }

    if (out.releasedPrismOnly) {
      s.recentLobe = null;
      s.lasso = [];
      s.lassoLengthPx = 0;
      s.isDrawing = false;
      s.grazedIds.clear();
      s.grazedHazards.clear();
      webSoundEngine.stopDrawHum();
      syncHud();
      return;
    }

    if (!out.valid) {
      webSoundEngine.playEmptyLoop();
      s.recentLobe = null;
      s.loopStreak = 0;
      s.syncChain = 0;
      s.combo = 1;
      s.comboTimer = 0;
      s.lasso = [];
      s.lassoLengthPx = 0;
      s.isDrawing = false;
      s.grazedIds.clear();
      s.grazedHazards.clear();
      return;
    }

    // Check continuous crossing continuation for Figure-8 Dual Sync
    const prevLobe = s.recentLobe;
    const lobeSep = prevLobe
      ? Math.hypot(out.centroid.x - prevLobe.centroid.x, out.centroid.y - prevLobe.centroid.y)
      : 0;
    const isContinuousDualSync =
      Boolean(prevLobe) &&
      s.timeSec - (prevLobe?.timeSec ?? 0) <= 1.25 &&
      lobeSep >= 34;

    if (isContinuousDualSync && prevLobe) {
      const hasDiffRings = Boolean(
        prevLobe.outerRing && out.syncedRing && prevLobe.outerRing !== out.syncedRing
      );
      const bonusGain = Math.round(out.loopGain * (hasDiffRings ? 1.8 : 1.5));
      applyRazorAndProgress(s, bonusGain, out.poppedCount, out.coinGain + (hasDiffRings ? 2 : 1), out.hadChain, true);
      if (s.gameMode !== 'ZEN' && bonusGain > (s.peakLoop?.score ?? 0)) {
        s.peakLoop = normalizePeakLoop(
          [polygon],
          out.capturedNodes ?? [],
          bonusGain,
          out.hadPrismLens,
          true
        );
      }
      s.hitStop = 0.036;
      s.shakeAmp = Math.min(8.0, 3.2 + out.poppedCount * 0.75);
      s.flashes.push({
        vertices: polygon,
        fill: 'rgba(226, 246, 255, 0.2)',
        stroke: 'rgba(245, 196, 105, 0.94)',
        life: 0.44,
        maxLife: 0.44,
      });
      triggerDualSyncVisuals(s, prevLobe.centroid, out.centroid, bonusGain, hasDiffRings, out.hadPrismLens);
      s.recentLobe = null;
      s.isDrawing = false;
      s.lasso = [];
      s.lassoLengthPx = 0;
      s.grazedIds.clear();
      s.grazedHazards.clear();
      webSoundEngine.stopDrawHum();
      syncHud();
      return;
    }

    const streakMult = Math.min(5, Math.max(1, s.loopStreak));
    const momentumT = (streakMult - 1) / 4;
    applyRazorAndProgress(s, out.loopGain, out.poppedCount, out.coinGain, out.hadChain, false);
    if (s.gameMode !== 'ZEN' && out.loopGain > (s.peakLoop?.score ?? 0)) {
      s.peakLoop = normalizePeakLoop(
        [polygon],
        out.capturedNodes ?? [],
        out.loopGain,
        out.hadPrismLens,
        false
      );
    }

    // Crisp 30ms micro-hitstop freeze-frame on loop closure
    s.hitStop = 0.03;
    s.shakeAmp = Math.min(7.0, 2.0 + out.poppedCount * 0.75 + momentumT * 1.4);

    // Subtle concentric water ripples radiating from loop center
    emitRipples(
      s,
      out.centroid.x,
      out.centroid.y,
      3,
      Math.min(172, 92 + out.poppedCount * 16 + momentumT * 18),
      0.24 + momentumT * 0.08,
      out.hadPrismLens ? '#E2F6FF' : '#F5C469'
    );

    s.flashes.push({
      vertices: polygon,
      fill: out.hadPrismLens
        ? 'rgba(226, 246, 255, 0.20)'
        : `rgba(245, 196, 105, ${(0.13 + momentumT * 0.16).toFixed(3)})`,
      stroke: out.hadPrismLens
        ? 'rgba(226, 246, 255, 0.94)'
        : momentumT > 0.35
          ? 'rgba(245, 196, 105, 0.94)'
          : 'rgba(248, 250, 252, 0.85)',
      life: 0.36 + momentumT * 0.12,
      maxLife: 0.36 + momentumT * 0.12,
    });
    const calloutLabel = out.hadPrismLens
      ? `+${out.loopGain.toLocaleString()} • +2x PRISM`
      : out.polaritySynced
        ? `+${out.loopGain.toLocaleString()} • x${out.syncMult}`
        : out.dormantPhaseBonus > 0
          ? `+${out.loopGain.toLocaleString()} • DORMANT`
          : !out.polarityMismatch && streakMult >= 2
            ? `+${out.loopGain.toLocaleString()} • x${streakMult}`
            : `+${out.loopGain.toLocaleString()}`;
    s.callouts.push({
      text: calloutLabel,
      x: out.centroid.x,
      y: out.centroid.y,
      vy: -36,
      color: out.hadPrismLens
        ? '#E2F6FF'
        : out.polaritySynced
          ? '#FFF3D6'
          : out.polarityMismatch
            ? '#CBD5E1'
            : streakMult >= 2
              ? '#F5C469'
              : '#F8FAFC',
      life: 0.96,
      maxLife: 0.96,
      scale: out.hadPrismLens || out.polaritySynced || out.poppedCount >= 3 || streakMult >= 3 ? 1.14 : 0.98,
    });

    // Save recentLobe & allow continuous figure-8 continuation when player crosses without lifting
    if (crossingPoint && continueFromCrossing && s.state === 'PLAYING') {
      s.recentLobe = {
        centroid: out.centroid,
        outerRing: out.syncedRing,
        timeSec: s.timeSec,
        count: out.poppedCount,
        crossingPoint: { ...crossingPoint },
        polaritySynced: out.polaritySynced,
      };
      s.lasso = [{ ...crossingPoint }, { ...continueFromCrossing }];
      s.lassoLengthPx = Math.hypot(
        continueFromCrossing.x - crossingPoint.x,
        continueFromCrossing.y - crossingPoint.y
      );
      s.isDrawing = true;
    } else {
      s.recentLobe = null;
      webSoundEngine.stopDrawHum();
      s.lasso = [];
      s.lassoLengthPx = 0;
      s.isDrawing = false;
    }
    s.grazedIds.clear();
    s.grazedHazards.clear();
    syncHud();
  };

  const handlePointerDown = (e: React.PointerEvent<HTMLCanvasElement>) => {
    const s = simRef.current;
    if (
      (s.state !== 'PLAYING' && s.state !== 'TITLE') ||
      s.shopOpen ||
      s.adBreakPhase === 'PRE_AD_COUNTDOWN' ||
      s.adBreakPhase === 'AD_SHOWING'
    ) {
      return;
    }
    const pt = getPt(e);
    emitRipples(s, pt.x, pt.y, 2, 74, 0.18, '#F8FAFC');
    e.currentTarget.setPointerCapture(e.pointerId);
    s.isDrawing = true;
    s.lasso = [pt];
    s.lassoLengthPx = 0;
    s.grazedIds.clear();
    s.grazedHazards.clear();
    s.tickCount = 0;
    webSoundEngine.updateDrawHum(0, Math.min(5, Math.max(1, s.loopStreak + 1)));
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLCanvasElement>) => {
    const s = simRef.current;
    if (
      (s.state !== 'PLAYING' && s.state !== 'TITLE') ||
      s.shopOpen ||
      s.adBreakPhase === 'PRE_AD_COUNTDOWN' ||
      s.adBreakPhase === 'AD_SHOWING' ||
      !s.isDrawing ||
      s.lasso.length === 0
    ) {
      return;
    }
    const pt = getPt(e);
    const last = s.lasso[s.lasso.length - 1];
    const dx = pt.x - last.x;
    const dy = pt.y - last.y;
    const distSq = dx * dx + dy * dy;
    if (distSq < 64) return;

    s.lasso.push(pt);
    s.lassoLengthPx += Math.sqrt(distSq);
    s.tickCount++;
    const streakMult = Math.min(5, Math.max(1, s.loopStreak + 1));
    webSoundEngine.updateDrawHum(s.lassoLengthPx, streakMult);

    if (s.lassoLengthPx > 14) {
      for (const n of s.nodes) {
        const isArmedPhase = Boolean(n.isPhaseNode && n.phaseArmed);
        if ((n.type !== 'RED_HAZARD' && !isArmedPhase) || n.spawnGrace > 0) continue;
        const dSq = pointToSegmentDistanceSq(n.pos, last, pt);
        const pulseMult = !isArmedPhase && n.pulseActiveTimer > 0 ? 1.55 : 1;
        const lethalRadius = n.radius * pulseMult + 2.5;
        if (dSq <= lethalRadius * lethalRadius) {
        if (s.reviveInvuln > 0) {
          if (!s.grazedIds.has(n.id)) {
            s.grazedIds.add(n.id);
            spawnBurst(s, n.pos.x, n.pos.y, '#00F0FF', 10);
          }
          continue;
        }
        if (s.shieldCharges > 0) {
          s.shieldCharges -= 1;
          n.type = 'GOLD';
          n.radius = computeVisualRadius('GOLD', s.width);
          n.hitRadius = computeHitRadius('GOLD', n.radius);
          n.telegraphTimer = 0;
          n.pulseActiveTimer = 0;
          n.nearMissGlow = 0;
          s.shockwaves.push({
            x: n.pos.x,
            y: n.pos.y,
            radius: 8,
            maxRadius: 110,
            color: '#00F0FF',
            life: 0.35,
            maxLife: 0.35,
          });
          spawnBurst(s, n.pos.x, n.pos.y, '#00F0FF', 22, true);
          s.callouts.push({
            text: 'SHIELD DEFLECT!',
            x: n.pos.x,
            y: n.pos.y - 18,
            vy: -42,
            color: '#00F0FF',
            life: 1.0,
            maxLife: 1.0,
            scale: 1.15,
          });
          webSoundEngine.playPopChime(streakMult, 2, true);
          syncHud();
          return;
        }
        // Directly touching a hazard shatters the active lasso with thud, subtle shake, and combo reset
        n.nearMissGlow = 1;
        const stride = Math.max(1, Math.floor(s.lasso.length / 10));
        for (let i = 0; i < s.lasso.length; i += stride) {
          const lp = s.lasso[i];
          spawnBurst(s, lp.x, lp.y, i % 2 === 0 ? '#DC475A' : '#F8FAFC', 4, true);
        }
        spawnBurst(s, n.pos.x, n.pos.y, '#DC475A', 16, true);
        emitRipples(s, n.pos.x, n.pos.y, 2, 86, 0.28, '#DC475A');
        s.shakeAmp = 9.5;
        s.combo = 1;
        s.loopStreak = 0;
        s.syncChain = 0;
        s.comboTimer = 0;
        s.isDrawing = false;
        s.lasso = [];
        s.lassoLengthPx = 0;
        s.grazedIds.clear();
        s.grazedHazards.clear();
        webSoundEngine.playLassoShatterThud();
        const isDaily = s.gameMode === 'DAILY';
        if (isDaily) {
          s.dailyPenaltyCount += 1;
          s.dailyRemaining = Math.max(0, s.dailyRemaining - DAILY_HAZARD_PENALTY_SEC);
        }
        s.callouts.push({
          text: isDaily ? 'SHATTERED • -5.0s' : 'SHATTERED',
          x: n.pos.x,
          y: n.pos.y - 20,
          vy: -34,
          color: '#F26D7D',
          life: 0.9,
          maxLife: 0.9,
          scale: isDaily ? 1.04 : 0.96,
        });
        if (isDaily && s.dailyRemaining <= 0) {
          finalizeGameOver(s, 'TIME UP');
          return;
        }
        syncHud();
        return;
      }
      // Tight near-miss warning margin: 15px to 45px outside hazard collision radius
      const nearInner = lethalRadius + 15;
      const nearOuter = lethalRadius + 45;
      if (dSq >= nearInner * nearInner && dSq <= nearOuter * nearOuter) {
        n.nearMissGlow = 1;
        if (!s.grazedIds.has(n.id)) {
          s.grazedIds.add(n.id);
          s.grazedHazards.set(n.id, { x: n.pos.x, y: n.pos.y });
          webSoundEngine.playNearMissTick(streakMult);
        } else {
          s.grazedHazards.set(n.id, { x: n.pos.x, y: n.pos.y });
        }
      }
      }
    }

    // Check simultaneous Figure-8 Dual Sync split loops first
    if (s.state === 'PLAYING' && s.lasso.length >= 12) {
      const fig8 = findFigureEightLoops(s.lasso, 5, 1444);
      if (fig8) {
        resolveDualLoop(s, fig8[0].polygon, fig8[1].polygon);
        return;
      }
    }

    const selfHit = findSelfIntersection(s.lasso, 5, 1444);
    if (selfHit) {
      resolveLoop(s, selfHit.polygon, selfHit.intersectionPoint, pt);
      return;
    }

    const snapHit = checkStartSnapClosure(s.lasso, 28, 128, 1444);
    if (snapHit) {
      resolveLoop(s, snapHit.polygon);
      return;
    }

    if (s.lasso.length > 160) s.lasso.shift();
  };

  const handlePointerUp = () => {
    const s = simRef.current;
    webSoundEngine.stopDrawHum();
    s.isDrawing = false;
    s.lasso = [];
    s.lassoLengthPx = 0;
    s.recentLobe = null;
    s.grazedIds.clear();
    s.grazedHazards.clear();
  };

  const handlePurchaseUpgrade = (upg: ArmoryUpgradeDef): boolean => {
    const s = simRef.current;
    const curLvl = upgradeLevels[upg.id] ?? 0;
    if (curLvl >= ARMORY_MAX_LEVEL) return false;
    const cost = getUpgradeCost(upg, curLvl);
    if (s.totalCoins < cost) return false;

    s.totalCoins -= cost;
    localStorage.setItem(KEY_COINS, String(s.totalCoins));
    const nextLevels = { ...upgradeLevels, [upg.id]: curLvl + 1 };
    setUpgradeLevels(nextLevels);
    s.upgrades = nextLevels;
    localStorage.setItem(KEY_UPGRADES, JSON.stringify(nextLevels));
    if (upg.id === 'shield_matrix' && s.state === 'PLAYING' && s.shieldCharges === 0 && curLvl === 0) {
      s.shieldCharges = 1;
    }
    syncHud();
    return true;
  };

  const handleSelectSkin = (skin: SkinDef): 'equipped' | 'unlocked' | 'insufficient' => {
    const s = simRef.current;
    const alreadyUnlocked =
      skin.cost === 0 ||
      unlockedSkins.includes(skin.id) ||
      (skin.id === 'solar_flare_gold' && isVip);
    if (alreadyUnlocked) {
      setEquippedSkin(skin.id);
      s.equippedSkin = skin.id;
      localStorage.setItem(KEY_EQUIPPED_TRAIL, skin.id);
      return 'equipped';
    }
    if (s.totalCoins >= skin.cost) {
      s.totalCoins -= skin.cost;
      localStorage.setItem(KEY_COINS, String(s.totalCoins));
      const next = [...unlockedSkins, skin.id];
      setUnlockedSkins(next);
      localStorage.setItem(KEY_TRAILS, JSON.stringify(next));
      setEquippedSkin(skin.id);
      s.equippedSkin = skin.id;
      localStorage.setItem(KEY_EQUIPPED_TRAIL, skin.id);
      syncHud();
      return 'unlocked';
    }
    return 'insufficient';
  };

  useEffect(() => {
    if (!vipState.isVip && megaVaultCooldownMs <= 0 && !shopOpen) return;
    const id = window.setInterval(() => {
      const nextVip = readNormalizedVipState();
      setVipState(nextVip);
      simRef.current.isVip = nextVip.isVip;
      setMegaVaultCooldownMs(readMegaVaultCooldownMs());
    }, 1000);
    return () => window.clearInterval(id);
  }, [vipState.isVip, megaVaultCooldownMs, shopOpen]);

  const showArmoryNotice = useCallback((msg: string) => {
    setArmoryNotice(msg);
    window.setTimeout(() => {
      setArmoryNotice((cur) => (cur === msg ? null : cur));
    }, 2200);
  }, []);

  const applyVipStampReward = useCallback(() => {
    const cur = readNormalizedVipState();
    if (cur.isVip) {
      return { stamps: VIP_REQUIRED_ADS, activated: true };
    }
    const nextCount = cur.stamps + 1;
    if (nextCount >= VIP_REQUIRED_ADS) {
      const expiresAt = Date.now() + VIP_24H_MS;
      localStorage.setItem(KEY_VIP_STAMPS, String(VIP_REQUIRED_ADS));
      localStorage.setItem(KEY_VIP_EXPIRES_AT, String(expiresAt));
      const updated = {
        isVip: true,
        stamps: VIP_REQUIRED_ADS,
        expiresAt,
        remainingMs: VIP_24H_MS,
      };
      setVipState(updated);
      simRef.current.isVip = true;
      postRunInterstitialReadyRef.current = false;
      webSoundEngine.playFeverFanfare();
      triggerHaptic([16, 28, 22]);
      showHudNotice('24H VIP Activated! +25% Coins • Shield • No Ads');
      syncHud();
      return { stamps: VIP_REQUIRED_ADS, activated: true };
    }
    localStorage.setItem(KEY_VIP_STAMPS, String(nextCount));
    const updated = {
      isVip: false,
      stamps: nextCount,
      expiresAt: 0,
      remainingMs: 0,
    };
    setVipState(updated);
    simRef.current.isVip = false;
    webSoundEngine.playSyncChime(nextCount);
    triggerHaptic(14);
    showHudNotice(`VIP Progress: ${nextCount}/${VIP_REQUIRED_ADS}`);
    return { stamps: nextCount, activated: false };
  }, [showHudNotice, syncHud, triggerHaptic]);

  const applyStoreCoinCacheReward = useCallback(() => {
    const cur = loadDailyCoinCache();
    if (cur.claimed >= COIN_CACHE_MAX_DAILY) {
      setDailyCoinCache(cur);
      return;
    }
    const nextCache: DailyCoinCacheState = {
      dateKey: cur.dateKey,
      claimed: cur.claimed + 1,
    };
    saveDailyCoinCache(nextCache);
    setDailyCoinCache(nextCache);
    const s = simRef.current;
    s.totalCoins += COIN_CACHE_REWARD;
    localStorage.setItem(KEY_COINS, String(s.totalCoins));
    webSoundEngine.playWaveChord();
    triggerHaptic([14, 22]);
    showHudNotice(`+${COIN_CACHE_REWARD} C Coin Cache claimed!`);
    syncHud();
  }, [showHudNotice, syncHud, triggerHaptic]);

  const handleRequestStoreVipAd = async () => {
    const initial = readNormalizedVipState();
    if (initial.isVip) return;
    if (isNativePlatform()) {
      const granted = await requestNativeRewardedAd('VIP_MODE', () =>
        showHudNotice('Ad not ready — try again')
      );
      if (granted) applyVipStampReward();
      return;
    }
    if (pendingRewardSourceRef.current !== 'NONE') return;
    pendingRewardSourceRef.current = 'VIP_MODE';
    webSoundEngine.enabled = false;
    setRewardedAdModal({ open: true, source: 'VIP_MODE' });
  };

  const handleRequestStoreCoinCache = async () => {
    const cur = loadDailyCoinCache();
    if (cur.claimed >= COIN_CACHE_MAX_DAILY) {
      setDailyCoinCache(cur);
      return;
    }
    if (isNativePlatform()) {
      const granted = await requestNativeRewardedAd('STORE_COIN_CACHE', () =>
        showHudNotice('Ad not ready — try again')
      );
      if (granted) applyStoreCoinCacheReward();
      return;
    }
    if (pendingRewardSourceRef.current !== 'NONE') return;
    pendingRewardSourceRef.current = 'STORE_COIN_CACHE';
    webSoundEngine.enabled = false;
    setRewardedAdModal({ open: true, source: 'STORE_COIN_CACHE' });
  };

  const handleBuyStoreBoost = (boost: 'AEGIS' | 'OVERDRIVE') => {
    const cost = boost === 'AEGIS' ? AEGIS_SHIELD_COST : OVERDRIVE_START_COST;
    const s = simRef.current;
    if (s.totalCoins < cost) {
      triggerHaptic([10, 18, 10]);
      showHudNotice('Not enough coins');
      return;
    }
    s.totalCoins -= cost;
    localStorage.setItem(KEY_COINS, String(s.totalCoins));
    const latest = loadStoreBoosts();
    if (boost === 'AEGIS') {
      latest.aegisShield += 1;
    } else {
      latest.overdriveStart += 1;
    }
    saveStoreBoosts(latest);
    setStoreBoosts({ ...latest });
    webSoundEngine.playSyncChime(boost === 'AEGIS' ? 2 : 4);
    triggerHaptic(16);
    showHudNotice(
      boost === 'AEGIS'
        ? `Aegis Shield stored (${latest.aegisShield} owned)`
        : `Overdrive Start stored (${latest.overdriveStart} owned)`
    );
    syncHud();
  };

  const handleWatchVipAd = async (): Promise<{ stamps: number; activated: boolean } | null> => {
    const initial = readNormalizedVipState();
    if (initial.isVip) {
      return { stamps: VIP_REQUIRED_ADS, activated: true };
    }
    if (isNativePlatform()) {
      const granted = await requestNativeRewardedAd('VIP_MODE', () =>
        showArmoryNotice('Ad not ready — try again')
      );
      if (!granted) return null;
      return applyVipStampReward();
    }
    if (pendingRewardSourceRef.current !== 'NONE') return null;
    pendingRewardSourceRef.current = 'VIP_MODE';
    pendingRewardSourceRef.current = 'NONE';
    return applyVipStampReward();
  };

  const handleClaimSupplyDrop = async (): Promise<number> => {
    if (isNativePlatform()) {
      const granted = await requestNativeRewardedAd('SUPPLY_DROP', () =>
        showArmoryNotice('Ad not ready — try again')
      );
      if (!granted) return 0;
    } else {
      if (pendingRewardSourceRef.current !== 'NONE') return 0;
      pendingRewardSourceRef.current = 'SUPPLY_DROP';
      if (pendingRewardSourceRef.current !== 'SUPPLY_DROP') return 0;
      pendingRewardSourceRef.current = 'NONE';
    }
    const s = simRef.current;
    s.totalCoins += 150;
    localStorage.setItem(KEY_COINS, String(s.totalCoins));
    syncHud();
    return 150;
  };

  const handleClaimMegaVault = async (): Promise<number> => {
    const rem = readMegaVaultCooldownMs();
    if (rem > 0) {
      setMegaVaultCooldownMs(rem);
      return 0;
    }
    if (isNativePlatform()) {
      const granted = await requestNativeRewardedAd('MEGA_PACK_CLAIM', () =>
        showArmoryNotice('Ad not ready — try again')
      );
      if (!granted) return 0;
      const postRem = readMegaVaultCooldownMs();
      if (postRem > 0) {
        setMegaVaultCooldownMs(postRem);
        return 0;
      }
    } else {
      if (pendingRewardSourceRef.current !== 'NONE') return 0;
      pendingRewardSourceRef.current = 'MEGA_PACK_CLAIM';
      if (pendingRewardSourceRef.current !== 'MEGA_PACK_CLAIM') return 0;
      pendingRewardSourceRef.current = 'NONE';
    }
    const s = simRef.current;
    s.totalCoins += 400;
    localStorage.setItem(KEY_COINS, String(s.totalCoins));
    localStorage.setItem(KEY_MEGA_VAULT_NEXT_AT, String(Date.now() + MEGA_VAULT_COOLDOWN_MS));
    setMegaVaultCooldownMs(MEGA_VAULT_COOLDOWN_MS);
    syncHud();
    return 400;
  };

  const handleRequestSkipMegaVaultCooldown = async () => {
    const rem = readMegaVaultCooldownMs();
    if (rem <= 0) {
      setMegaVaultCooldownMs(0);
      return;
    }
    if (isNativePlatform()) {
      const granted = await requestNativeRewardedAd('MEGA_PACK_SKIP', () => {
        setMegaVaultCooldownMs(readMegaVaultCooldownMs());
        showArmoryNotice('Ad not ready — try again');
      });
      if (granted) {
        localStorage.setItem(KEY_MEGA_VAULT_NEXT_AT, '0');
        setMegaVaultCooldownMs(0);
        webSoundEngine.playFeverFanfare();
        showArmoryNotice('Cooldown cleared! Mega Vault ready!');
      }
      return;
    }
    if (pendingRewardSourceRef.current !== 'NONE') return;
    pendingRewardSourceRef.current = 'MEGA_PACK_SKIP';
    webSoundEngine.enabled = false;
    setRewardedAdModal({ open: true, source: 'MEGA_PACK_SKIP' });
  };

  const grantSecondWindContinue = useCallback(() => {
    const s = simRef.current;
    s.secondWindUsedThisRun = true;
    s.reviveUsedThisRun = true;
    s.state = 'PLAYING';
    s.reviveInvuln = 3.0;
    s.overload = Math.min(s.overload, 0.25);
    s.lasso = [];
    s.isDrawing = false;
    s.grazedIds.clear();
    s.grazedHazards.clear();
    const blastCenter = s.breachPoint;
    const blastRadius = Math.max(s.width * 0.72, 240);
    const blastSq = blastRadius * blastRadius;
    for (let i = s.nodes.length - 1; i >= 0; i--) {
      const n = s.nodes[i];
      if (
        (n.type === 'RED_HAZARD' || (n.isPhaseNode && n.phaseArmed)) &&
        (n.pos.x - blastCenter.x) ** 2 + (n.pos.y - blastCenter.y) ** 2 <= blastSq
      ) {
        spawnBurst(s, n.pos.x, n.pos.y, '#F5C469', 14, true);
        s.nodes.splice(i, 1);
      }
    }
    emitRipples(s, blastCenter.x, blastCenter.y, 2, blastRadius, 0.28, '#F5C469');
    s.callouts.push({
      text: 'SECOND WIND · SHIELD 3s',
      x: s.width * 0.5,
      y: s.height * 0.38,
      vy: -28,
      color: '#F5C469',
      life: 1.25,
      maxLife: 1.25,
      scale: 1.08,
    });
    webSoundEngine.playWaveChord();
    triggerHaptic([16, 28, 22]);
    syncHud();
  }, [syncHud, triggerHaptic]);

  const grantDoubleRunCoins = useCallback(() => {
    const s = simRef.current;
    if (s.coinsDoubledThisRun || s.runCoins <= 0) return;
    const bonus = s.runCoins;
    s.coinsDoubledThisRun = true;
    s.totalCoins += bonus;
    localStorage.setItem(KEY_COINS, String(s.totalCoins));
    webSoundEngine.playWaveChord();
    triggerHaptic([15, 25]);
    showHudNotice(`+${bonus.toLocaleString()} C bonus added!`);
    syncHud();
  }, [showHudNotice, syncHud, triggerHaptic]);

  const handleRequestSecondWind = async () => {
    const s = simRef.current;
    if (s.secondWindUsedThisRun) return;
    if (isNativePlatform()) {
      const granted = await requestNativeRewardedAd('SECOND_WIND', () =>
        showHudNotice('Ad not ready — try again')
      );
      if (granted) grantSecondWindContinue();
      return;
    }
    if (pendingRewardSourceRef.current !== 'NONE') return;
    pendingRewardSourceRef.current = 'SECOND_WIND';
    webSoundEngine.enabled = false;
    setRewardedAdModal({ open: true, source: 'SECOND_WIND' });
  };

  const handleRequestDoubleRunCoins = async () => {
    const s = simRef.current;
    if (s.coinsDoubledThisRun || s.runCoins <= 0) return;
    if (isNativePlatform()) {
      const granted = await requestNativeRewardedAd('DOUBLE_RUN_COINS', () =>
        showHudNotice('Ad not ready — try again')
      );
      if (granted) grantDoubleRunCoins();
      return;
    }
    if (pendingRewardSourceRef.current !== 'NONE') return;
    pendingRewardSourceRef.current = 'DOUBLE_RUN_COINS';
    webSoundEngine.enabled = false;
    setRewardedAdModal({ open: true, source: 'DOUBLE_RUN_COINS' });
  };

  const handleBuyTitlePerk = (perk: TitlePerkDef) => {
    const curLvl = titlePerks[perk.id] ?? 0;
    if (curLvl >= TITLE_PERK_MAX_LEVEL) return;
    const cost = perk.costs[curLvl];
    const s = simRef.current;
    if (s.totalCoins < cost) return;
    s.totalCoins -= cost;
    localStorage.setItem(KEY_COINS, String(s.totalCoins));
    const next = { ...titlePerks, [perk.id]: curLvl + 1 };
    setTitlePerks(next);
    s.titlePerks = next;
    try {
      localStorage.setItem(KEY_TITLE_PERKS, JSON.stringify(next));
    } catch {
      // ignore
    }
    webSoundEngine.playSyncChime(curLvl + 1);
    triggerHaptic(18);
    syncHud();
  };

  const handleClaimTitleTrial = (slotIndex: number) => {
    const slot = titleTrials[slotIndex];
    if (!slot || slot.claimed || slot.progress < slot.target) return;
    const s = simRef.current;
    s.totalCoins += slot.rewardCoins;
    localStorage.setItem(KEY_COINS, String(s.totalCoins));
    const pool = TITLE_TRIAL_NEXT_POOL[slot.type];
    const nextTier = pool.find((def) => def.target > slot.target);
    setTitleTrials((prev) => {
      const next = prev.map((item, i) => {
        if (i !== slotIndex) return item;
        if (nextTier) {
          return { ...nextTier, progress: Math.min(nextTier.target, item.progress), claimed: false };
        }
        return { ...item, claimed: true };
      });
      try {
        localStorage.setItem(KEY_TITLE_TRIALS, JSON.stringify(next));
      } catch {
        // ignore
      }
      return next;
    });
    webSoundEngine.playWaveChord();
    triggerHaptic([14, 24]);
    syncHud();
  };

  const handleStartFromTitle = useCallback(() => {
    if (titleTransitioning) return;
    setSettingsOpen(false);
    setTitleTransitioning(true);
    webSoundEngine.playStartWhoosh();
    triggerHaptic(16);
    const s = simRef.current;
    emitRipples(s, s.width * 0.5, s.height * 0.5, 2, Math.max(s.width, s.height) * 0.55, 0.25, '#F5C469');
    window.setTimeout(() => {
      startNewRun(false, selectedMode);
    }, 340);
  }, [selectedMode, startNewRun, titleTransitioning, triggerHaptic]);

  const runWithSmartInterstitial = useCallback(
    (nextAction: () => void) => {
      const shouldShow =
        postRunInterstitialReadyRef.current &&
        !simRef.current.isVip &&
        simRef.current.gameMode !== 'ZEN';
      if (!shouldShow) {
        nextAction();
        return;
      }
      postRunInterstitialReadyRef.current = false;
      if (isNativePlatform()) {
        nativeAdActiveRef.current = true;
        setNativeAdActive(true);
        webSoundEngine.enabled = false;
        void showNativeInterstitial()
          .catch(() => false)
          .finally(() => {
            nativeAdActiveRef.current = false;
            setNativeAdActive(false);
            webSoundEngine.enabled = !mutedRef.current;
            nextAction();
          });
        return;
      }
      pendingPostRunActionRef.current = nextAction;
      webSoundEngine.enabled = false;
      setPostRunAdModal(true);
    },
    []
  );

  const handleClosePostRunInterstitial = () => {
    setPostRunAdModal(false);
    webSoundEngine.enabled = !mutedRef.current;
    const fn = pendingPostRunActionRef.current;
    pendingPostRunActionRef.current = null;
    fn?.();
  };

  const handleCompleteRewardedModal = () => {
    const source = pendingRewardSourceRef.current;
    pendingRewardSourceRef.current = 'NONE';
    setRewardedAdModal({ open: false, source: 'NONE' });
    webSoundEngine.enabled = !mutedRef.current;

    if (source === 'MEGA_PACK_SKIP') {
      localStorage.setItem(KEY_MEGA_VAULT_NEXT_AT, '0');
      setMegaVaultCooldownMs(0);
      webSoundEngine.playFeverFanfare();
      showArmoryNotice('Cooldown cleared! Mega Vault ready!');
    } else if (source === 'VIP_MODE') {
      applyVipStampReward();
    } else if (source === 'STORE_COIN_CACHE') {
      applyStoreCoinCacheReward();
    } else if (source === 'DAILY_STREAK_DOUBLE') {
      grantDailyStreakClaim(true, false);
    } else if (source === 'DAILY_STREAK_RESTORE') {
      grantDailyStreakClaim(false, true);
    } else if (source === 'SECOND_WIND') {
      grantSecondWindContinue();
    } else if (source === 'DOUBLE_RUN_COINS') {
      grantDoubleRunCoins();
    }
  };

  const handleCancelRewardedModal = () => {
    const source = pendingRewardSourceRef.current;
    pendingRewardSourceRef.current = 'NONE';
    setRewardedAdModal({ open: false, source: 'NONE' });
    webSoundEngine.enabled = !mutedRef.current;
    if (source === 'MEGA_PACK_SKIP') {
      setMegaVaultCooldownMs(readMegaVaultCooldownMs());
      showArmoryNotice('Ad not ready — try again');
    } else {
      showHudNotice('Ad closed early — reward skipped');
    }
  };

  const openArmory = (tab: ArmoryTab = 'UPGRADES') => {
    setShopInitialTab(tab);
    setDailyStreakModalOpen(false);
    setShopOpen(true);
  };

  const streakSnap = getDailyStreakSnapshotFromStore(streakStore);

  const grantDailyStreakClaim = useCallback(
    (doubledByAd: boolean, restoreViaAd = false) => {
      const snap = getDailyStreakSnapshotFromStore(streakStore);
      if (!snap.isClaimableToday) {
        setDailyStreakModalOpen(false);
        return;
      }
      const nextDay = restoreViaAd ? (Math.max(1, snap.brokenFromDay) % 7) + 1 : snap.activeCycleDay;
      const base = DAILY_STREAK_COINS[nextDay - 1];
      const mystery = nextDay === 7 ? [50, 100, 150, 250][Math.floor(Math.random() * 4)] : 0;
      const payout = (base + mystery) * (doubledByAd ? 2 : 1);

      const s = simRef.current;
      s.totalCoins += payout;
      localStorage.setItem(KEY_COINS, String(s.totalCoins));
      const nextStore: DailyStreakStore = {
        streakDay: nextDay,
        lastClaimDateKey: getLocalDateKey(0),
      };
      setStreakStore(nextStore);
      try {
        localStorage.setItem(KEY_WEB_STREAK, JSON.stringify(nextStore));
      } catch {
        // ignore
      }
      webSoundEngine.playFeverFanfare();
      triggerHaptic([14, 22]);
      showHudNotice(`Day ${nextDay} claimed: +${payout.toLocaleString()} C${doubledByAd ? ' (2×)' : ''}`);
      syncHud();
      setDailyStreakModalOpen(false);
    },
    [showHudNotice, streakStore, syncHud, triggerHaptic]
  );

  const handleClaimDailyStreak = async (doubledByAd: boolean, restoreViaAd = false) => {
    if (pendingRewardSourceRef.current !== 'NONE') return;
    const snap = getDailyStreakSnapshotFromStore(streakStore);
    if (!snap.isClaimableToday) {
      setDailyStreakModalOpen(false);
      return;
    }
    if (doubledByAd || restoreViaAd) {
      const source = restoreViaAd ? 'DAILY_STREAK_RESTORE' : 'DAILY_STREAK_DOUBLE';
      if (isNativePlatform()) {
        const granted = await requestNativeRewardedAd(source, () =>
          showHudNotice('Ad not ready — try again')
        );
        if (!granted) return;
        grantDailyStreakClaim(doubledByAd, restoreViaAd);
        return;
      }
      pendingRewardSourceRef.current = source;
      webSoundEngine.enabled = false;
      setRewardedAdModal({ open: true, source });
      return;
    }
    grantDailyStreakClaim(false, false);
  };

  const handleRerollMission = async (slotIndex: number) => {
    if (pendingRewardSourceRef.current !== 'NONE') return;
    const currentTarget = missions[slotIndex];
    if (!currentTarget || currentTarget.completed) return;
    if (isNativePlatform()) {
      const granted = await requestNativeRewardedAd('MISSION_REROLL', () =>
        showHudNotice('Ad not ready — try again')
      );
      if (!granted) return;
    }
    setMissions((prev) => {
      const target = prev[slotIndex];
      if (!target || target.completed) return prev;
      const otherIds = prev.map((m) => m.id);
      const next = prev.map((m, i) => (i === slotIndex ? pickFreshMission(otherIds) : m));
      try {
        localStorage.setItem(KEY_WEB_MISSIONS, JSON.stringify(next));
      } catch {
        // ignore
      }
      return next;
    });
    webSoundEngine.playPopChime(3, 2, false);
  };

  const handleClaimMission = async (slotIndex: number, doubledByAd: boolean) => {
    if (pendingRewardSourceRef.current !== 'NONE') return;
    const slot = missions[slotIndex];
    if (!slot || !slot.completed) return;
    if (doubledByAd && isNativePlatform()) {
      const granted = await requestNativeRewardedAd('MISSION_DOUBLE', () =>
        showHudNotice('Ad not ready — try again')
      );
      if (!granted) return;
    }
    const payout = slot.rewardCoins * (doubledByAd ? 2 : 1);
    const s = simRef.current;
    s.totalCoins += payout;
    localStorage.setItem(KEY_COINS, String(s.totalCoins));
    setMissions((prev) => {
      const excludeIds = prev.map((m) => m.id);
      const next = prev.map((m, i) => (i === slotIndex ? pickFreshMission(excludeIds) : m));
      try {
        localStorage.setItem(KEY_WEB_MISSIONS, JSON.stringify(next));
      } catch {
        // ignore
      }
      return next;
    });
    webSoundEngine.playFeverFanfare();
    syncHud();
  };

  const handleWatchNowAdBreak = () => {
    const s = simRef.current;
    if (s.state !== 'PLAYING' || s.adBreakPhase !== 'WARNING_PILL') return;
    s.isDrawing = false;
    s.lasso = [];
    s.grazedIds.clear();
    s.totalCoins += WATCH_NOW_BONUS_COINS;
    localStorage.setItem(KEY_COINS, String(s.totalCoins));
    s.callouts.push({
      text: `+${WATCH_NOW_BONUS_COINS} COINS!`,
      x: s.width * 0.5,
      y: s.height * 0.25,
      vy: -32,
      color: '#FFB800',
      life: 1.2,
      maxLife: 1.2,
      scale: 1.2,
    });
    s.adBreakPhase = 'PRE_AD_COUNTDOWN';
    s.adPreCountdown = SCHEDULED_AD_MODAL_SEC;
    s.adWarningRemaining = 0;
    webSoundEngine.enabled = false;
    syncHud();
  };

  const handleCloseScheduledInterstitial = useCallback(() => {
    const s = simRef.current;
    s.activeGameplaySec = 0;
    s.adBreakPhase = 'NONE';
    s.adWarningRemaining = 0;
    s.adPreCountdown = 0;
    if (isNativePlatform()) {
      s.interstitialPreloaded = false;
      void preloadNativeInterstitial().then((ready) => {
        simRef.current.interstitialPreloaded = ready;
      });
    } else {
      s.interstitialPreloaded = true;
    }
    if (s.state === 'PLAYING') {
      s.reviveInvuln = Math.max(s.reviveInvuln, 1.5);
    }
    webSoundEngine.enabled = !mutedRef.current;
    syncHud();
  }, [syncHud]);

  useEffect(() => {
    if (hud.adBreakPhase !== 'AD_SHOWING' || !isNativePlatform()) {
      interstitialLaunchRef.current = false;
      return;
    }
    if (interstitialLaunchRef.current) return;
    interstitialLaunchRef.current = true;
    nativeAdActiveRef.current = true;
    setNativeAdActive(true);
    webSoundEngine.enabled = false;
    try {
      void showNativeInterstitial()
        .catch(() => false)
        .finally(() => {
          nativeAdActiveRef.current = false;
          setNativeAdActive(false);
          interstitialLaunchRef.current = false;
          handleCloseScheduledInterstitial();
        });
    } catch {
      nativeAdActiveRef.current = false;
      setNativeAdActive(false);
      interstitialLaunchRef.current = false;
      handleCloseScheduledInterstitial();
    }
  }, [hud.adBreakPhase, handleCloseScheduledInterstitial]);

  const equippedSkinDef = SKIN_OPTIONS.find((item) => item.id === equippedSkin) ?? SKIN_OPTIONS[0];
  const readyMissionCount = missions.filter((m) => m.completed).length;
  const uiTheme = getThemeById(equippedThemeId);
  const isLightUI = uiTheme.isLight;

  return (
    <div className="grid grid-cols-1 lg:grid-cols-12 gap-8 items-start">
      <div className="lg:col-span-7 flex justify-center">
        <div
          className="relative w-full max-w-[400px] aspect-[6/11] select-none touch-none overscroll-none overflow-hidden transition-colors duration-300"
          style={{ backgroundColor: uiTheme.bg }}
        >
          <canvas
            ref={canvasRef}
            onPointerDown={handlePointerDown}
            onPointerMove={handlePointerMove}
            onPointerUp={handlePointerUp}
            onPointerCancel={handlePointerUp}
            className="block w-full h-full cursor-crosshair touch-none select-none"
          />

          {/* COMPACT FULL-BLEED TOP HUD (safe-area aware; minimalist during active play; hidden on Title Screen) */}
          {!shopOpen && hud.state !== 'TITLE' && (
            <div className="pointer-events-none absolute inset-x-0 top-0 z-20 flex items-start justify-between px-5 pt-[max(1rem,env(safe-area-inset-top))]">
              {/* Top-left: Clean off-white score + tiny gain underneath during play */}
              <div className="min-w-0">
                {hud.state === 'HOME' ? (
                  <>
                    <div className="font-mono font-bold text-sm leading-none tracking-tight tabular-nums">
                      <span className="text-[#3CE2D8]">BEST </span>
                      <span className="text-[#F1F5F9]">{hud.highScore.toLocaleString()}</span>
                    </div>
                    <div className="pointer-events-auto mt-1.5 flex items-center gap-1.5">
                      <span className="inline-flex items-center gap-1.5 h-5.5 px-2.5 rounded-full border border-[#F5C469]/50 bg-[#1B212D]/85 font-mono text-[10px] font-bold text-[#F5C469] tabular-nums">
                        <span className="w-2 h-2 rounded-full bg-[#F5C469]" />
                        <span>{hud.totalCoins.toLocaleString()}</span>
                      </span>
                      <button
                        type="button"
                        onClick={() => setDailyStreakModalOpen(true)}
                        className={`inline-flex items-center gap-1 h-5.5 px-2.5 rounded-full border font-mono text-[10px] font-bold transition-colors ${
                          streakSnap.isClaimableToday
                            ? 'border-[#F5C469] bg-[#241E14]/90 text-[#F8FAFC]'
                            : 'border-white/15 bg-[#1B212D]/85 text-slate-200 hover:bg-[#232A38]'
                        }`}
                      >
                        <Flame className="w-3 h-3 text-[#F5C469] fill-[#F5C469]" />
                        <span>DAY {streakSnap.activeCycleDay}</span>
                      </button>
                    </div>
                  </>
                ) : (
                  <div className="flex flex-col items-start">
                    <div
                      className="font-display font-medium text-[26px] leading-none tracking-tight tabular-nums"
                      style={{ color: uiTheme.textPrimary }}
                    >
                      {hud.score.toLocaleString()}
                    </div>
                    <div
                      className="mt-1 flex items-center gap-2 font-display text-[11px] font-medium leading-none tracking-wide tabular-nums transition-opacity duration-300"
                      style={{ color: uiTheme.accent }}
                    >
                      <span
                        style={{
                          opacity: hud.lastScoreGain > 0 ? Math.max(0.32, hud.lastScoreGainAlpha) : 0,
                        }}
                      >
                        +{hud.lastScoreGain.toLocaleString()}
                      </span>
                      {hud.shieldCharges > 0 && (
                        <span
                          className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded-full border text-[8.5px] font-semibold tracking-[0.08em]"
                          style={{
                            borderColor: uiTheme.accent,
                            backgroundColor: uiTheme.accentSoft,
                            color: uiTheme.accent,
                          }}
                        >
                          <Shield className="w-2.5 h-2.5" />
                          <span>{hud.shieldCharges}</span>
                        </span>
                      )}
                    </div>
                  </div>
                )}
              </div>

              {/* Top-center: Endless Wave bar, Daily 60.0s countdown, or serene Zen indicator */}
              {hud.state !== 'HOME' && (
                <div className="flex flex-col items-center text-center pt-1">
                  {hud.gameMode === 'DAILY' ? (
                    <>
                      <div
                        className="font-display text-[13px] font-semibold tracking-[0.14em] tabular-nums"
                        style={{ color: hud.dailyRemaining <= 10 ? '#DC475A' : uiTheme.textPrimary }}
                      >
                        {hud.dailyRemaining.toFixed(1)}s
                      </div>
                      <div
                        className="mt-1 h-[2px] w-24 rounded-full overflow-hidden"
                        style={{ backgroundColor: uiTheme.uiBorder }}
                      >
                        <div
                          className="h-full rounded-full transition-all duration-100"
                          style={{
                            width: `${Math.round(Math.max(0, Math.min(1, hud.dailyRemaining / DAILY_DURATION_SEC)) * 100)}%`,
                            background:
                              hud.dailyRemaining <= 10
                                ? 'linear-gradient(90deg, #F27B72 0%, #DC475A 100%)'
                                : `linear-gradient(90deg, ${uiTheme.textSecondary} 0%, ${uiTheme.accent} 100%)`,
                          }}
                        />
                      </div>
                      <div
                        className="mt-2 px-3 py-1 rounded-full backdrop-blur-md border font-display text-[9px] font-medium tracking-[0.14em] whitespace-nowrap"
                        style={{
                          backgroundColor: uiTheme.uiSurface,
                          borderColor: uiTheme.uiBorder,
                          color: uiTheme.textSecondary,
                        }}
                      >
                        {waveBannerText(hud.waveType)}
                      </div>
                    </>
                  ) : hud.gameMode === 'ZEN' ? (
                    <>
                      <div
                        className="font-display text-[10px] font-medium tracking-[0.22em]"
                        style={{ color: uiTheme.accent }}
                      >
                        UNWIND • ZEN
                      </div>
                      <div
                        className="mt-2 px-3 py-1 rounded-full backdrop-blur-md border font-display text-[9px] font-medium tracking-[0.14em] whitespace-nowrap"
                        style={{
                          backgroundColor: uiTheme.uiSurface,
                          borderColor: uiTheme.uiBorder,
                          color: uiTheme.textSecondary,
                        }}
                      >
                        NO HAZARDS • EXTRA PRISMS
                      </div>
                    </>
                  ) : (
                    <>
                      <div
                        className="font-display text-[10px] font-medium tracking-[0.2em] tabular-nums"
                        style={{ color: uiTheme.textSecondary }}
                      >
                        {`WAVE ${String(hud.waveNumber).padStart(2, '0')}`}
                      </div>
                      <div
                        className="mt-1.5 h-[2px] w-24 rounded-full overflow-hidden"
                        style={{ backgroundColor: uiTheme.uiBorder }}
                      >
                        <div
                          className="h-full rounded-full transition-all duration-150"
                          style={{
                            width: `${Math.round(
                              Math.max(
                                0.04,
                                Math.min(
                                  1,
                                  (WAVE_DURATION_SEC - hud.waveTimeRemaining) / WAVE_DURATION_SEC
                                )
                              ) * 100
                            )}%`,
                            background: `linear-gradient(90deg, ${uiTheme.textSecondary} 0%, ${uiTheme.accent} 100%)`,
                          }}
                        />
                      </div>
                      <div
                        className="mt-2 px-3 py-1 rounded-full backdrop-blur-md border font-display text-[9px] font-medium tracking-[0.14em] whitespace-nowrap"
                        style={{
                          backgroundColor: uiTheme.uiSurface,
                          borderColor: uiTheme.uiBorder,
                          color: uiTheme.textSecondary,
                        }}
                      >
                        {waveBannerText(hud.waveType)}
                      </div>
                    </>
                  )}
                </div>
              )}

              {/* Top-right: Minimalist translucent circular pause icon button during runs */}
              <div className="pointer-events-auto flex items-center gap-2 shrink-0">
                {hud.state === 'HOME' ? (
                  <>
                    <button
                      type="button"
                      onClick={() => startNewRun(true)}
                      aria-label="How to Play"
                      className="inline-flex items-center justify-center w-8 h-8 rounded-full border border-white/18 bg-[#1B212D]/80 hover:bg-[#242B3A] font-display text-sm font-semibold text-[#F1F5F9] transition-colors"
                    >
                      ?
                    </button>
                    <button
                      type="button"
                      onClick={() => setMuted((v) => !v)}
                      aria-label={muted ? 'Unmute Sound' : 'Mute Sound'}
                      className={`inline-flex items-center justify-center w-8 h-8 rounded-full border bg-[#1B212D]/80 hover:bg-[#242B3A] transition-colors ${
                        muted
                          ? 'border-white/12 text-slate-400'
                          : 'border-[#3CE2D8]/50 text-[#3CE2D8]'
                      }`}
                    >
                      {muted ? <VolumeX className="w-4 h-4" /> : <Volume2 className="w-4 h-4" />}
                    </button>
                  </>
                ) : (
                  <button
                    type="button"
                    onClick={() => {
                      if (hud.state === 'PLAYING') {
                        simRef.current.state = 'PAUSED';
                        simRef.current.isDrawing = false;
                        simRef.current.lasso = [];
                        syncHud();
                      }
                    }}
                    aria-label="Pause"
                    className="inline-flex items-center justify-center w-9 h-9 rounded-full border backdrop-blur-md transition-colors active:scale-95"
                    style={{
                      backgroundColor: uiTheme.uiSurface,
                      borderColor: uiTheme.uiBorder,
                      color: uiTheme.textPrimary,
                    }}
                  >
                    <Pause className="w-3.5 h-3.5 stroke-[2.2]" />
                  </button>
                )}
              </div>
            </div>
          )}

          {/* NON-BLOCKING 30s AD BREAK WARNING PILL (top of gameplay HUD) */}
          {!shopOpen && hud.state === 'PLAYING' && hud.adBreakPhase === 'WARNING_PILL' && (
            <div className="pointer-events-none absolute inset-x-2.5 top-[66px] z-20 flex justify-center animate-[fadeSlideDown_240ms_ease-out]">
              <div className="pointer-events-auto flex items-center justify-between gap-2 w-full max-w-[356px] rounded-full border border-[#00F0FF]/70 bg-[#0D1322]/90 backdrop-blur-md pl-3 pr-1.5 py-1.5 shadow-[0_0_20px_rgba(0,240,255,0.22)]">
                <div className="flex items-center gap-2 min-w-0">
                  <span className="w-2 h-2 rounded-full bg-[#FFB800] animate-pulse shrink-0" />
                  <span className="font-mono text-[9.5px] font-bold text-white truncate tabular-nums">
                    Ad break in {Math.max(1, Math.min(30, Math.ceil(hud.adWarningRemaining)))}s — Finish your loop!
                  </span>
                </div>
                <button
                  type="button"
                  onClick={handleWatchNowAdBreak}
                  className="shrink-0 px-2.5 py-1 rounded-full bg-[#FFB800] hover:brightness-110 font-mono text-[8.5px] font-extrabold text-[#090C14] transition-all active:scale-95"
                >
                  Watch Now (+50 Coins)
                </button>
              </div>
            </div>
          )}

          {/* SCHEDULED COMMERCIAL BREAK 3..2..1 & INTERSTITIAL MODAL */}
          {!shopOpen &&
            hud.state === 'PLAYING' &&
            (hud.adBreakPhase === 'PRE_AD_COUNTDOWN' || hud.adBreakPhase === 'AD_SHOWING') && (
              <div className="absolute inset-0 z-30 flex items-center justify-center bg-[#090C14]/88 backdrop-blur-sm p-5 text-center">
                {hud.adBreakPhase === 'PRE_AD_COUNTDOWN' ? (
                  <div className="w-full max-w-[300px] rounded-2xl border border-[#00F0FF]/70 bg-gradient-to-b from-[#0F1626] to-[#141D33] p-5 shadow-[0_0_28px_rgba(0,240,255,0.24)]">
                    <div className="mx-auto w-12 h-12 rounded-full border-2 border-[#FFB800] bg-[#141F38] flex items-center justify-center font-display text-2xl font-extrabold text-[#FFB800] tabular-nums">
                      {Math.max(1, Math.min(3, Math.ceil(hud.adPreCountdown)))}
                    </div>
                    <div className="mt-3 font-display text-sm font-extrabold text-white">
                      Commercial break in 3... 2... 1...
                    </div>
                    <div className="mt-1 font-mono text-[9.5px] font-semibold text-[#00F0FF] tracking-wider">
                      STARTING IN {Math.max(1, Math.min(3, Math.ceil(hud.adPreCountdown)))}S · AUDIO MUTED
                    </div>
                  </div>
                ) : !isNative ? (
                  <div className="w-full max-w-[310px] rounded-2xl border border-[#FFB800]/75 bg-gradient-to-b from-[#0D1322] to-[#141D33] p-5 shadow-[0_0_32px_rgba(255,184,0,0.22)]">
                    <div className="font-mono text-[9.5px] font-bold tracking-widest text-[#FFB800]">
                      INTERSTITIAL AD BREAK
                    </div>
                    <div className="mt-2 font-display text-base font-extrabold text-white">
                      Ad Preview Running
                    </div>
                    <div className="mt-1.5 font-mono text-[10px] text-slate-300 leading-relaxed">
                      Gameplay & audio stay paused until dismissed. Next 180s timer resets on close.
                    </div>
                    <button
                      type="button"
                      onClick={handleCloseScheduledInterstitial}
                      className="mt-4 w-full h-10 rounded-full bg-[#00F0FF] hover:bg-cyan-300 font-display text-xs font-extrabold text-[#090C14] transition-colors"
                    >
                      CLOSE AD &amp; RESUME
                    </button>
                  </div>
                ) : (
                  <div className="w-full max-w-[260px] rounded-2xl border border-[#00F0FF]/40 bg-[#0D1322]/90 px-5 py-4">
                    <div className="font-mono text-[10px] font-semibold tracking-wider text-slate-200">
                      Ad break paused · Audio muted
                    </div>
                  </div>
                )}
              </div>
            )}

          {/* INTERACTIVE LIVE TITLE SCREEN (NO HEAVY BOXES — DRAW LOOPS DIRECTLY BEHIND UI) */}
          {hud.state === 'TITLE' && !shopOpen && (
            <div
              className={`pointer-events-none absolute inset-0 z-20 flex flex-col justify-between transition-all duration-300 ease-out ${
                titleTransitioning ? 'opacity-0 scale-[0.985]' : 'opacity-100 scale-100'
              }`}
            >
              {/* Minimalist Top HUD (safe-area aware) */}
              <div className="flex items-center justify-between px-5 pt-[max(1rem,env(safe-area-inset-top))]">
                <div className="font-display text-[11px] font-medium tracking-[0.14em] tabular-nums">
                  <span style={{ color: uiTheme.textMuted }}>BEST: </span>
                  <span className="font-semibold" style={{ color: uiTheme.textPrimary }}>
                    {hud.highScore.toLocaleString()}
                  </span>
                </div>

                <div className="pointer-events-auto relative flex items-center gap-1.5">
                  <button
                    type="button"
                    onClick={() => {
                      setDrawerTab('STORE');
                      setDrawerOpen(true);
                      triggerHaptic(8);
                    }}
                    className={`inline-flex items-center gap-1 h-8 px-2.5 rounded-full backdrop-blur-md border font-display text-[9.5px] font-semibold tracking-[0.08em] tabular-nums whitespace-nowrap transition-all active:scale-95 ${
                      isVip ? 'shadow-[0_0_16px_rgba(245,196,105,0.42)]' : ''
                    }`}
                    style={{
                      backgroundColor: isVip ? uiTheme.accentSoft : uiTheme.uiSurface,
                      borderColor: isVip ? uiTheme.accent : uiTheme.uiBorder,
                      color: isVip ? uiTheme.accent : uiTheme.textSecondary,
                    }}
                  >
                    <Crown className="w-3 h-3 shrink-0" style={{ color: uiTheme.accent }} />
                    <span>
                      {isVip
                        ? `VIP • ${formatVipCountdown(vipState.remainingMs)}`
                        : `VIP ${vipState.stamps}/${VIP_REQUIRED_ADS}`}
                    </span>
                  </button>
                  <div
                    className="inline-flex items-center h-8 px-2.5 rounded-full backdrop-blur-md border font-display text-[11px] font-semibold tabular-nums whitespace-nowrap"
                    style={{
                      backgroundColor: uiTheme.uiSurface,
                      borderColor: uiTheme.uiBorder,
                      color: uiTheme.accent,
                    }}
                  >
                    {hud.totalCoins.toLocaleString()} C
                  </div>
                  <button
                    type="button"
                    onClick={() => setSettingsOpen((v) => !v)}
                    aria-label="Settings"
                    className="inline-flex items-center justify-center w-8 h-8 rounded-full border backdrop-blur-md transition-colors active:scale-95"
                    style={{
                      backgroundColor: settingsOpen ? uiTheme.uiSurfaceStrong : uiTheme.uiSurface,
                      borderColor: settingsOpen ? uiTheme.uiBorderStrong : uiTheme.uiBorder,
                      color: uiTheme.textPrimary,
                    }}
                  >
                    <Settings className="w-3.5 h-3.5" />
                  </button>

                  {settingsOpen && (
                    <div
                      className="absolute right-0 top-10 z-30 w-44 rounded-2xl backdrop-blur-xl border p-1.5 shadow-[0_14px_38px_rgba(0,0,0,0.32)]"
                      style={{
                        backgroundColor: uiTheme.uiSurfaceStrong,
                        borderColor: uiTheme.uiBorderStrong,
                      }}
                    >
                      <button
                        type="button"
                        onClick={() => setMuted((v) => !v)}
                        className={`w-full flex items-center justify-between px-3 py-2 rounded-xl text-[11.5px] font-medium transition-colors ${
                          isLightUI ? 'hover:bg-black/[0.06]' : 'hover:bg-white/[0.07]'
                        }`}
                        style={{ color: uiTheme.textPrimary }}
                      >
                        <span className="inline-flex items-center gap-2">
                          {muted ? (
                            <VolumeX className="w-3.5 h-3.5" style={{ color: uiTheme.textMuted }} />
                          ) : (
                            <Volume2 className="w-3.5 h-3.5" style={{ color: uiTheme.accent }} />
                          )}
                          <span>Sound</span>
                        </span>
                        <span
                          className="text-[10px] tracking-wider"
                          style={{ color: muted ? uiTheme.textMuted : uiTheme.accent }}
                        >
                          {muted ? 'OFF' : 'ON'}
                        </span>
                      </button>
                      <button
                        type="button"
                        onClick={() => {
                          setHapticsEnabled((v) => !v);
                          triggerHaptic(12);
                        }}
                        className={`w-full flex items-center justify-between px-3 py-2 rounded-xl text-[11.5px] font-medium transition-colors ${
                          isLightUI ? 'hover:bg-black/[0.06]' : 'hover:bg-white/[0.07]'
                        }`}
                        style={{ color: uiTheme.textPrimary }}
                      >
                        <span className="inline-flex items-center gap-2">
                          <Vibrate
                            className="w-3.5 h-3.5"
                            style={{ color: hapticsEnabled ? uiTheme.accent : uiTheme.textMuted }}
                          />
                          <span>Haptics</span>
                        </span>
                        <span
                          className="text-[10px] tracking-wider"
                          style={{ color: hapticsEnabled ? uiTheme.accent : uiTheme.textMuted }}
                        >
                          {hapticsEnabled ? 'ON' : 'OFF'}
                        </span>
                      </button>
                      <div className="my-1 border-t" style={{ borderColor: uiTheme.uiBorder }} />
                      <button
                        type="button"
                        onClick={() => {
                          setSettingsOpen(false);
                          openArmory('SKINS');
                        }}
                        className={`w-full flex items-center justify-between px-3 py-2 rounded-xl text-[11.5px] font-medium transition-colors ${
                          isLightUI ? 'hover:bg-black/[0.06]' : 'hover:bg-white/[0.07]'
                        }`}
                        style={{ color: uiTheme.textSecondary }}
                      >
                        <span>Armory &amp; VIP</span>
                        <span className="text-[10px]" style={{ color: uiTheme.textMuted }}>
                          {isVip ? 'VIP' : `${vipState.stamps}/${VIP_REQUIRED_ADS}`}
                        </span>
                      </button>
                      <button
                        type="button"
                        onClick={() => {
                          setSettingsOpen(false);
                          setDailyStreakModalOpen(true);
                        }}
                        className={`w-full flex items-center justify-between px-3 py-2 rounded-xl text-[11.5px] font-medium transition-colors ${
                          isLightUI ? 'hover:bg-black/[0.06]' : 'hover:bg-white/[0.07]'
                        }`}
                        style={{ color: uiTheme.textSecondary }}
                      >
                        <span>Daily Streak</span>
                        <span
                          className="text-[10px]"
                          style={{ color: streakSnap.isClaimableToday ? uiTheme.accent : uiTheme.textMuted }}
                        >
                          Day {streakSnap.activeCycleDay}
                        </span>
                      </button>
                    </div>
                  )}
                </div>
              </div>

              {/* Clean Open Centerpiece (Unboxed — let drifting frosted-glass orbs breathe behind it) */}
              <div className="flex flex-col items-center justify-center px-6 text-center my-auto pb-3">
                <h2
                  className="font-display text-[36px] font-medium tracking-[0.18em] leading-none pl-[0.18em] select-none transition-colors duration-300"
                  style={{ color: uiTheme.textPrimary }}
                >
                  LOOPSMITH
                </h2>
                <p
                  className="mt-3 font-display text-[9.5px] font-medium tracking-[0.26em] pl-[0.26em] select-none transition-colors duration-300"
                  style={{ color: uiTheme.textMuted }}
                >
                  ENCIRCLE • ADAPT • SURVIVE
                </p>

                <button
                  type="button"
                  onClick={handleStartFromTitle}
                  className="pointer-events-auto mt-8 inline-flex items-center justify-center gap-2.5 h-12 px-10 rounded-full font-display text-[13px] font-semibold tracking-[0.18em] shadow-[0_10px_30px_rgba(0,0,0,0.28)] transition-all duration-150 active:scale-[0.97] whitespace-nowrap"
                  style={{ backgroundColor: uiTheme.ctaBg, color: uiTheme.ctaText }}
                >
                  <Play className="w-3.5 h-3.5 fill-current" />
                  <span>PLAY</span>
                </button>

                {/* Minimalist Frosted-Glass Segmented Mode Selector */}
                <div
                  className="pointer-events-auto mt-4 inline-flex items-center gap-1 p-1 rounded-full backdrop-blur-md border shadow-[0_8px_24px_rgba(0,0,0,0.16)]"
                  style={{ backgroundColor: uiTheme.uiSurface, borderColor: uiTheme.uiBorder }}
                >
                  {(['ENDLESS', 'DAILY', 'ZEN'] as GameMode[]).map((mode) => {
                    const isZenLocked = mode === 'ZEN' && bestWave < 3;
                    const isActive = selectedMode === mode;
                    const label = mode === 'DAILY' ? 'DAILY 60s' : mode;
                    return (
                      <button
                        key={mode}
                        type="button"
                        onClick={() => {
                          if (isZenLocked) {
                            setZenLockShake(true);
                            triggerHaptic([10, 20, 10]);
                            window.setTimeout(() => setZenLockShake(false), 360);
                            return;
                          }
                          setSelectedMode(mode);
                          triggerHaptic(8);
                        }}
                        className={`relative px-3.5 py-1.5 rounded-full font-display text-[9.5px] font-semibold tracking-[0.14em] transition-all duration-150 whitespace-nowrap inline-flex flex-col items-center justify-center leading-tight border ${
                          isZenLocked && zenLockShake ? 'translate-x-0.5' : ''
                        }`}
                        style={{
                          backgroundColor: isActive ? uiTheme.accentSoft : 'transparent',
                          borderColor: isActive ? uiTheme.accent : 'transparent',
                          color: isActive
                            ? uiTheme.textPrimary
                            : isZenLocked
                              ? uiTheme.textMuted
                              : uiTheme.textSecondary,
                        }}
                      >
                        <span className="inline-flex items-center gap-1">
                          {isZenLocked && <Lock className="w-2.5 h-2.5 opacity-80" />}
                          <span>{label}</span>
                        </span>
                        {isZenLocked && (
                          <span
                            className="text-[7px] font-medium tracking-[0.08em] mt-0.5"
                            style={{ color: uiTheme.accent }}
                          >
                            REACH WAVE 03
                          </span>
                        )}
                      </button>
                    );
                  })}
                </div>
              </div>

              {/* Translucent Frosted-Glass Bottom Drawer (safe-area aware) */}
              <div
                className="pointer-events-auto w-full rounded-t-3xl backdrop-blur-xl border-t px-5 pt-3 pb-[max(1rem,env(safe-area-inset-bottom))] shadow-[0_-12px_40px_rgba(0,0,0,0.18)] transition-colors duration-300"
                style={{ backgroundColor: uiTheme.uiSurface, borderColor: uiTheme.uiBorder }}
              >
                {/* Drawer Tab Header — 4 compact evenly spaced tabs fitting narrow mobile widths */}
                <div
                  className="flex items-center justify-between gap-2 border-b pb-2.5"
                  style={{ borderColor: uiTheme.uiBorder }}
                >
                  <div className="flex-1 grid grid-cols-4 items-center text-center">
                    {(['UPGRADES', 'TRIALS', 'THEMES', 'STORE'] as const).map((tab) => {
                      const active = drawerTab === tab && drawerOpen;
                      const showDot =
                        (tab === 'TRIALS' &&
                          titleTrials.some((t) => !t.claimed && t.progress >= t.target)) ||
                        (tab === 'STORE' &&
                          (streakSnap.isClaimableToday ||
                            dailyCoinCache.claimed < COIN_CACHE_MAX_DAILY));
                      return (
                        <button
                          key={tab}
                          type="button"
                          onClick={() => {
                            setDrawerTab(tab);
                            setDrawerOpen(true);
                          }}
                          className="relative pb-0.5 font-display text-[9.5px] font-semibold tracking-[0.12em] transition-colors whitespace-nowrap inline-flex items-center justify-center gap-1"
                          style={{ color: active ? uiTheme.textPrimary : uiTheme.textMuted }}
                        >
                          <span>{tab}</span>
                          {showDot && (
                            <span
                              className="w-1.5 h-1.5 rounded-full shrink-0"
                              style={{ backgroundColor: uiTheme.accent }}
                            />
                          )}
                          {active && (
                            <span
                              className="absolute inset-x-1 -bottom-[11px] h-[1.5px]"
                              style={{ backgroundColor: uiTheme.accent }}
                            />
                          )}
                        </button>
                      );
                    })}
                  </div>

                  <button
                    type="button"
                    onClick={() => setDrawerOpen((v) => !v)}
                    aria-label={drawerOpen ? 'Collapse drawer' : 'Expand drawer'}
                    className="shrink-0 inline-flex items-center justify-center w-6 h-6 rounded-full transition-colors"
                    style={{ color: uiTheme.textMuted }}
                  >
                    {drawerOpen ? <ChevronDown className="w-3.5 h-3.5" /> : <ChevronUp className="w-3.5 h-3.5" />}
                  </button>
                </div>

                {/* Drawer Body — UPGRADES */}
                {drawerOpen && drawerTab === 'UPGRADES' && (
                  <div className="mt-1 divide-y" style={{ borderColor: uiTheme.uiBorder }}>
                    {TITLE_PERKS.map((perk) => {
                      const lvl = titlePerks[perk.id] ?? 0;
                      const isMax = lvl >= TITLE_PERK_MAX_LEVEL;
                      const cost = isMax ? 0 : perk.costs[lvl];
                      const canAfford = !isMax && hud.totalCoins >= cost;
                      return (
                        <div
                          key={perk.id}
                          className="flex items-center justify-between gap-3 py-2.5"
                          style={{ borderColor: uiTheme.uiBorder }}
                        >
                          <div className="min-w-0 flex-1">
                            <div className="flex items-baseline justify-between gap-2">
                              <span
                                className="font-display text-[12px] font-medium truncate"
                                style={{ color: uiTheme.textPrimary }}
                              >
                                {perk.name}
                              </span>
                              <span
                                className="text-[10px] whitespace-nowrap shrink-0"
                                style={{ color: uiTheme.textMuted }}
                              >
                                {perk.effectLabel(lvl)}
                              </span>
                            </div>
                            <div className="mt-1.5 grid grid-cols-5 gap-1.5">
                              {[0, 1, 2, 3, 4].map((seg) => (
                                <span
                                  key={seg}
                                  className="h-[3px] rounded-full transition-colors"
                                  style={{
                                    backgroundColor:
                                      seg < lvl ? uiTheme.accent : uiTheme.uiBorder,
                                  }}
                                />
                              ))}
                            </div>
                          </div>

                          <button
                            type="button"
                            disabled={isMax || !canAfford}
                            onClick={() => handleBuyTitlePerk(perk)}
                            className="shrink-0 h-7 min-w-[64px] px-3 rounded-full font-display text-[10.5px] font-semibold tabular-nums transition-all whitespace-nowrap border active:scale-95 disabled:cursor-not-allowed"
                            style={{
                              backgroundColor: isMax
                                ? uiTheme.accentSoft
                                : canAfford
                                  ? uiTheme.accent
                                  : 'transparent',
                              borderColor: isMax
                                ? uiTheme.accent
                                : canAfford
                                  ? uiTheme.accent
                                  : uiTheme.uiBorder,
                              color: isMax
                                ? uiTheme.accent
                                : canAfford
                                  ? isLightUI
                                    ? '#FAF7F0'
                                    : '#12161E'
                                  : uiTheme.textMuted,
                            }}
                          >
                            {isMax ? 'MAX' : `${cost} C`}
                          </button>
                        </div>
                      );
                    })}
                  </div>
                )}

                {/* Drawer Body — TRIALS */}
                {drawerOpen && drawerTab === 'TRIALS' && (
                  <div className="mt-1 divide-y" style={{ borderColor: uiTheme.uiBorder }}>
                    {titleTrials.map((trial, idx) => {
                      const pct = Math.min(100, Math.round((trial.progress / Math.max(1, trial.target)) * 100));
                      const isReady = !trial.claimed && trial.progress >= trial.target;
                      return (
                        <div
                          key={`${trial.id}-${idx}`}
                          className="flex items-center justify-between gap-3 py-3"
                          style={{ borderColor: uiTheme.uiBorder }}
                        >
                          <div className="min-w-0 flex-1">
                            <div
                              className="font-display text-[12px] font-medium truncate"
                              style={{ color: uiTheme.textPrimary }}
                            >
                              {trial.title}
                            </div>
                            <div className="mt-1.5 flex items-center gap-2.5">
                              <div
                                className="flex-1 h-[3px] rounded-full overflow-hidden"
                                style={{ backgroundColor: uiTheme.uiBorder }}
                              >
                                <div
                                  className="h-full rounded-full transition-all duration-300"
                                  style={{
                                    width: `${trial.claimed ? 100 : pct}%`,
                                    backgroundColor: uiTheme.accent,
                                  }}
                                />
                              </div>
                              <span
                                className="font-display text-[10px] tabular-nums shrink-0"
                                style={{ color: uiTheme.textMuted }}
                              >
                                {trial.claimed ? 'Done' : `${trial.progress}/${trial.target}`}
                              </span>
                            </div>
                          </div>

                          {trial.claimed ? (
                            <span
                              className="shrink-0 inline-flex items-center gap-1 h-7 px-3 rounded-full text-[10px] font-medium"
                              style={{ backgroundColor: uiTheme.accentSoft, color: uiTheme.textSecondary }}
                            >
                              <Check className="w-3 h-3" style={{ color: uiTheme.accent }} />
                              Done
                            </span>
                          ) : isReady ? (
                            <button
                              type="button"
                              onClick={() => handleClaimTitleTrial(idx)}
                              className="shrink-0 h-7 px-3.5 rounded-full font-display text-[10px] font-semibold tracking-wider active:scale-95 transition-all whitespace-nowrap"
                              style={{ backgroundColor: uiTheme.ctaBg, color: uiTheme.ctaText }}
                            >
                              CLAIM
                            </button>
                          ) : (
                            <span
                              className="shrink-0 text-[10.5px] font-medium tabular-nums whitespace-nowrap"
                              style={{ color: uiTheme.accent }}
                            >
                              +{trial.rewardCoins} C
                            </span>
                          )}
                        </div>
                      );
                    })}
                  </div>
                )}

                {/* Drawer Body — THEMES (Palette + Web Audio Scale Timbre) */}
                {drawerOpen && drawerTab === 'THEMES' && (
                  <div className="mt-1 divide-y" style={{ borderColor: uiTheme.uiBorder }}>
                    {THEME_OPTIONS.map((t) => {
                      const unlocked = unlockedThemes.includes(t.id);
                      const equipped = equippedThemeId === t.id;
                      const canAfford = !unlocked && hud.totalCoins >= t.cost;
                      return (
                        <div
                          key={t.id}
                          className="flex items-center justify-between gap-3 py-2.5"
                          style={{ borderColor: uiTheme.uiBorder }}
                        >
                          <div className="flex items-center gap-3 min-w-0 flex-1">
                            {/* Palette Swatch Cluster */}
                            <div className="flex items-center -space-x-1.5 shrink-0">
                              {t.swatchColors.map((hex, i) => (
                                <span
                                  key={`${t.id}-${i}`}
                                  className="w-4 h-4 rounded-full border shadow-sm"
                                  style={{
                                    backgroundColor: hex,
                                    borderColor: isLightUI
                                      ? 'rgba(30,34,41,0.22)'
                                      : 'rgba(255,255,255,0.24)',
                                  }}
                                />
                              ))}
                            </div>
                            <div className="min-w-0 flex-1">
                              <div className="flex items-center gap-1.5">
                                <span
                                  className="font-display text-[12px] font-medium truncate"
                                  style={{ color: uiTheme.textPrimary }}
                                >
                                  {t.name}
                                </span>
                                <span
                                  className="font-display text-[8px] font-semibold tracking-[0.12em] uppercase shrink-0"
                                  style={{ color: uiTheme.accent }}
                                >
                                  {t.audioLabel}
                                </span>
                              </div>
                              <div
                                className="text-[10px] truncate"
                                style={{ color: uiTheme.textMuted }}
                              >
                                {t.subtitle}
                              </div>
                            </div>
                          </div>

                          <button
                            type="button"
                            disabled={!unlocked && !canAfford}
                            onClick={() => handleSelectOrUnlockTheme(t)}
                            className="shrink-0 h-7 min-w-[72px] px-3 rounded-full font-display text-[10px] font-semibold tracking-[0.06em] tabular-nums transition-all whitespace-nowrap border active:scale-95 disabled:cursor-not-allowed"
                            style={{
                              backgroundColor: equipped
                                ? uiTheme.accentSoft
                                : unlocked
                                  ? 'transparent'
                                  : canAfford
                                    ? uiTheme.accent
                                    : 'transparent',
                              borderColor: equipped
                                ? uiTheme.accent
                                : unlocked
                                  ? uiTheme.uiBorderStrong
                                  : canAfford
                                    ? uiTheme.accent
                                    : uiTheme.uiBorder,
                              color: equipped
                                ? uiTheme.accent
                                : unlocked
                                  ? uiTheme.textPrimary
                                  : canAfford
                                    ? isLightUI
                                      ? '#FAF7F0'
                                      : '#12161E'
                                    : uiTheme.textMuted,
                            }}
                          >
                            {equipped
                              ? 'ACTIVE'
                              : unlocked
                                ? 'EQUIP'
                                : `${t.cost.toLocaleString()} C`}
                          </button>
                        </div>
                      );
                    })}
                  </div>
                )}

                {/* Drawer Body — STORE (24H VIP Pass, Coin Cache, Consumable Boosts, 7-Day Check-In) */}
                {drawerOpen && drawerTab === 'STORE' && (() => {
                  const cacheRemaining = Math.max(0, COIN_CACHE_MAX_DAILY - dailyCoinCache.claimed);
                  const activeDay = streakSnap.activeCycleDay;
                  const nextRewardBase = DAILY_STREAK_COINS[activeDay - 1] ?? 50;
                  return (
                    <div className="mt-2.5 max-h-[268px] overflow-y-auto pr-0.5 space-y-2.5">
                      {/* 1. 24H VIP Pass Card (0/5 Rewarded Ad Unlock) */}
                      <div
                        className={`rounded-2xl border p-3 transition-shadow ${
                          isVip ? 'shadow-[0_0_20px_rgba(245,196,105,0.22)]' : ''
                        }`}
                        style={{
                          backgroundColor: isVip
                            ? uiTheme.accentSoft
                            : isLightUI
                              ? 'rgba(255,255,255,0.52)'
                              : 'rgba(255,255,255,0.035)',
                          borderColor: isVip ? uiTheme.accent : uiTheme.uiBorderStrong,
                        }}
                      >
                        <div className="flex items-center justify-between gap-2">
                          <div className="min-w-0 flex-1">
                            <div className="flex items-center gap-1.5">
                              <Crown className="w-3.5 h-3.5 shrink-0" style={{ color: uiTheme.accent }} />
                              <span
                                className="font-display text-[11.5px] font-semibold tracking-[0.06em] truncate"
                                style={{ color: uiTheme.textPrimary }}
                              >
                                24H VIP PASS
                              </span>
                            </div>
                            <div
                              className="mt-0.5 text-[9.5px] leading-snug"
                              style={{ color: uiTheme.textMuted }}
                            >
                              +25% Coins • Free Aegis Shield • No Interstitials
                            </div>
                          </div>

                          {isVip ? (
                            <span
                              className="shrink-0 h-7 px-2.5 rounded-full border font-display text-[9.5px] font-semibold tabular-nums inline-flex items-center"
                              style={{
                                borderColor: uiTheme.accent,
                                color: uiTheme.accent,
                                backgroundColor: uiTheme.uiSurface,
                              }}
                            >
                              {formatVipCountdown(vipState.remainingMs)}
                            </span>
                          ) : (
                            <button
                              type="button"
                              onClick={() => {
                                void handleRequestStoreVipAd();
                              }}
                              className="shrink-0 h-7 px-3 rounded-full font-display text-[9.5px] font-semibold tracking-[0.06em] whitespace-nowrap active:scale-95 transition-transform"
                              style={{
                                backgroundColor: uiTheme.accent,
                                color: isLightUI ? '#FAF7F0' : '#12161E',
                              }}
                            >
                              WATCH AD (+1/5)
                            </button>
                          )}
                        </div>

                        {/* 5-Segment Gold Progress Bar */}
                        <div className="mt-2.5 grid grid-cols-5 gap-1.5">
                          {[0, 1, 2, 3, 4].map((seg) => (
                            <span
                              key={seg}
                              className="h-[3.5px] rounded-full transition-colors"
                              style={{
                                backgroundColor:
                                  isVip || seg < vipState.stamps
                                    ? uiTheme.accent
                                    : uiTheme.uiBorder,
                              }}
                            />
                          ))}
                        </div>
                        <div
                          className="mt-1 flex items-center justify-between font-display text-[8.5px] tracking-[0.12em] uppercase tabular-nums"
                          style={{ color: isVip ? uiTheme.accent : uiTheme.textMuted }}
                        >
                          <span>{isVip ? 'VIP ACTIVE' : `${vipState.stamps}/5 ADS WATCHED`}</span>
                          <span>{isVip ? 'ALL PERKS ON' : 'UNLOCK 24H'}</span>
                        </div>
                      </div>

                      {/* 2. Store Coin Cache Drop (Rewarded Ad — 3/day) */}
                      <div
                        className="flex items-center justify-between gap-2.5 py-2 border-b"
                        style={{ borderColor: uiTheme.uiBorder }}
                      >
                        <div className="flex items-center gap-2.5 min-w-0 flex-1">
                          <div
                            className="w-7 h-7 rounded-full border flex items-center justify-center shrink-0"
                            style={{
                              borderColor: uiTheme.uiBorderStrong,
                              backgroundColor: uiTheme.accentSoft,
                              color: uiTheme.accent,
                            }}
                          >
                            <Gift className="w-3.5 h-3.5" />
                          </div>
                          <div className="min-w-0">
                            <div
                              className="font-display text-[11.5px] font-medium truncate"
                              style={{ color: uiTheme.textPrimary }}
                            >
                              Coin Cache Drop
                            </div>
                            <div
                              className="text-[9.5px] tabular-nums"
                              style={{ color: uiTheme.textMuted }}
                            >
                              Remaining today: {cacheRemaining}/{COIN_CACHE_MAX_DAILY}
                            </div>
                          </div>
                        </div>
                        <button
                          type="button"
                          disabled={cacheRemaining <= 0}
                          onClick={() => {
                            void handleRequestStoreCoinCache();
                          }}
                          className="shrink-0 h-7 px-3 rounded-full border font-display text-[9.5px] font-semibold tracking-[0.06em] whitespace-nowrap active:scale-95 transition-all disabled:opacity-45 disabled:cursor-not-allowed"
                          style={{
                            backgroundColor: cacheRemaining > 0 ? uiTheme.ctaBg : 'transparent',
                            borderColor: cacheRemaining > 0 ? uiTheme.ctaBg : uiTheme.uiBorder,
                            color: cacheRemaining > 0 ? uiTheme.ctaText : uiTheme.textMuted,
                          }}
                        >
                          {cacheRemaining > 0 ? `FREE +${COIN_CACHE_REWARD} C` : 'DONE 0/3'}
                        </button>
                      </div>

                      {/* 3. Consumable Run Boosts (Stackable Coin Sinks) */}
                      <div className="grid grid-cols-2 gap-2">
                        <div
                          className="rounded-xl border p-2.5 flex flex-col justify-between gap-2"
                          style={{
                            borderColor: uiTheme.uiBorder,
                            backgroundColor: isLightUI
                              ? 'rgba(255,255,255,0.44)'
                              : 'rgba(255,255,255,0.025)',
                          }}
                        >
                          <div>
                            <div className="flex items-center justify-between gap-1">
                              <span
                                className="inline-flex items-center gap-1 font-display text-[10.5px] font-semibold"
                                style={{ color: uiTheme.textPrimary }}
                              >
                                <Shield className="w-3 h-3" style={{ color: uiTheme.accent }} />
                                <span>Aegis Shield</span>
                              </span>
                              <span
                                className="font-display text-[8.5px] font-semibold tabular-nums"
                                style={{ color: uiTheme.accent }}
                              >
                                ×{storeBoosts.aegisShield}
                              </span>
                            </div>
                            <div
                              className="mt-0.5 text-[9px] leading-tight"
                              style={{ color: uiTheme.textMuted }}
                            >
                              Blocks 1 hazard hit
                            </div>
                          </div>
                          <button
                            type="button"
                            disabled={hud.totalCoins < AEGIS_SHIELD_COST}
                            onClick={() => handleBuyStoreBoost('AEGIS')}
                            className="w-full h-6.5 rounded-full border font-display text-[9.5px] font-semibold tabular-nums active:scale-95 transition-all disabled:opacity-45 disabled:cursor-not-allowed"
                            style={{
                              backgroundColor:
                                hud.totalCoins >= AEGIS_SHIELD_COST
                                  ? uiTheme.accent
                                  : 'transparent',
                              borderColor:
                                hud.totalCoins >= AEGIS_SHIELD_COST
                                  ? uiTheme.accent
                                  : uiTheme.uiBorder,
                              color:
                                hud.totalCoins >= AEGIS_SHIELD_COST
                                  ? isLightUI
                                    ? '#FAF7F0'
                                    : '#12161E'
                                  : uiTheme.textMuted,
                            }}
                          >
                            {AEGIS_SHIELD_COST} C
                          </button>
                        </div>

                        <div
                          className="rounded-xl border p-2.5 flex flex-col justify-between gap-2"
                          style={{
                            borderColor: uiTheme.uiBorder,
                            backgroundColor: isLightUI
                              ? 'rgba(255,255,255,0.44)'
                              : 'rgba(255,255,255,0.025)',
                          }}
                        >
                          <div>
                            <div className="flex items-center justify-between gap-1">
                              <span
                                className="inline-flex items-center gap-1 font-display text-[10.5px] font-semibold"
                                style={{ color: uiTheme.textPrimary }}
                              >
                                <Zap className="w-3 h-3" style={{ color: uiTheme.accent }} />
                                <span>Overdrive</span>
                              </span>
                              <span
                                className="font-display text-[8.5px] font-semibold tabular-nums"
                                style={{ color: uiTheme.accent }}
                              >
                                ×{storeBoosts.overdriveStart}
                              </span>
                            </div>
                            <div
                              className="mt-0.5 text-[9px] leading-tight"
                              style={{ color: uiTheme.textMuted }}
                            >
                              Wave 02 + x2 start
                            </div>
                          </div>
                          <button
                            type="button"
                            disabled={hud.totalCoins < OVERDRIVE_START_COST}
                            onClick={() => handleBuyStoreBoost('OVERDRIVE')}
                            className="w-full h-6.5 rounded-full border font-display text-[9.5px] font-semibold tabular-nums active:scale-95 transition-all disabled:opacity-45 disabled:cursor-not-allowed"
                            style={{
                              backgroundColor:
                                hud.totalCoins >= OVERDRIVE_START_COST
                                  ? uiTheme.accent
                                  : 'transparent',
                              borderColor:
                                hud.totalCoins >= OVERDRIVE_START_COST
                                  ? uiTheme.accent
                                  : uiTheme.uiBorder,
                              color:
                                hud.totalCoins >= OVERDRIVE_START_COST
                                  ? isLightUI
                                    ? '#FAF7F0'
                                    : '#12161E'
                                  : uiTheme.textMuted,
                            }}
                          >
                            {OVERDRIVE_START_COST} C
                          </button>
                        </div>
                      </div>

                      {/* 4. 7-Day Daily Check-In Bar */}
                      <div
                        className="rounded-xl border p-2.5"
                        style={{
                          borderColor: uiTheme.uiBorder,
                          backgroundColor: isLightUI
                            ? 'rgba(255,255,255,0.44)'
                            : 'rgba(255,255,255,0.025)',
                        }}
                      >
                        <div className="flex items-center justify-between gap-2">
                          <span
                            className="font-display text-[10px] font-semibold tracking-[0.14em] tabular-nums"
                            style={{ color: uiTheme.textPrimary }}
                          >
                            DAY {activeDay}/7 CHECK-IN
                          </span>
                          <span
                            className="font-display text-[9.5px] font-semibold tabular-nums"
                            style={{ color: uiTheme.accent }}
                          >
                            {streakSnap.isClaimableToday
                              ? `+${nextRewardBase} C${activeDay === 7 ? '+' : ''}`
                              : 'CLAIMED'}
                          </span>
                        </div>

                        <div className="mt-2 flex items-center justify-between gap-1">
                          {DAILY_STREAK_COINS.map((amt, idx) => {
                            const dayNum = idx + 1;
                            const isPast = streakSnap.isClaimableToday
                              ? dayNum < activeDay
                              : dayNum <= activeDay;
                            const isCurrent = streakSnap.isClaimableToday && dayNum === activeDay;
                            return (
                              <div key={dayNum} className="flex-1 flex flex-col items-center gap-1">
                                <span
                                  className={`w-4 h-4 rounded-full border flex items-center justify-center transition-all ${
                                    isCurrent ? 'scale-110' : ''
                                  }`}
                                  style={{
                                    backgroundColor: isPast
                                      ? uiTheme.accent
                                      : isCurrent
                                        ? uiTheme.accentSoft
                                        : 'transparent',
                                    borderColor:
                                      isPast || isCurrent ? uiTheme.accent : uiTheme.uiBorder,
                                  }}
                                >
                                  {isPast && (
                                    <Check
                                      className="w-2.5 h-2.5"
                                      style={{ color: isLightUI ? '#FAF7F0' : '#12161E' }}
                                    />
                                  )}
                                  {isCurrent && (
                                    <span
                                      className="w-1.5 h-1.5 rounded-full"
                                      style={{ backgroundColor: uiTheme.accent }}
                                    />
                                  )}
                                </span>
                                <span
                                  className="font-display text-[7.5px] tabular-nums"
                                  style={{ color: isCurrent ? uiTheme.accent : uiTheme.textMuted }}
                                >
                                  D{dayNum}
                                </span>
                              </div>
                            );
                          })}
                        </div>

                        {streakSnap.isClaimableToday && (
                          <div className="mt-2.5 flex items-center gap-2">
                            <button
                              type="button"
                              onClick={() => {
                                void handleClaimDailyStreak(false, false);
                              }}
                              className="flex-1 h-7 rounded-full font-display text-[9.5px] font-semibold tracking-[0.1em] active:scale-95 transition-transform"
                              style={{ backgroundColor: uiTheme.ctaBg, color: uiTheme.ctaText }}
                            >
                              CLAIM
                            </button>
                            <button
                              type="button"
                              onClick={() => {
                                void handleClaimDailyStreak(true, false);
                              }}
                              className="shrink-0 h-7 px-3 rounded-full border font-display text-[9px] font-semibold tracking-[0.06em] whitespace-nowrap active:scale-95 transition-transform"
                              style={{
                                backgroundColor: uiTheme.accentSoft,
                                borderColor: uiTheme.accent,
                                color: uiTheme.accent,
                              }}
                            >
                              2X REWARD (Watch Ad)
                            </button>
                          </div>
                        )}
                      </div>
                    </div>
                  );
                })()}
              </div>
            </div>
          )}

          {/* HOME SCREEN OVERLAY */}
          {hud.state === 'HOME' && !shopOpen && (
            <div
              className={`pointer-events-none absolute inset-0 z-10 flex flex-col items-center pt-14 pb-3 px-4 bg-[#090C14]/35 transition-all duration-300 ease-out ${
                homeEntered ? 'opacity-100 scale-100' : 'opacity-0 scale-[0.97]'
              }`}
            >
              {/* Uncluttered Centerpiece Rotating Neon-Cyan & Gold Ring (Title & Tagline ONLY) */}
              <div className="flex flex-col items-center justify-center mt-0.5 shrink-0">
                <div className="relative flex flex-col items-center justify-center w-36 h-36 rounded-full">
                  {/* Outer ambient halo */}
                  <div className="absolute inset-0 rounded-full border border-[#00F0FF]/80 shadow-[0_0_32px_rgba(0,240,255,0.22)] bg-[#090C14]/55" />
                  {/* Rotating gold kinetic arc */}
                  <svg
                    className="absolute -inset-0.5 w-[calc(100%+4px)] h-[calc(100%+4px)] animate-[spin_9s_linear_infinite]"
                    viewBox="0 0 120 120"
                  >
                    <circle
                      cx="60"
                      cy="60"
                      r="56"
                      fill="none"
                      stroke="#FFB800"
                      strokeWidth="2.5"
                      strokeLinecap="round"
                      strokeDasharray="46 130"
                    />
                  </svg>
                  {/* Counter-rotating inner dashed cyan orbital ring */}
                  <svg
                    className="absolute inset-2.5 w-[calc(100%-20px)] h-[calc(100%-20px)] animate-[spin_14s_linear_infinite_reverse]"
                    viewBox="0 0 100 100"
                  >
                    <circle
                      cx="50"
                      cy="50"
                      r="46"
                      fill="none"
                      stroke="rgba(0,240,255,0.4)"
                      strokeWidth="1.2"
                      strokeDasharray="6 6"
                    />
                  </svg>

                  <div className="relative z-10 text-center px-3">
                    <div
                      className="text-[24px] font-display font-extrabold tracking-tight text-white leading-none"
                      style={{ textShadow: '0 0 16px rgba(0, 240, 255, 0.55)' }}
                    >
                      LOOPSMITH
                    </div>
                    <div className="mt-1.5 text-[7.4px] font-mono font-bold tracking-wider text-[#00F0FF] leading-tight">
                      DRAW LOOPS • POP NODES • SURVIVE
                    </div>
                  </div>
                </div>
              </div>

              {/* Primary Action Stack directly below ring */}
              <div className="pointer-events-auto w-full max-w-[326px] mt-3 flex flex-col gap-2.5 shrink-0">
                {/* Row 1: Wide glowing cyan ▶ PLAY CTA */}
                <button
                  type="button"
                  onClick={() => startNewRun(false)}
                  className="w-full h-11 rounded-full bg-gradient-to-b from-[#66F6FF] to-[#00F0FF] border border-cyan-200/80 text-[#090C14] font-display font-extrabold text-sm tracking-wider inline-flex items-center justify-center gap-2 shadow-[0_0_24px_rgba(0,240,255,0.45)] hover:brightness-105 active:scale-[0.98] transition-all"
                >
                  <Play className="w-4 h-4 fill-current" />
                  <span>PLAY</span>
                </button>

                {/* Row 2: Balanced side-by-side ARMORY & 24H VIP pills with icons */}
                <div className="grid grid-cols-2 gap-2.5">
                  <button
                    type="button"
                    onClick={() => openArmory('UPGRADES')}
                    className="h-9.5 rounded-full border-2 border-[#FFB800] bg-[#111625]/92 hover:bg-[#182038] text-[#FFB800] font-mono text-[11.5px] font-extrabold tracking-wide inline-flex items-center justify-center gap-1.5 transition-colors active:scale-95"
                  >
                    <ShoppingBag className="w-3.5 h-3.5 shrink-0" />
                    <span>ARMORY</span>
                  </button>

                  <button
                    type="button"
                    onClick={() => openArmory('VIP_DROPS')}
                    className={`h-9.5 rounded-full border-2 font-mono text-[10.8px] font-extrabold tracking-wide inline-flex items-center justify-center gap-1.5 transition-colors active:scale-95 ${
                      isVip
                        ? 'border-[#34D399] bg-[#0E2226]/92 hover:bg-[#132E33] text-[#34D399]'
                        : 'border-[#FFB800]/80 bg-[#161422]/92 hover:bg-[#1F1B30] text-amber-300'
                    }`}
                  >
                    <Crown className="w-3.5 h-3.5 shrink-0" />
                    <span>
                      {isVip
                        ? `VIP • ${formatVipCompactCountdown(vipState.remainingMs)}`
                        : `24H VIP (${vipState.stamps}/${VIP_REQUIRED_ADS})`}
                    </span>
                  </button>
                </div>
              </div>

              {/* Tightly Anchored Mini-Missions Card (16px directly below button row) */}
              <div className="pointer-events-auto w-full max-w-[326px] mt-4 shrink-0">
                <div className="w-full rounded-xl border border-[#00F0FF]/40 bg-[#0D1322]/92 backdrop-blur-sm p-2 shadow-[0_6px_24px_rgba(0,0,0,0.45)]">
                  <div className="flex items-center justify-between px-0.5 mb-1.5">
                    <span className="font-mono text-[9px] font-bold tracking-wider text-[#00F0FF]">
                      ACTIVE MINI-MISSIONS
                    </span>
                    <span
                      className={`font-mono text-[8.5px] font-bold ${
                        readyMissionCount > 0 ? 'text-[#34D399]' : 'text-[#FFB800]'
                      }`}
                    >
                      {readyMissionCount > 0 ? `${readyMissionCount} READY TO CLAIM` : '3 ACTIVE'}
                    </span>
                  </div>

                  <div className="flex flex-col gap-1.5">
                    {missions.map((m, idx) => {
                      const pct = Math.min(100, Math.round((m.progress / Math.max(1, m.target)) * 100));
                      return (
                        <div
                          key={`${m.id}-${idx}`}
                          className={`rounded-lg border px-2 py-1.5 ${
                            m.completed
                              ? 'border-[#34D399]/75 bg-[#0F2226]/95'
                              : 'border-slate-500/30 bg-[#131B30]/90'
                          }`}
                        >
                          <div className="flex items-center justify-between gap-2">
                            <span className="font-display text-[10px] font-bold text-slate-100 truncate">
                              {m.title}
                            </span>

                            {m.completed ? (
                              <div className="flex items-center gap-1 shrink-0">
                                <button
                                  type="button"
                                  onClick={() => handleClaimMission(idx, false)}
                                  className="px-2 py-0.5 rounded border border-[#34D399] bg-[#34D399]/20 font-mono text-[8.5px] font-extrabold text-[#34D399] hover:bg-[#34D399]/30"
                                >
                                  CLAIM +{m.rewardCoins}
                                </button>
                                <button
                                  type="button"
                                  onClick={() => handleClaimMission(idx, true)}
                                  className="px-1.5 py-0.5 rounded bg-[#FFB800] font-mono text-[8.5px] font-extrabold text-[#090C14] hover:brightness-110"
                                >
                                  2× AD
                                </button>
                              </div>
                            ) : (
                              <div className="flex items-center gap-1.5 shrink-0">
                                <span className="font-mono text-[8.8px] font-bold text-[#FFB800]">
                                  +{m.rewardCoins}C
                                </span>
                                <button
                                  type="button"
                                  onClick={() => handleRerollMission(idx)}
                                  className="w-10 py-0.5 rounded border border-[#00F0FF]/60 bg-[#0F172A] font-mono text-[7.8px] font-bold text-[#00F0FF] hover:bg-[#172542] text-center"
                                >
                                  ↻ Ad
                                </button>
                              </div>
                            )}
                          </div>

                          {!m.completed && (
                            <div className="mt-1 flex items-center gap-2">
                              <div className="flex-1 h-1 rounded-full bg-slate-700/60 overflow-hidden">
                                <div
                                  className="h-full rounded-full bg-[#00F0FF] transition-all"
                                  style={{ width: `${pct}%` }}
                                />
                              </div>
                              <span className="font-mono text-[8px] text-slate-400 tabular-nums text-right shrink-0">
                                {m.progress.toLocaleString()}/{m.target.toLocaleString()}
                              </span>
                            </div>
                          )}
                        </div>
                      );
                    })}
                  </div>
                </div>
              </div>

              {/* Compact Single-Bar DAILY REWARD Card (16px below Mini-Missions) */}
              <div className="pointer-events-auto w-full max-w-[326px] mt-4 shrink-0">
                <button
                  type="button"
                  onClick={() => setDailyStreakModalOpen(true)}
                  className={`w-full rounded-xl border px-3 py-2 text-left transition-all active:scale-[0.985] ${
                    streakSnap.isClaimableToday
                      ? 'border-[#FFB800]/85 bg-gradient-to-r from-[#181826]/95 to-[#101D2C]/95 shadow-[0_0_18px_rgba(255,184,0,0.18)] hover:brightness-105'
                      : 'border-[#00F0FF]/45 bg-[#0D1322]/92 hover:bg-[#121B30]/95'
                  }`}
                >
                  {streakSnap.isClaimableToday ? (
                    <div className="flex items-center justify-between gap-2">
                      <div className="flex items-center gap-2 min-w-0">
                        <Flame className="w-3.5 h-3.5 text-[#FFB800] fill-[#FFB800] shrink-0" />
                        <span className="font-mono text-[9.5px] font-bold tracking-wide text-white truncate">
                          DAILY REWARD • CLAIM NOW
                        </span>
                      </div>
                      <span className="shrink-0 px-2.5 py-1 rounded-full bg-gradient-to-r from-[#FFB800] to-[#00F0FF] font-mono text-[8.8px] font-extrabold text-[#090C14] shadow-[0_0_12px_rgba(0,240,255,0.45)]">
                        CLAIM
                      </span>
                    </div>
                  ) : (
                    <div>
                      <div className="flex items-center justify-between gap-2">
                        <span className="font-mono text-[9.2px] font-bold tracking-wide text-white">
                          DAILY REWARD • CLAIM IN {streakSnap.hoursUntilNextClaim}H
                        </span>
                        <span className="font-mono text-[8.4px] font-bold text-[#00F0FF]">
                          DAY {streakSnap.activeCycleDay}/7 ›
                        </span>
                      </div>
                      <div className="mt-1.5 h-1.5 w-full rounded-full bg-slate-700/60 overflow-hidden">
                        <div
                          className="h-full rounded-full bg-[#00F0FF] transition-all"
                          style={{ width: `${Math.round(streakSnap.dayCooldownProgress * 100)}%` }}
                        />
                      </div>
                    </div>
                  )}
                </button>
              </div>

              {/* Single clean footer line */}
              <div className="mt-auto pt-2 font-mono text-[9.5px] font-semibold tracking-wider text-slate-300/75 text-center shrink-0">
                EQUIPPED: {equippedSkinDef.name.toUpperCase()}  •  RUNS: {hud.runCount}
              </div>
            </div>
          )}

          {/* DAILY STREAK MODAL */}
          {(hud.state === 'HOME' || hud.state === 'TITLE') && dailyStreakModalOpen && !shopOpen && (
            <div className="absolute inset-0 z-30 flex items-center justify-center bg-[#090C14]/88 backdrop-blur-sm p-4">
              <div className="relative w-full max-w-[336px] rounded-2xl border border-[#FFB800]/75 bg-gradient-to-b from-[#0D1322] to-[#141D33] p-4 shadow-[0_0_30px_rgba(255,184,0,0.2)]">
                <button
                  type="button"
                  onClick={() => setDailyStreakModalOpen(false)}
                  aria-label="Close Daily Streak"
                  className="absolute top-3 right-3 w-7 h-7 rounded-lg border border-slate-500/45 bg-[#172036] text-slate-300 flex items-center justify-center hover:text-white"
                >
                  <X className="w-4 h-4" />
                </button>

                <div className="text-center">
                  <div className="font-display text-lg font-extrabold text-white">DAILY STREAK</div>
                  <div className="mt-0.5 font-mono text-[9.5px] font-bold text-[#FFB800]">
                    {streakSnap.isBroken
                      ? `STREAK PAUSED AT DAY ${streakSnap.brokenFromDay}`
                      : streakSnap.isClaimableToday
                        ? `DAY ${streakSnap.activeCycleDay} OF 7 READY TO CLAIM`
                        : "TODAY'S BONUS CLAIMED · COME BACK TOMORROW"}
                  </div>
                </div>

                <div className="mt-3 grid grid-cols-4 gap-1.5">
                  {DAILY_STREAK_COINS.map((amt, i) => {
                    const day = i + 1;
                    const isCompleted = streakSnap.isBroken
                      ? day <= streakSnap.brokenFromDay
                      : day <= streakSnap.claimedDaysCompleted;
                    const isReady = !streakSnap.isBroken && streakSnap.isClaimableToday && day === streakSnap.activeCycleDay;
                    const isDay7 = day === 7;
                    return (
                      <div
                        key={day}
                        className={`${isDay7 ? 'col-span-2' : ''} rounded-lg border p-2 text-center ${
                          isReady
                            ? 'border-[#00F0FF] bg-[#16223C]'
                            : isCompleted
                              ? 'border-[#34D399]/70 bg-[#0E2226]'
                              : 'border-slate-600/45 bg-[#0E1322]'
                        }`}
                      >
                        <div className="font-mono text-[8px] font-bold text-slate-400">
                          {isDay7 ? 'DAY 7 FINALE' : `DAY ${day}`}
                        </div>
                        <div className={`mt-0.5 font-display text-xs font-extrabold ${isDay7 ? 'text-[#FFB800]' : 'text-white'}`}>
                          {isDay7 ? '750 + ?' : `${amt} C`}
                        </div>
                        <div className="mt-0.5 font-mono text-[7.5px] font-bold text-[#34D399]">
                          {isReady ? 'READY' : isCompleted ? '✓ CLAIMED' : 'LOCKED'}
                        </div>
                      </div>
                    );
                  })}
                </div>

                <div className="mt-4 flex flex-col gap-2">
                  {streakSnap.isBroken && streakSnap.canRestoreWithAd ? (
                    <>
                      <button
                        type="button"
                        onClick={() => handleClaimDailyStreak(false, true)}
                        className="w-full h-10 rounded-xl bg-[#FFB800] text-[#090C14] font-mono text-xs font-extrabold"
                      >
                        RESTORE STREAK (WATCH AD)
                      </button>
                      <button
                        type="button"
                        onClick={() => handleClaimDailyStreak(false, false)}
                        className="w-full h-9 rounded-xl border border-[#00F0FF]/70 bg-[#111625] text-[#00F0FF] font-mono text-xs font-bold"
                      >
                        CLAIM DAY 1 (+50 C)
                      </button>
                    </>
                  ) : streakSnap.isClaimableToday ? (
                    <>
                      <button
                        type="button"
                        onClick={() => handleClaimDailyStreak(true, false)}
                        className="w-full h-10 rounded-xl bg-[#FFB800] text-[#090C14] font-mono text-xs font-extrabold"
                      >
                        CLAIM 2× (WATCH AD)
                      </button>
                      <button
                        type="button"
                        onClick={() => handleClaimDailyStreak(false, false)}
                        className="w-full h-9 rounded-xl border border-[#00F0FF]/70 bg-[#111625] text-[#00F0FF] font-mono text-xs font-bold"
                      >
                        CLAIM (+{streakSnap.baseCoins} C{streakSnap.activeCycleDay === 7 ? ' + ?' : ''})
                      </button>
                    </>
                  ) : (
                    <button
                      type="button"
                      onClick={() => setDailyStreakModalOpen(false)}
                      className="w-full h-9 rounded-xl border border-[#00F0FF]/70 bg-[#111625] text-[#00F0FF] font-mono text-xs font-bold"
                    >
                      DONE
                    </button>
                  )}
                </div>
              </div>
            </div>
          )}

          {/* PAUSE OVERLAY */}
          {hud.state === 'PAUSED' && !shopOpen && (
            <div
              className="absolute inset-0 flex flex-col items-center justify-center backdrop-blur-md p-6 text-center"
              style={{
                backgroundColor: isLightUI
                  ? 'rgba(244, 241, 234, 0.84)'
                  : 'rgba(18, 22, 30, 0.82)',
              }}
            >
              <div
                className="text-2xl font-display font-semibold tracking-wide"
                style={{ color: uiTheme.textPrimary }}
              >
                {hud.gameMode === 'ZEN' ? 'Unwind Paused' : 'Paused'}
              </div>
              <div
                className="mt-1.5 text-xs font-display tracking-widest tabular-nums"
                style={{ color: uiTheme.accent }}
              >
                {hud.gameMode === 'DAILY'
                  ? `${hud.score.toLocaleString()} · ${hud.dailyRemaining.toFixed(1)}s`
                  : hud.gameMode === 'ZEN'
                    ? `${hud.score.toLocaleString()} · +${hud.runCoins.toLocaleString()} C`
                    : `${hud.score.toLocaleString()} · WAVE ${String(hud.waveNumber).padStart(2, '0')}`}
              </div>
              <div className="mt-7 flex flex-col gap-3 w-56">
                <button
                  type="button"
                  onClick={() => {
                    simRef.current.state = 'PLAYING';
                    syncHud();
                  }}
                  className="px-6 py-3 rounded-full font-semibold text-sm transition-all active:scale-95"
                  style={{ backgroundColor: uiTheme.ctaBg, color: uiTheme.ctaText }}
                >
                  {hud.gameMode === 'ZEN' ? 'RESUME' : 'Resume'}
                </button>
                <button
                  type="button"
                  onClick={() => setMuted((v) => !v)}
                  className="inline-flex items-center justify-center gap-2 px-6 py-2.5 rounded-full border font-medium text-xs transition-colors"
                  style={{
                    backgroundColor: uiTheme.uiSurface,
                    borderColor: uiTheme.uiBorder,
                    color: uiTheme.textPrimary,
                  }}
                >
                  {muted ? <VolumeX className="w-3.5 h-3.5" /> : <Volume2 className="w-3.5 h-3.5" />}
                  <span>{muted ? 'Sound Off' : 'Sound On'}</span>
                </button>
                {hud.gameMode === 'ZEN' ? (
                  <button
                    type="button"
                    onClick={bankAndExitZen}
                    className="px-6 py-2.5 rounded-full border font-display font-semibold tracking-[0.12em] text-xs transition-colors"
                    style={{
                      backgroundColor: uiTheme.accentSoft,
                      borderColor: uiTheme.accent,
                      color: uiTheme.accent,
                    }}
                  >
                    BANK &amp; EXIT
                  </button>
                ) : (
                  <>
                    <button
                      type="button"
                      onClick={() => startNewRun(false, hud.gameMode)}
                      className="px-6 py-2.5 rounded-full border font-medium text-xs transition-colors"
                      style={{
                        backgroundColor: uiTheme.uiSurface,
                        borderColor: uiTheme.uiBorder,
                        color: uiTheme.textPrimary,
                      }}
                    >
                      {hud.gameMode === 'DAILY' ? 'Restart Same Seed' : 'Restart'}
                    </button>
                    <button
                      type="button"
                      onClick={initTitleShowcase}
                      className="px-6 py-2.5 rounded-full border font-medium text-xs transition-colors"
                      style={{
                        backgroundColor: 'transparent',
                        borderColor: uiTheme.uiBorderStrong,
                        color: uiTheme.accent,
                      }}
                    >
                      Home
                    </button>
                  </>
                )}
              </div>
            </div>
          )}

          {/* SYSTEM BREACH REVIVE OVERLAY */}
          {hud.state === 'REVIVE_PROMPT' && !shopOpen && (
            <div className="absolute inset-0 z-20 flex flex-col items-center justify-center bg-[#090C14]/88 backdrop-blur-sm p-5 text-center">
              <div className="w-full max-w-[320px] rounded-2xl border border-rose-500/75 bg-gradient-to-b from-[#0D1322] to-[#141D33] p-5 shadow-[0_0_32px_rgba(255,59,92,0.22),inset_0_1px_0_rgba(255,255,255,0.12)]">
                <div className="text-2xl font-display font-extrabold tracking-wide text-[#FF3B5C]">
                  SYSTEM BREACH
                </div>
                <div className="mt-1 font-mono text-[10px] tracking-wider text-slate-400">
                  RECOVER CONNECTION BEFORE DATA WIPE
                </div>

                <div className="mt-4 rounded-xl border border-[#FFB800]/30 bg-[#090C14]/90 p-3">
                  <div className="grid grid-cols-2 gap-2">
                    <div>
                      <div className="font-mono text-[9.5px] text-slate-400">WAVE</div>
                      <div className="font-mono text-lg font-bold text-[#00F0FF] tabular-nums">
                        {hud.waveNumber}
                      </div>
                    </div>
                    <div>
                      <div className="font-mono text-[9.5px] text-slate-400">RUN SCORE</div>
                      <div className="font-mono text-lg font-bold text-white tabular-nums">
                        {hud.score}
                      </div>
                    </div>
                  </div>
                  <div className="mt-2 pt-2 border-t border-white/10 font-mono text-xs font-bold text-[#FFB800] tabular-nums">
                    UNBANKED COINS AT RISK: {hud.runCoins} C
                  </div>
                </div>

                <button
                  type="button"
                  onClick={handleAcceptRevive}
                  className="mt-5 w-full h-13 rounded-xl bg-gradient-to-b from-[#66F6FF] to-[#00F0FF] border-b-[3px] border-[#008C96] text-[#090C14] font-display font-extrabold text-xs tracking-wide px-3 flex items-center justify-center gap-3 shadow-[0_0_24px_rgba(0,240,255,0.48)] animate-pulse active:translate-y-0.5"
                >
                  <span className="relative w-8 h-8 flex items-center justify-center shrink-0">
                    <svg className="w-8 h-8 -rotate-90" viewBox="0 0 32 32">
                      <circle
                        cx="16"
                        cy="16"
                        r="13"
                        fill="none"
                        stroke="rgba(9,12,20,0.22)"
                        strokeWidth="3"
                      />
                      <circle
                        cx="16"
                        cy="16"
                        r="13"
                        fill="none"
                        stroke="#090C14"
                        strokeWidth="3"
                        strokeLinecap="round"
                        strokeDasharray={2 * Math.PI * 13}
                        strokeDashoffset={
                          2 * Math.PI * 13 * (1 - Math.max(0, Math.min(1, hud.reviveCountdown / 5)))
                        }
                      />
                    </svg>
                    <span className="absolute font-mono text-[10.5px] font-extrabold text-[#090C14] tabular-nums">
                      {Math.max(0, Math.ceil(hud.reviveCountdown))}s
                    </span>
                  </span>
                  <span>▶ WATCH AD TO REVIVE</span>
                </button>

                <button
                  type="button"
                  onClick={handleDeclineRevive}
                  className="mt-3 px-6 py-2 rounded-lg border border-slate-500/45 bg-[#1C2538]/80 hover:bg-[#1C2538] font-mono text-[10.5px] font-bold text-slate-300 transition-colors"
                >
                  END RUN
                </button>
              </div>
            </div>
          )}

          {/* CLEAN POST-RUN "SESSION DEBRIEF" WITH NATURAL ADMOB HOOKS */}
          {hud.state === 'GAME_OVER' && !shopOpen && (() => {
            const isDaily = hud.gameMode === 'DAILY';
            const nearHighScore =
              !isDaily &&
              hud.prevHighScoreAtRunStart > 0 &&
              hud.score >= Math.floor(hud.prevHighScoreAtRunStart * 0.65);
            const showSecondWind =
              !isDaily &&
              hud.waveNumber >= 2 &&
              nearHighScore &&
              !hud.secondWindUsedThisRun &&
              !hud.reviveUsedThisRun;
            const showDoubleCoins =
              !showSecondWind && hud.runCoins > 0 && !hud.coinsDoubledThisRun;

            return (
              <div
                className="absolute inset-0 z-20 flex items-center justify-center backdrop-blur-md p-5"
                style={{
                  backgroundColor: isLightUI
                    ? 'rgba(244, 241, 234, 0.78)'
                    : 'rgba(18, 22, 30, 0.74)',
                }}
              >
                <div
                  className="w-full max-w-[336px] rounded-3xl backdrop-blur-xl border px-6 py-6 text-center shadow-[0_24px_64px_rgba(0,0,0,0.34)]"
                  style={{
                    backgroundColor: uiTheme.uiSurfaceStrong,
                    borderColor: uiTheme.uiBorderStrong,
                  }}
                >
                  <div
                    className="font-display text-[10px] font-medium tracking-[0.22em]"
                    style={{ color: uiTheme.textMuted }}
                  >
                    {isDaily ? 'DAILY 60s CHALLENGE' : 'SESSION DEBRIEF'}
                  </div>

                  {isDaily && (
                    <div className="mt-2 flex justify-center">
                      <span
                        className="inline-flex items-center px-2.5 py-0.5 rounded-full border font-display text-[9px] font-medium tracking-[0.14em] tabular-nums"
                        style={{
                          backgroundColor: uiTheme.uiSurface,
                          borderColor: uiTheme.uiBorder,
                          color: uiTheme.textSecondary,
                        }}
                      >
                        SEED: {hud.dailySeedDate}
                      </span>
                    </div>
                  )}

                  {/* Final Score + optional NEW BEST gold badge */}
                  <div className="mt-2.5 flex flex-col items-center">
                    <div
                      className="font-display text-[42px] font-medium leading-none tracking-tight tabular-nums"
                      style={{ color: uiTheme.textPrimary }}
                    >
                      {hud.score.toLocaleString()}
                    </div>
                    {(isDaily ? hud.runBeatDailyBest : hud.runBeatHighScore) && (
                      <span
                        className="mt-2 inline-flex items-center px-2.5 py-0.5 rounded-full border font-display text-[9.5px] font-semibold tracking-[0.18em]"
                        style={{
                          backgroundColor: uiTheme.accentSoft,
                          borderColor: uiTheme.accent,
                          color: uiTheme.accent,
                        }}
                      >
                        {isDaily ? 'NEW DAILY BEST' : 'NEW BEST'}
                      </span>
                    )}
                  </div>

                  {/* Miniature Peak Loop Silhouette Preview */}
                  {hud.peakLoop && hud.peakLoop.polygons.length > 0 && (
                    <div
                      className="mt-4 rounded-2xl border px-3 pt-2 pb-2.5"
                      style={{
                        backgroundColor: isLightUI
                          ? 'rgba(255, 255, 255, 0.56)'
                          : 'rgba(255, 255, 255, 0.03)',
                        borderColor: uiTheme.uiBorder,
                      }}
                    >
                      <PeakLoopPreview snapshot={hud.peakLoop} theme={uiTheme} />
                      <div
                        className="mt-0.5 font-display text-[9px] font-semibold tracking-[0.15em] tabular-nums"
                        style={{ color: uiTheme.accent }}
                      >
                        PEAK LOOP • +{hud.peakLoop.score.toLocaleString()}
                        {hud.peakLoop.isDual ? ' • DUAL' : ''}
                        {hud.peakLoop.hadPrism ? ' • 2× PRISM' : ''}
                      </div>
                    </div>
                  )}

                  {/* Three Crisp Session Highlights */}
                  <div
                    className="mt-4 grid grid-cols-3 divide-x border-y py-3"
                    style={{ borderColor: uiTheme.uiBorder }}
                  >
                    <div className="px-1" style={{ borderColor: uiTheme.uiBorder }}>
                      <div
                        className="font-display text-[17px] font-semibold tabular-nums leading-none"
                        style={{ color: uiTheme.textPrimary }}
                      >
                        {isDaily
                          ? hud.dailyBest.toLocaleString()
                          : String(hud.waveNumber).padStart(2, '0')}
                      </div>
                      <div
                        className="mt-1.5 text-[9.5px] leading-tight"
                        style={{ color: uiTheme.textMuted }}
                      >
                        {isDaily ? 'DAILY BEST' : 'Wave Reached'}
                      </div>
                    </div>
                    <div className="px-1" style={{ borderColor: uiTheme.uiBorder }}>
                      <div
                        className="font-display text-[17px] font-semibold tabular-nums leading-none"
                        style={{ color: uiTheme.textPrimary }}
                      >
                        {hud.runNearMisses}
                      </div>
                      <div
                        className="mt-1.5 text-[9.5px] leading-tight"
                        style={{ color: uiTheme.textMuted }}
                      >
                        Near Misses
                      </div>
                    </div>
                    <div className="px-1" style={{ borderColor: uiTheme.uiBorder }}>
                      <div
                        className="font-display text-[17px] font-semibold tabular-nums leading-none"
                        style={{ color: uiTheme.textPrimary }}
                      >
                        {hud.runPolaritySyncs}
                      </div>
                      <div
                        className="mt-1.5 text-[9.5px] leading-tight"
                        style={{ color: uiTheme.textMuted }}
                      >
                        Polarity Syncs
                      </div>
                    </div>
                  </div>

                  {/* Total Coins Earned */}
                  <div
                    className="mt-3 font-display text-[12px] tabular-nums"
                    style={{ color: uiTheme.textSecondary }}
                  >
                    Coins Earned{' '}
                    <span className="ml-1.5 font-semibold" style={{ color: uiTheme.accent }}>
                      +{(hud.coinsDoubledThisRun ? hud.runCoins * 2 : hud.runCoins).toLocaleString()} C
                    </span>
                    {hud.coinsDoubledThisRun && (
                      <span className="ml-1.5 text-[10px]" style={{ color: uiTheme.accent }}>
                        · 2×
                      </span>
                    )}
                  </div>

                  {/* Action Hierarchy */}
                  <div className="mt-4 flex flex-col gap-2">
                    <div className="flex items-center gap-2">
                      <button
                        type="button"
                        onClick={() =>
                          runWithSmartInterstitial(() =>
                            startNewRun(false, isDaily ? 'DAILY' : 'ENDLESS')
                          )
                        }
                        className="flex-1 h-11 rounded-full font-display text-[12px] font-semibold tracking-[0.14em] inline-flex items-center justify-center gap-2 transition-all active:scale-[0.98]"
                        style={{ backgroundColor: uiTheme.ctaBg, color: uiTheme.ctaText }}
                      >
                        <RotateCcw className="w-3.5 h-3.5" />
                        <span>{isDaily ? 'PLAY SAME SEED' : 'PLAY AGAIN'}</span>
                      </button>

                      <button
                        type="button"
                        onClick={() => {
                          void handleShareCard();
                        }}
                        className="shrink-0 h-11 px-4 rounded-full border font-display text-[10.5px] font-semibold tracking-[0.12em] inline-flex items-center justify-center gap-1.5 transition-all active:scale-[0.97]"
                        style={{
                          backgroundColor: uiTheme.accentSoft,
                          borderColor: uiTheme.accent,
                          color: uiTheme.accent,
                        }}
                      >
                        <Share2 className="w-3.5 h-3.5" />
                        <span>{shareFeedback ?? 'SHARE'}</span>
                      </button>
                    </div>

                    {showSecondWind && (
                      <button
                        type="button"
                        onClick={handleRequestSecondWind}
                        className="w-full min-h-[40px] px-4 py-2 rounded-full border font-display text-[10.5px] font-semibold tracking-[0.06em] transition-colors active:scale-[0.98]"
                        style={{
                          backgroundColor: uiTheme.accentSoft,
                          borderColor: uiTheme.accent,
                          color: uiTheme.accent,
                        }}
                      >
                        SECOND WIND (Watch Ad to Continue Wave)
                      </button>
                    )}

                    {showDoubleCoins && (
                      <button
                        type="button"
                        onClick={handleRequestDoubleRunCoins}
                        className="w-full h-10 px-4 rounded-full border font-display text-[10.5px] font-semibold tracking-[0.06em] transition-colors active:scale-[0.98] tabular-nums"
                        style={{
                          backgroundColor: uiTheme.accentSoft,
                          borderColor: uiTheme.accent,
                          color: uiTheme.accent,
                        }}
                      >
                        DOUBLE COINS (+{hud.runCoins.toLocaleString()} C • Watch Ad)
                      </button>
                    )}

                    <button
                      type="button"
                      onClick={() => runWithSmartInterstitial(initTitleShowcase)}
                      className="mt-1 mx-auto py-1 px-4 font-display text-[11px] font-medium tracking-[0.16em] transition-colors"
                      style={{ color: uiTheme.textMuted }}
                    >
                      HOME
                    </button>
                  </div>
                </div>
              </div>
            );
          })()}

          {/* DEDICATED FULL-SCREEN ARMORY SHOP PAGE */}
          {shopOpen && (
            <ShopScreen
              totalCoins={hud.totalCoins}
              upgradeLevels={upgradeLevels}
              unlockedSkins={unlockedSkins}
              equippedSkin={equippedSkin}
              isVip={isVip}
              vipAdStamps={vipState.stamps}
              vipRemainingMs={vipState.remainingMs}
              megaVaultCooldownMs={megaVaultCooldownMs}
              initialTab={shopInitialTab}
              externalNotice={armoryNotice}
              onClose={() => setShopOpen(false)}
              onPurchaseUpgrade={handlePurchaseUpgrade}
              onSelectSkin={handleSelectSkin}
              onWatchVipAd={handleWatchVipAd}
              onClaimSupplyDrop={handleClaimSupplyDrop}
              onClaimMegaVault={handleClaimMegaVault}
              onSkipMegaVaultCooldown={handleRequestSkipMegaVaultCooldown}
            />
          )}

          {/* WEB PREVIEW ONLY — ISOLATED REWARDED VIDEO SIMULATOR */}
          {!isNative && rewardedAdModal.open && (
            <div className="absolute inset-0 z-50 flex items-center justify-center bg-[#12161E]/86 backdrop-blur-md p-5 text-center">
              <div className="w-full max-w-[310px] rounded-3xl border border-[#D4B06A]/45 bg-[#161B25]/96 p-5 shadow-[0_20px_50px_rgba(0,0,0,0.55)]">
                <div className="font-display text-[9.5px] font-semibold tracking-[0.2em] text-[#D4B06A]">
                  REWARDED VIDEO PREVIEW
                </div>
                <div className="mt-2 font-display text-base font-semibold text-[#F4EFE6]">
                  {rewardedAdModal.source === 'VIP_MODE'
                    ? '24H VIP Pass (+1/5)'
                    : rewardedAdModal.source === 'STORE_COIN_CACHE'
                      ? `Coin Cache (+${COIN_CACHE_REWARD} C)`
                      : rewardedAdModal.source === 'DAILY_STREAK_DOUBLE'
                        ? 'Daily Check-In 2× Reward'
                        : rewardedAdModal.source === 'DAILY_STREAK_RESTORE'
                          ? 'Restore Daily Streak'
                          : rewardedAdModal.source === 'MEGA_PACK_SKIP'
                            ? 'Skip Mega Vault Cooldown'
                            : rewardedAdModal.source === 'SECOND_WIND'
                              ? 'Second Wind — Continue Wave'
                              : rewardedAdModal.source === 'DOUBLE_RUN_COINS'
                                ? 'Double Run Coins'
                                : 'Claim Rewarded Drop'}
                </div>
                <div className="mt-1.5 text-[11px] text-slate-300/85 leading-relaxed">
                  Audio paused cleanly. Completing fires the isolated{' '}
                  <span className="font-mono text-[#D4B06A]">{rewardedAdModal.source}</span> reward callback only.
                </div>
                <div className="mt-4 flex flex-col gap-2">
                  <button
                    type="button"
                    onClick={handleCompleteRewardedModal}
                    className="w-full h-10 rounded-full bg-[#F4EFE6] hover:bg-[#FAF7F2] font-display text-xs font-semibold tracking-wider text-[#12161E] transition-transform active:scale-95"
                  >
                    {rewardedAdModal.source === 'VIP_MODE'
                      ? 'COMPLETE AD (+1/5 VIP)'
                      : rewardedAdModal.source === 'STORE_COIN_CACHE'
                        ? `COMPLETE AD (+${COIN_CACHE_REWARD} C)`
                        : rewardedAdModal.source === 'DAILY_STREAK_DOUBLE'
                          ? 'COMPLETE AD (CLAIM 2×)'
                          : rewardedAdModal.source === 'MEGA_PACK_SKIP'
                            ? 'COMPLETE AD (CLEAR COOLDOWN)'
                            : rewardedAdModal.source === 'SECOND_WIND'
                              ? 'COMPLETE AD (CONTINUE WAVE)'
                              : 'COMPLETE AD (CLAIM 2× COINS)'}
                  </button>
                  <button
                    type="button"
                    onClick={handleCancelRewardedModal}
                    className="w-full h-9 rounded-full border border-white/15 bg-white/[0.05] text-[10.5px] font-medium text-slate-300 hover:text-white transition-colors"
                  >
                    Close Early / Simulate Unavailable
                  </button>
                </div>
              </div>
            </div>
          )}

          {/* WEB PREVIEW ONLY — SMART POST-RUN INTERSTITIAL (Every 3rd Completed Run, Skipped for VIP/Zen) */}
          {!isNative && postRunAdModal && (
            <div className="absolute inset-0 z-50 flex items-center justify-center bg-[#12161E]/88 backdrop-blur-md p-5 text-center">
              <div className="w-full max-w-[300px] rounded-3xl border border-white/15 bg-[#161B25]/96 p-5 shadow-[0_20px_50px_rgba(0,0,0,0.55)]">
                <div className="font-display text-[9.5px] font-semibold tracking-[0.2em] text-slate-400">
                  INTERSTITIAL PREVIEW
                </div>
                <div className="mt-2 font-display text-sm font-semibold text-[#F4EFE6]">
                  Every 3rd Completed Run
                </div>
                <div className="mt-1.5 text-[11px] text-slate-300/80 leading-relaxed">
                  Skipped automatically in Zen Mode, quick restarts, and while 24H VIP is active.
                </div>
                <button
                  type="button"
                  onClick={handleClosePostRunInterstitial}
                  className="mt-4 w-full h-10 rounded-full bg-[#F4EFE6] hover:bg-[#FAF7F2] font-display text-xs font-semibold tracking-wider text-[#12161E] transition-transform active:scale-95"
                >
                  CLOSE AD &amp; CONTINUE
                </button>
              </div>
            </div>
          )}

          {!shopOpen && hudNotice && (
            <div className="pointer-events-none absolute inset-x-4 bottom-4 z-50 rounded-xl border border-[#00F0FF]/70 bg-[#0D1322]/95 px-3 py-2 text-center font-mono text-[11px] font-semibold text-white shadow-lg">
              {hudNotice}
            </div>
          )}
        </div>
      </div>

      <aside className="lg:col-span-5 flex flex-col gap-5">
        <div className="rounded-2xl border border-white/10 bg-[#161B25]/80 p-5">
          <h3 className="text-base font-display font-semibold text-[#F4EFE6]">Rotating 20s Waves</h3>
          <div className="mt-3.5 space-y-3 text-xs text-slate-300">
            <div className="flex items-start justify-between gap-3 pb-2.5 border-b border-white/[0.06]">
              <div>
                <div className="font-medium text-[#3CE2D8]">Wave 01 · Flow</div>
                <div className="text-slate-400 mt-0.5">Encircle frosted-glass teal, amber, and lavender orbs</div>
              </div>
              <span className="font-mono text-slate-300 shrink-0 tabular-nums">20s</span>
            </div>
            <div className="flex items-start justify-between gap-3 pb-2.5 border-b border-white/[0.06]">
              <div>
                <div className="font-medium text-[#E8C985]">Wave 02 · Polarity</div>
                <div className="text-slate-400 mt-0.5">Match 2+ orbs sharing the same glowing outer halo ring</div>
              </div>
              <span className="font-mono text-[#E8C985] shrink-0">Sync ×</span>
            </div>
            <div className="flex items-start justify-between gap-3 pb-2.5 border-b border-white/[0.06]">
              <div>
                <div className="font-medium text-[#F27B72]">Wave 03 · Pulse</div>
                <div className="text-slate-400 mt-0.5">Loop dormant slate-teal phase nodes; avoid armed crimson</div>
              </div>
              <span className="font-mono text-[#F27B72] shrink-0">+300</span>
            </div>
            <div className="flex items-start justify-between gap-3">
              <div>
                <div className="font-medium text-[#F4EFE6]">Razor-Close Near Miss</div>
                <div className="text-slate-400 mt-0.5">Graze 15–45px outside a crimson mine before closing loop</div>
              </div>
              <span className="font-mono text-[#D4B06A] shrink-0 tabular-nums">+500+</span>
            </div>
          </div>
        </div>

        <div className="rounded-2xl border border-white/10 bg-[#161B25]/80 p-5">
          <div className="flex items-center justify-between">
            <h3 className="text-base font-display font-semibold text-[#F4EFE6]">Arena Pressure</h3>
            <span className="font-mono text-xs text-[#D4B06A] tabular-nums">
              {Math.round(hud.overload * 100)}%
            </span>
          </div>
          <div className="mt-3 h-1.5 w-full rounded-full bg-white/[0.08] overflow-hidden">
            <div
              className="h-full bg-[#D4B06A] transition-all"
              style={{ width: `${Math.round(hud.overload * 100)}%` }}
            />
          </div>
          <p className="mt-3 text-xs text-slate-400 leading-relaxed">
            Draw loops directly on the live title canvas to warm up. Press Play to enter Wave 01 seamlessly; closing loops relieves arena pressure and charges combo momentum from x1 to x5.
          </p>
        </div>
      </aside>
    </div>
  );
};
