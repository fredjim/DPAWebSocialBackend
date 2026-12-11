package com.infsis.socialpagebackend.search.dtos;

import java.util.Date;

/**
 * Resultado de búsqueda de un artículo. El extracto es siempre texto plano.
 * {@code navItemPath} puede ser nulo (sección sin menú): en ese caso no hay ruta navegable.
 */
public record ArticleHitDTO(String uuid, String title, String excerpt, Date date,
                            String sectionUuid, String sectionPath, String navItemPath) {
}
