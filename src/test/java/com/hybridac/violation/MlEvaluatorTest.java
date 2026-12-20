package com.hybridac.violation;

import com.hybridac.config.PluginConfig;
import com.hybridac.model.Models.MlVerdict;
import com.hybridac.violation.MlEvaluator.Verdict;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MlEvaluatorTest {

    @Test
    void sustainedMlSignalReachesAlertThreshold() {
        PlayerSuspicionState state = new PlayerSuspicionState();
        state.recordMlVerdict(new MlVerdict(0.9D, "cheat", "model-1", "window-v2", Instant.now()));

        MlEvaluator evaluator = new MlEvaluator(new PluginConfig.Detection(40, 20, 0.72D, 0.86D, 0.06D, 1.0D));
        Verdict verdict = evaluator.evaluate(state);
        assertTrue(verdict.alert());
    }

    @Test
    void highConfidenceMlSignalPunishes() {
        PlayerSuspicionState state = new PlayerSuspicionState();
        state.recordMlVerdict(new MlVerdict(0.95D, "cheat", "model-1", "window-v2", Instant.now()));

        MlEvaluator evaluator = new MlEvaluator(new PluginConfig.Detection(40, 20, 0.72D, 0.86D, 0.06D, 1.0D));
        assertTrue(evaluator.evaluate(state).punish());
    }

    @Test
    void staleMlSignalDoesNotKeepAlertOrDisplayActive() {
        PlayerSuspicionState state = new PlayerSuspicionState();
        state.recordMlVerdict(new MlVerdict(0.95D, "cheat", "model-1", "window-v2", Instant.now().minusSeconds(10)));

        MlEvaluator evaluator = new MlEvaluator(new PluginConfig.Detection(40, 20, 0.72D, 0.86D, 0.06D, 1.0D));
        assertFalse(evaluator.evaluate(state).alert());
        assertEquals(0.0D, state.displayProbability(), 1.0E-9D);
    }

    @Test
    void repeatedEvaluationWithoutNewVerdictDoesNotDiluteEma() {
        PlayerSuspicionState state = new PlayerSuspicionState();
        state.recordMlVerdict(new MlVerdict(0.90D, "cheat", "model-1", "window-v2", Instant.now()));

        MlEvaluator evaluator = new MlEvaluator(new PluginConfig.Detection(40, 20, 0.72D, 0.86D, 0.06D, 0.5D));
        double first = evaluator.evaluate(state).smoothedScore();
        double second = evaluator.evaluate(state).smoothedScore();
        assertEquals(first, second, 1.0E-9D);
    }

    @Test
    void singleSpikeDoesNotTriggerPunishWhenSmoothedBelowThreshold() {
        PlayerSuspicionState state = new PlayerSuspicionState();
        state.recordMlVerdict(new MlVerdict(0.95D, "cheat", "model-1", "window-v2", Instant.now()));

        MlEvaluator evaluator = new MlEvaluator(new PluginConfig.Detection(40, 20, 0.75D, 0.90D, 0.05D, 0.35D));
        Verdict verdict = evaluator.evaluate(state);
        assertFalse(verdict.punish());
        assertTrue(verdict.smoothedScore() < 0.75D);
    }
}
