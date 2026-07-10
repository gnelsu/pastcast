package com.pastcast.weather.premium

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.weather.advisories.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class PremiumManager(private val context: Context) : PurchasesUpdatedListener {
    private val appContext = context.applicationContext
    private val premiumProductId = appContext.getString(R.string.premium_ad_free_subscription_id)
    private val prefs = appContext.getSharedPreferences("farmercast-premium", Context.MODE_PRIVATE)
    private var productDetails: ProductDetails? = null
    private var connecting = false

    private val _isPremium = MutableStateFlow(prefs.getBoolean(KEY_PREMIUM, false))
    val isPremium: StateFlow<Boolean> = _isPremium

    private val billingClient = BillingClient.newBuilder(appContext)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().enablePrepaidPlans().build())
        .enableAutoServiceReconnection()
        .build()

    fun refresh() {
        ensureConnected {
            queryProductDetails()
            queryPurchases()
        }
    }

    fun launchPremiumPurchase(activity: Activity, onMessage: (String, Boolean) -> Unit) {
        if (premiumProductId.isBlank() || premiumProductId.startsWith("YOUR_")) {
            onMessage("Add your premium subscription product ID in strings.xml.", true)
            return
        }
        ensureConnected {
            val details = productDetails
            if (details == null) {
                queryProductDetails {
                    val refreshedDetails = productDetails
                    if (refreshedDetails == null) {
                        onMessage("Premium subscription is not available from Play yet.", true)
                    } else {
                        launchPremiumPurchase(activity, onMessage)
                    }
                }
                onMessage("Preparing premium subscription. Try again in a moment.", false)
                return@ensureConnected
            }
            val offerToken = details.subscriptionOfferDetails?.firstOrNull()?.offerToken
            if (offerToken.isNullOrBlank()) {
                onMessage("Premium subscription is not available from Play yet.", true)
                return@ensureConnected
            }
            val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
                .setProductDetails(details)
                .setOfferToken(offerToken)
                .build()
            val flowParams = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(listOf(productParams))
                .build()
            val result = billingClient.launchBillingFlow(activity, flowParams)
            if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                onMessage(result.debugMessage.ifBlank { "Unable to open Play purchase flow." }, true)
            }
        }
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        if (result.responseCode == BillingClient.BillingResponseCode.OK && purchases != null) {
            handlePurchases(purchases)
        } else if (result.responseCode != BillingClient.BillingResponseCode.USER_CANCELED) {
            queryPurchases()
        }
    }

    private fun ensureConnected(onConnected: () -> Unit) {
        if (billingClient.isReady) {
            onConnected()
            return
        }
        if (connecting) return
        connecting = true
        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                connecting = false
                if (result.responseCode == BillingClient.BillingResponseCode.OK) onConnected()
            }

            override fun onBillingServiceDisconnected() {
                connecting = false
            }
        })
    }

    private fun queryProductDetails(onDone: (() -> Unit)? = null) {
        val product = QueryProductDetailsParams.Product.newBuilder()
            .setProductId(premiumProductId)
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(listOf(product))
            .build()
        billingClient.queryProductDetailsAsync(params) { result, response ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                productDetails = response.productDetailsList.firstOrNull()
            }
            onDone?.invoke()
        }
    }

    private fun queryPurchases() {
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        billingClient.queryPurchasesAsync(params) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                handlePurchases(purchases)
            }
        }
    }

    private fun handlePurchases(purchases: List<Purchase>) {
        val activePurchase = purchases.firstOrNull { purchase ->
            premiumProductId in purchase.products && purchase.purchaseState == Purchase.PurchaseState.PURCHASED
        }
        setPremium(activePurchase != null)
        activePurchase?.takeIf { !it.isAcknowledged }?.let { purchase ->
            val params = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(purchase.purchaseToken)
                .build()
            billingClient.acknowledgePurchase(params) { queryPurchases() }
        }
    }

    private fun setPremium(value: Boolean) {
        prefs.edit().putBoolean(KEY_PREMIUM, value).apply()
        _isPremium.value = value
    }

    private companion object {
        const val KEY_PREMIUM = "premium_ad_free"
    }
}
