package dev.avery.acheckin.pack;

import dev.avery.acheckin.storage.PlayerCheckInData;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class LimitFormulaEvaluatorTest {

    @Test
    void evaluatesLinearStreakFormula() {
        String formula = "({streak} - 1) + 5";
        assertEquals(4, LimitFormulaEvaluator.evaluate(formula, 0, 0));
        assertEquals(5, LimitFormulaEvaluator.evaluate(formula, 1, 1));
        assertEquals(9, LimitFormulaEvaluator.evaluate(formula, 5, 10));
    }

    @Test
    void evaluatesPrecedenceParenthesesAndClampsNegativeToZero() {
        assertEquals(0, LimitFormulaEvaluator.evaluate("({streak} - 5) * 2", 2, 10));
        assertEquals(7, LimitFormulaEvaluator.evaluate("1 + {streak} * 2", 3, 5));
        assertEquals(2, LimitFormulaEvaluator.evaluate("({streak} + {total_days}) / 3", 4, 4));
    }

    @Test
    void handlesUnlimitedVsZeroFormulaResult() {
        PlayerCheckInData zeroStreak = new PlayerCheckInData(UUID.randomUUID(), "Avery", 0, 0, 0L);
        assertEquals(-1, LimitFormulaEvaluator.evaluateEffectiveLimit("0", zeroStreak));
        assertEquals(-1, LimitFormulaEvaluator.evaluateEffectiveLimit("", zeroStreak));
        assertEquals(0, LimitFormulaEvaluator.evaluateEffectiveLimit("{streak} - 2", zeroStreak));
        assertEquals(3, LimitFormulaEvaluator.evaluateEffectiveLimit("3", zeroStreak));
    }

    @Test
    void validatesFormulaSyntaxAndRejectsDivisionByZero() {
        assertTrue(LimitFormulaEvaluator.isValidFormula("0"));
        assertTrue(LimitFormulaEvaluator.isValidFormula("({streak} - 1) + 5"));
        assertTrue(LimitFormulaEvaluator.isValidFormula("({streak} + {total_days}) / 2"));
        assertTrue(LimitFormulaEvaluator.isValidFormula("1 + {consecutive_makeup}"));
        assertEquals(3, LimitFormulaEvaluator.evaluate("1 + {consecutive_makeup}", 5, 10, 2));

        assertFalse(LimitFormulaEvaluator.isValidFormula(""));
        assertFalse(LimitFormulaEvaluator.isValidFormula("-1"));
        assertFalse(LimitFormulaEvaluator.isValidFormula("({streak} + 1"));
        assertFalse(LimitFormulaEvaluator.isValidFormula("{streak} / 0"));
        assertFalse(LimitFormulaEvaluator.isValidFormula("abc + 1"));
    }
}
