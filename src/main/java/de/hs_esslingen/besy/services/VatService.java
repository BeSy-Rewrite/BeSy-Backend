package de.hs_esslingen.besy.services;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.hs_esslingen.besy.dtos.response.VatResponseDTO;
import de.hs_esslingen.besy.mappers.response.VatResponseMapper;
import de.hs_esslingen.besy.models.Vat;
import de.hs_esslingen.besy.repositories.VatRepository;
import lombok.AllArgsConstructor;

@Service
@AllArgsConstructor
public class VatService {

    private final VatRepository vatRepository;
    private final VatResponseMapper vatResponseMapper;

    @Transactional(readOnly = true)
    public ResponseEntity<List<VatResponseDTO>> getAllVats() {
        List<Vat> vats = vatRepository.findAll();
        List<VatResponseDTO> vatResponseDTOS = vatResponseMapper.toDto(vats);
        return ResponseEntity.ok(vatResponseDTOS);
    }
}
