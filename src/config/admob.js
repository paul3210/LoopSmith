export const IS_PRODUCTION = false;

/**
 * Google's official Android Demo Ad Unit IDs.
 * Active while IS_PRODUCTION is false (safe for 14-day Play Store closed testing).
 */
export const DEMO_IDS = {
  INTERSTITIAL: 'ca-app-pub-3940256099942544/1033173712',
  REWARDED: 'ca-app-pub-3940256099942544/5224354917',
  BANNER: 'ca-app-pub-3940256099942544/9214589741',
};

/**
 * Production LoopSmith AdMob Ad Unit ID placeholders.
 * Paste your real Ad Unit IDs below and flip IS_PRODUCTION = true
 * only after Google Play Store Production approval.
 */
export const PROD_IDS = {
  INTERSTITIAL: 'ca-app-pub-XXXXXXXXXXXXXXXX/XXXXXXXXXX',
  REWARDED: 'ca-app-pub-XXXXXXXXXXXXXXXX/XXXXXXXXXX',
  BANNER: 'ca-app-pub-XXXXXXXXXXXXXXXX/XXXXXXXXXX',
};

/** Active Ad Unit IDs selected automatically by IS_PRODUCTION. */
export const AD_UNITS = IS_PRODUCTION ? PROD_IDS : DEMO_IDS;
