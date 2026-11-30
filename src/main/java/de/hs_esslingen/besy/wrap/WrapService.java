package de.hs_esslingen.besy.wrap;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.hs_esslingen.besy.exceptions.BadRequestException;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Previous;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WrapService {

    private static final int FIRST_YEAR = 2000;

    private final WrapRepository repository;

    public List<Integer> getYears(long userId) {
        return repository.findYears(userId);
    }

    /** @param now decides whether the year is still running and how long open orders have been waiting */
    public WrapResponseDTO getWrap(long userId, int year, LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        if (year < FIRST_YEAR || year > today.getYear()) {
            throw new BadRequestException("Für das Jahr " + year + " gibt es keinen Rückblick.");
        }
        boolean inProgress = year == today.getYear();
        LocalDate start = LocalDate.of(year, 1, 1);
        WrapPeriod period = new WrapPeriod(start, start.plusYears(1));
        // a running year would always lose against a complete one, so compare the same days
        LocalDate previousEnd = inProgress ? today.minusYears(1).plusDays(1) : start;

        WrapPeriod before = new WrapPeriod(start.minusYears(1), previousEnd);
        Previous previous = repository.countOrders(userId, before) == 0 ? null
                : new Previous(repository.loadOwn(userId, before), repository.loadOpen(userId, before, now),
                        repository.loadUsage(userId, before, year - 1), repository.loadActivity(userId, before));
        return new WrapResponseDTO(year, inProgress, repository.loadOwn(userId, period),
                repository.loadOpen(userId, period, now), repository.loadUsage(userId, period, year),
                repository.loadActivity(userId, period), previous, repository.loadRankings(userId, period));
    }
}
