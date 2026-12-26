export type ThemeId =
  | 'obsidian_slate'
  | 'daylight_paper'
  | 'brushed_brass'
  | 'deep_sea_glass';

export interface NodeThemeColors {
  fillTop: string;
  fillMid: string;
  fillBot: string;
  core: string;
  rim: string;
  halo: string;
  shard: string;
  ripple: string;
}

export interface ThemePalette {
  id: ThemeId;
  name: string;
  subtitle: string;
  audioLabel: string;
  cost: number;
  isLight: boolean;
  paperTexture?: boolean;
  bg: string;
  bgGlowCenter: string;
  bgGlowMid: string;
  bgGlowOuter: string;
  polarityGlow: string;
  pulseGlow: string;
  vignette: string;
  textPrimary: string;
  textSecondary: string;
  textMuted: string;
  accent: string;
  accentSoft: string;
  lassoStart: string;
  lassoMid: string;
  lassoEnd: string;
  lassoGlow: string;
  rippleRgb: string;
  hazardRingRgb: string;
  nodeColors: {
    CYAN: NodeThemeColors;
    GOLD: NodeThemeColors;
    MAGENTA_PULSE: NodeThemeColors;
    PRISM: NodeThemeColors;
    RED_HAZARD: NodeThemeColors;
  };
  uiSurface: string;
  uiSurfaceStrong: string;
  uiBorder: string;
  uiBorderStrong: string;
  ctaBg: string;
  ctaText: string;
  swatchColors: [string, string, string];
  shareGlow: string;
}

export const KEY_UNLOCKED_THEMES = 'loopsmith_unlocked_themes_v1';
export const KEY_EQUIPPED_THEME = 'loopsmith_equipped_theme_v1';

export const THEME_OPTIONS: ThemePalette[] = [
  {
    id: 'obsidian_slate',
    name: 'Obsidian Slate',
    subtitle: 'Matte slate • Glass-harp chimes',
    audioLabel: 'GLASS HARP',
    cost: 0,
    isLight: false,
    bg: '#12161E',
    bgGlowCenter: 'rgba(66, 86, 118, 0.24)',
    bgGlowMid: 'rgba(28, 36, 52, 0.14)',
    bgGlowOuter: 'rgba(18, 22, 30, 0)',
    polarityGlow: 'rgba(196, 178, 240, 0.08)',
    pulseGlow: 'rgba(244, 198, 128, 0.08)',
    vignette: 'rgba(8, 10, 14, 0.42)',
    textPrimary: '#F7F3EA',
    textSecondary: 'rgba(247, 243, 234, 0.72)',
    textMuted: 'rgba(247, 243, 234, 0.46)',
    accent: '#F5C469',
    accentSoft: 'rgba(245, 196, 105, 0.16)',
    lassoStart: 'rgba(255, 250, 238, 0.94)',
    lassoMid: 'rgba(248, 222, 162, 0.96)',
    lassoEnd: 'rgba(242, 190, 92, 0.98)',
    lassoGlow: 'rgba(245, 198, 105, 0.42)',
    rippleRgb: '245, 238, 224',
    hazardRingRgb: '235, 92, 106',
    nodeColors: {
      CYAN: {
        fillTop: 'rgba(218, 248, 255, 0.48)',
        fillMid: 'rgba(92, 206, 226, 0.24)',
        fillBot: 'rgba(32, 92, 114, 0.34)',
        core: '#6EE7F5',
        rim: 'rgba(210, 250, 255, 0.56)',
        halo: 'rgba(110, 231, 245, 0.36)',
        shard: 'rgba(148, 238, 250, 0.92)',
        ripple: '110, 231, 245',
      },
      GOLD: {
        fillTop: 'rgba(255, 240, 212, 0.50)',
        fillMid: 'rgba(245, 176, 86, 0.26)',
        fillBot: 'rgba(128, 74, 28, 0.36)',
        core: '#FBBF63',
        rim: 'rgba(255, 232, 192, 0.56)',
        halo: 'rgba(251, 191, 99, 0.36)',
        shard: 'rgba(255, 212, 138, 0.94)',
        ripple: '251, 191, 99',
      },
      MAGENTA_PULSE: {
        fillTop: 'rgba(240, 228, 255, 0.50)',
        fillMid: 'rgba(174, 138, 242, 0.26)',
        fillBot: 'rgba(84, 58, 138, 0.36)',
        core: '#C4A5FA',
        rim: 'rgba(232, 218, 255, 0.56)',
        halo: 'rgba(196, 165, 250, 0.36)',
        shard: 'rgba(216, 194, 255, 0.92)',
        ripple: '196, 165, 250',
      },
      PRISM: {
        fillTop: 'rgba(255, 255, 255, 0.72)',
        fillMid: 'rgba(210, 240, 255, 0.32)',
        fillBot: 'rgba(220, 200, 255, 0.28)',
        core: '#FFFFFF',
        rim: 'rgba(255, 255, 255, 0.92)',
        halo: 'rgba(226, 242, 255, 0.58)',
        shard: 'rgba(245, 250, 255, 0.96)',
        ripple: '235, 245, 255',
      },
      RED_HAZARD: {
        fillTop: 'rgba(148, 56, 70, 0.56)',
        fillMid: 'rgba(88, 24, 34, 0.74)',
        fillBot: 'rgba(38, 10, 16, 0.88)',
        core: '#E05263',
        rim: 'rgba(235, 118, 130, 0.52)',
        halo: 'rgba(224, 82, 99, 0.26)',
        shard: 'rgba(235, 100, 114, 0.88)',
        ripple: '224, 82, 99',
      },
    },
    uiSurface: 'rgba(18, 24, 34, 0.62)',
    uiSurfaceStrong: 'rgba(15, 20, 29, 0.84)',
    uiBorder: 'rgba(255, 255, 255, 0.13)',
    uiBorderStrong: 'rgba(255, 255, 255, 0.22)',
    ctaBg: '#F6F0E4',
    ctaText: '#141821',
    swatchColors: ['#12161E', '#6EE7F5', '#F5C469'],
    shareGlow: '#F5C469',
  },
  {
    id: 'daylight_paper',
    name: 'Daylight Paper',
    subtitle: 'Alabaster linen • Wooden marimba',
    audioLabel: 'MARIMBA',
    cost: 1500,
    isLight: true,
    paperTexture: true,
    bg: '#F4F1EA',
    bgGlowCenter: 'rgba(255, 253, 248, 0.78)',
    bgGlowMid: 'rgba(236, 229, 214, 0.34)',
    bgGlowOuter: 'rgba(244, 241, 234, 0)',
    polarityGlow: 'rgba(130, 120, 168, 0.08)',
    pulseGlow: 'rgba(196, 136, 78, 0.09)',
    vignette: 'rgba(188, 178, 160, 0.22)',
    textPrimary: '#1E2229',
    textSecondary: 'rgba(30, 34, 41, 0.72)',
    textMuted: 'rgba(30, 34, 41, 0.50)',
    accent: '#B66335',
    accentSoft: 'rgba(182, 99, 53, 0.13)',
    lassoStart: 'rgba(38, 44, 54, 0.86)',
    lassoMid: 'rgba(146, 98, 52, 0.90)',
    lassoEnd: 'rgba(188, 114, 42, 0.96)',
    lassoGlow: 'rgba(182, 112, 48, 0.28)',
    rippleRgb: '48, 54, 66',
    hazardRingRgb: '176, 64, 48',
    nodeColors: {
      CYAN: {
        fillTop: 'rgba(218, 240, 242, 0.92)',
        fillMid: 'rgba(104, 168, 178, 0.72)',
        fillBot: 'rgba(54, 114, 124, 0.78)',
        core: '#2C7A86',
        rim: 'rgba(255, 255, 255, 0.84)',
        halo: 'rgba(44, 122, 134, 0.20)',
        shard: 'rgba(72, 142, 152, 0.88)',
        ripple: '44, 122, 134',
      },
      GOLD: {
        fillTop: 'rgba(252, 238, 212, 0.94)',
        fillMid: 'rgba(214, 156, 86, 0.78)',
        fillBot: 'rgba(164, 102, 40, 0.82)',
        core: '#BA6D28',
        rim: 'rgba(255, 250, 238, 0.86)',
        halo: 'rgba(186, 109, 40, 0.20)',
        shard: 'rgba(204, 136, 62, 0.90)',
        ripple: '186, 109, 40',
      },
      MAGENTA_PULSE: {
        fillTop: 'rgba(234, 226, 246, 0.94)',
        fillMid: 'rgba(154, 132, 188, 0.76)',
        fillBot: 'rgba(102, 82, 142, 0.82)',
        core: '#6A5394',
        rim: 'rgba(252, 248, 255, 0.85)',
        halo: 'rgba(106, 83, 148, 0.18)',
        shard: 'rgba(128, 104, 168, 0.88)',
        ripple: '106, 83, 148',
      },
      PRISM: {
        fillTop: 'rgba(255, 255, 255, 0.95)',
        fillMid: 'rgba(222, 232, 240, 0.72)',
        fillBot: 'rgba(204, 198, 224, 0.64)',
        core: '#475569',
        rim: 'rgba(255, 255, 255, 0.96)',
        halo: 'rgba(71, 85, 105, 0.22)',
        shard: 'rgba(100, 116, 139, 0.86)',
        ripple: '71, 85, 105',
      },
      RED_HAZARD: {
        fillTop: 'rgba(196, 98, 76, 0.92)',
        fillMid: 'rgba(156, 56, 40, 0.95)',
        fillBot: 'rgba(98, 30, 22, 0.98)',
        core: '#A63A2B',
        rim: 'rgba(238, 182, 164, 0.62)',
        halo: 'rgba(166, 58, 43, 0.20)',
        shard: 'rgba(176, 68, 52, 0.90)',
        ripple: '166, 58, 43',
      },
    },
    uiSurface: 'rgba(250, 247, 240, 0.78)',
    uiSurfaceStrong: 'rgba(248, 244, 236, 0.92)',
    uiBorder: 'rgba(30, 34, 41, 0.14)',
    uiBorderStrong: 'rgba(30, 34, 41, 0.24)',
    ctaBg: '#1E2229',
    ctaText: '#F4F1EA',
    swatchColors: ['#F4F1EA', '#2C7A86', '#A63A2B'],
    shareGlow: '#C98A3A',
  },
  {
    id: 'brushed_brass',
    name: 'Brushed Brass',
    subtitle: 'Graphite & ivory • Rhodes piano',
    audioLabel: 'RHODES',
    cost: 3000,
    isLight: false,
    bg: '#18191C',
    bgGlowCenter: 'rgba(128, 108, 78, 0.18)',
    bgGlowMid: 'rgba(48, 44, 38, 0.14)',
    bgGlowOuter: 'rgba(24, 25, 28, 0)',
    polarityGlow: 'rgba(218, 198, 162, 0.08)',
    pulseGlow: 'rgba(212, 162, 92, 0.09)',
    vignette: 'rgba(10, 10, 12, 0.46)',
    textPrimary: '#F3ECE0',
    textSecondary: 'rgba(243, 236, 224, 0.70)',
    textMuted: 'rgba(243, 236, 224, 0.46)',
    accent: '#DFBD82',
    accentSoft: 'rgba(223, 189, 130, 0.16)',
    lassoStart: 'rgba(245, 236, 218, 0.94)',
    lassoMid: 'rgba(226, 194, 132, 0.96)',
    lassoEnd: 'rgba(204, 158, 86, 0.98)',
    lassoGlow: 'rgba(223, 189, 130, 0.38)',
    rippleRgb: '232, 206, 156',
    hazardRingRgb: '214, 96, 82',
    nodeColors: {
      CYAN: {
        fillTop: 'rgba(248, 244, 236, 0.56)',
        fillMid: 'rgba(214, 202, 182, 0.28)',
        fillBot: 'rgba(116, 104, 86, 0.36)',
        core: '#EFE6D5',
        rim: 'rgba(255, 248, 236, 0.62)',
        halo: 'rgba(239, 230, 213, 0.30)',
        shard: 'rgba(245, 236, 218, 0.92)',
        ripple: '239, 230, 213',
      },
      GOLD: {
        fillTop: 'rgba(255, 234, 198, 0.54)',
        fillMid: 'rgba(218, 164, 88, 0.28)',
        fillBot: 'rgba(112, 74, 30, 0.38)',
        core: '#E4AE5E',
        rim: 'rgba(255, 228, 180, 0.60)',
        halo: 'rgba(228, 174, 94, 0.36)',
        shard: 'rgba(238, 192, 120, 0.94)',
        ripple: '228, 174, 94',
      },
      MAGENTA_PULSE: {
        fillTop: 'rgba(238, 226, 210, 0.50)',
        fillMid: 'rgba(178, 146, 118, 0.28)',
        fillBot: 'rgba(92, 70, 54, 0.38)',
        core: '#CFA986',
        rim: 'rgba(244, 224, 202, 0.56)',
        halo: 'rgba(207, 169, 134, 0.32)',
        shard: 'rgba(224, 190, 158, 0.92)',
        ripple: '207, 169, 134',
      },
      PRISM: {
        fillTop: 'rgba(255, 250, 240, 0.74)',
        fillMid: 'rgba(235, 220, 190, 0.32)',
        fillBot: 'rgba(182, 162, 132, 0.28)',
        core: '#FFF8EA',
        rim: 'rgba(255, 246, 224, 0.92)',
        halo: 'rgba(245, 224, 178, 0.48)',
        shard: 'rgba(252, 242, 220, 0.96)',
        ripple: '245, 224, 178',
      },
      RED_HAZARD: {
        fillTop: 'rgba(154, 62, 54, 0.58)',
        fillMid: 'rgba(92, 28, 24, 0.76)',
        fillBot: 'rgba(40, 12, 10, 0.90)',
        core: '#D85F52',
        rim: 'rgba(230, 130, 118, 0.52)',
        halo: 'rgba(216, 95, 82, 0.26)',
        shard: 'rgba(228, 114, 102, 0.88)',
        ripple: '216, 95, 82',
      },
    },
    uiSurface: 'rgba(24, 25, 29, 0.68)',
    uiSurfaceStrong: 'rgba(20, 21, 25, 0.88)',
    uiBorder: 'rgba(223, 189, 130, 0.20)',
    uiBorderStrong: 'rgba(223, 189, 130, 0.34)',
    ctaBg: '#DFBD82',
    ctaText: '#18191C',
    swatchColors: ['#18191C', '#DFBD82', '#EFE6D5'],
    shareGlow: '#DFBD82',
  },
  {
    id: 'deep_sea_glass',
    name: 'Deep Sea Glass',
    subtitle: 'Abyssal petrol • Vibraphone tones',
    audioLabel: 'VIBRAPHONE',
    cost: 5000,
    isLight: false,
    bg: '#0D1B22',
    bgGlowCenter: 'rgba(38, 112, 128, 0.26)',
    bgGlowMid: 'rgba(18, 52, 64, 0.18)',
    bgGlowOuter: 'rgba(13, 27, 34, 0)',
    polarityGlow: 'rgba(138, 226, 218, 0.08)',
    pulseGlow: 'rgba(240, 146, 128, 0.08)',
    vignette: 'rgba(5, 11, 15, 0.48)',
    textPrimary: '#EEF6F6',
    textSecondary: 'rgba(238, 246, 246, 0.72)',
    textMuted: 'rgba(238, 246, 246, 0.46)',
    accent: '#7EE0D6',
    accentSoft: 'rgba(126, 224, 214, 0.16)',
    lassoStart: 'rgba(238, 249, 248, 0.94)',
    lassoMid: 'rgba(164, 234, 224, 0.96)',
    lassoEnd: 'rgba(245, 198, 134, 0.98)',
    lassoGlow: 'rgba(126, 224, 214, 0.40)',
    rippleRgb: '158, 232, 226',
    hazardRingRgb: '240, 108, 96',
    nodeColors: {
      CYAN: {
        fillTop: 'rgba(208, 250, 246, 0.50)',
        fillMid: 'rgba(82, 204, 196, 0.26)',
        fillBot: 'rgba(22, 88, 92, 0.38)',
        core: '#6DE4D8',
        rim: 'rgba(196, 250, 244, 0.58)',
        halo: 'rgba(109, 228, 216, 0.36)',
        shard: 'rgba(138, 240, 230, 0.92)',
        ripple: '109, 228, 216',
      },
      GOLD: {
        fillTop: 'rgba(255, 228, 218, 0.52)',
        fillMid: 'rgba(242, 138, 118, 0.28)',
        fillBot: 'rgba(126, 52, 46, 0.38)',
        core: '#F2927E',
        rim: 'rgba(255, 218, 206, 0.58)',
        halo: 'rgba(242, 146, 126, 0.36)',
        shard: 'rgba(250, 174, 156, 0.94)',
        ripple: '242, 146, 126',
      },
      MAGENTA_PULSE: {
        fillTop: 'rgba(244, 248, 248, 0.54)',
        fillMid: 'rgba(196, 216, 222, 0.28)',
        fillBot: 'rgba(88, 114, 124, 0.38)',
        core: '#E4EEF0',
        rim: 'rgba(246, 252, 252, 0.64)',
        halo: 'rgba(228, 238, 240, 0.32)',
        shard: 'rgba(238, 246, 248, 0.94)',
        ripple: '228, 238, 240',
      },
      PRISM: {
        fillTop: 'rgba(255, 255, 255, 0.72)',
        fillMid: 'rgba(176, 240, 238, 0.34)',
        fillBot: 'rgba(196, 220, 242, 0.28)',
        core: '#F6FFFF',
        rim: 'rgba(234, 255, 255, 0.94)',
        halo: 'rgba(154, 242, 238, 0.52)',
        shard: 'rgba(222, 255, 252, 0.96)',
        ripple: '154, 242, 238',
      },
      RED_HAZARD: {
        fillTop: 'rgba(164, 58, 56, 0.58)',
        fillMid: 'rgba(98, 24, 28, 0.78)',
        fillBot: 'rgba(42, 10, 14, 0.92)',
        core: '#E85E54',
        rim: 'rgba(242, 128, 120, 0.52)',
        halo: 'rgba(232, 94, 84, 0.28)',
        shard: 'rgba(240, 114, 104, 0.88)',
        ripple: '232, 94, 84',
      },
    },
    uiSurface: 'rgba(13, 27, 34, 0.66)',
    uiSurfaceStrong: 'rgba(10, 22, 28, 0.88)',
    uiBorder: 'rgba(126, 224, 214, 0.18)',
    uiBorderStrong: 'rgba(126, 224, 214, 0.32)',
    ctaBg: '#EBF5F4',
    ctaText: '#0D1B22',
    swatchColors: ['#0D1B22', '#6DE4D8', '#F2927E'],
    shareGlow: '#F2C97D',
  },
];

export function getThemeById(id: string | null | undefined): ThemePalette {
  const found = THEME_OPTIONS.find((t) => t.id === id);
  return found ?? THEME_OPTIONS[0];
}
