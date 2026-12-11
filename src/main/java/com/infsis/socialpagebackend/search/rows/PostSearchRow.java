package com.infsis.socialpagebackend.search.rows;

import java.util.Date;

/** Proyección mínima de un post para buscar (texto plano). */
public record PostSearchRow(String uuid, String text, Date date) {
}
