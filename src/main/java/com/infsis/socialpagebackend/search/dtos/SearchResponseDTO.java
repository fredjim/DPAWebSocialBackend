package com.infsis.socialpagebackend.search.dtos;

/** Respuesta del buscador: resultados agrupados por tipo, cada uno con su propia paginación. */
public record SearchResponseDTO(String query, PageDTO<PostHitDTO> posts, PageDTO<ArticleHitDTO> articles) {
}
