package com.infsis.socialpagebackend.search.rows;

import java.util.Date;

/** Proyección mínima de un artículo para buscar (texto HTML de Quill + bloque TABLE opcional). */
public record ArticleSearchRow(String uuid, String title, String text, Date date,
                               String sectionUuid, String sectionPath, String navItemPath) {
}
