package de.hs_esslingen.besy.services;

import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.hs_esslingen.besy.dtos.request.ApprovalRequestDTO;
import de.hs_esslingen.besy.dtos.response.ApprovalResponseDTO;
import de.hs_esslingen.besy.mappers.request.ApprovalRequestMapper;
import de.hs_esslingen.besy.mappers.response.ApprovalResponseMapper;
import de.hs_esslingen.besy.models.Approval;
import de.hs_esslingen.besy.repositories.ApprovalRepository;
import lombok.AllArgsConstructor;

@Service
@AllArgsConstructor
@Transactional
public class ApprovalService {

    private ApprovalRepository approvalRepository;
    private final ApprovalRequestMapper approvalRequestMapper;
    private final ApprovalResponseMapper approvalResponseMapper;

    public ResponseEntity<ApprovalResponseDTO> getApprovalOfOrder(Long orderId) {
        Approval approval = approvalRepository.getById(orderId);
        return ResponseEntity.ok(approvalResponseMapper.toDto(approval));
    }

    public ResponseEntity<ApprovalResponseDTO> updateApprovalOfOrder(Long orderId, ApprovalRequestDTO dto) {
        Approval approval = approvalRepository.getById(orderId);
        approvalRequestMapper.partialUpdate(approval, dto);
        Approval persistedApproval = approvalRepository.saveAndFlush(approval);
        return ResponseEntity.ok(approvalResponseMapper.toDto(persistedApproval));
    }

}
