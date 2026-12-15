package com.infsis.socialpagebackend.search.dtos;

import java.util.Date;

/** Resultado de búsqueda de una publicación. El extracto es siempre texto plano. */
public record PostHitDTO(String uuid, String excerpt, Date date) {
}
