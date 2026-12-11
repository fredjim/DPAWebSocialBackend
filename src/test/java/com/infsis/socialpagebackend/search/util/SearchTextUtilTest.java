package com.infsis.socialpagebackend.search.util;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SearchTextUtilTest {

    private static boolean matches(String visibleText, String query) {
        return SearchTextUtil.matchesAll(SearchTextUtil.fold(visibleText), SearchTextUtil.terms(query));
    }

    @Test
    void fold_isCaseAndAccentInsensitive_andKeepsLength() {
        String text = "Gestión Académica ÑANDÚ";
        String folded = SearchTextUtil.fold(text);
        assertEquals("gestion academica nandu", folded);
        assertEquals(text.length(), folded.length());
    }

    @Test
    void matches_withoutAccentsAndDifferentCase() {
        assertTrue(matches("Gestión académica 2025", "gestion"));
        assertTrue(matches("Gestion academica", "GESTIÓN"));
    }

    @Test
    void matches_allWordsInAnyOrder() {
        assertTrue(matches("Convocatoria de becas de investigación", "investigacion becas"));
        assertFalse(matches("Convocatoria de becas", "becas investigacion"));
    }

    @Test
    void percentUnderscoreAndBackslashAreLiteral() {
        assertFalse(matches("Resultados del semestre", "%%%"));
        assertFalse(matches("abc", "a_c"));
        assertTrue(matches("Avance 100% completado", "100%"));
        assertTrue(matches("archivo_final", "archivo_final"));
        assertTrue(matches("ruta C:\\datos", "c:\\datos"));
    }

    @Test
    void articleVisibleText_doesNotMatchHtmlMarkup() {
        String html = "<p>Hola <strong>mundo</strong></p><a href=\"https://sitio.com/documento\">enlace</a>";
        String visible = SearchTextUtil.articleVisibleText(html);

        assertEquals("Hola mundo enlace", visible);
        assertFalse(matches(visible, "strong"));
        assertFalse(matches(visible, "href"));
        assertFalse(matches(visible, "documento"));
        assertTrue(matches(visible, "mundo"));
    }

    @Test
    void articleVisibleText_ignoresTableBlock() {
        String html = "<p>Calendario académico</p><!--TABLE:{\"v\":1,\"table\":{\"title\":\"Cuotas\",\"rows\":[[\"matricula\"]]}}-->";
        String visible = SearchTextUtil.articleVisibleText(html);

        assertEquals("Calendario académico", visible);
        assertFalse(matches(visible, "matricula"));
        assertFalse(matches(visible, "Cuotas"));
        assertTrue(matches(visible, "calendario"));
    }

    @Test
    void articleVisibleText_decodesEntitiesAndSeparatesBlocks() {
        String visible = SearchTextUtil.articleVisibleText("<p>Ciencia &amp; Tecnología</p><p>Facultad&nbsp;de&nbsp;Ingeniería</p>");

        assertEquals("Ciencia & Tecnología Facultad de Ingeniería", visible);
        assertTrue(matches(visible, "ciencia & tecnologia"));
        assertTrue(matches(visible, "facultad de ingenieria"));
    }

    @Test
    void escapedMarkupTypedByTheUserIsVisibleText() {
        // En Quill un "<b>" escrito por el usuario se guarda como &lt;b&gt; y sí es texto visible
        String visible = SearchTextUtil.articleVisibleText("<p>Use la etiqueta &lt;b&gt; para negrita</p>");
        assertTrue(matches(visible, "<b>"));
    }

    @Test
    void plainPostTextIsNotStrippedOfAngleBrackets() {
        String visible = SearchTextUtil.plainVisibleText("Escribe <script> y  a < b");
        assertTrue(matches(visible, "<script>"));
    }

    @Test
    void excerpt_isPlainTextAroundTheMatch_andBounded() {
        String body = "Lorem ipsum ".repeat(60) + "objetivo estratégico de la unidad " + "dolor sit amet ".repeat(60);
        String folded = SearchTextUtil.fold(body);

        String excerpt = SearchTextUtil.excerpt(body, folded, List.of("estrategico"), 150);

        assertTrue(excerpt.contains("estratégico"));
        assertTrue(excerpt.length() <= 150 + 2);
        assertTrue(excerpt.startsWith("…"));
        assertTrue(excerpt.endsWith("…"));
        assertFalse(excerpt.contains("<"));
    }

    @Test
    void excerpt_shortTextIsReturnedAsIs_andTitleOnlyMatchReturnsTheStart() {
        assertEquals("Texto corto", SearchTextUtil.excerpt("Texto corto", "texto corto", List.of("corto"), 150));

        String body = "inicio del cuerpo ".repeat(30);
        String excerpt = SearchTextUtil.excerpt(body, SearchTextUtil.fold(body), List.of("titulo"), 150);
        assertTrue(excerpt.startsWith("inicio del cuerpo"));
        assertFalse(excerpt.startsWith("…"));
    }

    @Test
    void terms_areFoldedAndDeduplicated() {
        assertEquals(List.of("gestion", "academica"), SearchTextUtil.terms("  Gestión   ACADÉMICA gestion "));
    }
}
