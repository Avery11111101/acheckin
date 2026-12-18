package dev.avery.acheckin.pack;

import dev.avery.acheckin.storage.PlayerCheckInData;

/**
 * 安全的純 Java 數學公式解析與求值器，用於計算玩家每日限購次數。
 * 支援四則運算 (+, -, *, /)、括號 ()、正負號，以及變數 {streak} 與 {total_days}。
 */
public final class LimitFormulaEvaluator {

    private LimitFormulaEvaluator() {}

    /**
     * 判斷是否設定了有效的限購（非空且非純 "0"）。
     */
    public static boolean hasLimit(String formula) {
        if (formula == null) return false;
        String trimmed = formula.trim();
        if (trimmed.isEmpty()) return false;
        try {
            return Integer.parseInt(trimmed) > 0;
        } catch (NumberFormatException ignored) {
            return true;
        }
    }

    /**
     * 判斷是否為純固定整數（非公式）。
     */
    public static boolean isStaticInteger(String formula) {
        if (formula == null || formula.isBlank()) return true;
        try {
            Integer.parseInt(formula.trim());
            return true;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    /**
     * 依玩家簽到資料計算有效每日限購次數。
     * 若未設定限購 (null / "" / "0") 回傳 -1（代表無限制）。
     * 若有設定限購或公式，結果向下取整並夾緊至 >= 0（0 代表今日無購買資格）。
     */
    public static int evaluateEffectiveLimit(String formula, PlayerCheckInData data) {
        if (!hasLimit(formula)) {
            return -1;
        }
        int streak = data != null ? Math.max(0, data.streak()) : 0;
        int totalDays = data != null ? Math.max(0, data.totalDays()) : 0;
        return evaluate(formula, streak, totalDays);
    }

    /**
     * 直接代入 streak 與 totalDays 計算公式結果（向下取整，最小為 0）。
     */
    public static int evaluate(String formula, int streak, int totalDays) {
        return evaluate(formula, streak, totalDays, 0);
    }

    /**
     * 代入 streak、totalDays 與 consecutiveMakeup 計算公式結果（向下取整，最小為 0）。
     */
    public static int evaluate(String formula, int streak, int totalDays, int consecutiveMakeup) {
        if (formula == null || formula.isBlank()) {
            return 0;
        }
        String replaced = formula.trim()
                .replace("{streak}", String.valueOf(streak))
                .replace("{total_days}", String.valueOf(totalDays))
                .replace("{consecutive_makeup}", String.valueOf(Math.max(0, consecutiveMakeup)));
        double val = new Parser(replaced).parse();
        if (!Double.isFinite(val)) {
            return 0;
        }
        return Math.max(0, (int) Math.floor(val));
    }

    /**
     * 驗證公式字串語法是否合法（測試代入 streak=1, total_days=1, consecutive_makeup=1 確認可完整解析且不為 NaN/Infinity）。
     */
    public static boolean isValidFormula(String formula) {
        if (formula == null || formula.isBlank()) return false;
        String trimmed = formula.trim();
        try {
            int staticVal = Integer.parseInt(trimmed);
            return staticVal >= 0;
        } catch (NumberFormatException ignored) {
        }
        try {
            String replaced = trimmed
                    .replace("{streak}", "1")
                    .replace("{total_days}", "1")
                    .replace("{consecutive_makeup}", "1");
            double val = new Parser(replaced).parse();
            return Double.isFinite(val);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static final class Parser {
        private final String input;
        private int pos = -1;
        private int ch;

        Parser(String input) {
            this.input = input;
        }

        private void nextChar() {
            ch = (++pos < input.length()) ? input.charAt(pos) : -1;
        }

        private boolean eat(int charToEat) {
            while (ch == ' ' || ch == '\t') nextChar();
            if (ch == charToEat) {
                nextChar();
                return true;
            }
            return false;
        }

        double parse() {
            nextChar();
            double x = parseExpression();
            while (ch == ' ' || ch == '\t') nextChar();
            if (pos < input.length()) {
                throw new IllegalArgumentException("Unexpected character: " + (char) ch);
            }
            return x;
        }

        private double parseExpression() {
            double x = parseTerm();
            while (true) {
                if (eat('+')) {
                    x += parseTerm();
                } else if (eat('-')) {
                    x -= parseTerm();
                } else {
                    return x;
                }
            }
        }

        private double parseTerm() {
            double x = parseFactor();
            while (true) {
                if (eat('*')) {
                    x *= parseFactor();
                } else if (eat('/')) {
                    double divisor = parseFactor();
                    if (divisor == 0.0) {
                        throw new IllegalArgumentException("Division by zero");
                    }
                    x /= divisor;
                } else {
                    return x;
                }
            }
        }

        private double parseFactor() {
            if (eat('+')) return parseFactor();
            if (eat('-')) return -parseFactor();

            double x;
            int startPos = this.pos;
            if (eat('(')) {
                x = parseExpression();
                if (!eat(')')) {
                    throw new IllegalArgumentException("Missing closing parenthesis");
                }
            } else if ((ch >= '0' && ch <= '9') || ch == '.') {
                while ((ch >= '0' && ch <= '9') || ch == '.') nextChar();
                String numStr = input.substring(startPos, this.pos);
                try {
                    x = Double.parseDouble(numStr);
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("Invalid number: " + numStr);
                }
            } else {
                throw new IllegalArgumentException("Unexpected token at pos " + pos);
            }
            return x;
        }
    }
}
