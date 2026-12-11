package com.infsis.socialpagebackend.search.util;

import org.springframework.web.util.HtmlUtils;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Utilidades para buscar sobre el texto VISIBLE de posts y artículos.
 *
 * <ul>
 *   <li>Posts: el texto se guarda plano (el editor guarda {@code textContent}); no se quitan etiquetas.</li>
 *   <li>Artículos: el texto es HTML de Quill (con entidades) y puede terminar con
 *       {@code <!--TABLE:{json}-->}. El bloque TABLE se descarta (decisión: las celdas de la tabla
 *       NO son buscables) y luego se quitan las etiquetas y se decodifican las entidades.</li>
 * </ul>
 *
 * La comparación se hace en Java con {@code String.contains}: el término del usuario nunca se
 * concatena en SQL/JPQL y {@code %}, {@code _} o {@code \} son caracteres literales (no comodines).
 */
public final class SearchTextUtil {

    private static final String TABLE_START = "<!--TABLE:";
    private static final String TABLE_END = "-->";
    private static final Pattern HTML_TAG = Pattern.compile("<[^>]*>");
    private static final Pattern WHITESPACE = Pattern.compile("[\\s\\u00A0]+");

    private SearchTextUtil() {
    }

    /** Quita el bloque {@code <!--TABLE:...-->} que Quill/ArticleTextService agrega al final del texto. */
    public static String stripArticleTable(String text) {
        if (text == null) return "";
        int start = text.lastIndexOf(TABLE_START);
        if (start >= 0 && text.stripTrailing().endsWith(TABLE_END)) {
            return text.substring(0, start);
        }
        return text;
    }

    /** HTML de artículo → texto visible: sin TABLE, sin etiquetas, entidades decodificadas, espacios colapsados. */
    public static String articleVisibleText(String html) {
        String withoutTable = stripArticleTable(html);
        // Las etiquetas se sustituyen por un espacio para que "</p><p>" no pegue palabras.
        String withoutTags = HTML_TAG.matcher(withoutTable).replaceAll(" ");
        return plainVisibleText(HtmlUtils.htmlUnescape(withoutTags));
    }

    /** Texto plano → texto visible: espacios colapsados y forma NFC (sin quitar nada más). */
    public static String plainVisibleText(String text) {
        if (text == null) return "";
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFC);
        return WHITESPACE.matcher(normalized).replaceAll(" ").trim();
    }

    /**
     * Pliega un texto para comparar: minúsculas y sin tildes. Se hace CARÁCTER A CARÁCTER para que el
     * resultado tenga la misma longitud que la entrada y los índices sirvan para cortar el extracto.
     */
    public static String fold(String text) {
        if (text == null) return "";
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            char base = Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD).charAt(0);
            out.append(Character.toLowerCase(base));
        }
        return out.toString();
    }

    /** Palabras del término ya plegadas, sin repetidos y en el orden escrito. */
    public static List<String> terms(String query) {
        LinkedHashSet<String> words = new LinkedHashSet<>();
        for (String word : WHITESPACE.split(fold(query).trim())) {
            if (!word.isEmpty()) words.add(word);
        }
        return new ArrayList<>(words);
    }

    /** AND: todas las palabras deben aparecer, en cualquier orden. */
    public static boolean matchesAll(String foldedText, List<String> terms) {
        for (String term : terms) {
            if (!foldedText.contains(term)) return false;
        }
        return true;
    }

    /**
     * Extracto de texto plano (~maxLength caracteres) alrededor de la primera coincidencia.
     * Si ninguna palabra aparece en el texto (p. ej. solo coincidió el título) devuelve el inicio.
     *
     * @param visible texto visible (sin HTML), con las mayúsculas/tildes originales
     * @param folded  {@link #fold(String)} de {@code visible} (misma longitud)
     */
    public static String excerpt(String visible, String folded, List<String> terms, int maxLength) {
        if (visible.length() <= maxLength) return visible;

        int first = -1;
        for (String term : terms) {
            int idx = folded.indexOf(term);
            if (idx >= 0 && (first < 0 || idx < first)) first = idx;
        }

        int start = first <= 0 ? 0 : Math.max(0, first - maxLength / 4);
        if (start > 0) {
            int space = visible.indexOf(' ', start);
            if (space >= 0 && space < first) start = space + 1;
        }
        int end = Math.min(visible.length(), start + maxLength);
        if (end < visible.length()) {
            int space = visible.lastIndexOf(' ', end);
            if (space > Math.max(start, first)) end = space;
        }

        String body = visible.substring(start, end).trim();
        return (start > 0 ? "…" : "") + body + (end < visible.length() ? "…" : "");
    }
}
