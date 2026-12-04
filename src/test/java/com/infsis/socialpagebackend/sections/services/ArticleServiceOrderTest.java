package com.infsis.socialpagebackend.sections.services;

import com.infsis.socialpagebackend.authentication.models.Users;
import com.infsis.socialpagebackend.exceptions.NotFoundException;
import com.infsis.socialpagebackend.multitenant.TenantContext;
import com.infsis.socialpagebackend.sections.dtos.ArticleDTO;
import com.infsis.socialpagebackend.sections.mappers.ArticleMapper;
import com.infsis.socialpagebackend.sections.models.Article;
import com.infsis.socialpagebackend.sections.models.Section;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ArticleServiceOrderTest {

    private static final String TENANT = "tenant-1";
    private static final String SECTION = "section-uuid";
    private static final String ARTICLE = "article-uuid";

    @Mock
    private ArticleRepository articleRepository;

    @Mock
    private ArticleMapper articleMapper;

    @Mock
    private com.infsis.socialpagebackend.sections.repositories.LinkRepository linkRepository;

    @InjectMocks
    private ArticleService articleService;

    @BeforeEach
    void setUp() {
        TenantContext.setCurrentTenant(TENANT);
        TenantContext.setRootFlag(false);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private Article article(int order, String institutionId) {
        Section section = new Section();
        section.setUuid(SECTION);
        Article article = new Article();
        article.setUuid(ARTICLE);
        article.setSection(section);
        article.setUsers(new Users());
        article.setInstitutionId(institutionId);
        article.setOrderIndex(order);
        return article;
    }

    @Test
    void reorder_moveDown_closesGapThenMakesRoom() {
        Article article = article(1, TENANT);
        when(articleRepository.findOneByUuid(ARTICLE)).thenReturn(article);
        when(articleRepository.findMaxOrderIndexBySectionUuid(SECTION)).thenReturn(4);
        when(articleMapper.toDTO(article)).thenReturn(new ArticleDTO());

        articleService.reorderArticle(ARTICLE, 3);

        verify(articleRepository).decrementOrderIndexAfter(SECTION, 1, ARTICLE);
        verify(articleRepository).incrementOrderIndexFrom(SECTION, 3, ARTICLE);
        assertEquals(3, article.getOrderIndex());
    }

    @Test
    void reorder_beyondRange_isClampedToLastPosition() {
        Article article = article(1, TENANT);
        when(articleRepository.findOneByUuid(ARTICLE)).thenReturn(article);
        when(articleRepository.findMaxOrderIndexBySectionUuid(SECTION)).thenReturn(4);
        when(articleMapper.toDTO(article)).thenReturn(new ArticleDTO());

        articleService.reorderArticle(ARTICLE, 99);

        assertEquals(4, article.getOrderIndex());
    }

    @Test
    void reorder_samePosition_doesNotShiftAnything() {
        Article article = article(2, TENANT);
        when(articleRepository.findOneByUuid(ARTICLE)).thenReturn(article);
        when(articleRepository.findMaxOrderIndexBySectionUuid(SECTION)).thenReturn(4);
        when(articleMapper.toDTO(article)).thenReturn(new ArticleDTO());

        articleService.reorderArticle(ARTICLE, 2);

        verify(articleRepository, never()).decrementOrderIndexAfter(anyString(), anyInt(), any());
        verify(articleRepository, never()).incrementOrderIndexFrom(anyString(), anyInt(), any());
    }

    @Test
    void reorder_articleOfAnotherTenant_isRejected() {
        Article article = article(1, "other-tenant");
        when(articleRepository.findOneByUuid(ARTICLE)).thenReturn(article);

        assertThrows(NotFoundException.class, () -> articleService.reorderArticle(ARTICLE, 2));

        verify(articleRepository, never()).incrementOrderIndexFrom(anyString(), anyInt(), any());
    }

    @Test
    void update_changingSection_isRejected() {
        Article article = article(1, TENANT);
        when(articleRepository.findOneByUuid(ARTICLE)).thenReturn(article);

        ArticleDTO dto = new ArticleDTO();
        dto.setSection_id("another-section");
        dto.setTitle("t");
        dto.setText("x");

        assertThrows(IllegalArgumentException.class, () -> articleService.updateArticle(ARTICLE, dto));
    }

    @Test
    void update_changingOrderWithoutPermission_isDenied() {
        Article article = article(1, TENANT);
        when(articleRepository.findOneByUuid(ARTICLE)).thenReturn(article);

        ArticleDTO dto = new ArticleDTO();
        dto.setSection_id(SECTION);
        dto.setOrderIndex(3);
        dto.setTitle("t");
        dto.setText("x");

        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> articleService.updateArticle(ARTICLE, dto));
        verify(articleRepository, never()).incrementOrderIndexFrom(anyString(), anyInt(), any());
    }

    @Test
    void delete_closesTheGapLeftInItsSection() {
        Article article = article(2, TENANT);
        when(articleRepository.findOneByUuid(ARTICLE)).thenReturn(article);
        when(articleMapper.toDTO(article)).thenReturn(new ArticleDTO());

        articleService.deleteArticle(ARTICLE);

        verify(articleRepository).decrementOrderIndexAfter(eq(SECTION), eq(2), eq(ARTICLE));
    }
}
