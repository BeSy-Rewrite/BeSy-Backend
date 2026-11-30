package de.hs_esslingen.besy.services;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.hs_esslingen.besy.dtos.request.SupplierRequestDTO;
import de.hs_esslingen.besy.dtos.response.SupplierResponseDTO;
import de.hs_esslingen.besy.dtos.response.SupplierWithAddressResponseDTO;
import de.hs_esslingen.besy.enums.AddressOwnerType;
import de.hs_esslingen.besy.exceptions.BadRequestException;
import de.hs_esslingen.besy.exceptions.NotFoundException;
import de.hs_esslingen.besy.mappers.request.AddressRequestMapper;
import de.hs_esslingen.besy.mappers.request.SupplierRequestMapper;
import de.hs_esslingen.besy.mappers.response.SupplierResponseMapper;
import de.hs_esslingen.besy.mappers.response.SupplierWithAddressResponseMapper;
import de.hs_esslingen.besy.models.Address;
import de.hs_esslingen.besy.models.Supplier;
import de.hs_esslingen.besy.repositories.SupplierRepository;
import lombok.AllArgsConstructor;

@Service
@AllArgsConstructor
@Transactional
public class SupplierService {

    private final SupplierRepository supplierRepository;
    private final SupplierRequestMapper supplierRequestMapper;
    private final SupplierResponseMapper supplierResponseMapper;
    private final SupplierWithAddressResponseMapper createSupplierResponseMapper;
    private final AddressRequestMapper addressRequestMapper;

    public ResponseEntity<List<SupplierResponseDTO>> getAllSuppliers() {
        List<Supplier> suppliers = supplierRepository.findAll();
        List<SupplierResponseDTO> supplierResponseDTOS = supplierResponseMapper.toDto(suppliers);
        return ResponseEntity.ok(supplierResponseDTOS);
    }

    public ResponseEntity<SupplierResponseDTO> getSupplierById(Integer id) {
        return supplierRepository.findById(id)
                .map(supplier -> {
                    return ResponseEntity.ok(supplierResponseMapper.toDto(supplier));
                }).orElseThrow(() -> new NotFoundException("Lieferant mit id " + id + " nicht gefunden."));
    }

    public ResponseEntity<SupplierWithAddressResponseDTO> createSupplier(SupplierRequestDTO supplierRequestDTO) {
        Supplier supplier = supplierRequestMapper.toEntity(supplierRequestDTO);
        if (supplier.getAddress() != null) {
            supplier.getAddress().setOwnerType(AddressOwnerType.Supplier);
        }
        Supplier supplierPersisted = supplierRepository.save(supplier);
        return ResponseEntity.ok(createSupplierResponseMapper.toDto(supplierPersisted));
    }

    public ResponseEntity<SupplierWithAddressResponseDTO> updateSupplier(Integer id, SupplierRequestDTO dto) {
        Supplier supplier = supplierRepository.findById(id).get();
        Address address = supplier.getAddress();

        supplierRequestMapper.partialUpdate(supplier, dto);

        if (supplier.getAddress() != null) {
            if (supplier.getAddress().getOwnerType() != AddressOwnerType.Supplier) {
                throw new BadRequestException("Adresse ist keinem Lieferanten zugeordnet.");
            }
            addressRequestMapper.partialUpdate(address, dto.getAddress());
            supplier.setAddress(address);
        }

        Supplier savedSupplier = supplierRepository.save(supplier);
        return ResponseEntity.ok(createSupplierResponseMapper.toDto(savedSupplier));

    }

    public boolean existsSupplierById(Integer id) {
        return supplierRepository.existsById(id);
    }

}
