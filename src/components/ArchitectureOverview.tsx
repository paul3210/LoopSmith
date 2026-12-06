import React from 'react';
import { AndroidSourceFile } from '../utils/androidProjectFiles';

interface ArchitectureOverviewProps {
  files: AndroidSourceFile[];
}

export const ArchitectureOverview: React.FC<ArchitectureOverviewProps> = ({ files }) => {
  const totalLines = files.reduce((acc, f) => acc + f.lineCount, 0);

  return (
    <div className="space-y-8">
      <div className="grid grid-cols-2 md:grid-cols-4 gap-4">
        <div className="rounded-xl border border-white/10 bg-[#101622] p-5">
          <div className="text-xs text-slate-400">Target SDK · Min SDK</div>
          <div className="mt-1.5 text-2xl font-mono font-semibold text-white tabular-nums">
            API 36 · 24
          </div>
        </div>
        <div className="rounded-xl border border-white/10 bg-[#101622] p-5">
          <div className="text-xs text-slate-400">Toolchain</div>
          <div className="mt-1.5 text-2xl font-mono font-semibold text-white">JDK 17</div>
        </div>
        <div className="rounded-xl border border-white/10 bg-[#101622] p-5">
          <div className="text-xs text-slate-400">Project Files</div>
          <div className="mt-1.5 text-2xl font-mono font-semibold text-white tabular-nums">
            {files.length} Files
          </div>
        </div>
        <div className="rounded-xl border border-white/10 bg-[#101622] p-5">
          <div className="text-xs text-slate-400">Total Source Volume</div>
          <div className="mt-1.5 text-2xl font-mono font-semibold text-white tabular-nums">
            {totalLines} Lines
          </div>
        </div>
      </div>

      <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
        <div className="rounded-xl border border-white/10 bg-[#101622] p-6">
          <h3 className="text-lg font-display font-semibold text-white">
            01. MainActivity & GameView Surface
          </h3>
          <p className="mt-2.5 text-sm text-slate-300 leading-relaxed">
            MainActivity configures edge-to-edge immersive fullscreen across API 24–36 with FLAG_KEEP_SCREEN_ON and hosts GameView directly. GameView runs a 60 FPS SurfaceView render thread using lockHardwareCanvas on API 26+ with @Suppress("DEPRECATION") lockCanvas fallback on API 24–25.
          </p>
        </div>

        <div className="rounded-xl border border-white/10 bg-[#101622] p-6">
          <h3 className="text-lg font-display font-semibold text-white">
            02. LoopEngine Geometry & Gameplay Rules
          </h3>
          <p className="mt-2.5 text-sm text-slate-300 leading-relaxed">
            LoopEngine handles one-thumb lasso resampling, segment self-intersection, ray-casting point-in-polygon capture, Magenta Pulse chain-reaction zaps, 18dp close-call "+2x GRAZE" detection, Overload Perimeter pressure, 45s/15s Tempo Waves, 8s Fever Mode, and SharedPreferences saves.
          </p>
        </div>

        <div className="rounded-xl border border-white/10 bg-[#101622] p-6">
          <h3 className="text-lg font-display font-semibold text-white">
            03. SoundManager & HapticManager
          </h3>
          <p className="mt-2.5 text-sm text-slate-300 leading-relaxed">
            SoundManager synthesizes 22050 Hz 16-bit mono PCM sine/triangle pop chimes (scaling pitch upward with active combo), close-call graze ticks, Fever fanfares, and game-over thuds. HapticManager delivers 12ms grazes, 30ms closures, and double-pulse collisions across API 24–36.
          </p>
        </div>

        <div className="rounded-xl border border-white/10 bg-[#101622] p-6">
          <h3 className="text-lg font-display font-semibold text-white">
            04. Play Billing 9.1.0 & AdMob 25.5.0
          </h3>
          <p className="mt-2.5 text-sm text-slate-300 leading-relaxed">
            MonetizationManager integrates Play Billing 9.1.0 (QueryProductDetailsResult, acknowledgePurchase for vip_founder, consumeAsync for sparks_10/sparks_50/coins_5000) and opt-in AdMob 25.5.0 Rewarded Ads gated by ConnectivityManager, with 0-second instant claims for VIPs.
          </p>
        </div>
      </div>
    </div>
  );
};
