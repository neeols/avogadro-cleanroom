package io.github.wurtzitane.avogadro.api;

/**
 * Native-font chemical typography formatting.
 * <p>
 * This changes presentation only, never parsed chemistry or saved data.
 */
public final class ChemicalFormula {

    /** Subscript character lookup table for numbers 0–9. */
    private static final String SUB = "₀₁₂₃₄₅₆₇₈₉";

    /** Superscript character lookup table for numbers 0–9. */
    private static final String SUPER = "⁰¹²³⁴⁵⁶⁷⁸⁹";

    private ChemicalFormula() {}

    /**
     * Formats a display formula using Unicode subscripts and superscripts.
     *
     * @param formula the raw chemical formula string to format
     * @return the formatted formula string with typography applied, or the original if null/empty
     */
    public static String display(String formula) {
        if (formula == null || formula.isEmpty()) {
            return formula;
        }

        StringBuilder out = new StringBuilder(formula.length());

        for (int i = 0; i < formula.length();) {
            char c = formula.charAt(i);

            // Handle color/formatting codes (e.g. §r, §l)
            if (c == '§' && i + 1 < formula.length()) {
                out.append(c).append(formula.charAt(i + 1));
                i += 2;
                continue;
            }

            // Handle explicit superscript notation starting with '^'
            if (c == '^') {
                i++;
                boolean braces = i < formula.length() && formula.charAt(i) == '{';
                if (braces) {
                    i++;
                }
                while (i < formula.length()) {
                    char value = formula.charAt(i);
                    if (value >= '0' && value <= '9') {
                        out.append(SUPER.charAt(value - '0'));
                    } else if (value == '+') {
                        out.append('⁺');
                    } else if (value == '-') {
                        out.append('⁻');
                    } else {
                        break;
                    }
                    i++;
                }
                if (braces && i < formula.length() && formula.charAt(i) == '}') {
                    i++;
                }
                continue;
            }

            // Handle digit sequences (subscripts, isotopes, or charges)
            if (c >= '0' && c <= '9') {
                int end = i + 1;
                while (end < formula.length() && formula.charAt(end) >= '0' && formula.charAt(end) <= '9') {
                    end++;
                }

                String before = formula.substring(0, i).replaceAll("§.", "");
                String after = formula.substring(end).replaceAll("§.", "");
                char previous = before.isEmpty() ? 0 : before.charAt(before.length() - 1);
                boolean isotope = previous == '[' && !after.isEmpty() && Character.isUpperCase(after.charAt(0));
                boolean charge = after.equals("+") || after.equals("-");
                charge = charge && (previous == ']' || previous == '}' || before.matches("[A-Z][a-z]?"));
                boolean count = Character.isLetter(previous) || previous == ')' || previous == ']' || previous == '}';

                String scriptDigits = null;
                if (isotope || charge) {
                    scriptDigits = SUPER;
                } else if (count) {
                    scriptDigits = SUB;
                }

                if (scriptDigits == null) {
                    out.append(formula, i, end);
                } else {
                    for (int digit = i; digit < end; digit++) {
                        int digitValue = formula.charAt(digit) - '0';
                        out.append(scriptDigits.charAt(digitValue));
                    }
                }
                i = end;
                continue;
            }

            // Handle trailing charges at the end of the string
            if ((c == '+' || c == '-') && formula.substring(i + 1).replaceAll("§.", "").isEmpty()) {
                out.append(c == '+' ? '⁺' : '⁻');
            } else {
                out.append(c);
            }
            i++;
        }

        return out.toString();
    }
}
