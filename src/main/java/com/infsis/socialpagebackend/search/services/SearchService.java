package com.infsis.socialpagebackend.search.services;

import com.infsis.socialpagebackend.multitenant.TenantContext;
import com.infsis.socialpagebackend.posts.repositories.PostRepository;
import com.infsis.socialpagebackend.search.dtos.ArticleHitDTO;
import com.infsis.socialpagebackend.search.dtos.PageDTO;
import com.infsis.socialpagebackend.search.dtos.PostHitDTO;
import com.infsis.socialpagebackend.search.dtos.SearchResponseDTO;
import com.infsis.socialpagebackend.search.rows.ArticleSearchRow;
import com.infsis.socialpagebackend.search.rows.PostSearchRow;
import com.infsis.socialpagebackend.search.util.SearchTextUtil;
import com.infsis.socialpagebackend.sections.repositories.ArticleRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Buscador de publicaciones y artículos del tenant actual.
 *
 * <p>Una consulta parametrizada trae las filas del tenant (no borradas) y el filtrado por palabras
 * (sin tildes ni mayúsculas, AND en cualquier orden) se hace en Java sobre el texto visible. Es la
 * opción más simple a la escala de una institución y no requiere extensiones de Postgres.</p>
 */
@Service
@Slf4j
public class SearchService {

    public static final int MIN_QUERY_LENGTH = 3;
    public static final int MAX_QUERY_LENGTH = 100;
    public static final int MAX_WORDS = 5;
    public static final int MAX_PAGE_SIZE = 20;
    public static final int EXCERPT_LENGTH = 150;

    public static final String TYPE_ALL = "all";
    public static final String TYPE_POSTS = "posts";
    public static final String TYPE_ARTICLES = "articles";

    @Autowired
    private PostRepository postRepository;

    @Autowired
    private ArticleRepository articleRepository;

    public SearchResponseDTO search(String rawQuery, String type, int page, int size) {
        String query = validateQuery(rawQuery);
        String searchType = validateType(type);
        if (page < 0) {
            throw new IllegalArgumentException("El parámetro page no puede ser negativo");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("El parámetro size debe estar entre 1 y " + MAX_PAGE_SIZE);
        }

        // Mismo mecanismo que los listados: sin tenant no hay resultados (no se consulta nada).
        String tenantId = TenantContext.getCurrentTenant();
        if (tenantId == null) {
            return new SearchResponseDTO(query, PageDTO.empty(page, size), PageDTO.empty(page, size));
        }

        List<String> terms = SearchTextUtil.terms(query);

        PageDTO<PostHitDTO> posts = TYPE_ARTICLES.equals(searchType)
                ? PageDTO.empty(page, size)
                : searchPosts(tenantId, terms, page, size);
        PageDTO<ArticleHitDTO> articles = TYPE_POSTS.equals(searchType)
                ? PageDTO.empty(page, size)
                : searchArticles(tenantId, terms, page, size);

        return new SearchResponseDTO(query, posts, articles);
    }

    private PageDTO<PostHitDTO> searchPosts(String tenantId, List<String> terms, int page, int size) {
        List<Match<PostSearchRow>> matches = new ArrayList<>();
        for (PostSearchRow row : postRepository.findSearchRowsByTenant(tenantId)) {
            // Los posts son texto plano: no se quitan etiquetas.
            String visible = SearchTextUtil.plainVisibleText(row.text());
            String folded = SearchTextUtil.fold(visible);
            if (SearchTextUtil.matchesAll(folded, terms)) {
                matches.add(new Match<>(row, visible, folded));
            }
        }
        return paginate(matches, page, size, match -> new PostHitDTO(
                match.row().uuid(),
                SearchTextUtil.excerpt(match.visible(), match.folded(), terms, EXCERPT_LENGTH),
                match.row().date()));
    }

    private PageDTO<ArticleHitDTO> searchArticles(String tenantId, List<String> terms, int page, int size) {
        List<Match<ArticleSearchRow>> matches = new ArrayList<>();
        for (ArticleSearchRow row : articleRepository.findSearchRowsByTenant(tenantId)) {
            // Texto visible: cuerpo (sin etiquetas, entidades decodificadas) + texto de la tabla (título,
            // columnas y celdas; nunca el JSON ni las URLs).
            String visible = SearchTextUtil.articleSearchableText(row.text());
            String foldedBody = SearchTextUtil.fold(visible);
            String foldedTitle = SearchTextUtil.fold(SearchTextUtil.plainVisibleText(row.title()));
            if (SearchTextUtil.matchesAll(foldedTitle + " " + foldedBody, terms)) {
                matches.add(new Match<>(row, visible, foldedBody));
            }
        }
        return paginate(matches, page, size, match -> new ArticleHitDTO(
                match.row().uuid(),
                match.row().title(),
                SearchTextUtil.excerpt(match.visible(), match.folded(), terms, EXCERPT_LENGTH),
                match.row().date(),
                match.row().sectionUuid(),
                match.row().sectionPath(),
                match.row().navItemPath()));
    }

    /** Pagina las coincidencias y construye el extracto solo de la página pedida. */
    private <R, H> PageDTO<H> paginate(List<Match<R>> matches, int page, int size, Function<Match<R>, H> toHit) {
        long total = matches.size();
        long from = (long) page * size;
        if (from >= total) {
            return new PageDTO<>(List.of(), page, size, total, false);
        }
        int to = (int) Math.min(total, from + size);
        List<H> items = new ArrayList<>(to - (int) from);
        for (int i = (int) from; i < to; i++) {
            items.add(toHit.apply(matches.get(i)));
        }
        return new PageDTO<>(items, page, size, total, to < total);
    }

    private String validateQuery(String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) {
            throw new IllegalArgumentException("Escribe al menos " + MIN_QUERY_LENGTH + " caracteres para buscar");
        }
        String query = rawQuery.trim().replaceAll("\\s+", " ");
        if (query.length() < MIN_QUERY_LENGTH) {
            throw new IllegalArgumentException("Escribe al menos " + MIN_QUERY_LENGTH + " caracteres para buscar");
        }
        if (query.length() > MAX_QUERY_LENGTH) {
            throw new IllegalArgumentException("La búsqueda no puede superar los " + MAX_QUERY_LENGTH + " caracteres");
        }
        if (query.split(" ").length > MAX_WORDS) {
            throw new IllegalArgumentException("La búsqueda no puede tener más de " + MAX_WORDS + " palabras");
        }
        return query;
    }

    private String validateType(String type) {
        String value = type == null || type.isBlank() ? TYPE_ALL : type.trim().toLowerCase();
        if (!TYPE_ALL.equals(value) && !TYPE_POSTS.equals(value) && !TYPE_ARTICLES.equals(value)) {
            throw new IllegalArgumentException("El parámetro type debe ser all, posts o articles");
        }
        return value;
    }

    private record Match<R>(R row, String visible, String folded) {
    }
}
