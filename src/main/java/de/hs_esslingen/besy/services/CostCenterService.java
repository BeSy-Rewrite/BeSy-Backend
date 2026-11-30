package de.hs_esslingen.besy.services;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.hs_esslingen.besy.dtos.request.CostCenterRequestDTO;
import de.hs_esslingen.besy.dtos.request.UpdateCostCenterDTO;
import de.hs_esslingen.besy.dtos.response.CostCenterResponseDTO;
import de.hs_esslingen.besy.exceptions.NotFoundException;
import de.hs_esslingen.besy.mappers.request.CostCenterRequestMapper;
import de.hs_esslingen.besy.mappers.response.CostCenterResponseMapper;
import de.hs_esslingen.besy.models.CostCenter;
import de.hs_esslingen.besy.repositories.CostCenterRepository;
import lombok.AllArgsConstructor;

@Service
@AllArgsConstructor
@Transactional
public class CostCenterService {

    private final CostCenterRepository costCenterRepository;
    private final CostCenterResponseMapper costCenterResponseMapper;
    private final CostCenterRequestMapper costCenterRequestMapper;

    public ResponseEntity<List<CostCenterResponseDTO>> getAllCostCenters() {
        List<CostCenter> costCenters = costCenterRepository.findAll();
        List<CostCenterResponseDTO> costCenterResponseDTOS = costCenterResponseMapper.toDto(costCenters);
        return ResponseEntity.ok(costCenterResponseDTOS);
    }

    public ResponseEntity<CostCenterResponseDTO> createCostCenter(CostCenterRequestDTO dto) {
        if (costCenterRepository.existsById(dto.getId()))
            return ResponseEntity.status(HttpStatus.CONFLICT).build();

        CostCenter costCenter = costCenterRequestMapper.toEntity(dto);
        CostCenter costCenterPersisted = costCenterRepository.save(costCenter);
        return ResponseEntity.status(HttpStatus.CREATED).body(costCenterResponseMapper.toDto(costCenterPersisted));
    }

    public boolean existsById(String id) {
        return costCenterRepository.existsById(id);
    }

    public CostCenter updateCostCenter(String id, UpdateCostCenterDTO dto) {
        CostCenter currentCostCenter = costCenterRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Kostenstelle mit ID " + id + " nicht gefunden."));
        currentCostCenter.setName(dto.getName());
        currentCostCenter.setBeginDate(dto.getBeginDate());
        currentCostCenter.setEndDate(dto.getEndDate());
        currentCostCenter.setComment(dto.getComment());

        return costCenterRepository.save(currentCostCenter);
    }

}
