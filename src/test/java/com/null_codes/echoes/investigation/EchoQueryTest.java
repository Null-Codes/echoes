package com.null_codes.echoes.investigation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.null_codes.echoes.model.EchoType;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EchoQueryTest {
  @Test
  void normalizesTokensAndBoundsPaging() {
    EchoQuery query =
        new EchoQuery(
            " Steve ", " World ", EchoType.PVP_DEATH, null, 0, 0, 0, -1, null, null, -10, 0, null);

    assertEquals("steve", query.playerToken());
    assertEquals("world", query.worldToken());
    assertEquals(1, query.page());
    assertEquals(1, query.pageSize());
    assertFalse(query.hasRadius());
    assertEquals(EchoQuery.SortDirection.DESCENDING, query.sortDirection());
  }

  @Test
  void detectsBoundedRadiusQueries() {
    UUID world = UUID.randomUUID();
    EchoQuery query =
        new EchoQuery(null, null, null, world, 1, 2, 3, 12.5D, null, null, 1, 8, null);

    assertTrue(query.hasRadius());
    assertEquals(world, query.radiusWorldId());
  }

  @Test
  void withPagePreservesFilters() {
    EchoQuery query =
        new EchoQuery("alex", null, EchoType.PVE_DEATH, null, 0, 0, 0, 0, 1L, 2L, 1, 8, null);

    EchoQuery next = query.withPage(3);

    assertEquals(3, next.page());
    assertEquals("alex", next.playerToken());
    assertEquals(EchoType.PVE_DEATH, next.type());
    assertEquals(1L, next.fromMillis());
    assertEquals(2L, next.toMillis());
  }
}
