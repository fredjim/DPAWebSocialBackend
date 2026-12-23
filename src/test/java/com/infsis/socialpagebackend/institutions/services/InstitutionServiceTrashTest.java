package com.infsis.socialpagebackend.institutions.services;

import com.infsis.socialpagebackend.authentication.repositories.TokenRepository;
import com.infsis.socialpagebackend.exceptions.NotFoundException;
import com.infsis.socialpagebackend.institutions.dtos.InstitutionDTO;
import com.infsis.socialpagebackend.institutions.mappers.InstitutionMapper;
import com.infsis.socialpagebackend.institutions.models.Institution;
import com.infsis.socialpagebackend.institutions.repositories.InstitutionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Example;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class InstitutionServiceTrashTest {

    private static final String UUID = "inst-uuid";

    @Mock private InstitutionRepository institutionRepository;
    @Mock private TokenRepository tokenRepository;
    @Mock private InstitutionMapper institutionMapper;

    @InjectMocks private InstitutionService institutionService;

    @BeforeEach
    void setUp() {
        when(institutionMapper.toDTO(any())).thenAnswer(inv -> {
            Institution i = inv.getArgument(0);
            InstitutionDTO dto = new InstitutionDTO();
            dto.setUuid(i.getUuid());
            dto.setSlug(i.getSlug());
            return dto;
        });
    }

    private Institution institution(String slug, boolean deleted) {
        Institution i = new Institution(UUID);
        i.setSlug(slug);
        i.setDeleted(deleted);
        return i;
    }

    @Test
    void delete_marksDeleted_renamesSlug_andRevokesTokens() {
        Institution inst = institution("foro-economico", false);
        when(institutionRepository.findOne(any(Example.class))).thenReturn(Optional.of(inst));

        InstitutionDTO dto = institutionService.deleteInstitution(UUID);

        assertTrue(inst.isDeleted());
        assertTrue(inst.getSlug().matches("foro-economico__deleted_\\d{14}"));
        assertEquals("foro-economico", dto.getSlug(), "la respuesta muestra el slug original");
        verify(institutionRepository).save(inst);
        verify(tokenRepository).revokeAllByInstitutionId(UUID);
    }

    @Test
    void getDeleted_returnsOriginalSlug() {
        Institution inst = institution("dube__deleted_20261222153000", true);
        when(institutionRepository.findAllDeleted()).thenReturn(List.of(inst));

        List<InstitutionDTO> result = institutionService.getDeletedInstitutions();

        assertEquals(1, result.size());
        assertEquals("dube", result.get(0).getSlug());
    }

    @Test
    void restore_reactivates_andRestoresOriginalSlug() {
        Institution inst = institution("dube__deleted_20261222153000", true);
        when(institutionRepository.findDeletedByUuid(UUID)).thenReturn(Optional.of(inst));
        when(institutionRepository.findBySlug("dube")).thenReturn(Optional.empty());

        InstitutionDTO dto = institutionService.restoreInstitution(UUID);

        assertFalse(inst.isDeleted());
        assertEquals("dube", inst.getSlug());
        assertEquals("dube", dto.getSlug());
        verify(institutionRepository).save(inst);
    }

    @Test
    void restore_conflict_whenSlugTakenByActiveInstitution() {
        Institution inst = institution("dube__deleted_20261222153000", true);
        when(institutionRepository.findDeletedByUuid(UUID)).thenReturn(Optional.of(inst));
        when(institutionRepository.findBySlug("dube")).thenReturn(Optional.of(new Institution("otra")));

        assertThrows(DuplicateKeyException.class, () -> institutionService.restoreInstitution(UUID));
        assertTrue(inst.isDeleted(), "no debe restaurarse");
        verify(institutionRepository, never()).save(any());
    }

    @Test
    void restore_notFound_whenNotDeleted() {
        when(institutionRepository.findDeletedByUuid(UUID)).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> institutionService.restoreInstitution(UUID));
    }
}
