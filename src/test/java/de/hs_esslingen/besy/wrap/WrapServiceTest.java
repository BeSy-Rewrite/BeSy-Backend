package de.hs_esslingen.besy.wrap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import de.hs_esslingen.besy.exceptions.BadRequestException;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Previous;

@ExtendWith(MockitoExtension.class)
class WrapServiceTest {

    private static final LocalDateTime TODAY = LocalDateTime.of(2026, 11, 30, 12, 0);

    @Mock
    private WrapRepository repository;

    @InjectMocks
    private WrapService service;

    @Test
    void should_compare_a_finished_year_with_the_whole_previous_year() {
        Previous previous = new Previous(4, 10, List.of());
        when(repository.loadPrevious(eq(1L), any())).thenReturn(previous);

        WrapResponseDTO wrap = service.getWrap(1L, 2025, TODAY);

        assertThat(wrap.inProgress()).isFalse();
        assertThat(wrap.previous()).isEqualTo(previous);
        verify(repository).loadOwn(1L, new WrapPeriod(LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 1)));
        verify(repository).loadPrevious(1L, new WrapPeriod(LocalDate.of(2024, 1, 1), LocalDate.of(2025, 1, 1)));
    }

    @Test
    void should_compare_the_running_year_with_the_same_days_of_the_previous_year() {
        WrapResponseDTO wrap = service.getWrap(1L, 2026, TODAY);

        assertThat(wrap.inProgress()).isTrue();
        verify(repository).loadPrevious(1L, new WrapPeriod(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 1)));
    }

    @Test
    void should_handle_the_leap_day() {
        service.getWrap(1L, 2028, LocalDateTime.of(2028, 2, 29, 12, 0));

        verify(repository).loadPrevious(1L, new WrapPeriod(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 3, 1)));
    }

    @Test
    void should_omit_the_comparison_without_orders_in_the_previous_year() {
        when(repository.loadPrevious(eq(1L), any())).thenReturn(new Previous(0, 0, List.of()));

        assertThat(service.getWrap(1L, 2025, TODAY).previous()).isNull();
    }

    @Test
    void should_reject_years_outside_the_supported_range() {
        assertThatThrownBy(() -> service.getWrap(1L, 2027, TODAY)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.getWrap(1L, 1999, TODAY)).isInstanceOf(BadRequestException.class);
    }
}
