package com.bms.common.paging;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Sort;

import com.bms.common.exception.ApiException;
import com.bms.common.exception.ErrorCode;

/**
 * The orders one list may be read in. {@code sort} is a comma list of the
 * names a list allows, {@code -} for descending; anything else is a 400
 * {@code invalid_sort} naming the allowed ones. The primary key always settles
 * a tie, so a row never shows on two pages, or on none.
 */
public final class Sorting {

    private static final String TIEBREAK = "id";

    private final Map<String, String> properties;
    private final String byDefault;

    private Sorting(String byDefault, Map<String, String> properties) {
        this.properties = new TreeMap<>(properties);
        this.byDefault = byDefault;
    }

    /** Names that are the entity's own properties. */
    public static Sorting of(String byDefault, String... names) {
        return of(byDefault, Arrays.stream(names).collect(Collectors.toMap(Function.identity(), Function.identity())));
    }

    /** Names mapped to the entity's property paths, such as {@code email -> assistant.email}. */
    public static Sorting of(String byDefault, Map<String, String> properties) {
        return new Sorting(byDefault, properties);
    }

    /** The order asked for, by the names the API uses; blank means the default. */
    public List<Sort.Order> orders(String requested) {
        String sort = requested == null || requested.isBlank() ? byDefault : requested;
        List<Sort.Order> orders = new ArrayList<>();
        for (String field : sort.split(",", -1)) {
            orders.add(order(field.strip()));
        }
        return orders;
    }

    /** The order for a repository, by property path, the primary key last. */
    public Sort sort(String requested) {
        List<Sort.Order> orders = orders(requested).stream()
                .map(order -> order.withProperty(properties.get(order.getProperty())))
                .toList();
        return Sort.by(orders).and(Sort.by(TIEBREAK));
    }

    /** The same order for a list sorted in memory: {@code byName} holds a comparator per allowed name. */
    public <T> Comparator<T> comparator(String requested, Map<String, Comparator<T>> byName,
                                        Comparator<T> tiebreak) {
        Comparator<T> comparator = orders(requested).stream()
                .map(order -> order.isDescending()
                        ? byName.get(order.getProperty()).reversed()
                        : byName.get(order.getProperty()))
                .reduce(Comparator::thenComparing)
                .orElseThrow();
        return comparator.thenComparing(tiebreak);
    }

    private Sort.Order order(String field) {
        boolean descending = field.startsWith("-");
        String name = descending ? field.substring(1) : field;
        if (!properties.containsKey(name)) {
            throw new ApiException(ErrorCode.INVALID_SORT, Map.of("allowed", List.copyOf(properties.keySet())));
        }
        return descending ? Sort.Order.desc(name) : Sort.Order.asc(name);
    }
}
