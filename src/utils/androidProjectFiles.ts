export interface AndroidSourceFile {
  id: string;
  zipPath: string;
  displayName: string;
  group: 'Core Gameplay (Kotlin)' | 'Gradle & Manifest';
  language: 'kotlin' | 'xml' | 'gradle' | 'text';
  summary: string;
  content: string;
  lineCount: number;
}

const rawFiles = import.meta.glob('/android/**/*', {
  query: '?raw',
  import: 'default',
  eager: true,
}) as Record<string, string>;

const FILE_META: Record<
  string,
  { group: AndroidSourceFile['group']; summary: string; order: number }
> = {
  'MainActivity.kt': {
    group: 'Core Gameplay (Kotlin)',
    summary: 'API 24–36 full-screen immersive edge-to-edge mode, keep screen on, hosts GameView',
    order: 1,
  },
  'SoundManager.kt': {
    group: 'Core Gameplay (Kotlin)',
    summary: '22050 Hz 16-bit PCM mono AudioTrack synthesis for pop chimes, graze ticks, fever fanfare, and game-over thuds',
    order: 2,
  },
  'HapticManager.kt': {
    group: 'Core Gameplay (Kotlin)',
    summary: 'VibratorManager (API 31+) & Vibrator (API 24+) fallback for 12ms graze, 30ms closure, and double-pulse collision',
    order: 3,
  },
  'LoopEngine.kt': {
    group: 'Core Gameplay (Kotlin)',
    summary: 'HOME/PLAYING/PAUSED/REVIVE_PROMPT/GAME_OVER/SHOP states, wave hazard scaling, skill-based coin economy & ray-casting',
    order: 4,
  },
  'GameView.kt': {
    group: 'Core Gameplay (Kotlin)',
    summary: 'Hardware SurfaceView rendering 6x11 #090C14 grid, HUD, Home ring, overlays, and routing to ShopScreen',
    order: 5,
  },
  'ShopScreen.kt': {
    group: 'Core Gameplay (Kotlin)',
    summary: 'Dedicated full-screen Armory page with Upgrades, live-orbit Skins, 24-Hour VIP Pass (5 ads), Supply Drop & Mega Vault',
    order: 6,
  },
  'MonetizationManager.kt': {
    group: 'Core Gameplay (Kotlin)',
    summary: 'Play Billing 9.1.0 (Sparks/Coins), BuildConfig AdMob IDs (Interstitial, Revive, General Rewarded), and 5-ad 24-Hour VIP Pass',
    order: 7,
  },
  'build.gradle.kts': {
    group: 'Gradle & Manifest',
    summary: 'Gradle Kotlin DSL with BuildConfig AdMob IDs (debug test vs release prod), API 36, minSdk 24, Billing 9.1.0 & AdMob 25.5.0',
    order: 7,
  },
  'libs.versions.toml': {
    group: 'Gradle & Manifest',
    summary: 'Version catalog pinning AGP 8.9.1, Kotlin 2.3.0, Billing 9.1.0, and Play Services Ads 25.5.0',
    order: 8,
  },
  'AndroidManifest.xml': {
    group: 'Gradle & Manifest',
    summary: 'Launcher icon/roundIcon attributes, INTERNET, ACCESS_NETWORK_STATE, VIBRATE permissions, and ${admobAppId} placeholder',
    order: 9,
  },
  'ic_launcher.xml': {
    group: 'Gradle & Manifest',
    summary: 'Adaptive API 26+ square launcher icon wrapping artwork on #090C14 obsidian background',
    order: 10,
  },
  'ic_launcher_round.xml': {
    group: 'Gradle & Manifest',
    summary: 'Adaptive API 26+ round launcher icon wrapping inset artwork on #090C14 obsidian background',
    order: 11,
  },
  'colors.xml': {
    group: 'Gradle & Manifest',
    summary: 'Adaptive launcher obsidian background color (#090C14)',
    order: 12,
  },
  'settings.gradle.kts': {
    group: 'Gradle & Manifest',
    summary: 'Project repositories and :app module declaration',
    order: 13,
  },
  'proguard-rules.pro': {
    group: 'Gradle & Manifest',
    summary: 'R8 keep rules for com.loopsmith.game, BillingClient, and Google Mobile Ads',
    order: 14,
  },
  'themes.xml': {
    group: 'Gradle & Manifest',
    summary: 'Zero-dependency DeviceDefault fullscreen dark window theme',
    order: 15,
  },
  'strings.xml': {
    group: 'Gradle & Manifest',
    summary: 'Application display name resource',
    order: 16,
  },
};

function inferLanguage(path: string): AndroidSourceFile['language'] {
  if (path.endsWith('.kt')) return 'kotlin';
  if (path.endsWith('.xml')) return 'xml';
  if (path.endsWith('.kts') || path.endsWith('.toml')) return 'gradle';
  return 'text';
}

export function getAndroidProjectFiles(): AndroidSourceFile[] {
  const files: AndroidSourceFile[] = [];

  for (const [fullPath, content] of Object.entries(rawFiles)) {
    const zipPath = fullPath.replace(/^\/android\//, '');
    const segments = zipPath.split('/');
    const fileName = segments[segments.length - 1];
    const meta = FILE_META[fileName];
    const isRootBuild = zipPath === 'build.gradle.kts';

    const displayName = isRootBuild
      ? 'build.gradle.kts (root)'
      : zipPath === 'app/build.gradle.kts'
        ? 'app/build.gradle.kts'
        : fileName;

    files.push({
      id: zipPath,
      zipPath,
      displayName,
      group: meta?.group ?? 'Gradle & Manifest',
      language: inferLanguage(zipPath),
      summary: meta?.summary ?? 'Android project configuration file',
      content,
      lineCount: content.split('\n').length,
    });
  }

  return files.sort((a, b) => {
    const baseA = a.zipPath.split('/').pop() ?? a.zipPath;
    const baseB = b.zipPath.split('/').pop() ?? b.zipPath;
    const orderA = FILE_META[baseA]?.order ?? 99;
    const orderB = FILE_META[baseB]?.order ?? 99;
    if (orderA !== orderB) return orderA - orderB;
    return a.zipPath.localeCompare(b.zipPath);
  });
}
