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
          <div className="mt-1.5 text-2xl font-mono font-semibold text-white">Kotlin 2.3.0</div>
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
            01. Home Showcase & SurfaceView Engine
          </h3>
          <p className="mt-2.5 text-sm text-slate-300 leading-relaxed">
            Launches into a live #090C14 obsidian grid showcase with drifting nodes behind a pulsing electric cyan (#00F0FF) ring, PLAY, SHOP, and HOW TO PLAY pills, Pause controls, and hardware-accelerated 60 FPS SurfaceView rendering.
          </p>
        </div>

        <div className="rounded-xl border border-white/10 bg-[#101622] p-6">
          <h3 className="text-lg font-display font-semibold text-white">
            02. Conditional Ghost-Loop Tutorial & Physics
          </h3>
          <p className="mt-2.5 text-sm text-slate-300 leading-relaxed">
            First-time runs (persisted via has_seen_tutorial) or manual HOW TO PLAY replays freeze red hazards and animate a dotted cyan ghost loop until touch-down, seamlessly transitioning into lasso capture, 18dp grazes, Overload, Waves, and Fever.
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
            04. Play Billing 9.1.0, AdMob 25.5.0 & Trail Shop
          </h3>
          <p className="mt-2.5 text-sm text-slate-300 leading-relaxed">
            MonetizationManager wires Play Billing 9.1.0 (Sparks/Coins packs with sideload/loading status labels) and opt-in AdMob 25.5.0 ads (24-Hour VIP Pass, Supply Drop +150, Mega Vault +400, Revive, 2x Coins, Missions). The Visual Shop renders custom icon badges and Coin-unlockable Trail Glow previews.
          </p>
        </div>
      </div>
    </div>
  );
};
