package com.infsis.socialpagebackend.sections.models;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.infsis.socialpagebackend.authentication.models.Users;
import com.infsis.socialpagebackend.posts.models.Media;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import lombok.ToString;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.util.*;

@Data
@AllArgsConstructor
@NoArgsConstructor
@ToString(exclude = {"section", "users"})
@Entity
@EntityListeners(AuditingEntityListener.class)
@Table(name = "article")
public class Article {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private Integer id;

    @Column(updatable = false, unique = true, length = 36)
    private String uuid;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "section_id", referencedColumnName = "uuid")
    private Section section;

    @ManyToOne
    @JoinColumn(name = "user_id", referencedColumnName = "uuid")
    private Users users;

    @Column(length = 1000)
    private String title;

    @Column(length = 15000)
    private String text;

    @Column()
    @JsonFormat(pattern="yyyy-MM-dd'T'HH:mm:ss")
    private Date date;

    // Posición dentro de la section (1..N)
    @Column(name = "item_order", nullable = false)
    private Integer orderIndex = 1;

    @OneToMany(mappedBy = "article", cascade = CascadeType.REMOVE)
    @OrderBy("number ASC")
    private List<Media> article_medias;

    // Enlaces asociados al artículo
    // @OneToMany(mappedBy = "article", cascade = CascadeType.ALL, orphanRemoval = true)
    // private List<com.infsis.socialpagebackend.sections.models.Link> links;

    @CreatedDate
    @Column(updatable = false)
    private Date createdDate;

    @LastModifiedDate
    @Column(updatable = false)
    private Date lastModifiedDate;

    @Column(nullable = false, columnDefinition = "BOOLEAN NOT NULL DEFAULT '0'")
    private boolean deleted;

    @Column(length = 36)
    private String institutionId;

    @PrePersist
    public void initializeUuid() {
        this.setUuid(UUID.randomUUID().toString());
        if (this.date == null) {
            this.date = new Date();
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Article article = (Article) o;
        return deleted == article.deleted && Objects.equals(id, article.id) && Objects.equals(uuid, article.uuid) && Objects.equals(section, article.section) && Objects.equals(users, article.users) && Objects.equals(article_medias, article.article_medias) && Objects.equals(date, article.date) && Objects.equals(createdDate, article.createdDate) && Objects.equals(lastModifiedDate, article.lastModifiedDate);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, uuid, section, users, article_medias, date, createdDate, lastModifiedDate, deleted);
    }
}
