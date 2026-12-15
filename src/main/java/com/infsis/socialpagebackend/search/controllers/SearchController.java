package com.infsis.socialpagebackend.search.controllers;

import com.infsis.socialpagebackend.search.dtos.SearchResponseDTO;
import com.infsis.socialpagebackend.search.services.SearchService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Buscador de publicaciones y artículos. Es un GET, por lo que es público igual que los listados
 * equivalentes (SecurityConfig); el tenant se resuelve con TenantContext como en el resto de GET.
 */
@RestController
@RequestMapping("/api/v1/search")
public class SearchController {

    @Autowired
    private SearchService searchService;

    @GetMapping
    public SearchResponseDTO search(
            @RequestParam(value = "q", required = false) String q,
            @RequestParam(value = "type", defaultValue = SearchService.TYPE_ALL) String type,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "10") int size) {
        return searchService.search(q, type, page, size);
    }
}
