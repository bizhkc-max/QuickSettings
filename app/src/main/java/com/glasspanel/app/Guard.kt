package com.glasspanel.app

import android.content.Context

/**
 * Keeps Glass Panel out of banking and payment apps.
 * When one of these is in the foreground the edge handle is removed and any open panel is closed.
 */
object Guard {
    private val DEFAULTS = setOf(
        // India: UPI and wallets
        "com.google.android.apps.nbu.paisa.user", "com.phonepe.app", "net.one97.paytm", "in.org.npci.upiapp",
        "com.dreamplug.androidapp", "com.mobikwik_new", "com.freecharge.android", "com.amazon.mShop.android.shopping",
        "in.amazon.mShop.android.shopping", "com.myairtelapp", "com.jio.myjio",
        // India: banks
        "com.snapwork.hdfc", "com.csam.icici.bank.imobile", "com.sbi.lotusintouch", "com.sbi.SBIFreedomPlus",
        "com.axis.mobile", "com.msf.kbank.mobile", "com.infrasofttech.centralbankofindia", "com.pnb.onestop",
        "com.bankofbaroda.mconnect", "com.fedmobile", "com.idfcfirstbank.optimus", "com.indusind.indusmobile",
        "com.yesbank.yesmobile", "com.canarabank.mobility", "com.unionbankofindia.mobilebanking",
        "com.sc.mobilebanking",
        // Global wallets, cards and transfers
        "com.google.android.apps.walletnfcrel", "com.samsung.android.spay", "com.samsung.android.samsungpay.gear",
        "com.paypal.android.p2pmobile", "com.venmo", "com.squareup.cash", "com.transferwise.android",
        "com.revolut.revolut", "com.monzo.android", "com.chase.sig.android", "com.wf.wellsfargomobile",
        "com.infonow.bofa", "com.citi.citimobile", "com.usaa.mobile.android.usaa", "com.coinbase.android",
        "com.binance.dev", "com.robinhood.android", "com.zerodha.kite3", "com.zerodha.coin", "com.nextbillion.groww",
        "in.upstox.app"
    )

    private val TOKENS = listOf(
        "bank", "upi", "paytm", "phonepe", "paisa", "bhim", "wallet", "paypal", "razorpay", "payzapp", "imobile",
        "yono", "mobikwik", "freecharge", "netbanking", "gpay", "spay", ".pay.", ".payment", "payments",
        "fintech", "creditcard", "mutualfund", "trading", "brokerage", "coinbase", "binance"
    )

    private fun sp(c: Context) = c.getSharedPreferences("gp", Context.MODE_PRIVATE)

    fun isPaused(c: Context) = sp(c).getBoolean("paused", false)
    fun setPaused(c: Context, v: Boolean) { sp(c).edit().putBoolean("paused", v).apply() }

    fun flag(c: Context, k: String, def: Boolean) = sp(c).getBoolean(k, def)
    fun setFlag(c: Context, k: String, v: Boolean) { sp(c).edit().putBoolean(k, v).apply() }

    fun diag(c: Context, line: String) {
        val old = sp(c).getString("diag", "") ?: ""
        val t = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
        val all = (old.split("\n").filter { it.isNotBlank() } + "$t $line").takeLast(8)
        sp(c).edit().putString("diag", all.joinToString("\n")).apply()
    }
    fun getDiag(c: Context): String = sp(c).getString("diag", "") ?: ""

    fun extra(c: Context): String = sp(c).getString("extra", "") ?: ""
    fun setExtra(c: Context, v: String) { sp(c).edit().putString("extra", v).apply() }

    fun isFinance(c: Context, pkg: String?): Boolean {
        if (pkg.isNullOrEmpty()) return false
        val p = pkg.lowercase()
        if (p in DEFAULTS) return true
        val mine = extra(c).split('\n', ',', ';', ' ').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        if (p in mine) return true
        return TOKENS.any { p.contains(it) }
    }
}
