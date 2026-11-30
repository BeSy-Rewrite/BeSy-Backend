package de.hs_esslingen.besy.services;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import de.hs_esslingen.besy.dtos.response.CurrencyResponseDTO;
import de.hs_esslingen.besy.exceptions.NotFoundException;
import de.hs_esslingen.besy.mappers.response.CurrencyResponseMapper;
import de.hs_esslingen.besy.models.Currency;
import de.hs_esslingen.besy.repositories.CurrencyRepository;
import lombok.AllArgsConstructor;

@RestController
@AllArgsConstructor
@RequestMapping("${api.prefix}/currencies")
@Transactional
public class CurrencyService {

    private final CurrencyRepository currencyRepository;
    private final CurrencyResponseMapper currencyResponseMapper;

    public ResponseEntity<List<CurrencyResponseDTO>> getAllCurrencies() {
        List<Currency> currencies = currencyRepository.findAll();
        List<CurrencyResponseDTO> currencyResponseDTOS = currencyResponseMapper.toDto(currencies);
        return ResponseEntity.ok(currencyResponseDTOS);
    }

    public ResponseEntity<CurrencyResponseDTO> getCurrencyByCode(String code) {
        return currencyRepository.findById(code).map(currency -> {
            CurrencyResponseDTO currencyResponseDTO = currencyResponseMapper.toDto(currency);
            return ResponseEntity.ok(currencyResponseDTO);
        }).orElseThrow(() -> new NotFoundException("Währung " + code + " existiert nicht."));
    }
}
