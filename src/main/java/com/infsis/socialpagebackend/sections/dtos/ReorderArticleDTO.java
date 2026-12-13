package com.infsis.socialpagebackend.sections.dtos;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class ReorderArticleDTO {

    @NotNull
    @Min(1)
    private Integer orderIndex;
}
