export type SoundThemeId =
  | 'obsidian_slate'
  | 'daylight_paper'
  | 'brushed_brass'
  | 'deep_sea_glass';

interface SoundThemeProfile {
  scale: number[];
  waveChord: number[];
  syncChord: number[];
  dualChord: number[];
  prismChord: number[];
  fanfare: number[];
  humBase: number;
  timbre: 'glass' | 'marimba' | 'rhodes' | 'vibraphone';
}

const SOUND_THEMES: Record<SoundThemeId, SoundThemeProfile> = {
  // Obsidian Slate — crystalline glass-harp C major pentatonic
  obsidian_slate: {
    scale: [523.25, 587.33, 659.25, 783.99, 880.0, 1046.5, 1174.66, 1318.51, 1567.98, 1760.0],
    waveChord: [261.63, 392.0, 493.88, 587.33, 659.25], // Cmaj9
    syncChord: [523.25, 783.99, 1046.5],
    dualChord: [523.25, 659.25, 783.99, 1046.5, 1567.98],
    prismChord: [1046.5, 1318.51, 1567.98, 2093.0, 2637.02],
    fanfare: [523.25, 659.25, 783.99, 1046.5, 1318.51],
    humBase: 174.61,
    timbre: 'glass',
  },
  // Daylight Paper — warm wooden marimba in G major / Lydian pentatonic
  daylight_paper: {
    scale: [392.0, 440.0, 493.88, 587.33, 659.25, 783.99, 880.0, 987.77, 1174.66, 1318.51],
    waveChord: [196.0, 293.66, 369.99, 440.0, 493.88], // Gmaj9 warm
    syncChord: [392.0, 587.33, 783.99],
    dualChord: [392.0, 493.88, 587.33, 783.99, 1174.66],
    prismChord: [783.99, 987.77, 1174.66, 1567.98, 1975.53],
    fanfare: [392.0, 493.88, 587.33, 783.99, 987.77],
    humBase: 146.83,
    timbre: 'marimba',
  },
  // Brushed Brass — soft Rhodes electric piano in Fmaj9 / Eb warmth
  brushed_brass: {
    scale: [349.23, 392.0, 440.0, 523.25, 587.33, 698.46, 783.99, 880.0, 1046.5, 1174.66],
    waveChord: [174.61, 220.0, 261.63, 329.63, 392.0], // Fmaj9 Rhodes
    syncChord: [349.23, 440.0, 523.25],
    dualChord: [261.63, 349.23, 440.0, 523.25, 659.25],
    prismChord: [698.46, 880.0, 1046.5, 1318.51, 1567.98],
    fanfare: [349.23, 440.0, 523.25, 659.25, 783.99],
    humBase: 130.81,
    timbre: 'rhodes',
  },
  // Deep Sea Glass — resonant vibraphone in D Dorian / minor
  deep_sea_glass: {
    scale: [293.66, 349.23, 392.0, 440.0, 523.25, 587.33, 698.46, 783.99, 880.0, 1046.5],
    waveChord: [146.83, 220.0, 261.63, 349.23, 440.0], // Dm9 resonant
    syncChord: [293.66, 440.0, 523.25],
    dualChord: [293.66, 349.23, 440.0, 587.33, 880.0],
    prismChord: [587.33, 783.99, 880.0, 1174.66, 1567.98],
    fanfare: [293.66, 392.0, 440.0, 523.25, 698.46],
    humBase: 110.0,
    timbre: 'vibraphone',
  },
};

class WebSoundEngine {
  private ctx: AudioContext | null = null;
  private _enabled = true;
  private _themeId: SoundThemeId = 'obsidian_slate';

  // Continuous filtered drawing hum nodes
  private humOsc: OscillatorNode | null = null;
  private humHarmonic: OscillatorNode | null = null;
  private humFilter: BiquadFilterNode | null = null;
  private humGain: GainNode | null = null;
  private humActive = false;

  public get enabled(): boolean {
    return this._enabled;
  }

  public set enabled(val: boolean) {
    this._enabled = val;
    if (!val) {
      this.stopDrawHum();
    }
  }

  public get themeId(): SoundThemeId {
    return this._themeId;
  }

  public setTheme(id: SoundThemeId) {
    if (SOUND_THEMES[id]) {
      this._themeId = id;
    }
  }

  private get profile(): SoundThemeProfile {
    return SOUND_THEMES[this._themeId] ?? SOUND_THEMES.obsidian_slate;
  }

  private ensureContext(): AudioContext | null {
    if (!this._enabled) return null;
    if (!this.ctx && typeof window !== 'undefined') {
      const AudioCtx =
        window.AudioContext ||
        (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
      if (AudioCtx) {
        this.ctx = new AudioCtx();
      }
    }
    if (this.ctx && this.ctx.state === 'suspended') {
      this.ctx.resume().catch(() => {});
    }
    return this.ctx;
  }

  /**
   * Plays a soft themed note/chord voiced according to the active theme's timbre.
   */
  private playThemedVoice(
    ctx: AudioContext,
    baseFreq: number,
    now: number,
    peakGain: number,
    decaySec: number,
    isAccent = false
  ) {
    const timbre = this.profile.timbre;

    if (timbre === 'marimba') {
      // Woody triangle fundamental with quick mallet transient + fast exponential decay
      const fund = ctx.createOscillator();
      const filter = ctx.createBiquadFilter();
      const gain = ctx.createGain();
      fund.type = 'triangle';
      fund.frequency.setValueAtTime(baseFreq * 1.005, now);
      fund.frequency.exponentialRampToValueAtTime(baseFreq, now + 0.018);

      filter.type = 'lowpass';
      filter.frequency.setValueAtTime(isAccent ? 1850 : 1450, now);
      filter.frequency.exponentialRampToValueAtTime(520, now + decaySec * 0.65);

      gain.gain.setValueAtTime(0.0001, now);
      gain.gain.linearRampToValueAtTime(peakGain * 1.25, now + 0.004);
      gain.gain.exponentialRampToValueAtTime(0.0007, now + Math.max(0.14, decaySec * 0.56));

      fund.connect(filter).connect(gain).connect(ctx.destination);
      fund.start(now);
      fund.stop(now + Math.max(0.16, decaySec * 0.6));

      // Subtle marimba 4x bar overtone knock
      const bar = ctx.createOscillator();
      const barGain = ctx.createGain();
      bar.type = 'sine';
      bar.frequency.setValueAtTime(baseFreq * 3.98, now);
      barGain.gain.setValueAtTime(0.0001, now);
      barGain.gain.linearRampToValueAtTime(peakGain * 0.22, now + 0.002);
      barGain.gain.exponentialRampToValueAtTime(0.0005, now + 0.045);
      bar.connect(barGain).connect(ctx.destination);
      bar.start(now);
      bar.stop(now + 0.055);
      return;
    }

    if (timbre === 'rhodes') {
      // Warm electric-piano tine: slightly detuned sine + soft filtered triangle
      const oscA = ctx.createOscillator();
      const oscB = ctx.createOscillator();
      const filter = ctx.createBiquadFilter();
      const gain = ctx.createGain();

      oscA.type = 'sine';
      oscA.frequency.setValueAtTime(baseFreq, now);
      oscB.type = 'triangle';
      oscB.frequency.setValueAtTime(baseFreq * 1.0032, now);

      const mixB = ctx.createGain();
      mixB.gain.setValueAtTime(0.26, now);

      filter.type = 'lowpass';
      filter.frequency.setValueAtTime(isAccent ? 1600 : 1200, now);
      filter.frequency.exponentialRampToValueAtTime(420, now + decaySec);

      gain.gain.setValueAtTime(0.0001, now);
      gain.gain.linearRampToValueAtTime(peakGain * 0.96, now + 0.012);
      gain.gain.exponentialRampToValueAtTime(0.0006, now + decaySec * 1.38);

      oscA.connect(filter);
      oscB.connect(mixB).connect(filter);
      filter.connect(gain).connect(ctx.destination);

      oscA.start(now);
      oscB.start(now);
      oscA.stop(now + decaySec * 1.44);
      oscB.stop(now + decaySec * 1.44);

      // Gentle tine bell attack
      const tine = ctx.createOscillator();
      const tg = ctx.createGain();
      tine.type = 'sine';
      tine.frequency.setValueAtTime(baseFreq * 3.0, now);
      tg.gain.setValueAtTime(0.0001, now);
      tg.gain.linearRampToValueAtTime(peakGain * 0.16, now + 0.004);
      tg.gain.exponentialRampToValueAtTime(0.0005, now + 0.09);
      tine.connect(tg).connect(ctx.destination);
      tine.start(now);
      tine.stop(now + 0.1);
      return;
    }

    if (timbre === 'vibraphone') {
      // Resonant sea-glass vibraphone with subtle slow LFO tremolo shimmer
      const fund = ctx.createOscillator();
      const over = ctx.createOscillator();
      const trem = ctx.createOscillator();
      const tremDepth = ctx.createGain();
      const gain = ctx.createGain();
      const outGain = ctx.createGain();

      fund.type = 'sine';
      fund.frequency.setValueAtTime(baseFreq, now);
      over.type = 'sine';
      over.frequency.setValueAtTime(baseFreq * 2.0, now);

      const overMix = ctx.createGain();
      overMix.gain.setValueAtTime(0.22, now);

      trem.type = 'sine';
      trem.frequency.setValueAtTime(4.8, now);
      tremDepth.gain.setValueAtTime(0.16, now);

      gain.gain.setValueAtTime(0.84, now);
      trem.connect(tremDepth).connect(gain.gain);

      outGain.gain.setValueAtTime(0.0001, now);
      outGain.gain.linearRampToValueAtTime(peakGain * 1.05, now + 0.01);
      outGain.gain.exponentialRampToValueAtTime(0.0006, now + decaySec * 1.55);

      fund.connect(gain);
      over.connect(overMix).connect(gain);
      gain.connect(outGain).connect(ctx.destination);

      fund.start(now);
      over.start(now);
      trem.start(now);
      const stopAt = now + decaySec * 1.6;
      fund.stop(stopAt);
      over.stop(stopAt);
      trem.stop(stopAt);
      return;
    }

    // Default: Obsidian Slate crystalline glass-harp chime
    const fund = ctx.createOscillator();
    const fundGain = ctx.createGain();
    fund.type = 'sine';
    fund.frequency.setValueAtTime(baseFreq, now);
    fundGain.gain.setValueAtTime(0.0001, now);
    fundGain.gain.linearRampToValueAtTime(peakGain, now + 0.006);
    fundGain.gain.exponentialRampToValueAtTime(0.0008, now + decaySec);
    fund.connect(fundGain).connect(ctx.destination);
    fund.start(now);
    fund.stop(now + decaySec + 0.04);

    const over = ctx.createOscillator();
    const overGain = ctx.createGain();
    over.type = 'sine';
    over.frequency.setValueAtTime(baseFreq * (isAccent ? 2.5 : 2.0), now);
    overGain.gain.setValueAtTime(0.0001, now);
    overGain.gain.linearRampToValueAtTime(peakGain * (isAccent ? 0.34 : 0.27), now + 0.004);
    overGain.gain.exponentialRampToValueAtTime(0.0006, now + 0.18);
    over.connect(overGain).connect(ctx.destination);
    over.start(now);
    over.stop(now + 0.2);
  }

  /**
   * Plays a gentle 4-note preview arpeggio when previewing or equipping a theme.
   */
  public previewThemeChord(id?: SoundThemeId) {
    if (id && SOUND_THEMES[id]) {
      this._themeId = id;
    }
    const ctx = this.ensureContext();
    if (!ctx) return;
    const now = ctx.currentTime;
    const chord = this.profile.waveChord;
    chord.slice(1, 5).forEach((freq, idx) => {
      this.playThemedVoice(ctx, freq, now + idx * 0.058, 0.058, 0.56, idx === 3);
    });
  }

  /**
   * Starts or smoothly updates a very soft, filtered sine/triangle drawing hum
   * whose pitch rises smoothly as the lasso trail lengthens.
   */
  public updateDrawHum(lengthPx: number, comboMultiplier = 1) {
    const ctx = this.ensureContext();
    if (!ctx) return;
    const now = ctx.currentTime;
    const normLen = Math.max(0, Math.min(1, lengthPx / 420));
    const comboLift = Math.pow(2, (Math.min(5, Math.max(1, comboMultiplier)) - 1) * (1.2 / 12));
    const targetFreq = (this.profile.humBase + normLen * 215) * comboLift;
    const targetFilter = 340 + normLen * 620;
    const targetGain = 0.014 + normLen * 0.022;

    if (!this.humActive || !this.humOsc || !this.humGain || !this.humFilter) {
      try {
        const osc = ctx.createOscillator();
        const harmonic = ctx.createOscillator();
        const harmMix = ctx.createGain();
        const filter = ctx.createBiquadFilter();
        const gain = ctx.createGain();

        osc.type = 'sine';
        osc.frequency.setValueAtTime(targetFreq, now);

        harmonic.type = 'triangle';
        harmonic.frequency.setValueAtTime(targetFreq * 1.5, now);
        harmMix.gain.setValueAtTime(0.18, now);

        filter.type = 'lowpass';
        filter.frequency.setValueAtTime(targetFilter, now);
        filter.Q.setValueAtTime(1.2, now);

        gain.gain.setValueAtTime(0.0001, now);
        gain.gain.linearRampToValueAtTime(targetGain, now + 0.06);

        osc.connect(filter);
        harmonic.connect(harmMix).connect(filter);
        filter.connect(gain).connect(ctx.destination);

        osc.start(now);
        harmonic.start(now);

        this.humOsc = osc;
        this.humHarmonic = harmonic;
        this.humFilter = filter;
        this.humGain = gain;
        this.humActive = true;
      } catch {
        this.humActive = false;
      }
      return;
    }

    this.humOsc.frequency.setTargetAtTime(targetFreq, now, 0.045);
    this.humHarmonic?.frequency.setTargetAtTime(targetFreq * 1.5, now, 0.045);
    this.humFilter.frequency.setTargetAtTime(targetFilter, now, 0.055);
    this.humGain.gain.setTargetAtTime(targetGain, now, 0.05);
  }

  public stopDrawHum() {
    if (!this.humActive) return;
    this.humActive = false;
    const osc = this.humOsc;
    const harm = this.humHarmonic;
    const gain = this.humGain;
    this.humOsc = null;
    this.humHarmonic = null;
    this.humFilter = null;
    this.humGain = null;

    if (this.ctx && gain) {
      const now = this.ctx.currentTime;
      try {
        gain.gain.cancelScheduledValues(now);
        gain.gain.setValueAtTime(Math.max(0.0001, gain.gain.value), now);
        gain.gain.exponentialRampToValueAtTime(0.0001, now + 0.075);
      } catch {
        // ignore if already stopped
      }
      const stopAt = now + 0.09;
      try {
        osc?.stop(stopAt);
        harm?.stop(stopAt);
      } catch {
        // ignore
      }
    } else {
      try {
        osc?.stop();
        harm?.stop();
      } catch {
        // ignore
      }
    }
  }

  public suspend() {
    this.stopDrawHum();
    if (this.ctx && this.ctx.state === 'running') {
      this.ctx.suspend().catch(() => {});
    }
  }

  public resume() {
    if (!this._enabled) return;
    if (this.ctx && this.ctx.state === 'suspended') {
      this.ctx.resume().catch(() => {});
    }
  }

  /**
   * Themed musical chime for a single node pop using the active theme's scale & timbre.
   */
  public playNodePopChime(nodeIndex: number, comboMultiplier = 1, isGold = false, delaySec = 0) {
    const ctx = this.ensureContext();
    if (!ctx) return;

    const scale = this.profile.scale;
    const comboOffset = Math.min(4, Math.max(0, comboMultiplier - 1));
    const idx = Math.min(scale.length - 1, Math.max(0, comboOffset + nodeIndex));
    const baseFreq = scale[idx];
    const now = ctx.currentTime + Math.max(0, delaySec);
    this.playThemedVoice(ctx, baseFreq, now, isGold ? 0.11 : 0.088, isGold ? 0.48 : 0.34, isGold);
  }

  /**
   * Crisp, muted high-tech sonar tick when entering a hazard's near-miss warning ring.
   */
  public playNearMissTick(comboMultiplier = 1) {
    const ctx = this.ensureContext();
    if (!ctx) return;
    const now = ctx.currentTime;
    const lift = 1 + Math.min(4, Math.max(0, comboMultiplier - 1)) * 0.055;

    const osc = ctx.createOscillator();
    const filter = ctx.createBiquadFilter();
    const gain = ctx.createGain();

    osc.type = 'triangle';
    osc.frequency.setValueAtTime(1480 * lift, now);
    osc.frequency.exponentialRampToValueAtTime(1120 * lift, now + 0.048);

    filter.type = 'bandpass';
    filter.frequency.setValueAtTime(1600 * lift, now);
    filter.Q.setValueAtTime(3.2, now);

    gain.gain.setValueAtTime(0.0001, now);
    gain.gain.linearRampToValueAtTime(0.072, now + 0.004);
    gain.gain.exponentialRampToValueAtTime(0.0008, now + 0.075);

    osc.connect(filter).connect(gain).connect(ctx.destination);
    osc.start(now);
    osc.stop(now + 0.085);
  }

  /**
   * Subtle low-frequency thud + muted glass scatter when the lasso directly touches a hazard.
   */
  public playLassoShatterThud() {
    this.stopDrawHum();
    const ctx = this.ensureContext();
    if (!ctx) return;
    const now = ctx.currentTime;

    const sub = ctx.createOscillator();
    const subFilter = ctx.createBiquadFilter();
    const subGain = ctx.createGain();
    sub.type = 'triangle';
    sub.frequency.setValueAtTime(132, now);
    sub.frequency.exponentialRampToValueAtTime(42, now + 0.22);

    subFilter.type = 'lowpass';
    subFilter.frequency.setValueAtTime(240, now);

    subGain.gain.setValueAtTime(0.0001, now);
    subGain.gain.linearRampToValueAtTime(0.18, now + 0.008);
    subGain.gain.exponentialRampToValueAtTime(0.0008, now + 0.26);

    sub.connect(subFilter).connect(subGain).connect(ctx.destination);
    sub.start(now);
    sub.stop(now + 0.28);

    [980, 740].forEach((freq, i) => {
      const t = now + i * 0.018;
      const crack = ctx.createOscillator();
      const cg = ctx.createGain();
      crack.type = 'sine';
      crack.frequency.setValueAtTime(freq, t);
      crack.frequency.exponentialRampToValueAtTime(freq * 0.58, t + 0.065);
      cg.gain.setValueAtTime(0.025, t);
      cg.gain.exponentialRampToValueAtTime(0.0006, t + 0.07);
      crack.connect(cg).connect(ctx.destination);
      crack.start(t);
      crack.stop(t + 0.08);
    });
  }

  /**
   * Warm, calm resolution chord played when a 20-second wave completes and transitions.
   */
  public playWaveChord() {
    const ctx = this.ensureContext();
    if (!ctx) return;
    const now = ctx.currentTime;
    this.profile.waveChord.forEach((freq, idx) => {
      this.playThemedVoice(ctx, freq, now + idx * 0.045, idx === 0 ? 0.055 : 0.04, 0.95, idx === 4);
    });
  }

  /**
   * Soft, calm rhythmic tick when an armed Phase Node pulses during Pulse Wave.
   */
  public playPulseTick() {
    const ctx = this.ensureContext();
    if (!ctx) return;
    const now = ctx.currentTime;
    const osc = ctx.createOscillator();
    const filter = ctx.createBiquadFilter();
    const gain = ctx.createGain();
    osc.type = 'sine';
    osc.frequency.setValueAtTime(640, now);
    osc.frequency.exponentialRampToValueAtTime(420, now + 0.035);
    filter.type = 'bandpass';
    filter.frequency.setValueAtTime(720, now);
    filter.Q.setValueAtTime(2.5, now);
    gain.gain.setValueAtTime(0.0001, now);
    gain.gain.linearRampToValueAtTime(0.022, now + 0.004);
    gain.gain.exponentialRampToValueAtTime(0.0006, now + 0.045);
    osc.connect(filter).connect(gain).connect(ctx.destination);
    osc.start(now);
    osc.stop(now + 0.055);
  }

  /**
   * Luminous harmonic shimmer when Polarity Wave outer rings sync together.
   */
  public playSyncChime(syncLevel = 1) {
    const ctx = this.ensureContext();
    if (!ctx) return;
    const now = ctx.currentTime;
    const lift = Math.pow(2, (Math.min(5, Math.max(1, syncLevel)) - 1) * (2 / 12));
    this.profile.syncChord.forEach((freq, idx) => {
      this.playThemedVoice(ctx, freq * lift, now + idx * 0.028, 0.058, 0.44, idx === 2);
    });
  }

  /**
   * Shimmering high harmonic overtone when a Prism / Amplifier Orb amplifies a loop (2×).
   */
  public playPrismShimmer() {
    const ctx = this.ensureContext();
    if (!ctx) return;
    const now = ctx.currentTime;
    this.profile.prismChord.forEach((freq, idx) => {
      this.playThemedVoice(ctx, freq, now + idx * 0.024, idx < 2 ? 0.048 : 0.028, 0.52, true);
    });
  }

  /**
   * Twin warm resolving chord for a Figure-8 Dual Sync capture.
   */
  public playDualSyncChord() {
    const ctx = this.ensureContext();
    if (!ctx) return;
    const now = ctx.currentTime;
    this.profile.dualChord.forEach((freq, idx) => {
      this.playThemedVoice(ctx, freq, now + idx * 0.03, 0.056, 0.64, idx >= 3);
    });
  }

  public playTrailTick(stepIndex: number) {
    const ctx = this.ensureContext();
    if (!ctx) return;
    const scale = this.profile.scale;
    const freq = scale[stepIndex % scale.length] * 0.5;
    const now = ctx.currentTime;
    const osc = ctx.createOscillator();
    const gain = ctx.createGain();
    osc.type = this.profile.timbre === 'marimba' ? 'triangle' : 'sine';
    osc.frequency.setValueAtTime(freq, now);
    osc.frequency.exponentialRampToValueAtTime(freq * 1.02, now + 0.024);
    gain.gain.setValueAtTime(0.018, now);
    gain.gain.exponentialRampToValueAtTime(0.0006, now + 0.028);
    osc.connect(gain).connect(ctx.destination);
    osc.start(now);
    osc.stop(now + 0.032);
  }

  public playPopChime(combo: number, nodeCount: number, isChainPulse: boolean) {
    const count = isChainPulse ? Math.max(4, Math.min(6, nodeCount)) : Math.min(5, Math.max(1, nodeCount));
    for (let i = 0; i < count; i++) {
      this.playNodePopChime(i, Math.min(5, Math.max(1, combo)), isChainPulse && i === count - 1, i * 0.032);
    }
  }

  public playGrazeTick(combo: number) {
    this.playNearMissTick(combo);
  }

  public playFeverFanfare() {
    const ctx = this.ensureContext();
    if (!ctx) return;
    const now = ctx.currentTime;
    this.profile.fanfare.forEach((f, idx) => {
      this.playThemedVoice(ctx, f, now + idx * 0.052, 0.082, 0.42, true);
    });
  }

  public playEmptyLoop() {
    this.stopDrawHum();
    const ctx = this.ensureContext();
    if (!ctx) return;
    const now = ctx.currentTime;
    const osc = ctx.createOscillator();
    const gain = ctx.createGain();
    osc.type = 'triangle';
    osc.frequency.setValueAtTime(220, now);
    osc.frequency.exponentialRampToValueAtTime(140, now + 0.11);
    gain.gain.setValueAtTime(0.045, now);
    gain.gain.exponentialRampToValueAtTime(0.0008, now + 0.12);
    osc.connect(gain).connect(ctx.destination);
    osc.start(now);
    osc.stop(now + 0.14);
  }

  public playGameOverThud() {
    this.stopDrawHum();
    const ctx = this.ensureContext();
    if (!ctx) return;
    const now = ctx.currentTime;
    const osc = ctx.createOscillator();
    const filter = ctx.createBiquadFilter();
    const gain = ctx.createGain();
    osc.type = 'sawtooth';
    osc.frequency.setValueAtTime(118, now);
    osc.frequency.exponentialRampToValueAtTime(34, now + 0.36);
    filter.type = 'lowpass';
    filter.frequency.setValueAtTime(260, now);
    gain.gain.setValueAtTime(0.14, now);
    gain.gain.exponentialRampToValueAtTime(0.0008, now + 0.38);
    osc.connect(filter).connect(gain).connect(ctx.destination);
    osc.start(now);
    osc.stop(now + 0.4);
  }

  public playStartWhoosh() {
    const ctx = this.ensureContext();
    if (!ctx) return;
    const now = ctx.currentTime;

    const clickOsc = ctx.createOscillator();
    const clickGain = ctx.createGain();
    clickOsc.type = 'triangle';
    clickOsc.frequency.setValueAtTime(1650, now);
    clickOsc.frequency.exponentialRampToValueAtTime(720, now + 0.025);
    clickGain.gain.setValueAtTime(0.085, now);
    clickGain.gain.exponentialRampToValueAtTime(0.0008, now + 0.028);
    clickOsc.connect(clickGain).connect(ctx.destination);
    clickOsc.start(now);
    clickOsc.stop(now + 0.032);

    const sweepOsc = ctx.createOscillator();
    const sweepGain = ctx.createGain();
    sweepOsc.type = 'sine';
    sweepOsc.frequency.setValueAtTime(260, now);
    sweepOsc.frequency.exponentialRampToValueAtTime(880, now + 0.16);
    sweepGain.gain.setValueAtTime(0.015, now);
    sweepGain.gain.linearRampToValueAtTime(0.09, now + 0.045);
    sweepGain.gain.exponentialRampToValueAtTime(0.0008, now + 0.2);
    sweepOsc.connect(sweepGain).connect(ctx.destination);
    sweepOsc.start(now);
    sweepOsc.stop(now + 0.21);
  }
}

export const webSoundEngine = new WebSoundEngine();
