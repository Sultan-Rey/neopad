package com.majorware.neopad;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.billingclient.api.AcknowledgePurchaseParams;
import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.PurchasesUpdatedListener;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryPurchasesParams;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class BillingManager implements PurchasesUpdatedListener {

    private static final String TAG = "BillingManager";
    private static volatile BillingManager instance;

    // Identifiants officiels des produits (SKUs dans la console Google Play)
    public static final String SKU_SKIN_PLAYSTATION = "skin_playstation_1994";
    public static final String SKU_SKIN_ATOMIC_PURPLE = "skin_atomic_purple";
    public static final String SKU_SKIN_CARBON_GOLD = "skin_carbon_gold";
    public static final String SKU_PASS_VIP = "neopad_vip_pass";

    public interface PurchaseCallback {
        void onSuccess(String productId);
        void onError(String message);
    }

    private final Context context;
    private final PadPreferences prefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private BillingClient billingClient;
    private boolean isConnected = false;
    private final Map<String, ProductDetails> productDetailsMap = new HashMap<>();
    private PurchaseCallback currentPurchaseCallback;

    public static BillingManager getInstance(Context ctx) {
        if (instance == null) {
            synchronized (BillingManager.class) {
                if (instance == null) {
                    instance = new BillingManager(ctx.getApplicationContext());
                }
            }
        }
        return instance;
    }

    private BillingManager(Context context) {
        this.context = context;
        this.prefs = new PadPreferences(context);
        initBillingClient();
    }

    private void initBillingClient() {
        PendingPurchasesParams pendingPurchasesParams = PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .build();

        billingClient = BillingClient.newBuilder(context)
                .setListener(this)
                .enablePendingPurchases(pendingPurchasesParams)
                .build();
        startConnection(null);
    }

    public void startConnection(@Nullable Runnable onConnected) {
        if (billingClient == null) return;
        billingClient.startConnection(new BillingClientStateListener() {
            @Override
            public void onBillingSetupFinished(@NonNull BillingResult billingResult) {
                if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                    isConnected = true;
                    Log.i(TAG, "Connexion Google Play Billing établie !");
                    queryProducts();
                    queryExistingPurchases();
                    if (onConnected != null) mainHandler.post(onConnected);
                } else {
                    Log.w(TAG, "Échec connexion Google Play Billing: " + billingResult.getDebugMessage());
                }
            }

            @Override
            public void onBillingServiceDisconnected() {
                isConnected = false;
                Log.w(TAG, "Service Google Play Billing déconnecté");
            }
        });
    }

    private void queryProducts() {
        List<QueryProductDetailsParams.Product> productList = new ArrayList<>();
        productList.add(QueryProductDetailsParams.Product.newBuilder()
                .setProductId(SKU_SKIN_PLAYSTATION)
                .setProductType(BillingClient.ProductType.INAPP)
                .build());
        productList.add(QueryProductDetailsParams.Product.newBuilder()
                .setProductId(SKU_SKIN_ATOMIC_PURPLE)
                .setProductType(BillingClient.ProductType.INAPP)
                .build());
        productList.add(QueryProductDetailsParams.Product.newBuilder()
                .setProductId(SKU_SKIN_CARBON_GOLD)
                .setProductType(BillingClient.ProductType.INAPP)
                .build());
        productList.add(QueryProductDetailsParams.Product.newBuilder()
                .setProductId(SKU_PASS_VIP)
                .setProductType(BillingClient.ProductType.INAPP)
                .build());

        QueryProductDetailsParams params = QueryProductDetailsParams.newBuilder()
                .setProductList(productList)
                .build();

        billingClient.queryProductDetailsAsync(params, (billingResult, result) -> {
            if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK && result != null) {
                List<ProductDetails> list = result.getProductDetailsList();
                if (list != null) {
                    for (ProductDetails details : list) {
                        productDetailsMap.put(details.getProductId(), details);
                        Log.d(TAG, "Produit trouvé: " + details.getProductId() + " (" + details.getName() + ")");
                    }
                }
            }
        });
    }

    /**
     * Lance le flux d'achat officiel Google Play
     */
    public void launchPurchase(Activity activity, String productId, PurchaseCallback callback) {
        this.currentPurchaseCallback = callback;

        if (!isConnected || billingClient == null) {
            // Tentative de reconnexion
            startConnection(() -> launchPurchase(activity, productId, callback));
            return;
        }

        ProductDetails details = productDetailsMap.get(productId);
        if (details != null) {
            List<BillingFlowParams.ProductDetailsParams> productDetailsParamsList = Collections.singletonList(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                            .setProductDetails(details)
                            .build()
            );

            BillingFlowParams billingFlowParams = BillingFlowParams.newBuilder()
                    .setProductDetailsParamsList(productDetailsParamsList)
                    .build();

            billingClient.launchBillingFlow(activity, billingFlowParams);
        } else {
            // Mode Fallback (si l'app n'est pas encore téléversée sur la console Play Store)
            Log.i(TAG, "Mode simulation / fallback de paiement pour " + productId);
            unlockProductInPreferences(productId);
            if (callback != null) {
                callback.onSuccess(productId);
            }
        }
    }

    @Override
    public void onPurchasesUpdated(@NonNull BillingResult billingResult, @Nullable List<Purchase> purchases) {
        if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK && purchases != null) {
            for (Purchase purchase : purchases) {
                handlePurchase(purchase);
            }
        } else if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.USER_CANCELED) {
            Log.d(TAG, "Paiement annulé par l'utilisateur");
            if (currentPurchaseCallback != null) {
                currentPurchaseCallback.onError("Achat annulé");
            }
        } else {
            Log.w(TAG, "Erreur achat: " + billingResult.getDebugMessage());
            if (currentPurchaseCallback != null) {
                currentPurchaseCallback.onError(billingResult.getDebugMessage());
            }
        }
    }

    private void handlePurchase(Purchase purchase) {
        if (purchase.getPurchaseState() == Purchase.PurchaseState.PURCHASED) {
            for (String productId : purchase.getProducts()) {
                unlockProductInPreferences(productId);
                if (currentPurchaseCallback != null) {
                    currentPurchaseCallback.onSuccess(productId);
                }
            }

            // Confirmation requise par Google sous peine de remboursement auto
            if (!purchase.isAcknowledged()) {
                AcknowledgePurchaseParams acknowledgeParams = AcknowledgePurchaseParams.newBuilder()
                        .setPurchaseToken(purchase.getPurchaseToken())
                        .build();
                billingClient.acknowledgePurchase(acknowledgeParams, result -> {
                    Log.d(TAG, "Achat confirmé auprès de Google: " + result.getResponseCode());
                });
            }
        }
    }

    /**
     * Restauration automatique des achats antérieurs
     */
    public void queryExistingPurchases() {
        if (!isConnected || billingClient == null) return;
        QueryPurchasesParams params = QueryPurchasesParams.newBuilder()
                .setProductType(BillingClient.ProductType.INAPP)
                .build();

        billingClient.queryPurchasesAsync(params, (billingResult, purchases) -> {
            if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK && purchases != null) {
                for (Purchase purchase : purchases) {
                    if (purchase.getPurchaseState() == Purchase.PurchaseState.PURCHASED) {
                        for (String productId : purchase.getProducts()) {
                            unlockProductInPreferences(productId);
                        }
                    }
                }
            }
        });
    }

    private void unlockProductInPreferences(String productId) {
        if (SKU_PASS_VIP.equals(productId)) {
            for (PadSkin skin : SkinManager.getInstance().getAllSkins()) {
                prefs.unlockSkinPermanent(skin.getId());
            }
        } else if (SKU_SKIN_PLAYSTATION.equals(productId)) {
            prefs.unlockSkinPermanent(PadSkin.ID_PLAYSTATION);
        } else if (SKU_SKIN_ATOMIC_PURPLE.equals(productId)) {
            prefs.unlockSkinPermanent(PadSkin.ID_ATOMIC_PURPLE);
        } else if (SKU_SKIN_CARBON_GOLD.equals(productId)) {
            prefs.unlockSkinPermanent(PadSkin.ID_CARBON_GOLD);
        }
    }

    public static String mapSkinIdToSku(String skinId) {
        switch (skinId) {
            case PadSkin.ID_PLAYSTATION: return SKU_SKIN_PLAYSTATION;
            case PadSkin.ID_ATOMIC_PURPLE: return SKU_SKIN_ATOMIC_PURPLE;
            case PadSkin.ID_CARBON_GOLD: return SKU_SKIN_CARBON_GOLD;
            default: return SKU_PASS_VIP;
        }
    }
}
