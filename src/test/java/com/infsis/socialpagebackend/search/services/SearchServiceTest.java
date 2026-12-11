package com.infsis.socialpagebackend.search.services;

import com.infsis.socialpagebackend.multitenant.TenantContext;
import com.infsis.socialpagebackend.posts.repositories.PostRepository;
import com.infsis.socialpagebackend.search.dtos.SearchResponseDTO;
import com.infsis.socialpagebackend.search.rows.ArticleSearchRow;
import com.infsis.socialpagebackend.search.rows.PostSearchRow;
import com.infsis.socialpagebackend.sections.repositories.ArticleRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SearchServiceTest {

    private static final String TENANT = "tenant-1";
    private static final String OTHER_TENANT = "tenant-2";

    @Mock
    private PostRepository postRepository;

    @Mock
    private ArticleRepository articleRepository;

    @InjectMocks
    private SearchService searchService;

    @BeforeEach
    void setUp() {
        TenantContext.setCurrentTenant(TENANT);
        when(postRepository.findSearchRowsByTenant(TENANT)).thenReturn(List.of(
                new PostSearchRow("p1", "Nueva gestión académica 2025", new Date()),
                new PostSearchRow("p2", "Aviso sobre becas de investigación", new Date()),
                new PostSearchRow("p3", "Avance 100% completado en archivo_final", new Date())));
        when(articleRepository.findSearchRowsByTenant(TENANT)).thenReturn(List.of(
                new ArticleSearchRow("a1", "Misión",
                        "<p>Gestión de la <strong>calidad</strong> universitaria</p>", new Date(), "s1", "mision", "nosotros"),
                new ArticleSearchRow("a2", "Tarifas",
                        "<p>Consulte el calendario</p><!--TABLE:{\"v\":1,\"table\":{\"rows\":[[\"matricula\"]]}}-->",
                        new Date(), "s2", "tarifas", null)));
        // Contenido de OTRO tenant: el servicio nunca debe pedirlo ni devolverlo
        when(postRepository.findSearchRowsByTenant(OTHER_TENANT)).thenReturn(List.of(
                new PostSearchRow("x1", "Gestión secreta de otro tenant", new Date())));
        when(articleRepository.findSearchRowsByTenant(OTHER_TENANT)).thenReturn(List.of(
                new ArticleSearchRow("y1", "Gestión secreta", "<p>otro tenant</p>", new Date(), "s9", "s9", "n9")));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private SearchResponseDTO search(String q) {
        return searchService.search(q, "all", 0, 10);
    }

    @Test
    void findsPostsAndArticles_ignoringAccentsAndCase() {
        SearchResponseDTO result = search("GESTION");

        assertEquals(1, result.posts().total());
        assertEquals("p1", result.posts().items().get(0).uuid());
        assertEquals(1, result.articles().total());
        assertEquals("a1", result.articles().items().get(0).uuid());
        assertEquals("mision", result.articles().items().get(0).sectionPath());
        assertEquals("nosotros", result.articles().items().get(0).navItemPath());
    }

    @Test
    void allWordsMustMatch_inAnyOrder() {
        assertEquals(1, search("investigacion becas").posts().total());
        assertEquals(0, search("investigacion calidad").posts().total());
    }

    @Test
    void wildcardCharactersAreLiteral() {
        assertEquals(0, search("%%%").posts().total());
        assertEquals(0, search("a_c").posts().total());
        assertEquals(1, search("100%").posts().total());
        assertEquals(1, search("archivo_final").posts().total());
    }

    @Test
    void htmlMarkupIsNotSearchable() {
        assertEquals(0, search("strong").articles().total());
    }

    @Test
    void tableBlockContentIsNotSearchable() {
        assertEquals(0, search("matricula").articles().total());
        assertEquals(1, search("calendario").articles().total());
    }

    @Test
    void titleIsSearchable_andExcerptIsPlainText() {
        SearchResponseDTO result = search("mision");

        assertEquals(1, result.articles().total());
        String excerpt = result.articles().items().get(0).excerpt();
        assertEquals("Gestión de la calidad universitaria", excerpt);
        assertFalse(excerpt.contains("<"));
    }

    @Test
    void onlyTheCurrentTenantIsQueried_andNothingFromAnotherTenantLeaks() {
        SearchResponseDTO result = search("secreta");

        assertEquals(0, result.posts().total());
        assertEquals(0, result.articles().total());
        verify(postRepository).findSearchRowsByTenant(TENANT);
        verify(postRepository, never()).findSearchRowsByTenant(OTHER_TENANT);
        verify(articleRepository, never()).findSearchRowsByTenant(OTHER_TENANT);
    }

    @Test
    void switchingTenantChangesTheResults() {
        TenantContext.setCurrentTenant(OTHER_TENANT);
        SearchResponseDTO result = search("secreta");

        assertEquals(1, result.posts().total());
        assertEquals("x1", result.posts().items().get(0).uuid());
        assertEquals(1, result.articles().total());
    }

    @Test
    void withoutTenant_returnsEmptyWithoutQueryingTheDatabase() {
        TenantContext.clear();
        SearchResponseDTO result = search("gestion");

        assertEquals(0, result.posts().total());
        assertEquals(0, result.articles().total());
        verify(postRepository, never()).findSearchRowsByTenant(anyString());
        verify(articleRepository, never()).findSearchRowsByTenant(anyString());
    }

    @Test
    void typeFilter_onlyQueriesTheRequestedKind() {
        SearchResponseDTO onlyPosts = searchService.search("gestion", "posts", 0, 10);
        assertEquals(1, onlyPosts.posts().total());
        assertEquals(0, onlyPosts.articles().total());
        verify(articleRepository, never()).findSearchRowsByTenant(anyString());
    }

    @Test
    void queryLimitsAreValidated() {
        assertThrows(IllegalArgumentException.class, () -> search(null));
        assertThrows(IllegalArgumentException.class, () -> search("  "));
        assertThrows(IllegalArgumentException.class, () -> search("ab"));
        assertThrows(IllegalArgumentException.class, () -> search("  a  "));
        assertThrows(IllegalArgumentException.class, () -> search("a".repeat(101)));
        assertThrows(IllegalArgumentException.class, () -> search("uno dos tres cuatro cinco seis"));
        // Límites que sí son válidos
        search("abc");
        search("a".repeat(100));
        search("uno dos tres cuatro cinco");
    }

    @Test
    void pageSizeAndTypeAreValidated() {
        assertThrows(IllegalArgumentException.class, () -> searchService.search("gestion", "all", 0, 21));
        assertThrows(IllegalArgumentException.class, () -> searchService.search("gestion", "all", 0, 0));
        assertThrows(IllegalArgumentException.class, () -> searchService.search("gestion", "all", -1, 10));
        assertThrows(IllegalArgumentException.class, () -> searchService.search("gestion", "todo", 0, 10));
        searchService.search("gestion", "all", 0, 20);
    }

    @Test
    void paginationReportsTotalAndHasMore() {
        List<PostSearchRow> rows = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            rows.add(new PostSearchRow("p" + i, "Evento académico número " + i, new Date()));
        }
        when(postRepository.findSearchRowsByTenant(TENANT)).thenReturn(rows);

        var first = searchService.search("evento", "posts", 0, 10).posts();
        assertEquals(10, first.items().size());
        assertEquals(25, first.total());
        assertTrue(first.hasMore());

        var third = searchService.search("evento", "posts", 2, 10).posts();
        assertEquals(5, third.items().size());
        assertFalse(third.hasMore());

        var beyond = searchService.search("evento", "posts", 9, 10).posts();
        assertTrue(beyond.items().isEmpty());
        assertEquals(25, beyond.total());
        assertFalse(beyond.hasMore());
    }
}
