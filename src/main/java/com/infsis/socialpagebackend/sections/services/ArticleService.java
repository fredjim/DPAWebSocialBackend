package com.infsis.socialpagebackend.sections.services;

import com.infsis.socialpagebackend.authentication.models.Users;
import com.infsis.socialpagebackend.authentication.repositories.UserRepository;
import com.infsis.socialpagebackend.exceptions.NotFoundException;
import com.infsis.socialpagebackend.enums.FileCategory;
import com.infsis.socialpagebackend.medias.models.UploadedFile;
import com.infsis.socialpagebackend.medias.services.FileStorageService;
import com.infsis.socialpagebackend.sections.dtos.ArticleDTO;
import com.infsis.socialpagebackend.posts.dtos.MediaDTO;
import com.infsis.socialpagebackend.posts.mappers.MediaMapper;
import com.infsis.socialpagebackend.posts.models.Media;
import com.infsis.socialpagebackend.posts.repositories.MediaRepository;
import com.infsis.socialpagebackend.sections.mappers.ArticleMapper;
import com.infsis.socialpagebackend.sections.mappers.LinkMapper;
import com.infsis.socialpagebackend.sections.models.Article;
import com.infsis.socialpagebackend.sections.models.Section;
import com.infsis.socialpagebackend.sections.models.Link;
import com.infsis.socialpagebackend.sections.dtos.LinkDTO;
import com.infsis.socialpagebackend.enums.OwnerType;
import com.infsis.socialpagebackend.multitenant.TenantContext;
import com.infsis.socialpagebackend.sections.repositories.ArticleRepository;
import com.infsis.socialpagebackend.sections.repositories.LinkRepository;
import com.infsis.socialpagebackend.sections.repositories.SectionRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Component
@Slf4j
public class ArticleService {

    private static final String VIDEOS_DIRECTORY    = System.getProperty("user.dir") + "/storage/institution/posts/videos/";
    private static final String DOCUMENTS_DIRECTORY = System.getProperty("user.dir") + "/storage/institution/posts/documents/";
    private static final String PHOTOS_DIRECTORY    = System.getProperty("user.dir") + "/storage/institution/posts/photos/";

    @Autowired
    private ArticleRepository articleRepository;

    @Autowired
    private ArticleMapper articleMapper;

    @Autowired
    private MediaMapper mediaMapper;

    @Autowired
    private MediaRepository mediaRepository;

    @Autowired
    private SectionRepository sectionRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private LinkMapper linkMapper;

    @Autowired
    private LinkRepository linkRepository;

    @Autowired
    private FileStorageService fileStorageService;

    @PersistenceContext
    private EntityManager entityManager;

    public ArticleDTO getArticle(String articleUuid) {
        Article article = articleRepository.findOneByUuid(articleUuid);

        if(article == null || article.isDeleted()) {
            throw new NotFoundException("Article", articleUuid);
        }

        return articleMapper.toDTO(article);
    }

    public List<ArticleDTO> getAllArticles() {
        String tenantId = TenantContext.getCurrentTenant();
        return articleRepository
                .findAllByInstitutionId(tenantId)
                .stream()
                .filter(article -> !article.isDeleted())
                .sorted(Comparator.comparing(Article::getOrderIndex, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Article::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(article -> articleMapper.toDTO(article))
                .collect(Collectors.toList());
    }

    public List<ArticleDTO> getAllBySection(String sectionUuid, String tenantId) {
        Section section = sectionRepository.findOneByUuid(sectionUuid);
        if (section == null || section.isDeleted()) {
            throw new NotFoundException("Section", sectionUuid);
        }

        return articleRepository
                .findBySectionOrdered(tenantId, sectionUuid)
                .stream()
                .map(article -> articleMapper.toDTO(article))
                .collect(Collectors.toList());
    }

    @Transactional
    public ArticleDTO saveArticle(ArticleDTO articleDTO) {

        Section section = sectionRepository.findOneByUuid(articleDTO.getSection_id());
        if (section != null) {
            assertSameTenant(section.getInstitution() != null ? section.getInstitution().getUuid() : null,
                    "Section", articleDTO.getSection_id());
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String email = authentication.getName();
        Users user = userRepository.findByEmail(email)
                .orElseThrow(() -> new NotFoundException("User not found: ", email));

        ArticleDTO resDTO = new ArticleDTO();
        String tenantId = TenantContext.getCurrentTenant();
        // Orden: posición explícita (haciendo espacio) o al final de la section
        int orderIndex = 1;
        if (section != null) {
            Integer requested = articleDTO.getOrderIndex();
            int max = articleRepository.findMaxOrderIndexBySectionUuid(section.getUuid());
            orderIndex = requested != null ? Math.min(requested, max + 1) : max + 1;
            if (requested != null) {
                articleRepository.incrementOrderIndexFrom(section.getUuid(), orderIndex, null);
            }
        }

        Article stub = new Article();
        stub.setInstitutionId(tenantId);
        stub.setOrderIndex(orderIndex);
        Article article = articleRepository.save(stub);
        if (section != null && user != null) {
            List<Media> medias = saveMedia(articleDTO.getMedias(), article);

            saveLinks(articleDTO.getLinks(), article.getUuid());

            article.setUsers(user);
            article.setSection(section);
            article.setTitle(articleDTO.getTitle());
            article.setText(articleDTO.getText());
            // La fecha del artículo es siempre la de creación, asignada por el servidor
            article.setDate(new Date());
            article.setArticle_medias(medias);
            article.setInstitutionId(tenantId);

            articleRepository.save(article);

            resDTO = articleMapper.toDTO(article);
            log.info("ARTICLE_CREADO articleUuid={} titulo={} autorId={} institucionId={}",
                    article.getUuid(), article.getTitle(), user.getUuid(), tenantId);
        }

        return resDTO;
    }

    @Transactional
    public ArticleDTO deleteArticle(String articleUuid) {
        Article article = articleRepository.findOneByUuid(articleUuid);

        if (article == null || article.isDeleted()) {
            throw new NotFoundException("Article", articleUuid);
        }
        assertSameTenant(article.getInstitutionId(), "Article", articleUuid);

        ArticleDTO dto = articleMapper.toDTO(article);
        String sectionUuid = article.getSection() != null ? article.getSection().getUuid() : null;
        int oldOrderIndex = article.getOrderIndex();

        if (article.getArticle_medias() != null) {
            article.getArticle_medias().forEach(media -> {
                if (media.getUploadedFile() != null) {
                    try {
                        fileStorageService.deleteFileOnly(media.getUploadedFile().getUuid(), resolveDirectory(media.getUploadedFile().getCategory()));
                    } catch (Exception e) {
                        log.warn("No se pudo eliminar archivo uuid={}: {}", media.getUploadedFile().getUuid(), e.getMessage());
                    }
                }
            });
        }

        List<Link> links = linkRepository.findAllByOwnerTypeAndOwnerUuid(OwnerType.ARTICLE, articleUuid);
        if (links != null && !links.isEmpty()) {
            linkRepository.deleteAll(links);
        }

        articleRepository.delete(article);

        // Cerrar el hueco que deja el artículo eliminado en su section
        if (sectionUuid != null) {
            articleRepository.decrementOrderIndexAfter(sectionUuid, oldOrderIndex, articleUuid);
        }

        log.warn("ARTICLE_ELIMINADO articleUuid={} titulo={}", articleUuid, dto.getTitle());
        return dto;
    }

    private List<Media> saveMedia(List<MediaDTO> mediaDTOS, Article article) {
        List<Media> medias = new ArrayList<>();
        if (mediaDTOS != null) {
            medias = mediaDTOS
                    .stream()
                    .map(media -> mediaMapper.getMedia(media, article))
                    .collect(Collectors.toList());

            medias.forEach(media -> mediaRepository.save(media));
        }
        return medias;
    }

    private List<Link> saveLinks(List<LinkDTO> linkDTOS, String ownerUuid) {
        List<Link> links = new ArrayList<>();
        if (linkDTOS != null) {
            links = linkDTOS
                    .stream()
                    .map(link -> linkMapper.getLink(link, OwnerType.ARTICLE, ownerUuid))
                    .collect(Collectors.toList());

            links.forEach(linkRepository::save);
        }
        return links;
    }

    @Transactional
    public ArticleDTO updateArticle(String articleUuid, ArticleDTO articleDTO) {
        Article foundArticle = articleRepository.findOneByUuid(articleUuid);
        
        if (foundArticle == null || foundArticle.isDeleted()) {
            throw new NotFoundException("Article", articleUuid);
        }
        assertSameTenant(foundArticle.getInstitutionId(), "Article", articleUuid);

        // Los artículos solo se reordenan dentro de su section: no se permite moverlos a otra
        String currentSectionUuid = foundArticle.getSection() != null ? foundArticle.getSection().getUuid() : null;
        if (articleDTO.getSection_id() != null && !articleDTO.getSection_id().equals(currentSectionUuid)) {
            throw new IllegalArgumentException("No se puede mover un artículo a otra sección");
        }
        if (articleDTO.getOrderIndex() != null && !articleDTO.getOrderIndex().equals(foundArticle.getOrderIndex())) {
            // Solo quien tiene REORDER_ARTICLE (ROOT/ADMIN) puede cambiar la posición
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            boolean canReorder = auth != null && auth.getAuthorities().stream()
                    .anyMatch(a -> "REORDER_ARTICLE".equals(a.getAuthority()));
            if (!canReorder) {
                throw new org.springframework.security.access.AccessDeniedException("Sin permiso para reordenar artículos");
            }
            moveWithinSection(foundArticle, articleDTO.getOrderIndex());
        }

        if (articleDTO.getMedias() != null) {
            Set<String> uuidsConservados = articleDTO.getMedias().stream()
                    .map(MediaDTO::getUuid)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            
            Set<String> uploadedFileUuidsReutilizados = articleDTO.getMedias().stream()
                    .filter(m -> m.getUuid() == null && m.getUploaded_file_uuid() != null)
                    .map(MediaDTO::getUploaded_file_uuid)
                    .collect(Collectors.toSet());
            
            if (foundArticle.getArticle_medias() != null) {
                // Primero, recolectar los archivos a eliminar
                List<Media> mediasToDelete = new ArrayList<>();
                List<UploadedFile> filesToDelete = new ArrayList<>();
                
                for (Media media : foundArticle.getArticle_medias()) {
                    if (!uuidsConservados.contains(media.getUuid())) {
                        if (media.getUploadedFile() != null && 
                            !uploadedFileUuidsReutilizados.contains(media.getUploadedFile().getUuid())) {
                            filesToDelete.add(media.getUploadedFile());
                        }
                        mediasToDelete.add(media);
                    }
                }
                
                // 1. Primero eliminar registros de Media de la BD
                if (!mediasToDelete.isEmpty()) {
                    if (foundArticle.getArticle_medias() != null) {
                        foundArticle.getArticle_medias().removeAll(mediasToDelete);
                    }
                    mediasToDelete.forEach(media -> media.setArticle(null));
                    mediaRepository.deleteAll(mediasToDelete);
                    mediaRepository.flush();
                }
                
                // 2. Luego eliminar archivos físicos (si se eliminaron correctamente de BD)
                for (UploadedFile file : filesToDelete) {
                    try {
                        fileStorageService.deleteFileOnly(file.getUuid(), resolveDirectory(file.getCategory()));
                        log.info("Archivo eliminado del disco: {}", file.getUuid());
                    } catch (Exception e) {
                        log.error("No se pudo eliminar archivo uuid={}: {}", file.getUuid(), e.getMessage());
                        // No lanzar excepción para no romper la transacción
                    }
                }
            }
            
            List<MediaDTO> nuevas = articleDTO.getMedias().stream()
                    .filter(m -> m.getUuid() == null)
                    .collect(Collectors.toList());
            saveMedia(nuevas, foundArticle);
        }
          if (articleDTO.getLinks() != null) {
            List<Link> oldLinks = linkRepository.findAllByOwnerTypeAndOwnerUuid(OwnerType.ARTICLE, foundArticle.getUuid());
            if (oldLinks != null && !oldLinks.isEmpty()) {
                linkRepository.deleteAll(oldLinks);
            }
            saveLinks(articleDTO.getLinks(), foundArticle.getUuid());
        }

        if (articleDTO.getDate() != null) {
            foundArticle.setDate(articleDTO.getDate());
        }
        foundArticle.setTitle(articleDTO.getTitle());
        foundArticle.setText(articleDTO.getText());

        articleRepository.saveAndFlush(foundArticle);
        entityManager.clear();
        log.info("ARTICLE_MODIFICADO articleUuid={} titulo={}", articleUuid, foundArticle.getTitle());
        return articleMapper.toDTO(articleRepository.findOneByUuid(articleUuid));

    }
    /** Cambia la posición de un artículo dentro de su section (un solo request, el servidor desplaza el resto). */
    @Transactional
    public ArticleDTO reorderArticle(String articleUuid, int requestedOrderIndex) {
        Article article = articleRepository.findOneByUuid(articleUuid);
        if (article == null || article.isDeleted()) {
            throw new NotFoundException("Article", articleUuid);
        }
        assertSameTenant(article.getInstitutionId(), "Article", articleUuid);

        moveWithinSection(article, requestedOrderIndex);
        articleRepository.saveAndFlush(article);

        log.info("ARTICLE_REORDENADO articleUuid={} orderIndex={}", articleUuid, article.getOrderIndex());
        return articleMapper.toDTO(article);
    }

    private void moveWithinSection(Article article, int requestedOrderIndex) {
        if (article.getSection() == null) return;
        String sectionUuid = article.getSection().getUuid();
        int oldOrderIndex = article.getOrderIndex();

        // Clamp al rango válido [1, total de artículos de la section] para no dejar huecos
        int max = articleRepository.findMaxOrderIndexBySectionUuid(sectionUuid);
        int newOrderIndex = Math.max(1, Math.min(requestedOrderIndex, Math.max(max, 1)));
        if (newOrderIndex == oldOrderIndex) return;

        articleRepository.decrementOrderIndexAfter(sectionUuid, oldOrderIndex, article.getUuid());
        articleRepository.incrementOrderIndexFrom(sectionUuid, newOrderIndex, article.getUuid());
        article.setOrderIndex(newOrderIndex);
    }

    // El recurso debe pertenecer al tenant del request. Se responde 404 para no filtrar su existencia.
    private void assertSameTenant(String resourceInstitutionId, String resourceName, String uuid) {
        if (TenantContext.isRoot()) return;
        if (!Objects.equals(TenantContext.getCurrentTenant(), resourceInstitutionId)) {
            throw new NotFoundException(resourceName, uuid);
        }
    }

    private String resolveDirectory(FileCategory category) {
        if (category == null) return PHOTOS_DIRECTORY;
        return switch (category) {
            case VIDEO    -> VIDEOS_DIRECTORY;
            case DOCUMENT -> DOCUMENTS_DIRECTORY;
            default       -> PHOTOS_DIRECTORY;
        };
    }
}
