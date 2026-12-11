package gg.realityrp.mod.hud;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

public final class HudState {

    private static final long TAB_HOLD_DURATION_MS = 5_000L;

    private volatile boolean serverSynced = false;
    private volatile long walletCents = 0L;
    private volatile long bankCents = 0L;
    private volatile String currencySymbol = "$";
    private volatile float healthPercent = 100.0f;
    private volatile float hungerPercent = 100.0f;
    private volatile float thirstPercent = 100.0f;

    // Smooth animation state (render thread)
    private double animatedWallet = 0.0;
    private double animatedBank = 0.0;
    private float animatedHealthPct = 100.0f;
    private float animatedHungerPct = 100.0f;
    private float animatedThirstPct = 100.0f;
    private boolean initializedAnimation = false;

    private long walletDeltaCents = 0L;
    private long walletDeltaExpiresMs = 0L;
    private long bankDeltaCents = 0L;
    private long bankDeltaExpiresMs = 0L;

    // 5-second TAB reveal animation state
    private volatile long tabRevealExpiresMs = 0L;
    private float hotbarAnim = 0.0f;
    private float economyAnim = 1.0f;
    private float xpBarAnim = 1.0f;
    private float chatAnim = 0.0f;
    private float animatedXpProgress = 0.0f;
    private boolean initializedXpAnim = false;
    private float lastFrameDt = 0.016f;
    private long lastFrameNanos = System.nanoTime();

    public synchronized void applyServerSync(
            long walletCents,
            long bankCents,
            String currencySymbol,
            float healthPercent,
            float hungerPercent,
            float thirstPercent
    ) {
        long now = System.currentTimeMillis();
        if (this.serverSynced) {
            long wDiff = walletCents - this.walletCents;
            if (wDiff != 0L) {
                this.walletDeltaCents = wDiff;
                this.walletDeltaExpiresMs = now + 2200L;
            }
            long bDiff = bankCents - this.bankCents;
            if (bDiff != 0L) {
                this.bankDeltaCents = bDiff;
                this.bankDeltaExpiresMs = now + 2200L;
            }
        } else {
            this.animatedWallet = walletCents;
            this.animatedBank = bankCents;
            this.animatedHealthPct = healthPercent;
            this.animatedHungerPct = hungerPercent;
            this.animatedThirstPct = thirstPercent;
            this.initializedAnimation = true;
        }

        this.walletCents = Math.max(0L, walletCents);
        this.bankCents = Math.max(0L, bankCents);
        if (currencySymbol != null && !currencySymbol.isBlank()) {
            this.currencySymbol = currencySymbol;
        }
        this.healthPercent = Math.max(0.0f, Math.min(100.0f, healthPercent));
        this.hungerPercent = Math.max(0.0f, Math.min(100.0f, hungerPercent));
        this.thirstPercent = Math.max(0.0f, Math.min(100.0f, thirstPercent));
        this.serverSynced = true;
    }

    public synchronized void resetServerSync() {
        this.serverSynced = false;
        this.walletCents = 0L;
        this.bankCents = 0L;
        this.healthPercent = 100.0f;
        this.hungerPercent = 100.0f;
        this.thirstPercent = 100.0f;
        this.walletDeltaCents = 0L;
        this.bankDeltaCents = 0L;
        this.tabRevealExpiresMs = 0L;
        this.hotbarAnim = 0.0f;
        this.economyAnim = 0.0f;
        this.xpBarAnim = 1.0f;
        this.chatAnim = 0.0f;
        this.animatedXpProgress = 0.0f;
        this.initializedXpAnim = false;
        this.initializedAnimation = false;
    }

    public void notifyTabPressed() {
        this.tabRevealExpiresMs = System.currentTimeMillis() + TAB_HOLD_DURATION_MS;
    }

    public boolean isTabWindowActive() {
        return System.currentTimeMillis() < tabRevealExpiresMs;
    }

    public boolean isServerSynced() {
        return serverSynced;
    }

    public synchronized void tickAnimations(
            boolean previewMode,
            boolean hotbarTabOnly,
            boolean economyTabOnly,
            boolean xpBarTabOnly,
            boolean chatShouldShow,
            boolean tabDown
    ) {
        long nowNanos = System.nanoTime();
        float dt = Math.min(0.05f, Math.max(0.001f, (nowNanos - lastFrameNanos) / 1_000_000_000.0f));
        lastFrameNanos = nowNanos;
        lastFrameDt = dt;

        if (tabDown) {
            notifyTabPressed();
        }
        boolean tabWindow = isTabWindowActive();

        float targetHotbar = previewMode ? 1.0f : ((!hotbarTabOnly || tabWindow) ? 1.0f : 0.0f);
        float targetEconomy = previewMode ? 1.0f : ((!economyTabOnly || tabWindow) ? 1.0f : 0.0f);
        float targetXpBar = previewMode ? 1.0f : ((!xpBarTabOnly || tabWindow) ? 1.0f : 0.0f);
        float targetChat = (previewMode || chatShouldShow) ? 1.0f : 0.0f;

        hotbarAnim = moveTowards(hotbarAnim, targetHotbar, dt * (targetHotbar > hotbarAnim ? 4.4f : 3.2f));
        economyAnim = moveTowards(economyAnim, targetEconomy, dt * (targetEconomy > economyAnim ? 4.2f : 3.0f));
        xpBarAnim = moveTowards(xpBarAnim, targetXpBar, dt * (targetXpBar > xpBarAnim ? 4.4f : 3.2f));
        chatAnim = moveTowards(chatAnim, targetChat, dt * (targetChat > chatAnim ? 5.2f : 3.4f));

        double targetWallet = previewMode && !serverSynced ? 1_250_000.0 : walletCents;
        double targetBank = previewMode && !serverSynced ? 8_500_000.0 : bankCents;
        float targetHealth = previewMode && !serverSynced ? 78.0f : healthPercent;
        float targetHunger = previewMode && !serverSynced ? 62.0f : hungerPercent;
        float targetThirst = previewMode && !serverSynced ? 84.0f : thirstPercent;

        if (!initializedAnimation) {
            animatedWallet = targetWallet;
            animatedBank = targetBank;
            animatedHealthPct = targetHealth;
            animatedHungerPct = targetHunger;
            animatedThirstPct = targetThirst;
            initializedAnimation = true;
            return;
        }

        float factor = Math.min(1.0f, dt * 10.0f);
        animatedWallet += (targetWallet - animatedWallet) * factor;
        animatedBank += (targetBank - animatedBank) * factor;
        animatedHealthPct += (targetHealth - animatedHealthPct) * Math.min(1.0f, dt * 12.0f);
        animatedHungerPct += (targetHunger - animatedHungerPct) * Math.min(1.0f, dt * 12.0f);
        animatedThirstPct += (targetThirst - animatedThirstPct) * Math.min(1.0f, dt * 12.0f);

        if (Math.abs(targetWallet - animatedWallet) < 0.5) animatedWallet = targetWallet;
        if (Math.abs(targetBank - animatedBank) < 0.5) animatedBank = targetBank;
        if (Math.abs(targetHealth - animatedHealthPct) < 0.1f) animatedHealthPct = targetHealth;
        if (Math.abs(targetHunger - animatedHungerPct) < 0.1f) animatedHungerPct = targetHunger;
        if (Math.abs(targetThirst - animatedThirstPct) < 0.1f) animatedThirstPct = targetThirst;
    }

    private static float moveTowards(float current, float target, float maxStep) {
        if (current < target) return Math.min(target, current + maxStep);
        if (current > target) return Math.max(target, current - maxStep);
        return target;
    }

    public float hotbarEasedProgress() {
        return easeInOutCubic(hotbarAnim);
    }

    public float economyEasedProgress() {
        return easeInOutCubic(economyAnim);
    }

    public float xpBarEasedProgress() {
        return easeInOutCubic(xpBarAnim);
    }

    public float chatEasedProgress() {
        return easeInOutCubic(chatAnim);
    }

    private static float easeInOutCubic(float t) {
        t = Math.max(0.0f, Math.min(1.0f, t));
        return t < 0.5f ? 4.0f * t * t * t : 1.0f - (float) Math.pow(-2.0f * t + 2.0f, 3.0) / 2.0f;
    }

    public synchronized float smoothXpProgress(float targetProgress) {
        float target = Math.max(0.0f, Math.min(1.0f, targetProgress));
        if (!initializedXpAnim) {
            animatedXpProgress = target;
            initializedXpAnim = true;
            return animatedXpProgress;
        }
        // Reset smoothly from 0 on level-up wrap
        if (target < animatedXpProgress - 0.5f) {
            animatedXpProgress = 0.0f;
        }
        float step = Math.min(1.0f, lastFrameDt * 10.0f);
        animatedXpProgress += (target - animatedXpProgress) * step;
        if (Math.abs(target - animatedXpProgress) < 0.003f) {
            animatedXpProgress = target;
        }
        return Math.max(0.0f, Math.min(1.0f, animatedXpProgress));
    }

    public long displayedWalletCents() { return Math.round(animatedWallet); }
    public long displayedBankCents() { return Math.round(animatedBank); }
    public float displayedHealthPercent() { return animatedHealthPct; }
    public float displayedHungerPercent() { return animatedHungerPct; }
    public float displayedThirstPercent() { return animatedThirstPct; }
    public String currencySymbol() { return currencySymbol; }

    public String activeWalletDeltaText() {
        if (walletDeltaCents == 0L || System.currentTimeMillis() > walletDeltaExpiresMs) return null;
        return (walletDeltaCents > 0 ? "+" : "-") + formatAmount(Math.abs(walletDeltaCents));
    }

    public boolean isWalletDeltaPositive() { return walletDeltaCents > 0; }

    public String activeBankDeltaText() {
        if (bankDeltaCents == 0L || System.currentTimeMillis() > bankDeltaExpiresMs) return null;
        return (bankDeltaCents > 0 ? "+" : "-") + formatAmount(Math.abs(bankDeltaCents));
    }

    public boolean isBankDeltaPositive() { return bankDeltaCents > 0; }

    public static String formatAmount(long cents) {
        DecimalFormatSymbols syms = DecimalFormatSymbols.getInstance(Locale.US);
        if (cents % 100L == 0L) {
            return new DecimalFormat("#,##0", syms).format(cents / 100L);
        }
        return new DecimalFormat("#,##0.00", syms).format(cents / 100.0);
    }
}
