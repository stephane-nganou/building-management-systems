package com.bms.common.paging;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;

import com.bms.common.exception.ApiException;
import com.bms.common.exception.ErrorCode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class SortingTest {

    private final Sorting sorting = Sorting.of("-issueDate", Map.of(
            "issueDate", "issueDate",
            "email", "assistant.email",
            "createdAt", "createdAt"));

    @Test
    void noSortIsTheDefaultThenThePrimaryKey() {
        assertThat(sorting.sort(null)).isEqualTo(Sort.by(Sort.Order.desc("issueDate"), Sort.Order.asc("id")));
        assertThat(sorting.sort(" ")).isEqualTo(sorting.sort(null));
    }

    @Test
    void aCommaListIsReadInOrderAndMappedToItsProperty() {
        assertThat(sorting.sort("email, -createdAt")).isEqualTo(Sort.by(
                Sort.Order.asc("assistant.email"), Sort.Order.desc("createdAt"), Sort.Order.asc("id")));
    }

    @Test
    void aNameTheListDoesNotAllowIsRefusedWithTheAllowedOnes() {
        for (String bad : List.of("building.owner.keycloakId", "id", "email,,createdAt", "-", "Email")) {
            ApiException refused = catchThrowableOfType(ApiException.class, () -> sorting.sort(bad));

            assertThat(refused).as(bad).isNotNull();
            assertThat(refused.errorCode()).isEqualTo(ErrorCode.INVALID_SORT);
            assertThat(refused.extras()).containsEntry("allowed", List.of("createdAt", "email", "issueDate"));
        }
    }

    @Test
    void inMemoryTheSameOrderHoldsAndTheTiebreakSettlesEqualRows() {
        record Row(String email, int id) { }
        Sorting byEmail = Sorting.of("email", "email");
        Comparator<Row> comparator = byEmail.comparator("-email",
                Map.of("email", Comparator.comparing(Row::email)), Comparator.comparing(Row::id));

        List<Row> sorted = List.of(new Row("a", 2), new Row("b", 3), new Row("b", 1)).stream()
                .sorted(comparator).toList();

        assertThat(sorted).containsExactly(new Row("b", 1), new Row("b", 3), new Row("a", 2));
    }
}
