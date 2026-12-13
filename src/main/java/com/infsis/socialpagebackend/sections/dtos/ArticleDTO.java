package com.infsis.socialpagebackend.sections.dtos;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.infsis.socialpagebackend.posts.dtos.MediaDTO;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.Date;
import java.util.List;

@Data
public class ArticleDTO {

    private String uuid;

    @NotBlank
    @Size(min = 30, max = 40)
    private String section_id;

   @Size(min = 30, max = 40)
    private String user_id;

    @NotNull
    private String title;

    @NotNull
    private String text;

    @JsonFormat(pattern="yyyy-MM-dd'T'HH:mm:ss")
    private Date date;

    // null => el servicio calcula MAX+1 dentro de la section; el orden empieza en 1
    @Min(1)
    private Integer orderIndex;

    private List<MediaDTO> medias;

    private List<LinkDTO> links;
}
