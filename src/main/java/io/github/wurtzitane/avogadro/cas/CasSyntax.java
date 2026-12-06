package io.github.wurtzitane.avogadro.cas;

import java.util.*;
/** Quoted command text shared by Minecraft chat and the standalone interactive console. */
public final class CasSyntax {
    private CasSyntax() {}

    /** Keeps JSON arrays intact and removes shell-style quotes around ordinary option values. */
    public static String[] parse(String text) {
        var args = new ArrayList<String>();
        var token = new StringBuilder();
        char quote = 0;
        int brackets = 0;
        boolean escaped = false, started = false;
        for (char c : text.toCharArray()) {
            if (quote != 0) {
                if (escaped) {
                    token.append(c);
                    escaped = false;
                    continue;
                }
                if (c == '\\' && brackets > 0) {
                    token.append(c);
                    escaped = true;
                    continue;
                }
                if (c == quote) {
                    if (brackets > 0)
                        token.append(c);
                    quote = 0;
                } else
                    token.append(c);
                continue;
            }
            if (c == '\'' || c == '"') {
                quote = c;
                started = true;
                if (brackets > 0)
                    token.append(c);
                continue;
            }
            if (c == '[')
                brackets++;
            else if (c == ']')
                brackets--;
            if (brackets < 0)
                throw new CasService.Problem("Unbalanced array");
            if (Character.isWhitespace(c) && brackets == 0) {
                if (started) {
                    args.add(token.toString());
                    token.setLength(0);
                    started = false;
                }
            } else {
                token.append(c);
                started = true;
            }
        }
        if (quote != 0 || brackets != 0)
            throw new CasService.Problem("Close quoted text and arrays before submitting");
        if (started)
            args.add(token.toString());
        return args.toArray(String[]::new);
    }
}
