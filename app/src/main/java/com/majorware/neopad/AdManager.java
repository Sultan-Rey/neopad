package com.majorware.neopad;

import android.app.Activity;
import android.content.Context;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.google.android.gms.ads.AdError;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdSize;
import com.google.android.gms.ads.AdView;
import com.google.android.gms.ads.FullScreenContentCallback;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.interstitial.InterstitialAd;
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback;
import com.google.android.gms.ads.rewarded.RewardedAd;
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback;

public class AdManager {

    private static final String TAG = "AdManager";
    private static volatile AdManager instance;

    // ID de Test officiels fournis par Google pour AdMob
    public static final String TEST_BANNER_ID = "ca-app-pub-3940256099942544/6300978111";
    public static final String TEST_INTERSTITIAL_ID = "ca-app-pub-3940256099942544/1033173712";
    public static final String TEST_REWARDED_ID = "ca-app-pub-3940256099942544/5224354917";

    public interface RewardCallback {
        void onRewardEarned();
        void onAdFailedToLoadOrShow(String reason);
    }

    private boolean isInitialized = false;
    private InterstitialAd interstitialAd;
    private RewardedAd rewardedAd;
    private boolean isLoadingRewarded = false;
    private boolean isLoadingInterstitial = false;

    public static AdManager getInstance() {
        if (instance == null) {
            synchronized (AdManager.class) {
                if (instance == null) {
                    instance = new AdManager();
                }
            }
        }
        return instance;
    }

    private AdManager() {}

    /**
     * Initialise le SDK AdMob au démarrage
     */
    public void initialize(Context context) {
        if (isInitialized) return;
        MobileAds.initialize(context.getApplicationContext(), initializationStatus -> {
            isInitialized = true;
            Log.i(TAG, "Google AdMob initialisé avec succès");
            // Préchargement en arrière-plan
            loadInterstitial(context.getApplicationContext());
            loadRewardedAd(context.getApplicationContext());
        });
    }

    /**
     * Charge une bannière publicitaire dans un conteneur
     */
    public void attachBanner(Activity activity, FrameLayout adContainer, PadPreferences prefs) {
        if (activity == null || adContainer == null) return;
        if (isAdFree(prefs)) {
            adContainer.setVisibility(View.GONE);
            return;
        }

        adContainer.removeAllViews();
        AdView adView = new AdView(activity);
        adView.setAdUnitId(TEST_BANNER_ID);
        adView.setAdSize(AdSize.BANNER);

        adContainer.addView(adView);
        adContainer.setVisibility(View.VISIBLE);

        AdRequest adRequest = new AdRequest.Builder().build();
        adView.loadAd(adRequest);
    }

    /**
     * Précharge un Interstitiel (transition de fin de jeu)
     */
    public void loadInterstitial(Context context) {
        if (isLoadingInterstitial || interstitialAd != null) return;
        isLoadingInterstitial = true;

        AdRequest adRequest = new AdRequest.Builder().build();
        InterstitialAd.load(context, TEST_INTERSTITIAL_ID, adRequest, new InterstitialAdLoadCallback() {
            @Override
            public void onAdLoaded(@NonNull InterstitialAd ad) {
                interstitialAd = ad;
                isLoadingInterstitial = false;
                Log.d(TAG, "Interstitiel AdMob chargé");
            }

            @Override
            public void onAdFailedToLoad(@NonNull LoadAdError loadAdError) {
                interstitialAd = null;
                isLoadingInterstitial = false;
                Log.w(TAG, "Échec chargement Interstitiel: " + loadAdError.getMessage());
            }
        });
    }

    /**
     * Affiche l'interstitiel au moment de quitter la partie
     */
    public void showInterstitialIfReady(Activity activity, PadPreferences prefs, Runnable onComplete) {
        if (isAdFree(prefs) || interstitialAd == null || activity == null) {
            if (onComplete != null) onComplete.run();
            return;
        }

        interstitialAd.setFullScreenContentCallback(new FullScreenContentCallback() {
            @Override
            public void onAdDismissedFullScreenContent() {
                interstitialAd = null;
                loadInterstitial(activity.getApplicationContext());
                if (onComplete != null) onComplete.run();
            }

            @Override
            public void onAdFailedToShowFullScreenContent(@NonNull AdError adError) {
                interstitialAd = null;
                loadInterstitial(activity.getApplicationContext());
                if (onComplete != null) onComplete.run();
            }
        });

        interstitialAd.show(activity);
    }

    /**
     * Précharge une vidéo récompensée
     */
    public void loadRewardedAd(Context context) {
        if (isLoadingRewarded || rewardedAd != null) return;
        isLoadingRewarded = true;

        AdRequest adRequest = new AdRequest.Builder().build();
        RewardedAd.load(context, TEST_REWARDED_ID, adRequest, new RewardedAdLoadCallback() {
            @Override
            public void onAdLoaded(@NonNull RewardedAd ad) {
                rewardedAd = ad;
                isLoadingRewarded = false;
                Log.d(TAG, "Vidéo récompensée AdMob chargée");
            }

            @Override
            public void onAdFailedToLoad(@NonNull LoadAdError loadAdError) {
                rewardedAd = null;
                isLoadingRewarded = false;
                Log.w(TAG, "Échec chargement Rewarded: " + loadAdError.getMessage());
            }
        });
    }

    /**
     * Affiche une vidéo récompensée pour débloquer un skin
     */
    public void showRewardedAd(Activity activity, RewardCallback callback) {
        if (activity == null) return;

        if (rewardedAd != null) {
            final boolean[] rewardEarned = {false};

            rewardedAd.setFullScreenContentCallback(new FullScreenContentCallback() {
                @Override
                public void onAdDismissedFullScreenContent() {
                    rewardedAd = null;
                    loadRewardedAd(activity.getApplicationContext());
                    if (rewardEarned[0] && callback != null) {
                        callback.onRewardEarned();
                    }
                }

                @Override
                public void onAdFailedToShowFullScreenContent(@NonNull AdError adError) {
                    rewardedAd = null;
                    loadRewardedAd(activity.getApplicationContext());
                    if (callback != null) {
                        callback.onAdFailedToLoadOrShow(adError.getMessage());
                    }
                }
            });

            rewardedAd.show(activity, rewardItem -> {
                rewardEarned[0] = true;
            });
        } else {
            // Si l'annonce n'est pas encore prête, on tente de la recharger et on informe
            loadRewardedAd(activity.getApplicationContext());
            if (callback != null) {
                callback.onAdFailedToLoadOrShow("La pub vidéo se prépare. Veuillez réessayer dans quelques secondes.");
            }
        }
    }

    public boolean isAdFree(PadPreferences prefs) {
        // Si le joueur a acheté le VIP pass, toutes les bannières et interstitiels sont désactivés
        return prefs != null && prefs.isSkinUnlocked(PadSkin.ID_CARBON_GOLD) && prefs.isSkinUnlocked(PadSkin.ID_PLAYSTATION);
    }
}
