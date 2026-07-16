package com.null_codes.echoes.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.Set;
import org.junit.jupiter.api.Test;

class HistoryQueryTest {
  @Test
  void constrainsPaginationAndDefaultsSort() {
    HistoryQuery query =
        new HistoryQuery(
            Set.of(), null, " ", null, null, null, null, -3.0D, null, null, " ", -2, 500, null);

    assertEquals(0, query.page());
    assertEquals(100, query.pageSize());
    assertEquals(0.0D, query.radius());
    assertEquals(HistoryQuery.Sort.NEWEST, query.sort());
    assertFalse(query.hasLocation());
  }
}
