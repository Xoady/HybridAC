package com.hybridac.violation;

import com.hybridac.config.PluginConfig;

public final class MlEvaluator {

    public record Verdict(double rawScore, double smoothedScore, boolean alert, boolean punish) {
    }

    private final PluginConfig.Detection settings;

    public MlEvaluator(PluginConfig.Detection settings) {
        this.settings = settings;
    }

    public Verdict evaluate(PlayerSuspicionState state) {
        double raw = state.lastMlProbability();
        double smoothed = state.updateSmoothedConfidence(raw, settings.smoothingFactor());
        double alertFloor = Math.max(0.0D, settings.alertThreshold() - settings.hysteresis());
        double punishFloor = Math.max(0.0D, settings.punishThreshold() - settings.hysteresis());

        boolean alert = smoothed >= settings.alertThreshold() && raw >= alertFloor;
        boolean punish = smoothed >= settings.punishThreshold() && raw >= punishFloor;
        return new Verdict(raw, smoothed, alert, punish);
    }
}
