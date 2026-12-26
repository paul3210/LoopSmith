import { Capacitor, type PluginListenerHandle } from '@capacitor/core';
import {
  AdMob,
  InterstitialAdPluginEvents,
  RewardAdPluginEvents,
} from '@capacitor-community/admob';
import { AD_UNITS, IS_PRODUCTION } from '../config/admob.js';

let initPromise: Promise<boolean> | null = null;
let preparedInterstitialId: string | null = null;
let interstitialLoadPromise: Promise<boolean> | null = null;
let preparedRewardedId: string | null = null;
let rewardedLoadPromise: Promise<boolean> | null = null;

export interface AndroidAdMobBridge {
  showRewardedAd?: (placement?: string) => boolean | Promise<boolean>;
  showInterstitialAd?: () => boolean | Promise<boolean>;
  isReady?: () => boolean;
}

function getAndroidAdMobBridge(): AndroidAdMobBridge | null {
  if (typeof window === 'undefined') return null;
  const w = window as unknown as { AndroidAdMob?: AndroidAdMobBridge };
  return w.AndroidAdMob && typeof w.AndroidAdMob === 'object' ? w.AndroidAdMob : null;
}

export function isNativePlatform(): boolean {
  try {
    return Capacitor.isNativePlatform() || Boolean(getAndroidAdMobBridge());
  } catch {
    return false;
  }
}

export function hasAndroidBridge(): boolean {
  return Boolean(getAndroidAdMobBridge());
}

export async function initializeNativeAdMob(): Promise<boolean> {
  if (!Capacitor.isNativePlatform()) return Boolean(getAndroidAdMobBridge());
  if (!initPromise) {
    initPromise = AdMob.initialize({
      initializeForTesting: !IS_PRODUCTION,
    })
      .then(() => true)
      .catch(() => {
        initPromise = null;
        return false;
      });
  }
  return initPromise;
}

export async function preloadNativeInterstitial(): Promise<boolean> {
  if (!isNativePlatform()) return false;
  if (preparedInterstitialId !== null) return true;
  if (!interstitialLoadPromise) {
    interstitialLoadPromise = (async () => {
      const ready = await initializeNativeAdMob();
      if (!ready) return false;
      try {
        const info = await AdMob.prepareInterstitial({
          adId: AD_UNITS.INTERSTITIAL,
          isTesting: !IS_PRODUCTION,
          immersiveMode: true,
        });
        preparedInterstitialId = info?.adUnitId || AD_UNITS.INTERSTITIAL;
        return true;
      } catch {
        preparedInterstitialId = null;
        return false;
      } finally {
        interstitialLoadPromise = null;
      }
    })();
  }
  return interstitialLoadPromise;
}

export async function showNativeInterstitial(): Promise<boolean> {
  const bridge = getAndroidAdMobBridge();
  if (bridge && typeof bridge.showInterstitialAd === 'function') {
    try {
      const res = await bridge.showInterstitialAd();
      return res !== false;
    } catch {
      return false;
    }
  }
  if (!Capacitor.isNativePlatform()) return false;
  if (preparedInterstitialId === null) {
    const loaded = await preloadNativeInterstitial();
    if (!loaded || preparedInterstitialId === null) return false;
  }

  const adId = preparedInterstitialId;
  preparedInterstitialId = null;

  return new Promise<boolean>((resolve) => {
    let settled = false;
    let handles: PluginListenerHandle[] = [];

    const finish = (shown: boolean) => {
      if (settled) return;
      settled = true;
      for (const handle of handles) {
        void handle.remove();
      }
      handles = [];
      void preloadNativeInterstitial();
      resolve(shown);
    };

    void (async () => {
      try {
        handles = await Promise.all([
          AdMob.addListener(InterstitialAdPluginEvents.Dismissed, () => finish(true)),
          AdMob.addListener(InterstitialAdPluginEvents.FailedToShow, () => finish(false)),
        ]);
        await AdMob.showInterstitial({ adId });
      } catch {
        finish(false);
      }
    })();
  });
}

export async function preloadNativeRewarded(): Promise<boolean> {
  if (!isNativePlatform()) return false;
  if (preparedRewardedId !== null) return true;
  if (!rewardedLoadPromise) {
    rewardedLoadPromise = (async () => {
      const ready = await initializeNativeAdMob();
      if (!ready) return false;
      try {
        const info = await AdMob.prepareRewardVideoAd({
          adId: AD_UNITS.REWARDED,
          isTesting: !IS_PRODUCTION,
          immersiveMode: true,
        });
        preparedRewardedId = info?.adUnitId || AD_UNITS.REWARDED;
        return true;
      } catch {
        preparedRewardedId = null;
        return false;
      } finally {
        rewardedLoadPromise = null;
      }
    })();
  }
  return rewardedLoadPromise;
}

export async function showNativeRewarded(placement?: string): Promise<{ rewarded: boolean; failed: boolean }> {
  const bridge = getAndroidAdMobBridge();
  if (bridge && typeof bridge.showRewardedAd === 'function') {
    try {
      const res = await bridge.showRewardedAd(placement);
      return { rewarded: Boolean(res), failed: !res };
    } catch {
      return { rewarded: false, failed: true };
    }
  }
  if (!Capacitor.isNativePlatform()) return { rewarded: false, failed: true };
  if (preparedRewardedId === null) {
    const loaded = await preloadNativeRewarded();
    if (!loaded || preparedRewardedId === null) {
      return { rewarded: false, failed: true };
    }
  }

  const adId = preparedRewardedId;
  preparedRewardedId = null;

  return new Promise<{ rewarded: boolean; failed: boolean }>((resolve) => {
    let settled = false;
    let earned = false;
    let handles: PluginListenerHandle[] = [];

    const finish = (result: { rewarded: boolean; failed: boolean }) => {
      if (settled) return;
      settled = true;
      for (const handle of handles) {
        void handle.remove();
      }
      handles = [];
      void preloadNativeRewarded();
      resolve(result);
    };

    void (async () => {
      try {
        handles = await Promise.all([
          AdMob.addListener(RewardAdPluginEvents.Rewarded, () => {
            earned = true;
          }),
          AdMob.addListener(RewardAdPluginEvents.Dismissed, () => {
            finish({ rewarded: earned, failed: false });
          }),
          AdMob.addListener(RewardAdPluginEvents.FailedToShow, () => {
            finish({ rewarded: false, failed: true });
          }),
        ]);
        await AdMob.showRewardVideoAd({ adId });
      } catch {
        finish({ rewarded: earned, failed: !earned });
      }
    })();
  });
}

export async function initializeAndPreloadNativeAds(): Promise<{
  interstitialReady: boolean;
  rewardedReady: boolean;
}> {
  if (!isNativePlatform()) {
    return { interstitialReady: false, rewardedReady: false };
  }
  const initialized = await initializeNativeAdMob();
  if (!initialized) {
    return { interstitialReady: false, rewardedReady: false };
  }
  const [interstitialReady, rewardedReady] = await Promise.all([
    preloadNativeInterstitial(),
    preloadNativeRewarded(),
  ]);
  return { interstitialReady, rewardedReady };
}
