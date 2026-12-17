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
} from 'lucide-react';
import {
  Vec2,
  findSelfIntersection,
  checkStartSnapClosure,
  isPointInPolygon,
  pointToSegmentDistanceSq,
} from '../utils/geometryMath';
import { webSoundEngine } from '../utils/webSoundEngine';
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

type NodeType = 'CYAN' | 'GOLD' | 'MAGENTA_PULSE' | 'RED_HAZARD';
type TempoWave = 'ESCALATING_HAZARDS' | 'GOLD_RUSH';
type EngineState = 'TITLE' | 'HOME' | 'PLAYING' | 'PAUSED' | 'REVIVE_PROMPT' | 'GAME_OVER';
type AdBreakPhase = 'NONE' | 'WARNING_PILL' | 'PRE_AD_COUNTDOWN' | 'AD_SHOWING';
type PendingRewardSource =
  | 'NONE'
  | 'VIP_MODE'
  | 'SUPPLY_DROP'
  | 'MEGA_PACK_CLAIM'
  | 'MEGA_PACK_SKIP'
  | 'REVIVE'
  | 'DAILY_STREAK_DOUBLE'
  | 'DAILY_STREAK_RESTORE'
  | 'MISSION_DOUBLE'
  | 'MISSION_REROLL';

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
const VIP_REQUIRED_ADS = 5;
const VIP_24H_MS = 86_400_000;
const MEGA_VAULT_COOLDOWN_MS = 15 * 60 * 1000;
const DAILY_STREAK_COINS = [50, 100, 150, 200, 300, 400, 750];
const SCHEDULED_AD_INTERVAL_SEC = 180;
const SCHEDULED_AD_WARNING_SEC = 30;
const SCHEDULED_AD_MODAL_SEC = 3;
const WATCH_NOW_BONUS_COINS = 50;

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

  const [hud, setHud] = useState(() => ({
    state: 'TITLE' as EngineState,
    score: 0,
    highScore: Number(localStorage.getItem(KEY_HIGH) || '0'),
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
    waveType: 'ESCALATING_HAZARDS' as TempoWave,
    waveTimeRemaining: 45,
    gameOverReason: '',
    tutorialActive: false,
    adBreakPhase: 'NONE' as AdBreakPhase,
    adWarningRemaining: 0,
    adPreCountdown: 0,
  }));

  const simRef = useRef({
    state: 'TITLE' as EngineState,
    shopOpen: false,
    width: 390,
    height: 715,
    nextId: 1,
    timeSec: 0,
    hitStop: 0,
    shakeAmp: 0,
    score: 0,
    highScore: Number(localStorage.getItem(KEY_HIGH) || '0'),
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
    shieldCharges: 0,
    reviveUsedThisRun: false,
    reviveInvuln: 0,
    reviveCountdown: 5,
    pendingBreachReason: 'HAZARD COLLISION',
    breachPoint: { x: 195, y: 357 } as Vec2,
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
    const adMuted =
      hud.adBreakPhase === 'PRE_AD_COUNTDOWN' ||
      hud.adBreakPhase === 'AD_SHOWING' ||
      rewardedAdModal.open ||
      nativeAdActive;
    webSoundEngine.enabled = !muted && !adMuted;
  }, [muted, hud.adBreakPhase, rewardedAdModal.open, nativeAdActive]);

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
        const { rewarded } = await showNativeRewarded();
        const matched = pendingRewardSourceRef.current === source;
        if (rewarded && matched) {
          return true;
        }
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

  const syncHud = useCallback(() => {
    const s = simRef.current;
    setHud({
      state: s.state,
      score: s.score,
      highScore: s.highScore,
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
    });
  }, []);

  const nodeColor = (type: NodeType): string => {
    switch (type) {
      case 'CYAN':
        return '#00F0FF';
      case 'GOLD':
        return '#FFB800';
      case 'MAGENTA_PULSE':
        return '#E879F9';
      case 'RED_HAZARD':
        return '#FF3B5C';
    }
  };

  const comboTrailColor = (s: typeof simRef.current): string => {
    const skin = SKIN_OPTIONS.find((item) => item.id === s.equippedSkin);
    if (s.equippedSkin !== 'cyber_cyan' && skin) return skin.primary;
    if (s.isVip) return '#FFB800';
    if (s.feverTime > 0 || s.combo >= 10) return '#E879F9';
    if (s.combo >= 6) return '#FFB800';
    if (s.combo >= 3) return '#34D399';
    return '#00F0FF';
  };

  const computeVisualRadius = (type: NodeType, arenaWidth: number): number => {
    const cellW = Math.max(40, arenaWidth / 6);
    switch (type) {
      case 'CYAN':
        return Math.min(11, cellW * 0.19);
      case 'GOLD':
        return Math.min(11.6, cellW * 0.2);
      case 'MAGENTA_PULSE':
        return Math.min(12, cellW * 0.205);
      case 'RED_HAZARD':
        return Math.min(11.6, cellW * 0.2);
    }
  };

  const computeHitRadius = (type: NodeType, visualRadius: number): number => {
    if (type === 'RED_HAZARD') return visualRadius;
    return Math.max(22, visualRadius * 1.65);
  };

  const isNodeCapturedByPolygon = (center: Vec2, hitRadius: number, polygon: Vec2[]): boolean => {
    if (isPointInPolygon(center, polygon)) return true;
    const probe = hitRadius * 0.6;
    return (
      isPointInPolygon({ x: center.x + probe, y: center.y }, polygon) ||
      isPointInPolygon({ x: center.x - probe, y: center.y }, polygon) ||
      isPointInPolygon({ x: center.x, y: center.y + probe }, polygon) ||
      isPointInPolygon({ x: center.x, y: center.y - probe }, polygon)
    );
  };

  const spawnStandardOrBonus = (s: typeof simRef.current) => {
    const mx = 28;
    const top = 74;
    const bot = 34;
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
    const speed = 34 + Math.random() * 42;
    const a = Math.random() * Math.PI * 2;
    const vr = computeVisualRadius(type, s.width);
    s.nodes.push({
      id: s.nextId++,
      pos: { x, y },
      vel: { x: Math.cos(a) * speed, y: Math.sin(a) * speed },
      type,
      radius: vr,
      hitRadius: computeHitRadius(type, vr),
      phase: Math.random() * 6.28,
      rotation: 0,
      spawnGrace: 0.65,
      telegraphTimer: 0,
      pulseActiveTimer: 0,
      pulseCooldown: 3.5,
    });
  };

  const spawnHazard = (s: typeof simRef.current) => {
    const mx = 32;
    const top = 84;
    const bot = 40;
    const minSpacing = s.waveNumber <= 2 ? Math.max(84, s.width * 0.24) : Math.max(54, s.width * 0.16);
    const minSpacingSq = minSpacing * minSpacing;
    let x = mx + Math.random() * Math.max(40, s.width - mx * 2);
    let y = top + Math.random() * Math.max(40, s.height - top - bot);
    for (let attempt = 0; attempt < 8; attempt++) {
      const cx = mx + Math.random() * Math.max(40, s.width - mx * 2);
      const cy = top + Math.random() * Math.max(40, s.height - top - bot);
      const tooClose = s.nodes.some(
        (n) => n.type === 'RED_HAZARD' && (n.pos.x - cx) ** 2 + (n.pos.y - cy) ** 2 < minSpacingSq
      );
      x = cx;
      y = cy;
      if (!tooClose) break;
    }
    const speed = s.state === 'HOME' ? 50 + Math.random() * 18 : 54 + Math.random() * 18;
    const a = 0.35 + Math.random() * 0.78 + Math.floor(Math.random() * 4) * (Math.PI * 0.5);
    const vr = computeVisualRadius('RED_HAZARD', s.width);
    s.nodes.push({
      id: s.nextId++,
      pos: { x, y },
      vel: { x: Math.cos(a) * speed, y: Math.sin(a) * speed },
      type: 'RED_HAZARD',
      radius: vr,
      hitRadius: computeHitRadius('RED_HAZARD', vr),
      phase: Math.random() * 6.28,
      rotation: 0,
      spawnGrace: 0.65,
      telegraphTimer: 0,
      pulseActiveTimer: 0,
      pulseCooldown: 3.5 + Math.random() * 3.0,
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
    s.flashes = [];
    s.shockwaves = [];
    s.zaps = [];
    s.callouts = [];
    s.grazedIds.clear();
    s.overload = 0;
    s.fever = 0;
    s.feverTime = 0;
    s.combo = 1;
    for (let i = 0; i < 6; i++) spawnStandardOrBonus(s);
    const safeL = Math.max(46, s.width * 0.14);
    const safeR = Math.min(s.width - 46, s.width * 0.86);
    const safeT = Math.max(90, s.height * 0.19);
    const safeB = Math.min(s.height - 54, s.height * 0.78);
    s.nodes.forEach((n, idx) => {
      if (idx % 2 === 0) {
        n.pos.x = idx % 4 === 0 ? safeL * 0.5 : s.width - (s.width - safeR) * 0.5;
      } else {
        n.pos.y = idx % 4 === 1 ? Math.max(36, safeT * 0.52) : safeB + (s.height - safeB) * 0.5;
      }
    });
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
    s.flashes = [];
    s.shockwaves = [];
    s.zaps = [];
    s.callouts = [];
    s.grazedIds.clear();
    s.overload = 0;
    s.fever = 0;
    s.feverTime = 0;
    s.combo = 1;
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
    (forceTutorial = false) => {
      const s = simRef.current;
      s.state = 'PLAYING';
      setShopOpen(false);
      setDailyStreakModalOpen(false);
      s.gameOverReason = '';
      s.score = 0;
      s.runCoins = 0;
      s.runSurvivalSec = 0;
      s.lastMissionSurvivalSec = 0;
      s.combo = 1;
      s.comboTimer = 0;
      s.shieldCharges = s.upgrades.shield_matrix > 0 ? 1 : 0;
      s.reviveUsedThisRun = false;
      s.reviveInvuln = 0;
      s.reviveCountdown = 5;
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

      const shouldTutorial = forceTutorial || !s.hasSeenTutorial;
      s.tutorialActive = shouldTutorial;
      s.tutorialAlpha = shouldTutorial ? 1 : 0;

      if (shouldTutorial) {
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
          vel: { x: 10, y: 6 },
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
          vel: { x: -10, y: -6 },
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
          pos: { x: Math.max(36, cx - cellW * 1.9), y: Math.max(92, cy - cellW * 2.1) },
          vel: { x: 48, y: 35 },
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
          pos: { x: Math.min(s.width - 36, cx + cellW * 1.9), y: Math.min(s.height - 60, cy + cellW * 2.1) },
          vel: { x: -46, y: -36 },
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
      syncHud();
    },
    [syncHud]
  );

  const finalizeGameOver = useCallback(
    (s: typeof simRef.current, reason: string) => {
      s.state = 'GAME_OVER';
      s.gameOverReason = reason;
      s.isDrawing = false;
      s.lasso = [];
      s.grazedIds.clear();
      s.adBreakPhase = 'NONE';
      s.adWarningRemaining = 0;
      s.adPreCountdown = 0;
      if (s.activeGameplaySec > SCHEDULED_AD_INTERVAL_SEC) {
        s.activeGameplaySec = SCHEDULED_AD_INTERVAL_SEC;
      }
      if (s.runCoins > 0) {
        s.totalCoins += s.runCoins;
      }
      if (s.score > s.highScore) {
        s.highScore = s.score;
      }
      localStorage.setItem(KEY_HIGH, String(s.highScore));
      localStorage.setItem(KEY_COINS, String(s.totalCoins));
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
      webSoundEngine.playGameOverThud();

      if (!s.reviveUsedThisRun) {
        s.pendingBreachReason = reason;
        s.breachPoint = { x: hitPos.x, y: hitPos.y };
        s.reviveCountdown = 5;
        s.state = 'REVIVE_PROMPT';
        syncHud();
      } else {
        finalizeGameOver(s, reason);
      }
    },
    [finalizeGameOver, syncHud]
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
      const dpr = Math.min(window.devicePixelRatio || 1, 2);
      const w = Math.max(300, Math.floor(rect.width));
      const h = Math.max(480, Math.floor(rect.height));
      canvas.width = w * dpr;
      canvas.height = h * dpr;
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

    const checkSegment = (s: typeof simRef.current, a: Vec2, b: Vec2): boolean => {
      for (const n of s.nodes) {
        if (n.type !== 'RED_HAZARD' || n.spawnGrace > 0) continue;
        const dSq = pointToSegmentDistanceSq(n.pos, a, b);
        const pulseMult = n.pulseActiveTimer > 0 ? 1.55 : 1;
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
            s.shockwaves.push({
              x: n.pos.x,
              y: n.pos.y,
              radius: 8,
              maxRadius: 110,
              color: '#00F0FF',
              life: 0.35,
              maxLife: 0.35,
            });
            spawnBurst(s, n.pos.x, n.pos.y, '#00F0FF', 22);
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
            webSoundEngine.playPopChime(s.combo, 2, true);
            syncHud();
            return false;
          }

          if (s.runCoins > 0) {
            const penalty = Math.max(1, Math.ceil(s.runCoins * 0.15));
            s.runCoins = Math.max(0, s.runCoins - penalty);
            s.callouts.push({
              text: `-${penalty} C`,
              x: n.pos.x,
              y: n.pos.y - 16,
              vy: -38,
              color: '#FF3B5C',
              life: 1.0,
              maxLife: 1.0,
              scale: 1.15,
            });
          }

          spawnBurst(s, n.pos.x, n.pos.y, '#FF3B5C', 28);
          handleDefeatBreach(s, 'HAZARD COLLISION', n.pos);
          return true;
        }
        if (dSq <= (n.radius * pulseMult + 18) ** 2 && !s.grazedIds.has(n.id)) {
          s.grazedIds.add(n.id);
          s.score += 75 * s.combo;
          addFever(s, 0.06);
          s.callouts.push({
            text: '+2x GRAZE',
            x: n.pos.x,
            y: n.pos.y - 16,
            vy: -48,
            color: '#FFB800',
            life: 0.85,
            maxLife: 0.85,
            scale: 1.05,
          });
          webSoundEngine.playGrazeTick(s.combo);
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
      const mx = 14;
      const top = 68;
      const bot = isHomeShowcase && s.state === 'HOME' ? 54 : 24;
      const trailTip = !isHomeShowcase && s.isDrawing && s.lasso.length > 0 ? s.lasso[s.lasso.length - 1] : null;
      for (const n of s.nodes) {
        if (n.spawnGrace > 0) n.spawnGrace = Math.max(0, n.spawnGrace - dt);
        if (freezeHazards && n.type === 'RED_HAZARD') continue;

        if (!isHomeShowcase && n.type === 'RED_HAZARD') {
          n.rotation = (n.rotation + 95 * dt) % 360;

          const curSpd = Math.hypot(n.vel.x, n.vel.y);
          if (curSpd < 34) {
            const fallbackAngle = 0.35 + Math.random() * 0.78 + Math.floor(Math.random() * 4) * (Math.PI * 0.5);
            const targetSpd = 54 + Math.random() * 18;
            n.vel.x = Math.cos(fallbackAngle) * targetSpd;
            n.vel.y = Math.sin(fallbackAngle) * targetSpd;
          }

          const waveMult = Math.min(1.8, 1.0 + (s.waveNumber - 1) * 0.1);

          const turnRad =
            s.waveNumber <= 1
              ? 0
              : s.waveNumber <= 3
                ? Math.sin(s.timeSec * 2.0 + n.phase) * 0.75 * dt
                : (Math.sin(s.timeSec * 2.8 + n.phase) + 0.55 * Math.cos(s.timeSec * 4.6 + n.phase * 1.7)) *
                  1.05 *
                  dt;
          if (turnRad !== 0) {
            const c = Math.cos(turnRad);
            const sn = Math.sin(turnRad);
            const nvx = n.vel.x * c - n.vel.y * sn;
            const nvy = n.vel.x * sn + n.vel.y * c;
            n.vel.x = nvx;
            n.vel.y = nvy;
          }

          let surgeMult = 1.0;
          if (s.waveNumber >= 4) {
            if (n.telegraphTimer > 0) {
              n.telegraphTimer -= dt;
              if (n.telegraphTimer <= 0) {
                n.telegraphTimer = 0;
                n.pulseActiveTimer = 1.05;
              }
            } else if (n.pulseActiveTimer > 0) {
              n.pulseActiveTimer = Math.max(0, n.pulseActiveTimer - dt);
            } else {
              n.pulseCooldown -= dt;
              if (n.pulseCooldown <= 0) {
                n.telegraphTimer = 0.85;
                n.pulseCooldown = 2.8 + Math.random() * 2.0;
              }
            }

            if (trailTip && n.spawnGrace <= 0) {
              const dx = trailTip.x - n.pos.x;
              const dy = trailTip.y - n.pos.y;
              const dist = Math.hypot(dx, dy);
              if (dist >= 28 && dist <= 185) {
                const pull = 14;
                n.vel.x += (dx / dist) * pull * dt;
                n.vel.y += (dy / dist) * pull * dt;
                const maxBaseSpd = 72;
                const spdAfterPull = Math.hypot(n.vel.x, n.vel.y);
                if (spdAfterPull > maxBaseSpd) {
                  n.vel.x = (n.vel.x / spdAfterPull) * maxBaseSpd;
                  n.vel.y = (n.vel.y / spdAfterPull) * maxBaseSpd;
                }
              }
            }

            surgeMult = 1 + 0.08 * Math.sin(s.timeSec * 3.6 + n.phase);
          }

          const moveMult = Math.min(1.8, waveMult * surgeMult);
          n.pos.x += n.vel.x * dt * moveMult;
          n.pos.y += n.vel.y * dt * moveMult;
        } else {
          n.pos.x += n.vel.x * dt * speedScale;
          n.pos.y += n.vel.y * dt * speedScale;
          n.rotation = (n.rotation + 75 * dt) % 360;
        }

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

        // Keep Title/Home showcase nodes strictly in the outer perimeter safe margins
        if (isHomeShowcase) {
          const pad = n.radius + 4;
          const isTitle = s.state === 'TITLE';
          const sL = (isTitle ? Math.max(46, s.width * 0.14) : Math.max(38, s.width * 0.11)) - pad;
          const sR = (isTitle ? Math.min(s.width - 46, s.width * 0.86) : Math.min(s.width - 38, s.width * 0.89)) + pad;
          const sT = (isTitle ? Math.max(90, s.height * 0.19) : Math.max(76, s.height * 0.13)) - pad;
          const sB = (isTitle ? Math.min(s.height - 54, s.height * 0.78) : s.height) + pad;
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

      if (!s.shopOpen) {
        if (s.state === 'TITLE') {
          stepNodes(s, dt, 0.48, false, true);
        } else if (s.state === 'HOME') {
          stepNodes(s, dt, 0.65, false, true);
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
            if (!s.tutorialActive) {
              if (s.isVip) {
                if (s.adBreakPhase === 'WARNING_PILL') {
                  s.adBreakPhase = 'NONE';
                  s.adWarningRemaining = 0;
                  syncHud();
                }
              } else if (s.adBreakPhase === 'WARNING_PILL') {
                s.adWarningRemaining -= dt;
                if (s.adWarningRemaining <= 0) {
                  s.isDrawing = false;
                  s.lasso = [];
                  s.grazedIds.clear();
                  s.adBreakPhase = 'PRE_AD_COUNTDOWN';
                  s.adPreCountdown = SCHEDULED_AD_MODAL_SEC;
                  s.adWarningRemaining = 0;
                  webSoundEngine.enabled = false;
                  syncHud();
                }
              } else {
                s.activeGameplaySec += dt;
                if (s.activeGameplaySec >= SCHEDULED_AD_INTERVAL_SEC && s.interstitialPreloaded) {
                  s.adBreakPhase = 'WARNING_PILL';
                  s.adWarningRemaining = SCHEDULED_AD_WARNING_SEC;
                  syncHud();
                }
              }
            }

            if (s.adBreakPhase !== 'PRE_AD_COUNTDOWN') {
              if (s.reviveInvuln > 0) {
                s.reviveInvuln = Math.max(0, s.reviveInvuln - dt);
              }
              if (s.hitStop > 0) {
                s.hitStop = Math.max(0, s.hitStop - dt);
              } else {
            if (!s.tutorialActive) {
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

              s.runSurvivalSec += dt;
              const wholeSec = Math.floor(s.runSurvivalSec);
              if (wholeSec > s.lastMissionSurvivalSec) {
                s.lastMissionSurvivalSec = wholeSec;
                advanceMissions('SURVIVE_SECONDS', wholeSec, true);
              }

              s.cycleElapsed += dt;
              if (s.cycleElapsed >= 60) {
                s.cycleElapsed -= 60;
                s.waveNumber += 1;
                const coinMult = (1 + s.upgrades.coin_surge * 0.15) * (s.isVip ? 1.25 : 1);
                const waveCoins = Math.min(5, Math.max(2, Math.ceil(2 * coinMult)));
                s.runCoins += waveCoins;
                advanceMissions('COLLECT_COINS', waveCoins, false);
                advanceMissions('CLEAR_WAVE', 1, false);
                s.callouts.push({
                  text: `WAVE CLEAR +${waveCoins} C`,
                  x: s.width * 0.5,
                  y: s.height * 0.25,
                  vy: -30,
                  color: '#FFB800',
                  life: 1.25,
                  maxLife: 1.25,
                  scale: 1.2,
                });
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
                s.nodeTimer = s.waveType === 'GOLD_RUSH' ? 0.3 : Math.max(0.38, 0.84 - s.waveNumber * 0.05);
              }

              if (s.waveType === 'ESCALATING_HAZARDS' && s.feverTime <= 0) {
                const cap =
                  s.waveNumber <= 1
                    ? 3
                    : s.waveNumber === 2
                      ? 4
                      : s.waveNumber === 3
                        ? 6
                        : s.waveNumber === 4
                          ? 7
                          : Math.min(12, 5 + s.waveNumber);
                s.hazardTimer -= dt;
                if (s.hazardTimer <= 0 && hazards < cap) {
                  spawnHazard(s);
                  s.hazardTimer =
                    s.waveNumber <= 1
                      ? 1.75
                      : s.waveNumber <= 3
                        ? 1.35
                        : Math.max(0.75, 1.85 - s.waveNumber * 0.14);
                }
              }

              if (nonHazard > 7) {
                const shieldReduction = Math.max(0.55, 1 - s.upgrades.shield_matrix * 0.08);
                s.overload = Math.min(
                  1,
                  s.overload + (0.014 + (nonHazard - 7) * 0.011) * shieldReduction * dt
                );
              } else {
                s.overload = Math.max(0, s.overload - 0.025 * dt);
              }
            }

            if (s.overload >= 1) {
              handleDefeatBreach(s, 'ARENA OVERLOAD', { x: s.width * 0.5, y: s.height * 0.5 });
            } else {
              const speedScale = s.tutorialActive
                ? 0.35
                : s.waveType === 'GOLD_RUSH'
                  ? 1.22
                  : 1 + (s.waveNumber - 1) * 0.12;
              stepNodes(s, dt, speedScale, s.tutorialActive, false);

              if (s.isDrawing && s.lasso.length >= 2) {
                checkSegment(s, s.lasso[s.lasso.length - 2], s.lasso[s.lasso.length - 1]);
              }
            }
          }
            }
          }
        }
      }

      // Render #090C14 obsidian grid arena
      const sx = s.shakeAmp > 0 ? (Math.random() * 2 - 1) * s.shakeAmp : 0;
      const sy = s.shakeAmp > 0 ? (Math.random() * 2 - 1) * s.shakeAmp : 0;

      ctx.fillStyle = '#090C14';
      ctx.fillRect(0, 0, s.width, s.height);

      ctx.save();
      ctx.translate(sx, sy);

      const colStep = s.width / 6;
      const rowStep = s.height / 11;
      const dx = (s.timeSec * 8) % colStep;
      const dy = (s.timeSec * 5) % rowStep;
      ctx.strokeStyle = 'rgba(0, 240, 255, 0.10)';
      ctx.lineWidth = 1;
      ctx.beginPath();
      for (let x = -colStep + dx; x < s.width + colStep; x += colStep) {
        ctx.moveTo(x, 0);
        ctx.lineTo(x, s.height);
      }
      for (let y = -rowStep + dy; y < s.height + rowStep; y += rowStep) {
        ctx.moveTo(0, y);
        ctx.lineTo(s.width, y);
      }
      ctx.stroke();

      // Subtle 1px full-bleed outer border frame
      ctx.strokeStyle = 'rgba(0, 240, 255, 0.22)';
      ctx.lineWidth = 1;
      ctx.strokeRect(0.5, 0.5, s.width - 1, s.height - 1);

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
        const isTelegraph = n.type === 'RED_HAZARD' && n.telegraphTimer > 0;
        const isPulseActive = n.type === 'RED_HAZARD' && n.pulseActiveTimer > 0;
        const pulseScale = isPulseActive ? 1.38 : 1;
        const pulse = (1 + 0.08 * Math.sin(s.timeSec * 5.2 + n.phase)) * pulseScale;
        const r = n.radius * pulse;

        ctx.save();
        ctx.globalAlpha = isPulseActive ? 0.28 : n.spawnGrace > 0 ? 0.08 : 0.13;
        ctx.fillStyle = c;
        ctx.beginPath();
        ctx.arc(n.pos.x, n.pos.y, r * 1.45, 0, Math.PI * 2);
        ctx.fill();

        if (isTelegraph) {
          const warnRatio = Math.max(0, Math.min(1, n.telegraphTimer / 0.85));
          const warnR = n.radius * (1.2 + (1 - warnRatio) * 0.9);
          ctx.globalAlpha = 0.65 + 0.35 * Math.sin(s.timeSec * 24);
          ctx.strokeStyle = '#FFB800';
          ctx.lineWidth = 2;
          ctx.beginPath();
          ctx.arc(n.pos.x, n.pos.y, warnR, 0, Math.PI * 2);
          ctx.stroke();
        } else if (isPulseActive) {
          ctx.globalAlpha = 0.8;
          ctx.strokeStyle = '#FF3B5C';
          ctx.lineWidth = 2.2;
          ctx.beginPath();
          ctx.arc(n.pos.x, n.pos.y, n.radius * 1.55, 0, Math.PI * 2);
          ctx.stroke();
        }

        if (n.type === 'RED_HAZARD' && s.state === 'PLAYING' && s.lasso.length > 0 && n.spawnGrace <= 0) {
          ctx.setLineDash([5, 5]);
          ctx.strokeStyle = 'rgba(255, 184, 0, 0.34)';
          ctx.lineWidth = 1.1;
          ctx.beginPath();
          ctx.arc(n.pos.x, n.pos.y, n.radius * (isPulseActive ? 1.55 : 1) + 18, 0, Math.PI * 2);
          ctx.stroke();
          ctx.setLineDash([]);
        }

        ctx.translate(n.pos.x, n.pos.y);
        ctx.rotate((n.rotation * Math.PI) / 180);
        ctx.globalAlpha = n.spawnGrace > 0 ? 0.5 : 1;
        ctx.strokeStyle = isTelegraph ? '#FFB800' : c;
        ctx.lineWidth = 2;

        ctx.beginPath();
        if (n.type === 'MAGENTA_PULSE') {
          ctx.arc(0, 0, r, 0, Math.PI * 2);
          ctx.stroke();
          ctx.fillStyle = c;
          ctx.beginPath();
          ctx.arc(0, 0, r * 0.44, 0, Math.PI * 2);
          ctx.fill();
        } else if (n.type === 'GOLD' || n.type === 'RED_HAZARD') {
          const pts = n.type === 'RED_HAZARD' ? 8 : 6;
          const outerScale = n.type === 'RED_HAZARD' ? 1.12 : 1.08;
          const innerScale = n.type === 'RED_HAZARD' ? 0.52 : 0.50;
          for (let i = 0; i < pts * 2; i++) {
            const rad = i % 2 === 0 ? r * outerScale : r * innerScale;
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

      // Conditional Ghost-Loop Tutorial rendering
      if (s.state === 'PLAYING' && s.tutorialAlpha > 0.01) {
        const { x: cx, y: cy } = s.tutorialCenter;
        const rx = s.tutorialRadius;
        const ry = s.tutorialRadius * 0.72;
        ctx.save();
        ctx.globalAlpha = s.tutorialAlpha;
        ctx.setLineDash([10, 9]);
        ctx.lineDashOffset = -s.timeSec * 36;
        ctx.strokeStyle = 'rgba(0, 240, 255, 0.25)';
        ctx.lineWidth = 8;
        ctx.beginPath();
        ctx.ellipse(cx, cy, rx, ry, 0, 0, Math.PI * 2);
        ctx.stroke();

        ctx.strokeStyle = '#00F0FF';
        ctx.lineWidth = 2.6;
        ctx.beginPath();
        ctx.ellipse(cx, cy, rx, ry, 0, 0, Math.PI * 2);
        ctx.stroke();
        ctx.setLineDash([]);

        const ang = s.timeSec * 2.1;
        const gx = cx + Math.cos(ang) * rx;
        const gy = cy + Math.sin(ang) * ry;
        ctx.fillStyle = 'rgba(0, 240, 255, 0.28)';
        ctx.beginPath();
        ctx.arc(gx, gy, 15, 0, Math.PI * 2);
        ctx.fill();
        ctx.fillStyle = '#FFFFFF';
        ctx.beginPath();
        ctx.arc(gx, gy, 5.5, 0, Math.PI * 2);
        ctx.fill();

        const pw = Math.min(s.width - 32, 372);
        const ph = 52;
        const py = Math.max(24, cy - ry - 76);
        ctx.fillStyle = 'rgba(17, 22, 37, 0.9)';
        ctx.strokeStyle = '#00F0FF';
        ctx.lineWidth = 1.4;
        ctx.beginPath();
        ctx.roundRect(cx - pw / 2, py, pw, ph, 14);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = '#FFFFFF';
        ctx.font = '700 12px "Plus Jakarta Sans", sans-serif';
        ctx.textAlign = 'center';
        ctx.fillText('DRAG A LOOP AROUND NODES — AVOID RED SPIKES', cx, py + 23);
        ctx.fillStyle = '#00F0FF';
        ctx.font = '700 10px "JetBrains Mono", monospace';
        ctx.fillText('RED SPIKES FROZEN · CLICK OR DRAG TO BEGIN', cx, py + 41);
        ctx.restore();
      }

      if (s.lasso.length >= 2) {
        const trailColor = comboTrailColor(s);
        const skinDef = SKIN_OPTIONS.find((item) => item.id === s.equippedSkin);
        const goldStarActive = s.isVip || s.equippedSkin === 'solar_flare_gold';
        ctx.save();
        ctx.lineCap = 'round';
        ctx.lineJoin = 'round';
        ctx.beginPath();
        s.lasso.forEach((p, i) => (i === 0 ? ctx.moveTo(p.x, p.y) : ctx.lineTo(p.x, p.y)));

        if ((skinDef && s.equippedSkin !== 'cyber_cyan') || goldStarActive) {
          const grad = ctx.createLinearGradient(0, 0, s.width, s.height);
          const c1 = skinDef && s.equippedSkin !== 'cyber_cyan' ? skinDef.primary : '#FFB800';
          const c2 = skinDef && s.equippedSkin !== 'cyber_cyan' ? skinDef.secondary : '#FF6B00';
          grad.addColorStop(0, c1);
          grad.addColorStop(0.5, c2);
          grad.addColorStop(1, c1);
          ctx.strokeStyle = grad;
        } else {
          ctx.strokeStyle = trailColor;
        }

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

        if (goldStarActive) {
          ctx.fillStyle = '#FFB800';
          for (let i = 2; i < s.lasso.length; i += 5) {
            const pt = s.lasso[i];
            const starR = 4.2 + 1.3 * Math.sin(s.timeSec * 8 + i);
            ctx.save();
            ctx.translate(pt.x, pt.y);
            ctx.rotate(s.timeSec * 1.1 + i * 0.4);
            ctx.beginPath();
            for (let k = 0; k < 8; k++) {
              const rad = k % 2 === 0 ? starR : starR * 0.36;
              const a = (Math.PI * k) / 4;
              if (k === 0) ctx.moveTo(Math.cos(a) * rad, Math.sin(a) * rad);
              else ctx.lineTo(Math.cos(a) * rad, Math.sin(a) * rad);
            }
            ctx.closePath();
            ctx.fill();
            ctx.restore();
          }
        }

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

      // Bottom-left vertical cyan energy/progress bar
      if (s.state !== 'TITLE' && s.state !== 'HOME') {
        const barW = 5.5;
        const barH = Math.min(s.height * 0.21, 128);
        const left = 10;
        const bottom = s.height - 16;
        const top = bottom - barH;
        const rad = barW * 0.5;
        const energy = Math.max(0, Math.min(1, s.overload));

        ctx.save();
        ctx.fillStyle = 'rgba(17, 22, 37, 0.6)';
        ctx.strokeStyle = 'rgba(0, 240, 255, 0.30)';
        ctx.lineWidth = 1;
        ctx.beginPath();
        ctx.roundRect(left, top, barW, barH, rad);
        ctx.fill();
        ctx.stroke();

        if (energy > 0.005) {
          const fillH = Math.max(barW, barH * energy);
          const fillTop = bottom - fillH;
          ctx.fillStyle = 'rgba(0, 240, 255, 0.16)';
          ctx.beginPath();
          ctx.roundRect(left - 1.5, fillTop - 1, barW + 3, fillH + 2, rad + 1.5);
          ctx.fill();

          ctx.fillStyle = '#00F0FF';
          ctx.beginPath();
          ctx.roundRect(left, fillTop, barW, fillH, rad);
          ctx.fill();
        }
        ctx.restore();
      }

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
  }, [finalizeGameOver, handleDefeatBreach, syncHud]);

  const getPt = (e: React.PointerEvent<HTMLCanvasElement>): Vec2 => {
    const rect = e.currentTarget.getBoundingClientRect();
    return { x: e.clientX - rect.left, y: e.clientY - rect.top };
  };

  const resolveLoop = (s: typeof simRef.current, polygon: Vec2[]) => {
    const initial: GameNode[] = [];
    for (let i = s.nodes.length - 1; i >= 0; i--) {
      const n = s.nodes[i];
      if (n.type !== 'RED_HAZARD' && isNodeCapturedByPolygon(n.pos, n.hitRadius, polygon)) {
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
    s.comboTimer = 4.0 + s.upgrades.combo_multiplier * 0.5;
    const fMult = s.feverTime > 0 ? 2 : 1;
    let pts = 0;
    let goldCount = 0;
    for (const n of popped) {
      pts += n.type === 'GOLD' ? 350 : n.type === 'MAGENTA_PULSE' ? 200 : 100;
      if (n.type === 'GOLD') goldCount += 1;
      spawnBurst(s, n.pos.x, n.pos.y, nodeColor(n.type), 16);
    }
    const comboScoreMult = 1 + s.upgrades.combo_multiplier * 0.1;
    const gain = Math.round(pts * s.combo * fMult * comboScoreMult);
    const comboCoinBase = s.combo >= 12 ? 3 : s.combo >= 8 ? 2 : s.combo >= 5 ? 1 : 0;
    const rawCoinDrops = goldCount + comboCoinBase;
    const coinMult = (1 + s.upgrades.coin_surge * 0.15) * (s.isVip ? 1.25 : 1);
    const coinGain = rawCoinDrops > 0 ? Math.max(1, Math.ceil(rawCoinDrops * coinMult)) : 0;
    s.score += gain;
    s.runCoins += coinGain;
    if (s.score > s.highScore) {
      s.highScore = s.score;
      localStorage.setItem(KEY_HIGH, String(s.highScore));
    }
    advanceMissions('SCORE_SINGLE_RUN', s.score, true);
    if (coinGain > 0) advanceMissions('COLLECT_COINS', coinGain, false);
    if (hadChain) advanceMissions('TRIGGER_ZAP', 1, false);

    s.overload = Math.max(0, s.overload - (0.14 + popped.length * 0.055));
    if (s.feverTime <= 0) {
      const feverGain = (0.08 + popped.length * 0.055) * (1 + s.upgrades.fever_magnet * 0.12) * (s.isVip ? 2 : 1);
      s.fever = Math.min(1, s.fever + feverGain);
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
      fill: 'rgba(0, 240, 255, 0.22)',
      stroke: '#FFFFFF',
      life: 0.42,
      maxLife: 0.42,
    });
    const cx = polygon.reduce((acc, p) => acc + p.x, 0) / polygon.length;
    const cy = polygon.reduce((acc, p) => acc + p.y, 0) / polygon.length;
    s.callouts.push({
      text: `+${gain}${s.combo > 1 ? ` x${s.combo}` : ''}${coinGain > 0 ? ` · +${coinGain}C` : ''}${hadChain ? ' ZAP!' : ''}`,
      x: cx,
      y: cy,
      vy: -50,
      color: coinGain > 0 || popped.length >= 3 ? '#FFB800' : trailC,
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
    if (
      s.state !== 'PLAYING' ||
      s.shopOpen ||
      s.adBreakPhase === 'PRE_AD_COUNTDOWN' ||
      s.adBreakPhase === 'AD_SHOWING'
    ) {
      return;
    }
    if (s.tutorialActive) {
      s.tutorialActive = false;
      s.hasSeenTutorial = true;
      localStorage.setItem(KEY_TUTORIAL, 'true');
      syncHud();
    }
    e.currentTarget.setPointerCapture(e.pointerId);
    s.isDrawing = true;
    s.lasso = [getPt(e)];
    s.grazedIds.clear();
    s.tickCount = 0;
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLCanvasElement>) => {
    const s = simRef.current;
    if (
      s.state !== 'PLAYING' ||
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
    if (dx * dx + dy * dy < 144) return;

    s.lasso.push(pt);
    s.tickCount++;
    if (s.tickCount % 2 === 0) {
      webSoundEngine.playTrailTick((s.tickCount / 2) % 8);
    }

    for (const n of s.nodes) {
      if (n.type !== 'RED_HAZARD' || n.spawnGrace > 0) continue;
      const dSq = pointToSegmentDistanceSq(n.pos, last, pt);
      const pulseMult = n.pulseActiveTimer > 0 ? 1.55 : 1;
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
          s.shockwaves.push({
            x: n.pos.x,
            y: n.pos.y,
            radius: 8,
            maxRadius: 110,
            color: '#00F0FF',
            life: 0.35,
            maxLife: 0.35,
          });
          spawnBurst(s, n.pos.x, n.pos.y, '#00F0FF', 22);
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
          webSoundEngine.playPopChime(s.combo, 2, true);
          syncHud();
          return;
        }
        if (s.runCoins > 0) {
          const penalty = Math.max(1, Math.ceil(s.runCoins * 0.15));
          s.runCoins = Math.max(0, s.runCoins - penalty);
          s.callouts.push({
            text: `-${penalty} C`,
            x: n.pos.x,
            y: n.pos.y - 16,
            vy: -38,
            color: '#FF3B5C',
            life: 1.0,
            maxLife: 1.0,
            scale: 1.15,
          });
        }
        spawnBurst(s, n.pos.x, n.pos.y, '#FF3B5C', 28);
        handleDefeatBreach(s, 'HAZARD COLLISION', n.pos);
        return;
      }
      if (dSq <= (n.radius * pulseMult + 18) ** 2 && !s.grazedIds.has(n.id)) {
        s.grazedIds.add(n.id);
        s.score += 75 * s.combo;
        if (s.feverTime <= 0) {
          const feverMult = (1 + s.upgrades.fever_magnet * 0.12) * (s.isVip ? 2 : 1);
          s.fever = Math.min(1, s.fever + 0.06 * feverMult);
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
          color: '#FFB800',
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
    } else {
      if (pendingRewardSourceRef.current !== 'NONE') return null;
      pendingRewardSourceRef.current = 'VIP_MODE';
      if (pendingRewardSourceRef.current !== 'VIP_MODE') {
        return { stamps: initial.stamps, activated: initial.isVip };
      }
      pendingRewardSourceRef.current = 'NONE';
    }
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
    return { stamps: nextCount, activated: false };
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
    }
  };

  const handleCancelRewardedModal = () => {
    pendingRewardSourceRef.current = 'NONE';
    setRewardedAdModal({ open: false, source: 'NONE' });
    webSoundEngine.enabled = !mutedRef.current;
    setMegaVaultCooldownMs(readMegaVaultCooldownMs());
    showArmoryNotice('Ad not ready — try again');
  };

  const openArmory = (tab: ArmoryTab = 'UPGRADES') => {
    setShopInitialTab(tab);
    setDailyStreakModalOpen(false);
    setShopOpen(true);
  };

  const streakSnap = getDailyStreakSnapshotFromStore(streakStore);

  const handleClaimDailyStreak = async (doubledByAd: boolean, restoreViaAd = false) => {
    if (pendingRewardSourceRef.current !== 'NONE') return;
    const snap = getDailyStreakSnapshotFromStore(streakStore);
    if (!snap.isClaimableToday) {
      setDailyStreakModalOpen(false);
      return;
    }
    if ((doubledByAd || restoreViaAd) && isNativePlatform()) {
      const source = restoreViaAd ? 'DAILY_STREAK_RESTORE' : 'DAILY_STREAK_DOUBLE';
      const granted = await requestNativeRewardedAd(source, () =>
        showHudNotice('Ad not ready — try again')
      );
      if (!granted) return;
    }
    const nextDay = restoreViaAd ? ((Math.max(1, snap.brokenFromDay)) % 7) + 1 : snap.activeCycleDay;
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
    syncHud();
    setDailyStreakModalOpen(false);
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
    void showNativeInterstitial().finally(() => {
      nativeAdActiveRef.current = false;
      setNativeAdActive(false);
      interstitialLaunchRef.current = false;
      handleCloseScheduledInterstitial();
    });
  }, [hud.adBreakPhase, handleCloseScheduledInterstitial]);

  const equippedSkinDef = SKIN_OPTIONS.find((item) => item.id === equippedSkin) ?? SKIN_OPTIONS[0];
  const readyMissionCount = missions.filter((m) => m.completed).length;

  return (
    <div className="grid grid-cols-1 lg:grid-cols-12 gap-8 items-start">
      <div className="lg:col-span-7 flex justify-center">
        <div className="relative w-full max-w-[400px] aspect-[6/11] bg-[#090C14] select-none touch-none overflow-hidden">
          <canvas
            ref={canvasRef}
            onPointerDown={handlePointerDown}
            onPointerMove={handlePointerMove}
            onPointerUp={handlePointerUp}
            onPointerCancel={handlePointerUp}
            className="block w-full h-full cursor-crosshair"
          />

          {/* COMPACT FULL-BLEED TOP HUD (hidden on pure Title Screen) */}
          {!shopOpen && hud.state !== 'TITLE' && (
            <div className="pointer-events-none absolute inset-x-0 top-0 z-20 flex items-start justify-between px-3.5 pt-3">
              {/* Top-left: Best score with commas + Coin & Daily Streak pill row on Home */}
              <div className="min-w-0">
                {hud.state === 'HOME' ? (
                  <>
                    <div className="font-mono font-bold text-sm leading-none tracking-tight tabular-nums">
                      <span className="text-[#00F0FF]">BEST </span>
                      <span className="text-white">{hud.highScore.toLocaleString()}</span>
                    </div>
                    <div className="pointer-events-auto mt-1.5 flex items-center gap-1.5">
                      <span className="inline-flex items-center gap-1.5 h-5.5 px-2.5 rounded-full border border-[#FFB800]/65 bg-[#111625]/90 font-mono text-[10px] font-bold text-[#FFB800] tabular-nums">
                        <span className="w-2 h-2 rounded-full bg-[#FFB800] shadow-[0_0_6px_#FFB800]" />
                        <span>{hud.totalCoins.toLocaleString()}</span>
                      </span>
                      <button
                        type="button"
                        onClick={() => setDailyStreakModalOpen(true)}
                        className={`inline-flex items-center gap-1 h-5.5 px-2.5 rounded-full border font-mono text-[10px] font-bold transition-colors ${
                          streakSnap.isClaimableToday
                            ? 'border-[#FFB800] bg-[#1E170A]/95 text-white shadow-[0_0_10px_rgba(255,184,0,0.28)]'
                            : 'border-orange-400/55 bg-[#111625]/90 text-slate-200 hover:bg-[#182036]'
                        }`}
                      >
                        <Flame className="w-3 h-3 text-[#FFB800] fill-[#FFB800]" />
                        <span>DAY {streakSnap.activeCycleDay}</span>
                        {streakSnap.isClaimableToday && (
                          <span className="w-1.5 h-1.5 rounded-full bg-[#FFB800] animate-pulse" />
                        )}
                      </button>
                    </div>
                  </>
                ) : (
                  <>
                    <div className="font-mono font-bold text-lg leading-none text-white tabular-nums">
                      {hud.score.toLocaleString()}
                    </div>
                    <div
                      className={`mt-1 font-mono text-[10px] font-semibold tabular-nums ${
                        hud.reviveInvuln > 0 ? 'text-[#00F0FF]' : 'text-[#FFB800]'
                      }`}
                    >
                      {isVip ? 'VIP · ' : ''}C:{hud.totalCoins.toLocaleString()}
                      {hud.state === 'PLAYING' && hud.runCoins > 0 ? ` (+${hud.runCoins})` : ''} · S:{hud.sparks}
                      {hud.reviveInvuln > 0
                        ? ` · INV ${hud.reviveInvuln.toFixed(1)}s`
                        : hud.state === 'PLAYING' && hud.shieldCharges > 0
                          ? ' · SHD'
                          : ''}
                    </div>
                  </>
                )}
              </div>

              {/* Top-center: Compact wave/timer line, thin bar, and fever multiplier during runs */}
              {hud.state !== 'HOME' && (
                <div className="flex flex-col items-center text-center">
                  <div
                    className={`font-mono text-[10px] font-semibold leading-none tabular-nums ${
                      hud.waveType === 'GOLD_RUSH' ? 'text-[#FFB800]' : 'text-slate-400'
                    }`}
                  >
                    {hud.waveType === 'GOLD_RUSH' ? 'GOLD RUSH' : `WAVE ${hud.waveNumber}`} ·{' '}
                    {Math.ceil(hud.waveTimeRemaining)}s
                  </div>
                  <div className="mt-1.5 h-1 w-20 rounded-full bg-slate-800/80 overflow-hidden">
                    <div
                      className={`h-full transition-all ${
                        hud.feverTime > 0 ? 'bg-[#FFB800]' : 'bg-fuchsia-400'
                      }`}
                      style={{ width: `${Math.round(hud.fever * 100)}%` }}
                    />
                  </div>
                  <div
                    className={`mt-1 font-mono text-[9.5px] font-semibold leading-none tabular-nums ${
                      hud.feverTime > 0 ? 'text-[#FFB800]' : 'text-slate-300'
                    }`}
                  >
                    {hud.feverTime > 0
                      ? `FEVER ${hud.feverTime.toFixed(1)}s · 2x`
                      : `FEVER ${Math.round(hud.fever * 100)}% · x${hud.combo}`}
                  </div>
                </div>
              )}

              {/* Top-right: On Home ONLY '?' circular + Speaker circular icon buttons (no duplicate SHOP) */}
              <div className="pointer-events-auto flex items-center gap-2 shrink-0">
                {hud.state === 'HOME' ? (
                  <>
                    <button
                      type="button"
                      onClick={() => startNewRun(true)}
                      aria-label="How to Play"
                      className="inline-flex items-center justify-center w-8 h-8 rounded-full border border-[#00F0FF]/70 bg-[#111625]/90 hover:bg-[#18213A] font-display text-sm font-extrabold text-white transition-colors"
                    >
                      ?
                    </button>
                    <button
                      type="button"
                      onClick={() => setMuted((v) => !v)}
                      aria-label={muted ? 'Unmute Sound' : 'Mute Sound'}
                      className={`inline-flex items-center justify-center w-8 h-8 rounded-full border bg-[#111625]/90 hover:bg-[#18213A] transition-colors ${
                        muted
                          ? 'border-slate-500/65 text-slate-400'
                          : 'border-[#00F0FF]/75 text-[#00F0FF]'
                      }`}
                    >
                      {muted ? <VolumeX className="w-4 h-4" /> : <Volume2 className="w-4 h-4" />}
                    </button>
                  </>
                ) : (
                  <>
                    {hud.state === 'PLAYING' && (
                      <button
                        type="button"
                        onClick={() => {
                          simRef.current.state = 'PAUSED';
                          simRef.current.isDrawing = false;
                          simRef.current.lasso = [];
                          syncHud();
                        }}
                        aria-label="Pause"
                        className="inline-flex items-center justify-center h-6 w-6 rounded-full border border-white/30 bg-[#111625]/80 hover:bg-[#111625] text-slate-200 transition-colors"
                      >
                        <Pause className="w-3 h-3" />
                      </button>
                    )}
                    <button
                      type="button"
                      onClick={() => openArmory('UPGRADES')}
                      className="inline-flex items-center justify-center h-6 px-2.5 rounded-full border border-[#FFB800]/75 bg-[#111625]/80 hover:bg-[#111625] font-mono text-[10px] font-semibold text-[#FFB800] transition-colors"
                    >
                      SHOP
                    </button>
                    <button
                      type="button"
                      onClick={() => setMuted((v) => !v)}
                      className={`inline-flex items-center gap-1 h-6 px-2.5 rounded-full border bg-[#111625]/80 hover:bg-[#111625] font-mono text-[10px] font-semibold transition-colors ${
                        muted
                          ? 'border-slate-500/60 text-slate-400'
                          : 'border-[#00F0FF]/75 text-[#00F0FF]'
                      }`}
                    >
                      {muted ? <VolumeX className="w-2.5 h-2.5" /> : <Volume2 className="w-2.5 h-2.5" />}
                      <span>{muted ? 'MUTE' : 'SFX'}</span>
                    </button>
                  </>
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

          {/* INITIAL TITLE / START SCREEN OVERLAY */}
          {hud.state === 'TITLE' && !shopOpen && (
            <div className="absolute inset-0 z-20 flex flex-col items-center justify-center px-6 bg-[#090C14]/35">
              {/* Soft ambient outer floating ring particles kept away from the central safe zone */}
              <div className="pointer-events-none absolute inset-0 overflow-hidden">
                <div className="absolute -top-6 -left-6 w-28 h-28 rounded-full border border-[#00F0FF]/18 animate-[spin_22s_linear_infinite]" />
                <div className="absolute top-12 right-5 w-4 h-4 rounded-full border border-[#FFB800]/35 animate-pulse" />
                <div className="absolute bottom-14 left-6 w-5 h-5 rounded-full border border-[#00F0FF]/35 animate-pulse" />
                <div className="absolute -bottom-8 -right-8 w-32 h-32 rounded-full border border-[#FFB800]/16 animate-[spin_28s_linear_infinite_reverse]" />
              </div>

              {/* Centerpiece Rotating Neon-Cyan & Gold Kinetic Loop Ring */}
              <div className="relative flex flex-col items-center justify-center w-56 h-56 rounded-full">
                <div
                  className="pointer-events-none absolute -inset-6 rounded-full"
                  style={{
                    background:
                      'radial-gradient(circle, rgba(0,240,255,0.16) 0%, rgba(255,184,0,0.06) 52%, transparent 72%)',
                  }}
                />
                <div className="absolute inset-0 rounded-full border-2 border-[#00F0FF]/85 shadow-[0_0_40px_rgba(0,240,255,0.28)] bg-[#090C14]/70" />

                {/* Rotating dual gold kinetic arcs */}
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
                    strokeWidth="2.6"
                    strokeLinecap="round"
                    strokeDasharray="46 130"
                  />
                </svg>

                {/* Counter-rotating inner dashed cyan orbital ring */}
                <svg
                  className="absolute inset-3.5 w-[calc(100%-28px)] h-[calc(100%-28px)] animate-[spin_14s_linear_infinite_reverse]"
                  viewBox="0 0 100 100"
                >
                  <circle
                    cx="50"
                    cy="50"
                    r="46"
                    fill="none"
                    stroke="rgba(0,240,255,0.45)"
                    strokeWidth="1.2"
                    strokeDasharray="6 6"
                  />
                </svg>

                <div className="relative z-10 text-center px-4">
                  <div
                    className="text-[31px] font-display font-extrabold tracking-tight text-white leading-none"
                    style={{ textShadow: '0 0 20px rgba(0, 240, 255, 0.65)' }}
                  >
                    LOOPSMITH
                  </div>
                  <div className="mt-2.5 text-[8.8px] font-mono font-bold tracking-wider text-[#00F0FF] leading-tight">
                    DRAW LOOPS • POP NODES • SURVIVE
                  </div>
                </div>
              </div>

              {/* Bold, Glowing Pulsing Neon-Cyan START Pill Button */}
              <div className="relative mt-9 w-full max-w-[232px]">
                <div className="pointer-events-none absolute -inset-1.5 rounded-full bg-[#00F0FF]/30 blur-md animate-pulse" />
                <button
                  type="button"
                  onClick={handleEnterHubFromTitle}
                  className="relative w-full h-[52px] rounded-full bg-gradient-to-b from-[#7AF8FF] to-[#00F0FF] border border-cyan-100/90 text-[#090C14] font-display font-extrabold text-[17px] tracking-[0.14em] inline-flex items-center justify-center shadow-[0_0_32px_rgba(0,240,255,0.58)] hover:brightness-105 active:scale-[0.97] transition-all"
                >
                  START
                </button>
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
          {hud.state === 'HOME' && dailyStreakModalOpen && !shopOpen && (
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
            <div className="absolute inset-0 flex flex-col items-center justify-center bg-[#090C14]/85 backdrop-blur-sm p-6 text-center">
              <div className="text-3xl font-display font-bold text-white">PAUSED</div>
              <div className="mt-1.5 text-xs font-mono text-[#00F0FF]">
                SCORE {hud.score} · WAVE {hud.waveNumber}
              </div>
              <div className="mt-7 flex flex-col gap-3 w-56">
                <button
                  type="button"
                  onClick={() => {
                    simRef.current.state = 'PLAYING';
                    syncHud();
                  }}
                  className="px-6 py-3 rounded-full bg-[#00F0FF] text-[#090C14] font-bold text-sm"
                >
                  RESUME
                </button>
                <button
                  type="button"
                  onClick={() => startNewRun(false)}
                  className="px-6 py-2.5 rounded-full border border-[#00F0FF] bg-[#111625] text-white font-semibold text-xs"
                >
                  PLAY AGAIN
                </button>
                <button
                  type="button"
                  onClick={initHomeShowcase}
                  className="px-6 py-2.5 rounded-full border border-[#FFB800] bg-[#111625] text-[#FFB800] font-semibold text-xs"
                >
                  HOME
                </button>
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

          {/* GAME OVER OVERLAY */}
          {hud.state === 'GAME_OVER' && !shopOpen && (
            <div className="absolute inset-0 flex flex-col items-center justify-center bg-[#090C14]/88 backdrop-blur-sm p-6 text-center">
              <div className="text-xs font-mono font-semibold text-rose-400">{hud.gameOverReason}</div>
              <div className="mt-1 text-5xl font-mono font-bold text-white tabular-nums">{hud.score}</div>
              <div className="mt-2 text-xs font-mono text-[#FFB800] tabular-nums">
                BEST {hud.highScore} · +{hud.runCoins} COINS · RUN #{hud.runCount}
              </div>
              <div className="mt-6 flex flex-col gap-3 w-64">
                <button
                  type="button"
                  onClick={() => startNewRun(false)}
                  className="inline-flex items-center justify-center gap-2 px-7 py-3 rounded-full bg-[#00F0FF] hover:bg-cyan-300 text-[#090C14] font-bold text-sm transition-colors"
                >
                  <RotateCcw className="w-4 h-4" />
                  <span>PLAY AGAIN</span>
                </button>
                <div className="grid grid-cols-2 gap-2.5">
                  <button
                    type="button"
                    onClick={() => openArmory('UPGRADES')}
                    className="inline-flex items-center justify-center gap-1.5 px-4 py-2.5 rounded-xl border border-[#FFB800]/60 bg-[#111625] text-[#FFB800] font-semibold text-xs"
                  >
                    <ShoppingBag className="w-3.5 h-3.5" />
                    <span>SHOP</span>
                  </button>
                  <button
                    type="button"
                    onClick={initHomeShowcase}
                    className="inline-flex items-center justify-center gap-1.5 px-4 py-2.5 rounded-xl border border-[#00F0FF]/60 bg-[#111625] text-[#00F0FF] font-semibold text-xs"
                  >
                    <Home className="w-3.5 h-3.5" />
                    <span>HOME</span>
                  </button>
                </div>
              </div>
            </div>
          )}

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
            <div className="absolute inset-0 z-50 flex items-center justify-center bg-[#090C14]/92 backdrop-blur-sm p-5 text-center">
              <div className="w-full max-w-[310px] rounded-2xl border border-[#FFB800]/80 bg-gradient-to-b from-[#0D1322] to-[#141D33] p-5 shadow-[0_0_32px_rgba(255,184,0,0.24)]">
                <div className="font-mono text-[9.5px] font-bold tracking-widest text-[#FFB800]">
                  REWARDED VIDEO AD
                </div>
                <div className="mt-2 font-display text-base font-extrabold text-white">
                  {rewardedAdModal.source === 'MEGA_PACK_SKIP'
                    ? 'Skip Mega Vault Cooldown'
                    : 'Claim Rewarded Drop'}
                </div>
                <div className="mt-1.5 font-mono text-[10px] text-slate-300 leading-relaxed">
                  Audio paused cleanly. Completing the ad fires Rewarded for {rewardedAdModal.source} only without triggering VIP Mode.
                </div>
                <div className="mt-4 flex flex-col gap-2">
                  <button
                    type="button"
                    onClick={handleCompleteRewardedModal}
                    className="w-full h-10 rounded-full bg-gradient-to-b from-[#FFE07D] to-[#FFB800] font-display text-xs font-extrabold text-[#090C14] transition-transform active:scale-95"
                  >
                    COMPLETE AD (CLEAR COOLDOWN)
                  </button>
                  <button
                    type="button"
                    onClick={handleCancelRewardedModal}
                    className="w-full h-9 rounded-full border border-slate-500/50 bg-[#172036] font-mono text-[10.5px] font-bold text-slate-300 hover:text-white transition-colors"
                  >
                    CLOSE EARLY / SIMULATE UNAVAILABLE
                  </button>
                </div>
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
        <div className="rounded-xl border border-white/10 bg-[#111625] p-5">
          <h3 className="text-base font-display font-semibold text-white">Arena Rules & Nodes</h3>
          <div className="mt-3.5 space-y-3 text-xs text-slate-300">
            <div className="flex items-start justify-between gap-3 pb-2.5 border-b border-white/5">
              <div>
                <div className="font-medium text-[#00F0FF]">Cyan · Gold Nodes</div>
                <div className="text-slate-400 mt-0.5">Gold stars, 5x+ chains & wave clears drop coins</div>
              </div>
              <span className="font-mono text-slate-300 shrink-0">+1..3 Coins</span>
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
                <div className="text-slate-400 mt-0.5">Escalates per wave; hits drain 15% unbanked coins</div>
              </div>
              <span className="font-mono text-[#FFB800] shrink-0">Graze +2x</span>
            </div>
            <div className="flex items-start justify-between gap-3">
              <div>
                <div className="font-medium text-white">Overload Ring & Fever</div>
                <div className="text-slate-400 mt-0.5">Overload fills if crowded; Fever turns hazards Gold for 8s</div>
              </div>
              <span className="font-mono text-[#FFB800] shrink-0">45s / 15s</span>
            </div>
          </div>
        </div>

        <div className="rounded-xl border border-white/10 bg-[#111625] p-5">
          <div className="flex items-center justify-between">
            <h3 className="text-base font-display font-semibold text-white">Arena Energy Bar</h3>
            <span className="font-mono text-xs text-[#00F0FF] tabular-nums">
              {Math.round(hud.overload * 100)}%
            </span>
          </div>
          <div className="mt-3 h-2 w-full rounded-full bg-slate-800 overflow-hidden">
            <div
              className="h-full bg-[#00F0FF] transition-all"
              style={{ width: `${Math.round(hud.overload * 100)}%` }}
            />
          </div>
          <p className="mt-3 text-xs text-slate-400 leading-relaxed">
            Tracked along the bottom-left vertical cyan bar. Closing loops drains Overload pressure and builds Fever charge; every 45s escalating hazard wave transitions into a 15s hazard-free Gold Rush.
          </p>
        </div>
      </aside>
    </div>
  );
};
