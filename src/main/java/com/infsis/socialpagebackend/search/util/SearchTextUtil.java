package com.infsis.socialpagebackend.search.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
 *       {@code <!--TABLE:{"v":1,"table":{...}}-->} (formato definido por {@code ArticleTextService} en el
 *       frontend). Del cuerpo se quitan las etiquetas y se decodifican las entidades; de la tabla se
 *       toma el texto que el visitante ve (título, nombres de columna y celdas; en celdas de enlace, el
 *       {@code text}, nunca la URL). Un bloque dañado o de versión desconocida se ignora sin lanzar,
 *       igual que el frontend.</li>
 * </ul>
 *
 * Rendimiento: el JSON de la tabla solo se parsea si el texto contiene el marcador y mide como máximo
 * 15000 caracteres por artículo; a la escala actual (se recorre el contenido del tenant en Java) es
 * despreciable. Si el volumen crece habrá que indexar en la base de datos.
 *
 * La comparación se hace en Java con {@code String.contains}: el término del usuario nunca se
 * concatena en SQL/JPQL y {@code %}, {@code _} o {@code \} son caracteres literales (no comodines).
 */
public final class SearchTextUtil {

    private static final String TABLE_START = "<!--TABLE:";
    private static final String TABLE_END = "-->";
    // Versión del formato JSON de la tabla (TABLE_FORMAT_VERSION en article-text.constants.ts del frontend)
    private static final int TABLE_FORMAT_VERSION = 1;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern HTML_TAG = Pattern.compile("<[^>]*>");
    private static final Pattern WHITESPACE = Pattern.compile("[\\s\\u00A0]+");

    private SearchTextUtil() {
    }

    /**
     * Quita el bloque {@code <!--TABLE:...-->} que ArticleTextService agrega al final del texto. Como el
     * frontend, corta SIEMPRE desde el último marcador (aunque el bloque esté dañado o sin cierre).
     */
    public static String stripArticleTable(String text) {
        if (text == null) return "";
        int start = text.lastIndexOf(TABLE_START);
        return start >= 0 ? text.substring(0, start) : text;
    }

    /**
     * Texto visible de la tabla del artículo (título, columnas y celdas) separado por espacios, o ""
     * si no hay tabla o el bloque no es válido. Nunca lanza.
     */
    public static String articleTableText(String text) {
        if (text == null) return "";
        int start = text.lastIndexOf(TABLE_START);
        if (start < 0) return "";

        String block = text.substring(start).stripTrailing();
        if (!block.endsWith(TABLE_END)) return "";
        String json = block.substring(TABLE_START.length(), block.length() - TABLE_END.length());

        try {
            JsonNode root = JSON.readTree(json);
            if (root == null || !root.isObject()) return "";
            JsonNode version = root.path("v");
            if (!version.isInt() || version.asInt() != TABLE_FORMAT_VERSION) return "";
            JsonNode table = root.path("table");
            if (!table.isObject()) return "";

            List<String> parts = new ArrayList<>();
            addCellText(parts, table.path("title"));
            for (JsonNode column : table.path("columns")) {
                addCellText(parts, column);
            }
            for (JsonNode row : table.path("rows")) {
                for (JsonNode cell : row) {
                    addCellText(parts, cell);
                }
            }
            return String.join(" ", parts);
        } catch (Exception e) {
            return "";
        }
    }

    // Celda de texto, o de enlace {text, url}: solo el texto visible (la URL no se busca). Otros tipos se ignoran.
    private static void addCellText(List<String> parts, JsonNode node) {
        if (node.isTextual()) {
            parts.add(node.asText());
        } else if (node.isObject() && node.path("text").isTextual()) {
            parts.add(node.path("text").asText());
        }
    }

    /**
     * Texto en el que se busca de un artículo: cuerpo visible + texto de la tabla. Se usa también para
     * cortar el extracto, así que una coincidencia dentro de la tabla se muestra con su contexto.
     */
    public static String articleSearchableText(String html) {
        return plainVisibleText(articleVisibleText(html) + " " + articleTableText(html));
    }

    /** HTML de artículo → texto visible del CUERPO: sin TABLE, sin etiquetas, entidades decodificadas, espacios colapsados. */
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
