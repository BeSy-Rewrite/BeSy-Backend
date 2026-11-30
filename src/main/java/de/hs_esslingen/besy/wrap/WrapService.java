package de.hs_esslingen.besy.wrap;

import java.time.LocalDate;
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

    /** @param today decides whether the year is still running */
    public WrapResponseDTO getWrap(long userId, int year, LocalDate today) {
        if (year < FIRST_YEAR || year > today.getYear()) {
            throw new BadRequestException("Für das Jahr " + year + " gibt es keinen Rückblick.");
        }
        boolean inProgress = year == today.getYear();
        LocalDate start = LocalDate.of(year, 1, 1);
        WrapPeriod period = new WrapPeriod(start, start.plusYears(1));
        // a running year would always lose against a complete one, so compare the same days
        LocalDate previousEnd = inProgress ? today.minusYears(1).plusDays(1) : start;

        Previous previous = repository.loadPrevious(userId, new WrapPeriod(start.minusYears(1), previousEnd));
        return new WrapResponseDTO(year, inProgress, repository.loadOwn(userId, period),
                previous != null && previous.orderCount() > 0 ? previous : null,
                repository.loadRankings(userId, period));
    }
}
